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
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.CurveInterpolationException;
import org.fimalib.instrument.option.ForwardOption;
import org.fimalib.instrument.option.OptionType;
import org.fimalib.instrument.option.OptionValuation;
import org.fimalib.instrument.option.Volatility;

/**
 * This class implements a European option to enter into a swap at an agreed fixed
 * rate. All values are those of the holder.
 * 
 * The holder gets the swap itself or its market value (physical settlement or
 * settlement with the collateralised cash price). The older settlement with the
 * par yield of the swap needs another formula and is not supported.
 * 
 * @author Peter Werno
 */
public class Swaption extends Instrument {
    private final InterestRateSwap swap;
    private final LocalDate expiry;
    private final OptionType type;

    /**
     * Creates a new swaption.
     * 
     * @param swap (InterestRateSwap) the swap that the holder can enter into, with
     * the agreed rate as its fixed rate. If the holder pays the fixed rate, it is
     * a payer swaption, otherwise a receiver swaption. The floating leg must not
     * have a spread.
     * @param expiry (LocalDate) the date of the exercise, not after the start of
     * the swap
     */
    public Swaption(InterestRateSwap swap, LocalDate expiry) {
        FixedLeg fixedLeg = swap.getFixedLeg();
        if(fixedLeg == null) throw new IllegalArgumentException("A swaption needs a swap with exactly one fixed leg");
        boolean payer = fixedLeg == swap.getPayLeg();
        InterestLeg otherLeg = payer ? swap.getReceiveLeg() : swap.getPayLeg();
        if(!(otherLeg instanceof FloatingLeg floatingLeg) || (floatingLeg.getSpread() != 0.0)) {
            throw new IllegalArgumentException("A swaption needs a swap with floating interest without spread");
        }
        for(InterestLeg leg : new InterestLeg[] {fixedLeg, otherLeg}) {
            if(leg.getSchedule().getStart().isBefore(expiry)) throw new IllegalArgumentException("The swap starts on " + leg.getSchedule().getStart() + " before the option expires on " + expiry);
        }

        this.swap = swap;
        this.expiry = expiry;
        this.type = payer ? OptionType.CALL : OptionType.PUT;
    }

    public InterestRateSwap getSwap() {
        return swap;
    }

    public LocalDate getExpiry() {
        return expiry;
    }

    /**
     * Returns CALL for a payer swaption and PUT for a receiver swaption.
     */
    public OptionType getType() {
        return type;
    }

    public double getStrike() {
        return this.swap.getFixedLeg().getRate();
    }

    /**
     * Returns the value and the Greeks. Delta and gamma are for the forward swap
     * rate with unchanged discount factors, and rho is for a shift of the discount
     * curve with unchanged forward swap rate.
     * 
     * @param market (RateMarket) the curves
     * @param volatility (Volatility) the volatility of the forward swap rate
     * @return the value and the Greeks (OptionValuation) in units of the currency
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if the option has expired, if a forward curve is
     * missing or if the model does not allow a rate
     */
    public OptionValuation getValue(RateMarket market, Volatility volatility) throws DaycountException, CurveInterpolationException, ValuationException {
        LocalDate today = market.getValuationDate();
        if(this.expiry.isBefore(today)) throw new ValuationException("The option expired on " + this.expiry);

        FixedLeg fixedLeg = this.swap.getFixedLeg();
        double time = CapFloor.TIME.getFraction(today, this.expiry);
        double rate = this.swap.getParRate(market);
        double annuity = fixedLeg.getAnnuity(market);
        ForwardOption option = ForwardOption.calculate(this.type, rate, this.getStrike(), time, volatility);
        ForwardOption nextOption = ForwardOption.calculate(this.type, rate, this.getStrike(), CapFloor.getNextTime(time), volatility);

        double value = annuity * option.value();
        double theta = time == 0.0 ? 0.0 : annuity / market.getDiscountCurve().getDiscountFactor(today.plusDays(1)) * nextOption.value() - value;
        double annuityDuration = 0.0;
        for(InterestPeriod period : fixedLeg.getSchedule().getPeriods()) {
            annuityDuration += fixedLeg.getNotional() * fixedLeg.getFraction(period, period.end())
                    * market.getDiscountCurve().getDiscountFactor(period.paymentDate()) * CapFloor.TIME.getFraction(today, period.paymentDate());
        }

        return new OptionValuation(value, annuity * option.delta(), annuity * option.gamma(), annuity * option.vega(), theta, -annuityDuration * option.value());
    }

    /**
     * Returns the volatility with which the swaption has a given value.
     * 
     * @param market (RateMarket) the curves
     * @param value (double) the present value in units of the currency
     * @param volatility (Volatility) the model and the shift, the value is ignored
     * @return the volatility (Volatility) of the same model
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if a curve has no rate for a date
     * @throws ValuationException if no volatility gives this value
     */
    public Volatility getImpliedVolatility(RateMarket market, double value, Volatility volatility) throws DaycountException, CurveInterpolationException, ValuationException {
        return CapFloor.findVolatility(value, volatility, candidate -> this.getValue(market, candidate).value());
    }
}
