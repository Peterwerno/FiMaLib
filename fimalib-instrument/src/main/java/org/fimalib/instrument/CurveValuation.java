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
import java.util.List;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.Compounding;
import org.fimalib.instrument.curve.CurveInterpolationException;

/**
 * The remaining cash flows with their zero rates and times. The first entry
 * is the settlement date itself.
 * 
 * @author Peter Werno
 */
class CurveValuation {
    /** The limits for the search of a spread */
    private static final double MIN_SPREAD = -0.5;
    private static final double MAX_SPREAD = 1000.0;

    private final Compounding compounding;
    private final double[] amounts;
    private final double[] rates;
    private final double[] times;

    CurveValuation(LocalDate settlementDate, ZeroCurve curve, List<CashFlow> cashFlows) throws DaycountException, CurveInterpolationException {
        int size = cashFlows.size() + 1;

        this.compounding = curve.getCompounding();
        this.amounts = new double[size];
        this.rates = new double[size];
        this.times = new double[size];

        for(int i=0; i<size; i++) {
            LocalDate date = i == 0 ? settlementDate : cashFlows.get(i - 1).getCashFlowDate();

            this.amounts[i] = i == 0 ? 0.0 : cashFlows.get(i - 1).getCashFlow();
            this.times[i] = curve.getTime(date);
            // On the date of the curve, the rate has no influence
            this.rates[i] = this.times[i] == 0.0 ? 0.0 : curve.interpolateRate(date).getRate();
        }
    }

    double calculate(double spread) throws BondException {
        double presentValue = 0.0;

        for(int i=1; i<this.amounts.length; i++) {
            presentValue += this.amounts[i] * this.compounding.getDiscountFactor(this.rates[i] + spread, this.times[i]);
        }

        double price = presentValue / this.compounding.getDiscountFactor(this.rates[0] + spread, this.times[0]);
        if(!Double.isFinite(price)) throw new BondException("Invalid spread: " + spread);

        return price;
    }

    /**
     * Solves for the spread by bisection, as the price falls with rising
     * spread.
     */
    double solveSpread(double dirtyPrice) throws BondException {
        double low = MIN_SPREAD;
        double high = 1.0;

        if(!(dirtyPrice > 0.0) || (calculate(low) < dirtyPrice)) throw new BondException("No spread for price " + dirtyPrice);
        while(calculate(high) > dirtyPrice) {
            high *= 2.0;
            if(high > MAX_SPREAD) throw new BondException("No spread for price " + dirtyPrice);
        }

        while(true) {
            double middle = (low + high) / 2.0;
            if((middle <= low) || (middle >= high) || (high - low < 1e-15)) return middle;

            if(calculate(middle) > dirtyPrice) low = middle;
            else high = middle;
        }
    }
}
