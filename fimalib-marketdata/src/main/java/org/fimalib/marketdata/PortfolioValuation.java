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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import org.fimalib.calc.FiMaLibCalcException;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.CashFlow;
import org.fimalib.instrument.FloatingRateNote;
import org.fimalib.instrument.ForwardRateAgreement;
import org.fimalib.instrument.InterestLeg;
import org.fimalib.instrument.InterestPeriod;
import org.fimalib.instrument.InterestRateSwap;
import org.fimalib.instrument.RateIndex;
import org.fimalib.instrument.RateMarket;
import org.fimalib.instrument.SwapRule;
import org.fimalib.instrument.curve.CurveInterpolationException;
import org.fimalib.instrument.equity.CorporateAction;
import org.fimalib.portfolio.Booking;
import org.fimalib.portfolio.BookingKind;
import org.fimalib.portfolio.Contract;
import org.fimalib.portfolio.Holding;
import org.fimalib.portfolio.InstrumentKind;
import org.fimalib.portfolio.Positions;
import org.fimalib.script.Frame;
import org.fimalib.script.ScriptException;
import org.fimalib.script.ScriptLimitException;

/**
 * Values the positions of a portfolio at the end of the trade date.
 * 
 * - Trades count from their trade date, with their whole cash amount.
 * - Bonds and notes are valued with the price for the usual settlement date. The
 *   interest that is paid until then still belongs to the holder and is added.
 * - A payment that is due but has not been booked is added to the value and
 *   reported in a message. The value does therefore not depend on when it is
 *   booked.
 * 
 * @author Peter Werno
 */
final class PortfolioValuation {
    /** Calculation steps counted for each position */
    private static final int COST = 1000;
    /** Holidays and weekends can delay the booking of a payment by some days */
    private static final int BOOKING_DAYS = 10;
    /** Smaller amounts come from rounding */
    private static final double SMALLEST_AMOUNT = 0.005;

    /**
     * @param prices chooses the prices of bonds, shares and futures
     * @param maxAge the greatest age of prices in days, or null
     * @param discountCurve the curve for swaps, FRAs and floating rate notes, or
     * null
     * @param forwardCurves the forward curves by the codes of the conventions
     * @param fixings given fixings by the names of the reference rates
     */
    record Settings(SeriesFilter prices, Long maxAge, String eventSource, CurveData discountCurve,
            Map<String, CurveData> forwardCurves, Map<String, Map<LocalDate, Double>> fixings, String fixingSource,
            double floaterSpread) {
    }

    /**
     * @param quantity the nominal or number, the balance for cash
     * @param price the clean price, per 100 except for shares and futures. For
     * swaps and FRAs the value per 100 notional
     * @param accrued the accrued interest as an amount
     * @param due payments that are not in the price and not in the cash balance
     * @param value the value including accrued interest and due payments
     */
    record Line(long instrument, String name, String kind, double quantity, double price, LocalDate priceDate,
            double accrued, double due, double value, String currency) {
    }

    /** One position while it is valued. */
    private final class Position {
        private final Holding holding;
        private final List<Booking> bookings;
        private final double quantity;
        private double due;

        Position(Holding holding, List<Booking> bookings) {
            this.holding = holding;
            this.bookings = bookings;
            this.quantity = this.sum(booking -> true);
        }

        double sum(Predicate<Booking> condition) {
            return this.bookings.stream().filter(condition).map(Booking::quantity).reduce(BigDecimal.ZERO, BigDecimal::add).doubleValue();
        }

        /** Returns the quantity that is entitled to a payment: a delivery on the same day is too late. */
        double settledBefore(LocalDate date) {
            return this.sum(booking -> booking.settlementDate().isBefore(date));
        }

        boolean isBooked(LocalDate date, BookingKind... kinds) {
            return this.bookings.stream().anyMatch(booking -> List.of(kinds).contains(booking.kind())
                    && !booking.tradeDate().isBefore(date) && !booking.tradeDate().isAfter(date.plusDays(BOOKING_DAYS)));
        }

        /**
         * Adds a payment that is not booked yet.
         * 
         * @param date the date from which it should be booked
         */
        void addDue(String kind, LocalDate date, double amount) {
            this.due += amount;
            if (!date.isAfter(PortfolioValuation.this.tradeDate)) {
                this.report("the " + kind + " of " + date + " is not booked, about " + amount(amount) + " " + this.holding.currency()
                        + " are included in the value");
            }
        }

        void report(String message) {
            PortfolioValuation.this.messages.add(this.holding.name() + ": " + message);
        }

        Quote quote(String quotation) {
            SeriesFilter prices = PortfolioValuation.this.settings.prices;
            SeriesFilter filter = new SeriesFilter(prices.source(), prices.priceType(), prices.closing(), prices.quality(),
                    prices.selection(), null, quotation, null, null);
            return PortfolioValuation.this.data.readQuote(this.holding.id(), filter, PortfolioValuation.this.settings.maxAge);
        }

        Line line(double price, LocalDate priceDate, double accrued, double value) {
            return this.line(this.quantity, price, priceDate, accrued, value);
        }

        Line line(double quantity, double price, LocalDate priceDate, double accrued, double value) {
            if (quantity == 0 && Math.abs(value) < SMALLEST_AMOUNT) return null;
            return new Line(this.holding.id(), this.holding.name(), code(this.holding.kind()), quantity, price, priceDate, accrued,
                    this.due, value, this.holding.currency());
        }
    }

    private final Frame frame;
    private final MarketData data;
    private final long portfolioId;
    private final List<Booking> bookings;
    private final Settings settings;
    private final LocalDate tradeDate;
    private final List<String> messages = new ArrayList<>();

    /**
     * @param bookings all bookings up to the trade date
     */
    PortfolioValuation(Frame frame, MarketData data, long portfolioId, List<Booking> bookings, Settings settings) {
        this.frame = frame;
        this.data = data;
        this.portfolioId = portfolioId;
        this.bookings = bookings;
        this.settings = settings;
        this.tradeDate = data.getTradeDate();
    }

    static String code(InstrumentKind kind) {
        return kind.name().toLowerCase(Locale.ROOT);
    }

    /** Returns what the user should check, e.g. payments that are not booked. */
    List<String> getMessages() {
        return this.messages;
    }

    /**
     * Returns the positions and the cash balances.
     * 
     * @throws ScriptException with all positions that cannot be valued. There is
     * no total without them.
     */
    List<Line> calculate() {
        Map<Holding, List<Booking>> grouped = new LinkedHashMap<>();
        for (Booking booking : this.bookings) grouped.computeIfAbsent(booking.holding(), holding -> new ArrayList<>()).add(booking);

        List<Line> lines = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        grouped.forEach((holding, own) -> {
            if (holding.kind() == InstrumentKind.CASH) return;
            this.frame.charge(COST);
            this.frame.flush();
            Position position = new Position(holding, own);
            try {
                Line line = switch (holding.kind()) {
                    case BOND -> this.bond(position);
                    case SHARE -> this.share(position);
                    case FUTURE -> this.future(position);
                    case SWAP -> this.swap(position);
                    case FRA -> this.fra(position);
                    case FLOATER -> this.floater(position);
                    case CASH -> null;
                };
                if (line != null) lines.add(line);
            }
            catch (ScriptLimitException ex) {
                throw ex;
            }
            catch (ScriptException ex) {
                errors.add(holding.name() + ": " + ex.getMessage());
            }
        });
        if (!errors.isEmpty()) throw new ScriptException("The portfolio cannot be valued. " + String.join("; ", errors));

        Positions.of(this.bookings, this.tradeDate).cash().forEach((currency, balance) -> lines.add(new Line(0, "Cash", "cash",
                balance.doubleValue(), 1, this.tradeDate, 0, 0, balance.doubleValue(), currency)));

        return lines;
    }

    // ---- Securities ----

    private Line bond(Position position) {
        BondData bond = this.data.readBond(position.holding.id(), null);
        LocalDate settlement = later(SwapCommands.calculate(() -> bond.convention().getRule(this.tradeDate).getSettlementDate(this.tradeDate)),
                bond.start());
        for (CashFlow payment : SwapCommands.calculate(() -> bond.bond().getCashFlows(bond.start()))) {
            LocalDate date = payment.getCashFlowDate();
            if (date.isAfter(settlement)) break;
            double coupon = payment.getCashFlow() - (date.equals(bond.maturity()) ? 100 : 0);
            this.addCoupon(position, date, coupon);
        }
        if (this.addRedemption(position, bond.maturity(), settlement)) return position.line(100, this.tradeDate, 0, position.due);
        if (position.quantity == 0) return position.line(0, this.tradeDate, 0, position.due);

        Quote quote = position.quote("cleanPercent");
        double accrued = position.quantity / 100 * SwapCommands.calculate(() -> bond.bond().getAccruedInterest(settlement));
        return position.line(quote.value(), quote.date(), accrued, position.quantity / 100 * quote.value() + accrued + position.due);
    }

    private void addCoupon(Position position, LocalDate date, double coupon) {
        double entitled = position.settledBefore(date);
        // Tiny differences come from the redemption that was subtracted
        if (entitled == 0 || Math.abs(coupon) < 1e-9 || position.isBooked(date, BookingKind.COUPON)) return;
        position.addDue("coupon", date, entitled / 100 * coupon);
    }

    /** Replaces the price by the redemption if it is paid until the settlement date. */
    private boolean addRedemption(Position position, LocalDate maturity, LocalDate settlement) {
        if (maturity.isAfter(settlement)) return false;
        if (position.quantity != 0) position.addDue("redemption", maturity, position.quantity);

        return true;
    }

    private Line share(Position position) {
        LocalDate first = position.bookings.get(0).tradeDate();
        List<CorporateAction> actions = new ArrayList<>(this.data.readActions(position.holding.id(), this.settings.eventSource,
                true, position.holding.currencyId(), first, this.tradeDate));
        // On the same day the split comes first, because the dividend is that of a new share
        actions.sort((a, b) -> a.exDate().equals(b.exDate()) ? b.kind().compareTo(a.kind()) : a.exDate().compareTo(b.exDate()));

        double missing = 0;
        for (CorporateAction action : actions) {
            LocalDate date = action.exDate();
            double before = missing + position.sum(booking -> booking.tradeDate().isBefore(date));
            if (action.kind() == CorporateAction.Kind.SPLIT) {
                if (before == 0 || action.value() == 1 || position.isBooked(date, BookingKind.SPLIT)) continue;
                double change = before * (action.value() - 1);
                position.report("the split of " + date + " is not booked, a change of " + number(change) + " shares is included in the value");
                missing += change;
            }
            else {
                double entitled = before + position.sum(booking -> booking.kind() == BookingKind.SPLIT && booking.tradeDate().equals(date));
                if (entitled == 0 || action.value() == 0 || position.isBooked(date, BookingKind.DIVIDEND)) continue;
                position.addDue("dividend", date, entitled * action.value());
            }
        }

        double quantity = position.quantity + missing;
        if (quantity == 0) return position.line(0, 0, this.tradeDate, 0, position.due);

        Quote quote = position.quote("perUnit");
        return position.line(quantity, quote.value(), quote.date(), 0, quantity * quote.value() + position.due);
    }

    /**
     * The value is the profit since the trades that has not been paid as margin
     * yet. It does not matter how often margins are booked.
     */
    private Line future(Position position) {
        Contract contract = this.contract(position);
        double cost = 0;
        double margin = 0;
        for (Booking booking : position.bookings) {
            if (booking.quantity().signum() != 0) cost += booking.quantity().multiply(booking.price()).doubleValue();
            if (booking.kind() == BookingKind.MARGIN) margin += booking.cashAmount().doubleValue();
        }
        double price = 0;
        LocalDate priceDate = this.tradeDate;
        if (position.quantity != 0) {
            if (this.tradeDate.isAfter(contract.end())) {
                throw new ScriptException("The future expired on " + contract.end() + ", book its closing");
            }
            Quote quote = position.quote("perUnit");
            price = quote.value();
            priceDate = quote.date();
        }

        return position.line(price, priceDate, 0, contract.multiplier() * (position.quantity * price - cost) - margin);
    }

    // ---- Contracts with a reference rate ----

    private Line swap(Position position) {
        Contract contract = this.contract(position);
        SwapRule rule = SwapCommands.rule(this.data, contract.convention(), contract.start());
        InterestRateSwap swap = SwapCommands.calculate(() -> rule.createSwap(contract.start(), contract.end(), contract.rate(),
                contract.spread(), 1, contract.payFixed()));
        InterestLeg floating = contract.payFixed() ? swap.getReceiveLeg() : swap.getPayLeg();

        // Payments of both legs on the same day are one booking
        TreeMap<LocalDate, List<InterestPeriod>> received = new TreeMap<>();
        TreeMap<LocalDate, List<InterestPeriod>> paid = new TreeMap<>();
        addDueDates(position, swap.getReceiveLeg(), received);
        addDueDates(position, swap.getPayLeg(), paid);
        TreeMap<LocalDate, List<InterestPeriod>> dates = new TreeMap<>(received);
        dates.putAll(paid);

        LocalDate last = later(swap.getPayLeg().getSchedule().getLastPaymentDate(), swap.getReceiveLeg().getSchedule().getLastPaymentDate());
        boolean running = position.quantity != 0 && last.isAfter(this.tradeDate);
        if (!running && dates.isEmpty()) return null;

        List<InterestPeriod> due = (contract.payFixed() ? received : paid).values().stream().flatMap(List::stream).toList();
        RateMarket market = this.market(contract, rule, firstFixing(rule.index(), floating.getSchedule().getPeriods(), due, this.tradeDate));
        for (LocalDate date : dates.keySet()) {
            this.addPayment(position, "payment", date, () -> position.settledBefore(date)
                    * (interest(swap.getReceiveLeg(), received.getOrDefault(date, List.of()), market)
                            - interest(swap.getPayLeg(), paid.getOrDefault(date, List.of()), market)));
        }
        double unit = running ? SwapCommands.calculate(() -> swap.getPresentValue(market)) : 0;

        return position.line(100 * unit, this.tradeDate, 0, position.quantity * unit + position.due);
    }

    private void addDueDates(Position position, InterestLeg leg, Map<LocalDate, List<InterestPeriod>> dates) {
        for (InterestPeriod period : leg.getSchedule().getPeriods()) {
            LocalDate date = period.paymentDate();
            if (date.isAfter(this.tradeDate) || position.settledBefore(date) == 0 || position.isBooked(date, BookingKind.INTEREST)) continue;
            dates.computeIfAbsent(date, key -> new ArrayList<>()).add(period);
        }
    }

    private Line fra(Position position) {
        Contract contract = this.contract(position);
        SwapRule rule = SwapCommands.rule(this.data, contract.convention(), contract.start());
        ForwardRateAgreement fra = SwapCommands.calculate(() -> rule.createForwardRateAgreement(contract.start(), contract.rate(), 1));
        double sign = contract.payFixed() ? 1 : -1;
        LocalDate start = contract.start();
        boolean running = start.isAfter(this.tradeDate);
        double entitled = position.settledBefore(start);
        if (running ? position.quantity == 0 : entitled == 0 || position.isBooked(start, BookingKind.INTEREST)) return null;

        RateMarket market = this.market(contract, rule, rule.index().getFixingDate(start));
        if (running) {
            double unit = sign * SwapCommands.calculate(() -> fra.getPresentValue(market));
            return position.line(100 * unit, this.tradeDate, 0, position.quantity * unit);
        }
        this.addPayment(position, "payment", start, () -> {
            double rate = fra.getParRate(market);
            double fraction = rule.index().getDaycountConvention().getFraction(fra.getStart(), fra.getEnd());
            return entitled * sign * (rate - contract.rate()) * fraction / (1 + rate * fraction);
        });

        return position.line(0, this.tradeDate, 0, position.due);
    }

    /** Valued with the curves and one spread for all notes, because there are no prices for them. */
    private Line floater(Position position) {
        Contract contract = this.contract(position);
        SwapRule rule = SwapCommands.rule(this.data, contract.convention(), contract.start());
        FloatingRateNote note = SwapCommands.calculate(() -> rule.createFloatingRateNote(contract.start(), contract.end(), contract.spread()));
        List<InterestPeriod> periods = note.getLeg().getSchedule().getPeriods();
        LocalDate settlement = later(SwapCommands.calculate(() -> SwapCommands.rule(this.data, contract.convention(), this.tradeDate)
                .getSpotDate(this.tradeDate)), note.getLeg().getSchedule().getStart());
        LocalDate maturity = note.getLeg().getSchedule().getEnd();

        List<InterestPeriod> due = periods.stream().filter(period -> !period.end().isAfter(settlement)
                && position.settledBefore(period.end()) != 0 && !position.isBooked(period.end(), BookingKind.COUPON)).toList();
        boolean running = position.quantity != 0 && maturity.isAfter(settlement);
        if (!running && due.isEmpty() && position.quantity == 0) return null;

        RateMarket market = running || !due.isEmpty()
                ? this.market(contract, rule, firstFixing(rule.index(), periods, due, this.tradeDate)) : null;
        for (InterestPeriod period : due) {
            this.addPayment(position, "coupon", period.end(), () -> position.settledBefore(period.end()) / 100
                    * interest(note.getLeg(), List.of(period), market));
        }
        if (this.addRedemption(position, maturity, settlement)) return position.line(100, this.tradeDate, 0, position.due);
        if (!running) return position.line(0, this.tradeDate, 0, position.due);

        double price = SwapCommands.calculate(() -> note.getCleanPrice(settlement, market, this.settings.floaterSpread));
        double accrued = position.quantity / 100 * SwapCommands.calculate(() -> note.getAccruedInterest(settlement, market));
        return position.line(price, this.tradeDate, accrued, position.quantity / 100 * price + accrued + position.due);
    }

    /**
     * Adds a payment that is not booked. If it is in the past and its fixing is
     * missing, only this payment is left out and reported.
     */
    private void addPayment(Position position, String kind, LocalDate date, SwapCommands.Calculation<Double> calculation) {
        try {
            position.addDue(kind, date, calculation.get());
        }
        catch (FiMaLibCalcException | CurveInterpolationException | DaycountException ex) {
            if (date.isAfter(this.tradeDate)) throw new ScriptException(ex.getMessage(), 0, ex);
            position.report("the " + kind + " of " + date + " is not booked and NOT included in the value (" + ex.getMessage() + ")");
        }
    }

    private static double interest(InterestLeg leg, List<InterestPeriod> periods, RateMarket market)
            throws FiMaLibCalcException, CurveInterpolationException, DaycountException {
        double interest = 0;
        for (InterestPeriod period : periods) {
            interest += leg.getNotional() * leg.getRate(period, market) * leg.getDaycountConvention().getAccrualFraction(period.start(),
                    period.end(), period.regularStart(), period.regularEnd(), leg.getSchedule().getFrequency());
        }

        return interest;
    }

    private Contract contract(Position position) {
        return this.data.readPortfolio(store -> store.readContract(this.portfolioId, position.holding.id()));
    }

    /** Returns the first fixing of the periods that are not paid or not booked yet. */
    private static LocalDate firstFixing(RateIndex index, List<InterestPeriod> periods, List<InterestPeriod> due, LocalDate tradeDate) {
        return periods.stream().filter(period -> period.paymentDate().isAfter(tradeDate) || due.contains(period))
                .map(period -> index.getFixingDate(period.start())).findFirst().orElse(LocalDate.MAX);
    }

    private RateMarket market(Contract contract, SwapRule rule, LocalDate firstFixing) {
        RateIndex index = rule.index();
        CurveData discount = this.settings.discountCurve;
        if (discount == null) throw new ScriptException("A discountCurve is needed");
        CurveData forward = this.settings.forwardCurves.get(contract.convention());
        if (forward == null) {
            if (!index.isOvernight()) throw new ScriptException("The convention " + contract.convention() + " needs a forward curve");
            forward = discount;
        }

        RateMarket market = SwapCommands.calculate(() -> new RateMarket(SwapCommands.zeroCurve(discount, rule, this.tradeDate)));
        CurveData forwardCurve = forward;
        SwapCommands.calculate(() -> market.setForwardCurve(index, SwapCommands.zeroCurve(forwardCurve, rule, this.tradeDate)));
        Map<LocalDate, Double> given = this.settings.fixings.get(index.getName());
        if (given != null) {
            SwapCommands.addFixings(market, index, List.copyOf(given.keySet()), given.keySet().stream().map(given::get).toList());
        }
        else if (!firstFixing.isAfter(this.tradeDate)) {
            List<Quote> quotes = this.data.readFixings(index.getName(), this.settings.fixingSource, firstFixing);
            this.frame.charge(quotes.size());
            SwapCommands.addFixings(market, index, quotes.stream().map(Quote::date).toList(), quotes.stream().map(Quote::value).toList());
        }

        return market;
    }

    // ---- Helpers ----

    private static LocalDate later(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static String amount(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static String number(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
}
