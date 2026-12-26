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
package org.fimalib.instrument.option;

import org.fimalib.instrument.ValuationException;

/**
 * The formulas of Black (1976) and Bachelier for a European option on a forward
 * price or rate. Nothing is discounted.
 * 
 * @param value the expected payment
 * @param delta the change of the value for the forward
 * @param gamma the change of delta for the forward
 * @param vega the change of the value for the volatility
 * 
 * @author Peter Werno
 */
public record ForwardOption(double value, double delta, double gamma, double vega) {
    /**
     * Values an option.
     * 
     * @param type (OptionType) call or put
     * @param forward (double) the forward price or rate
     * @param strike (double) the agreed price or rate
     * @param time (double) the time until the expiry in years. If it is 0, the
     * result is the payment on exercise.
     * @param volatility (Volatility) the volatility and its model
     * @return the value and its derivatives (ForwardOption)
     * @throws ValuationException if the Black model does not allow the forward or
     * the strike
     */
    public static ForwardOption calculate(OptionType type, double forward, double strike, double time, Volatility volatility) throws ValuationException {
        if(!Double.isFinite(forward) || !Double.isFinite(strike) || !(time >= 0.0) || Double.isInfinite(time)) {
            throw new ValuationException("Invalid forward, strike or time: " + forward + ", " + strike + ", " + time);
        }

        int sign = type.getSign();
        if(time == 0.0) {
            double payoff = type.getPayoff(forward, strike);
            return new ForwardOption(payoff, payoff > 0.0 ? sign : 0.0, 0.0, 0.0);
        }

        double rootOfTime = Math.sqrt(time);
        double deviation = volatility.value() * rootOfTime;
        if(volatility.model() == Volatility.Model.BACHELIER) {
            double d = (forward - strike) / deviation;
            double density = NormalDistribution.getDensity(d);
            double probability = NormalDistribution.getProbability(sign * d);
            return new ForwardOption(sign * (forward - strike) * probability + deviation * density, sign * probability,
                    density / deviation, rootOfTime * density);
        }

        double shiftedForward = forward + volatility.shift();
        double shiftedStrike = strike + volatility.shift();
        if(!(shiftedForward > 0.0) || !(shiftedStrike > 0.0)) {
            throw new ValuationException("The Black model needs a forward and a strike above " + (volatility.shift() == 0.0 ? 0.0 : -volatility.shift())
                    + ", but they are " + forward + " and " + strike + ". Use a greater shift or a normal volatility");
        }
        double d1 = Math.log(shiftedForward / shiftedStrike) / deviation + 0.5 * deviation;
        double density = NormalDistribution.getDensity(d1);
        double probability = NormalDistribution.getProbability(sign * d1);
        double value = sign * (shiftedForward * probability - shiftedStrike * NormalDistribution.getProbability(sign * (d1 - deviation)));

        return new ForwardOption(Math.max(value, 0.0), sign * probability, density / (shiftedForward * deviation), shiftedForward * density * rootOfTime);
    }
}
