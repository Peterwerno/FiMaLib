/*
 * Copyright (C) 2026 Peter Werno.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston,
 * MA 02110-1301  USA
 */
package org.fimalib.marketdata;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import org.fimalib.calc.FiMaLibCalcException;
import org.fimalib.calc.cal.daycount.DAct_365;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.FloatingRateNote;
import org.fimalib.instrument.ForwardRateAgreement;
import org.fimalib.instrument.InterestPeriod;
import org.fimalib.instrument.InterestRateSwap;
import org.fimalib.instrument.PaymentSchedule;
import org.fimalib.instrument.RateIndex;
import org.fimalib.instrument.RateMarket;
import org.fimalib.instrument.SwapCurveBootstrapper;
import org.fimalib.instrument.SwapRule;
import org.fimalib.instrument.TermRate;
import org.fimalib.instrument.ZeroCurve;
import org.fimalib.instrument.curve.Compounding;
import org.fimalib.instrument.curve.CurveInterpolationException;
import org.fimalib.instrument.curve.LinearCurveInterpolatorExtrapolator;
import org.fimalib.script.Expression;
import org.fimalib.script.Frame;
import org.fimalib.script.ScriptCompiler;
import org.fimalib.script.ScriptElement;
import org.fimalib.script.ScriptException;
import org.fimalib.script.Statement;
import org.fimalib.script.Type;
import org.fimalib.script.Variable;

/**
 * Translates the commands for swaps, forward rate agreements and floating rate
 * notes: swapCurve, swapRate, swapValue, fraValue, floaterPrice and
 * floaterSpread. The database provides their conventions.
 * 
 * @author Peter Werno
 */
final class SwapCommands {
    private static final DaycountConvention TIME = new DAct_365();

    interface Calculation<T> {
        T get() throws FiMaLibCalcException, CurveInterpolationException, DaycountException;
    }

    /** Provides the curves, and the fixings a contract needs */
    private interface MarketReader {
        /**
         * @param schedule the periods of the reference rate
         */
        RateMarket read(Frame frame, MarketData data, SwapRule rule, PaymentSchedule schedule);
    }

    private final MarketDataCompiler commands;

    SwapCommands(MarketDataCompiler commands) {
        this.commands = commands;
    }

    /** Messages of the calculation are errors of the script. */
    static <T> T calculate(Calculation<T> calculation) {
        try {
            return calculation.get();
        }
        catch (FiMaLibCalcException | CurveInterpolationException | DaycountException | IllegalArgumentException ex) {
            throw new ScriptException(ex.getMessage(), 0, ex);
        }
    }

    Statement swapCurve(ScriptElement element, ScriptCompiler compiler) {
        Expression convention = compiler.formula(element, "convention", Type.STRING);
        Expression terms = compiler.formula(element, "terms", Type.DOUBLE_LIST);
        Expression rates = compiler.formula(element, "rates", Type.DOUBLE_LIST);
        Expression fixing = compiler.formula(element, "fixing", Type.DOUBLE);
        Expression fraStarts = compiler.formula(element, "fraStarts", Type.DOUBLE_LIST);
        Expression fraRates = compiler.formula(element, "fraRates", Type.DOUBLE_LIST);
        if ((fraStarts == null) != (fraRates == null)) throw element.error("fraStarts and fraRates belong together");
        Function<Frame, CurveFilter> discount = this.curveFilter(element, compiler, "discountCurve");
        Variable into = compiler.target(element, "into", Type.INT);

        return this.commands.command(element, (frame, data) -> {
            LocalDate tradeDate = data.getTradeDate();
            SwapRule rule = rule(data, MarketDataCompiler.string(convention, frame), tradeDate);
            RateIndex index = rule.index();
            if (index.isOvernight() && (fixing != null || fraStarts != null)) {
                throw new ScriptException("fixing, fraStarts and fraRates need a term rate, not " + index.getName());
            }
            // Only overnight index swaps are discounted with their own curve
            if (discount == null && !index.isOvernight()) throw new ScriptException("A curve for " + index.getName() + " needs a discountCurve");
            ZeroCurve discountCurve = discount == null ? null : this.curve(discount, frame, data, rule);

            List<?> quotedTerms = terms.list(frame);
            List<?> quotedRates = rates.list(frame);
            checkSizes("terms", quotedTerms, "rates", quotedRates);
            List<?> starts = fraStarts == null ? List.of() : fraStarts.list(frame);
            List<?> forwardRates = fraRates == null ? List.of() : fraRates.list(frame);
            checkSizes("fraStarts", starts, "fraRates", forwardRates);
            frame.charge(100L * (quotedTerms.size() + starts.size()));
            frame.flush();

            ZeroCurve curve = calculate(() -> {
                LocalDate spot = rule.getSpotDate(tradeDate);
                SwapCurveBootstrapper bootstrapper = new SwapCurveBootstrapper(index, tradeDate, discountCurve,
                        new LinearCurveInterpolatorExtrapolator(TIME, LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT),
                        TIME, Compounding.CONTINUOUS);
                if (fixing != null) bootstrapper.addRate(spot, rule.getDate(spot, rule.tenorMonths()), fixing.number(frame));
                for (int i = 0; i < starts.size(); i++) {
                    int start = months(number(starts.get(i)));
                    bootstrapper.addRate(rule.getDate(spot, start), rule.getDate(spot, start + rule.tenorMonths()), number(forwardRates.get(i)));
                }
                for (int i = 0; i < quotedTerms.size(); i++) {
                    LocalDate end = spot.plusMonths(months(number(quotedTerms.get(i))));
                    bootstrapper.addSwap(rule.createSwap(spot, end, number(quotedRates.get(i)), 0, 1, true));
                }
                return bootstrapper.build();
            });
            into.store(frame, data.addCurve(toCurveData(curve, rule, tradeDate)));
        });
    }

    /**
     * Keeps the points of the curve, so that all commands for curves can use it.
     * It is interpolated as during its derivation, but it has no rates after the
     * last quote.
     */
    private static CurveData toCurveData(ZeroCurve curve, SwapRule rule, LocalDate tradeDate) {
        TreeMap<Double, Double> points = new TreeMap<>();
        calculate(() -> {
            for (TermRate pillar : curve.getPillars()) {
                points.put(TIME.getFraction(tradeDate, pillar.getSettlementDate()), pillar.getRate());
            }
            return null;
        });

        return new CurveData(0, "Swap curve " + rule.index().getName(), rule.currency().getCurrencyCode(), CurveData.ZERO,
                "continuous", TIME, "linear", "flatStart", tradeDate, Map.of(), points);
    }

    Statement swapRate(ScriptElement element, ScriptCompiler compiler) {
        Expression convention = compiler.formula(element, "convention", Type.STRING);
        Expression from = compiler.formula(element, "start", Type.DATE);
        Expression term = compiler.formula(element, "term", Type.DOUBLE);
        Expression to = compiler.formula(element, "end", Type.DATE);
        if ((term == null) == (to == null)) throw element.error("Either term or end is needed");
        MarketReader reader = this.marketReader(element, compiler);
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Variable startDate = compiler.target(element, "startDate", Type.DATE);
        Variable endDate = compiler.target(element, "endDate", Type.DATE);

        return this.commands.command(element, (frame, data) -> {
            SwapRule rule = rule(data, MarketDataCompiler.string(convention, frame), data.getTradeDate());
            LocalDate start = from == null ? rule.getSpotDate(data.getTradeDate()) : MarketDataCompiler.date(from, frame);
            if (start.isBefore(data.getTradeDate())) throw new ScriptException("The swap starts before the trade date: " + start);
            LocalDate end = to == null ? start.plusMonths(months(term.number(frame))) : MarketDataCompiler.date(to, frame);
            InterestRateSwap swap = calculate(() -> rule.createSwap(start, end, 0, 0, 1, true));
            RateMarket market = reader.read(frame, data, rule, swap.getReceiveLeg().getSchedule());
            into.store(frame, calculate(() -> swap.getParRate(market)));
            MarketDataCompiler.store(startDate, frame, swap.getPayLeg().getSchedule().getStart());
            MarketDataCompiler.store(endDate, frame, swap.getPayLeg().getSchedule().getEnd());
        });
    }

    Statement swapValue(ScriptElement element, ScriptCompiler compiler) {
        Expression convention = compiler.formula(element, "convention", Type.STRING);
        Expression start = compiler.formula(element, "start", Type.DATE);
        Expression end = compiler.formula(element, "end", Type.DATE);
        Expression rate = compiler.formula(element, "rate", Type.DOUBLE);
        Expression spread = compiler.formula(element, "spread", Type.DOUBLE);
        Expression notional = compiler.formula(element, "notional", Type.DOUBLE);
        Expression payFixed = compiler.formula(element, "payFixed", Type.BOOLEAN);
        MarketReader reader = this.marketReader(element, compiler);
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Variable parRate = compiler.target(element, "parRate", Type.DOUBLE);

        return this.commands.command(element, (frame, data) -> {
            SwapRule rule = rule(data, MarketDataCompiler.string(convention, frame), MarketDataCompiler.date(start, frame));
            boolean pay = payFixed.isTrue(frame);
            InterestRateSwap swap = calculate(() -> rule.createSwap(MarketDataCompiler.date(start, frame), MarketDataCompiler.date(end, frame),
                    rate.number(frame), spread == null ? 0 : spread.number(frame), notional.number(frame), pay));
            RateMarket market = reader.read(frame, data, rule, (pay ? swap.getReceiveLeg() : swap.getPayLeg()).getSchedule());
            into.store(frame, calculate(() -> swap.getPresentValue(market)));
            if (parRate != null) parRate.store(frame, calculate(() -> swap.getParRate(market)));
        });
    }

    Statement fraValue(ScriptElement element, ScriptCompiler compiler) {
        Expression convention = compiler.formula(element, "convention", Type.STRING);
        Expression start = compiler.formula(element, "start", Type.DATE);
        Expression rate = compiler.formula(element, "rate", Type.DOUBLE);
        Expression notional = compiler.formula(element, "notional", Type.DOUBLE);
        Expression payFixed = compiler.formula(element, "payFixed", Type.BOOLEAN);
        MarketReader reader = this.marketReader(element, compiler);
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Variable parRate = compiler.target(element, "parRate", Type.DOUBLE);

        return this.commands.command(element, (frame, data) -> {
            LocalDate from = MarketDataCompiler.date(start, frame);
            SwapRule rule = rule(data, MarketDataCompiler.string(convention, frame), from);
            ForwardRateAgreement fra = calculate(() -> rule.createForwardRateAgreement(from, rate.number(frame), notional.number(frame)));
            PaymentSchedule period = new PaymentSchedule(1, List.of(new InterestPeriod(fra.getStart(), fra.getEnd(),
                    fra.getStart(), fra.getEnd(), fra.getStart())));
            RateMarket market = reader.read(frame, data, rule, period);
            double value = calculate(() -> fra.getPresentValue(market));
            into.store(frame, payFixed.isTrue(frame) ? value : -value);
            if (parRate != null) parRate.store(frame, calculate(() -> fra.getParRate(market)));
        });
    }

    /**
     * Compiles floaterPrice and floaterSpread.
     * 
     * @param toSpread true for the spread of a price, false for the price of a
     * spread
     */
    Statement floater(ScriptElement element, ScriptCompiler compiler, boolean toSpread) {
        Expression convention = compiler.formula(element, "convention", Type.STRING);
        Expression start = compiler.formula(element, "start", Type.DATE);
        Expression maturity = compiler.formula(element, "maturity", Type.DATE);
        Expression margin = compiler.formula(element, "margin", Type.DOUBLE);
        Expression settlement = compiler.formula(element, "settlement", Type.DATE);
        Expression given = compiler.formula(element, toSpread ? "price" : "spread", Type.DOUBLE);
        MarketReader reader = this.marketReader(element, compiler);
        Variable into = compiler.target(element, "into", Type.DOUBLE);
        Variable accrued = compiler.target(element, "accrued", Type.DOUBLE);

        return this.commands.command(element, (frame, data) -> {
            LocalDate from = MarketDataCompiler.date(start, frame);
            LocalDate date = MarketDataCompiler.date(settlement, frame);
            SwapRule rule = rule(data, MarketDataCompiler.string(convention, frame), from);
            FloatingRateNote note = calculate(() -> rule.createFloatingRateNote(from, MarketDataCompiler.date(maturity, frame),
                    margin == null ? 0 : margin.number(frame)));
            RateMarket market = reader.read(frame, data, rule, note.getLeg().getSchedule());
            double value = given == null ? 0 : given.number(frame);
            into.store(frame, calculate(() -> toSpread ? note.getZSpread(date, market, value) : note.getCleanPrice(date, market, value)));
            if (accrued != null) accrued.store(frame, calculate(() -> note.getAccruedInterest(date, market)));
        });
    }

    static SwapRule rule(MarketData data, String convention, LocalDate date) {
        return calculate(() -> data.readSwapConvention(convention).getRule(date));
    }

    private MarketReader marketReader(ScriptElement element, ScriptCompiler compiler) {
        Function<Frame, CurveFilter> discount = this.curveFilter(element, compiler, "discountCurve");
        Function<Frame, CurveFilter> forward = this.curveFilter(element, compiler, "forwardCurve");
        Expression fixingDates = compiler.formula(element, "fixingDates", Type.DATE_LIST);
        Expression fixings = compiler.formula(element, "fixings", Type.DOUBLE_LIST);
        Expression fixingSource = compiler.formula(element, "fixingSource", Type.STRING);
        if ((fixingDates == null) != (fixings == null)) throw element.error("fixingDates and fixings belong together");
        if (fixings != null && fixingSource != null) throw element.error("fixingSource is for the fixings in the database");

        return (frame, data, rule, schedule) -> {
            RateIndex index = rule.index();
            if (forward == null && !index.isOvernight()) throw new ScriptException("The rates of " + index.getName() + " need a forwardCurve");
            RateMarket market = calculate(() -> new RateMarket(this.curve(discount, frame, data, rule)));
            ZeroCurve forwardCurve = forward == null ? market.getDiscountCurve() : this.curve(forward, frame, data, rule);
            calculate(() -> market.setForwardCurve(index, forwardCurve));
            if (fixings != null) {
                addFixings(market, index, fixingDates.list(frame), fixings.list(frame));
            }
            else {
                LocalDate first = firstFixing(index, schedule, data.getTradeDate());
                if (!first.isAfter(data.getTradeDate())) {
                    List<Quote> quotes = data.readFixings(index.getName(), MarketDataCompiler.string(fixingSource, frame), first);
                    frame.charge(quotes.size());
                    addFixings(market, index, quotes.stream().map(Quote::date).toList(), quotes.stream().map(Quote::value).toList());
                }
            }
            return market;
        };
    }

    /** Returns the first fixing of the periods that are not paid yet. */
    private static LocalDate firstFixing(RateIndex index, PaymentSchedule schedule, LocalDate tradeDate) {
        return schedule.getPeriods().stream().filter(period -> period.paymentDate().isAfter(tradeDate))
                .map(period -> index.getFixingDate(period.start())).findFirst().orElse(LocalDate.MAX);
    }

    static void addFixings(RateMarket market, RateIndex index, List<?> dates, List<?> rates) {
        checkSizes("fixingDates", dates, "fixings", rates);
        for (int i = 0; i < dates.size(); i++) {
            LocalDate date = (LocalDate) dates.get(i);
            double rate = number(rates.get(i));
            calculate(() -> market.addFixing(index, date, rate));
        }
    }

    /** Returns the filter of a curve, or null if the attribute is missing. */
    private Function<Frame, CurveFilter> curveFilter(ScriptElement element, ScriptCompiler compiler, String name) {
        if (element.getAttribute(name) == null) return null;

        return this.commands.curveFilter(element, compiler, name, "curveSource", "curveQuality", "curveMaxAge");
    }

    private ZeroCurve curve(Function<Frame, CurveFilter> filter, Frame frame, MarketData data, SwapRule rule) {
        return zeroCurve(data.readCurve(filter.apply(frame)), rule, data.getTradeDate());
    }

    /** Returns the curve for discounting or forward rates of the reference rate. */
    static ZeroCurve zeroCurve(CurveData curve, SwapRule rule, LocalDate tradeDate) {
        String currency = rule.currency().getCurrencyCode();
        if (!curve.currency().equals(currency)) {
            throw new ScriptException(rule.index().getName() + " is in " + currency + ", but " + curve.name() + " in " + curve.currency());
        }

        return calculate(() -> curve.toZeroCurve(tradeDate));
    }

    private static int months(double years) {
        double months = years * 12;
        long whole = Math.round(months);
        if (!(whole > 0) || whole > 1200 || Math.abs(months - whole) > 1e-6) {
            throw new ScriptException("Terms must be 1 month to 100 years in whole months, e.g. 0.25 for 3 months, but one is " + years);
        }

        return (int) whole;
    }

    /** Returns an element of a list of numbers, which can also be a list of whole numbers. */
    static double number(Object element) {
        return ((Number) element).doubleValue();
    }

    static void checkSizes(String firstName, List<?> first, String secondName, List<?> second) {
        if (first.size() != second.size()) {
            throw new ScriptException(firstName + " has " + first.size() + " values, but " + secondName + " has " + second.size());
        }
    }
}
