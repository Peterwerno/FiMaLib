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
package org.fimalib.instrument;

import java.time.LocalDate;
import org.fimalib.calc.cal.daycount.DAct_365;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.CurveInterpolationException;
import org.fimalib.instrument.option.ForwardOption;
import org.fimalib.instrument.option.ImpliedVolatility;
import org.fimalib.instrument.option.OptionType;
import org.fimalib.instrument.option.OptionValuation;
import org.fimalib.instrument.option.Volatility;

/**
 * This class implements a cap or a floor. For each period, a cap pays the amount
 * by which a reference rate exceeds the agreed rate, and a floor the amount by
 * which it falls below it. All values are those of the holder.
 * 
 * - All periods have the same volatility, as caps are usually quoted.
 * - Periods that have been fixed but not paid are part of the value.
 * - All periods of the schedule belong to the cap. A new cap often starts with
 *   the second period, because the rate of the first one is already known. The
 *   schedule must then begin there.
 * 
 * @author Peter Werno
 */
public class CapFloor extends Instrument {
    static final DaycountConvention TIME = new DAct_365();
    static final double DAY = 1.0 / 365.0;

    private final OptionType type;
    private final FloatingLeg leg;
    private final double strike;

    /**
     * Creates a new cap or floor.
     * 
     * @param type (OptionType) CALL for a cap, PUT for a floor
     * @param leg (FloatingLeg) the notional, the periods and the reference rate,
     * which must be a term rate without spread
     * @param strike (double) the agreed rate, e.g. 0.03 for 3%
     */
    public CapFloor(OptionType type, FloatingLeg leg, double strike) {
        if(leg.getIndex().isOvernight()) throw new IllegalArgumentException("Caps and floors need a term rate, not " + leg.getIndex().getName());
        if(leg.getSpread() != 0.0) throw new IllegalArgumentException("Caps and floors have no spread, it has to be subtracted from the strike");
        if(!Double.isFinite(strike)) throw new IllegalArgumentException("Invalid strike: " + strike);

        this.type = type;
        this.leg = leg;
        this.strike = strike;
    }

    public OptionType getType() {
        return type;
    }

    public FloatingLeg getLeg() {
        return leg;
    }

    public double getStrike() {
        return strike;
    }

    /**
     * Returns the value and the Greeks. Delta and gamma are for a parallel shift
     * of the forward rates with unchanged discount factors, and rho is for a shift
     * of the discount curve with unchanged forward rates.
     * 
     * @param market (RateMarket) the curves and fixings
     * @param volatility (Volatility) the volatility of the forward rates
     * @return the value and the Greeks (OptionValuation) in units of the currency
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if a forward curve or a fixing is missing or if
     * the model does not allow a rate
     */
    public OptionValuation getValue(RateMarket market, Volatility volatility) throws DaycountException, CurveInterpolationException, ValuationException {
        LocalDate today = market.getValuationDate();
        double nextFactor = market.getDiscountCurve().getDiscountFactor(today.plusDays(1));
        double value = 0.0;
        double delta = 0.0;
        double gamma = 0.0;
        double vega = 0.0;
        double nextValue = 0.0;
        double rho = 0.0;

        for(InterestPeriod period : this.leg.getSchedule().getPeriods()) {
            if(!period.paymentDate().isAfter(today)) continue;

            LocalDate fixingDate = this.leg.getIndex().getFixingDate(period.start());
            double time = fixingDate.isAfter(today) ? TIME.getFraction(today, fixingDate) : 0.0;
            double rate = this.leg.getRate(period, market);
            double amount = this.leg.getNotional() * this.leg.getFraction(period, period.end()) * market.getDiscountCurve().getDiscountFactor(period.paymentDate());
            ForwardOption option = ForwardOption.calculate(this.type, rate, this.strike, time, volatility);

            value += amount * option.value();
            // A rate that has been fixed does not change any more
            if(time > 0.0) {
                delta += amount * option.delta();
                gamma += amount * option.gamma();
                vega += amount * option.vega();
            }
            nextValue += amount / nextFactor * ForwardOption.calculate(this.type, rate, this.strike, getNextTime(time), volatility).value();
            rho -= amount * option.value() * TIME.getFraction(today, period.paymentDate());
        }

        return new OptionValuation(value, delta, gamma, vega, nextValue - value, rho);
    }

    /**
     * Returns the volatility with which the cap or floor has a given value.
     * 
     * @param market (RateMarket) the curves and fixings
     * @param value (double) the present value in units of the currency
     * @param volatility (Volatility) the model and the shift, the value is ignored
     * @return the volatility (Volatility) of the same model
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if no volatility gives this value
     */
    public Volatility getImpliedVolatility(RateMarket market, double value, Volatility volatility) throws DaycountException, CurveInterpolationException, ValuationException {
        return findVolatility(value, volatility, candidate -> this.getValue(market, candidate).value());
    }

    interface Valuation {
        double getValue(Volatility volatility) throws DaycountException, CurveInterpolationException, ValuationException;
    }

    static Volatility findVolatility(double value, Volatility volatility, Valuation valuation) throws DaycountException, CurveInterpolationException, ValuationException {
        boolean normal = volatility.model() == Volatility.Model.BACHELIER;
        return volatility.withValue(ImpliedVolatility.find(value, normal ? 1e-7 : 1e-4, normal ? 10.0 : 100.0,
                candidate -> valuation.getValue(volatility.withValue(candidate))));
    }

    /** Returns the time until the expiry as of the next day. */
    static double getNextTime(double time) {
        return time < 1.5 * DAY ? 0.0 : time - DAY;
    }
}
