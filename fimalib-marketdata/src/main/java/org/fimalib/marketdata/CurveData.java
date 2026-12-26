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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.NavigableMap;
import org.fimalib.calc.cal.daycount.DAct_Act_ICMA;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.TermRate;
import org.fimalib.instrument.ZeroCurve;
import org.fimalib.instrument.ZeroCurveBootstrapper;
import org.fimalib.instrument.curve.Compounding;
import org.fimalib.instrument.curve.CubicSplinesInterpolator;
import org.fimalib.instrument.curve.CurveInterpolationException;
import org.fimalib.instrument.curve.CurveInterpolator;
import org.fimalib.instrument.curve.LinearCurveInterpolatorExtrapolator;
import org.fimalib.instrument.curve.SvenssonCurveInterpolator;
import org.fimalib.script.ScriptException;

/**
 * The state of a curve on a date.
 * 
 * @param sourceId the number of the source
 * @param kind zero, par etc.
 * @param compounding annual, semiannual, continuous or simple
 * @param interpolation svensson or linear
 * @param extrapolation none, flat or flatStart (only before the first point),
 * not used with svensson, which has a rate for every term
 * @param date the date of the curve
 * @param parameters the parameters of svensson
 * @param points the rates by their terms in years
 * @param derived the zero curves derived from par rates by their trade dates
 * 
 * @author Peter Werno
 */
record CurveData(long sourceId, String name, String currency, String kind, String compounding, DaycountConvention daycount,
        String interpolation, String extrapolation, LocalDate date, Map<String, Double> parameters,
        NavigableMap<Double, Double> points, Map<LocalDate, ZeroCurve> derived) {
    static final String ZERO = "zero";
    static final String PAR = "par";

    CurveData(long sourceId, String name, String currency, String kind, String compounding,
            DaycountConvention daycount, String interpolation, String extrapolation, LocalDate date,
            Map<String, Double> parameters, NavigableMap<Double, Double> points) {
        this(sourceId, name, currency, kind, compounding, daycount, interpolation, extrapolation, date, parameters,
                points, new HashMap<>());
    }

    /** Returns the par rate for a term as it was published. */
    double parRate(double term) {
        this.check(PAR);
        checkTerm(term);

        return this.rate(term);
    }

    private static void checkTerm(double term) {
        if (!(term > 0) || Double.isInfinite(term)) {
            throw new ScriptException("The term must be greater than 0 years, but is " + term);
        }
    }

    /**
     * Returns the zero rate for a term. If the curve has par rates, it is
     * derived from them.
     * 
     * @param tradeDate the date from which the term counts
     * @param target annual, semiannual or continuous, null for the compounding
     * of the curve
     */
    double zeroRate(LocalDate tradeDate, double term, String target) {
        checkTerm(term);
        double rate;
        if (this.kind.equals(PAR)) {
            try {
                rate = this.toZeroCurve(tradeDate).interpolateRate(toDate(tradeDate, term)).getRate();
            }
            catch (CurveInterpolationException | DaycountException ex) {
                throw new ScriptException(this.name + ": " + ex.getMessage(), 0, ex);
            }
        }
        else {
            this.check(ZERO);
            rate = this.rate(term);
        }
        if (target == null || target.equals(this.compounding)) return rate;

        return compounding(target).getRate(compounding(this.compounding).getDiscountFactor(rate, term), term);
    }

    /**
     * Returns the forward rate, i.e. the zero rate for a term that starts in the
     * future. If the curve has par rates, it is derived from them.
     * 
     * @param tradeDate the date from which the start counts
     * @param start the years until the start, 0 for the zero rate
     * @param term the term in years from the start
     * @param target annual, semiannual or continuous, null for the compounding
     * of the curve
     */
    double forwardRate(LocalDate tradeDate, double start, double term, String target) {
        if (!(start >= 0) || Double.isInfinite(start)) {
            throw new ScriptException("The start must not be less than 0 years, but is " + start);
        }
        checkTerm(term);
        if (start == 0) return this.zeroRate(tradeDate, term, target);

        Compounding own = compounding(this.compounding);
        double end = start + term;
        double startFactor = own.getDiscountFactor(this.zeroRate(tradeDate, start, null), start);
        double endFactor = own.getDiscountFactor(this.zeroRate(tradeDate, end, null), end);
        return (target == null ? own : compounding(target)).getRate(endFactor / startFactor, term);
    }

    double discountFactor(LocalDate tradeDate, LocalDate date) {
        try {
            return this.toZeroCurve(tradeDate).getDiscountFactor(date);
        }
        catch (CurveInterpolationException | DaycountException ex) {
            throw new ScriptException(this.name + ": " + ex.getMessage(), 0, ex);
        }
    }

    /**
     * Returns the curve for discounting. Its rates count from the trade date,
     * also if the curve is older. Par rates are never used for discounting, but
     * the zero rates that are derived from them.
     */
    ZeroCurve toZeroCurve(LocalDate tradeDate) throws CurveInterpolationException, DaycountException {
        if (this.kind.equals(PAR)) {
            ZeroCurve curve = this.derived.get(tradeDate);
            if (curve == null) {
                curve = this.deriveZeroCurve(tradeDate);
                this.derived.put(tradeDate, curve);
            }
            return curve;
        }

        this.check(ZERO);
        CurveInterpolator interpolator = new CurveInterpolator() {
            @Override
            public void initialize(LocalDate start, ArrayList<TermRate> pillars) {
            }

            @Override
            public TermRate interpolate(LocalDate date) throws DaycountException {
                return new TermRate(CurveData.this.rate(CurveData.this.daycount.getFraction(tradeDate, date)), tradeDate, date);
            }
        };

        return new ZeroCurve(new ArrayList<>(), tradeDate, interpolator, this.daycount, compounding(this.compounding));
    }

    /**
     * Derives the zero curve from the par rates, with the compounding of the par
     * rates. The zero rates are interpolated with cubic splines, which is more
     * accurate than linear interpolation where terms are missing. Before the
     * first term, they are constant.
     */
    private ZeroCurve deriveZeroCurve(LocalDate tradeDate) throws CurveInterpolationException, DaycountException {
        int frequency = switch (this.compounding) {
            case "annual" -> 1;
            case "semiannual" -> 2;
            default -> throw new CurveInterpolationException("Zero rates can only be derived from par rates with annual or semiannual coupons, not " + this.compounding);
        };
        if (this.points.isEmpty()) throw new CurveInterpolationException("There are no points on " + this.date);

        LocalDate last = toDate(tradeDate, this.points.lastKey());
        CurveInterpolator interpolator = new CubicSplinesInterpolator(this.daycount, LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT) {
            @Override
            public TermRate interpolate(LocalDate date) throws CurveInterpolationException, DaycountException {
                if (date.isAfter(last) && !CurveData.this.extrapolation.equals("flat")) {
                    throw new CurveInterpolationException("No zero rate for " + date + ", only until " + last);
                }
                return super.interpolate(date);
            }
        };

        ZeroCurveBootstrapper bootstrapper = new ZeroCurveBootstrapper(tradeDate, interpolator, this.daycount, compounding(this.compounding));
        for (Map.Entry<Double, Double> point : this.points.entrySet()) {
            bootstrapper.addParRate(toDate(tradeDate, point.getKey()), point.getValue(), frequency, new DAct_Act_ICMA());
        }
        return bootstrapper.build();
    }

    /** Returns the date after a term, which is a number of months if possible. */
    private static LocalDate toDate(LocalDate tradeDate, double term) {
        double months = term * 12;
        long whole = Math.round(months);
        return Math.abs(months - whole) < 1e-6 ? tradeDate.plusMonths(whole) : tradeDate.plusDays(Math.round(term * 365.25));
    }

    private void check(String expected) {
        if (!this.kind.equals(expected)) {
            throw new ScriptException(this.name + " has " + this.kind + " rates, but " + expected + " rates are needed");
        }
    }

    private static Compounding compounding(String name) {
        return switch (name) {
            case "annual" -> Compounding.ANNUAL;
            case "semiannual" -> Compounding.SEMIANNUAL;
            case "continuous" -> Compounding.CONTINUOUS;
            default -> throw new ScriptException("Compounding of zero rates must be annual, semiannual or continuous, but is " + name);
        };
    }

    private double rate(double term) {
        return switch (this.interpolation) {
            case "svensson" -> this.svensson(term);
            case "linear" -> this.linear(term);
            default -> throw new ScriptException(this.name + ": the interpolation " + this.interpolation + " is not supported");
        };
    }

    private double svensson(double term) {
        try {
            return new SvenssonCurveInterpolator(this.parameter("beta0"), this.parameter("beta1"), this.parameter("beta2"),
                    this.parameter("beta3"), this.parameter("tau1"), this.parameter("tau2"), this.daycount).getRate(term);
        }
        catch (CurveInterpolationException ex) {
            throw new ScriptException(this.name + ": " + ex.getMessage(), 0, ex);
        }
    }

    private double parameter(String parameter) {
        Double value = this.parameters.get(parameter);
        if (value == null) throw new ScriptException(this.name + " has no parameter " + parameter + " on " + this.date);

        return value;
    }

    private double linear(double term) {
        Map.Entry<Double, Double> before = this.points.floorEntry(term);
        Map.Entry<Double, Double> after = this.points.ceilingEntry(term);
        if (before == null && after == null) throw new ScriptException(this.name + " has no points on " + this.date);
        if (before == null || after == null) {
            if (this.extrapolation.equals("flat") || (before == null && this.extrapolation.equals("flatStart"))) return (before == null ? after : before).getValue();
            throw new ScriptException(this.name + " has no rate for " + term + " years, only from " + this.points.firstKey()
                    + " to " + this.points.lastKey());
        }
        if (before.getKey().equals(after.getKey())) return before.getValue();

        double weight = (term - before.getKey()) / (after.getKey() - before.getKey());
        return before.getValue() + weight * (after.getValue() - before.getValue());
    }
}
