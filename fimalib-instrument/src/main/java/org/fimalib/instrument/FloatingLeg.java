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

import java.util.Currency;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.CurveInterpolationException;

/**
 * Interest payments with a reference rate plus a spread.
 * 
 * - Term rates are projected for the interest period itself, not for the
 *   exact tenor of the rate, which can differ by a few days.
 * - The spread is added to the compounded overnight rate and is not compounded.
 * - There is no cap and no floor, i.e. the interest can be negative.
 * 
 * @author Peter Werno
 */
public class FloatingLeg extends InterestLeg {
    private final RateIndex index;
    private final double spread;

    /**
     * Creates a new leg with the daycount convention of the reference rate.
     * 
     * @param currency (Currency) the currency
     * @param notional (double) the notional
     * @param index (RateIndex) the reference rate
     * @param spread (double) the spread, e.g. 0.001 for 10 basis points
     * @param schedule (PaymentSchedule) the interest periods
     */
    public FloatingLeg(Currency currency, double notional, RateIndex index, double spread, PaymentSchedule schedule) {
        this(currency, notional, index, spread, schedule, index.getDaycountConvention());
    }

    /**
     * Creates a new leg.
     * 
     * @param currency (Currency) the currency
     * @param notional (double) the notional
     * @param index (RateIndex) the reference rate
     * @param spread (double) the spread, e.g. 0.001 for 10 basis points
     * @param schedule (PaymentSchedule) the interest periods
     * @param daycountConvention (DaycountConvention) the convention for the
     * interest
     */
    public FloatingLeg(Currency currency, double notional, RateIndex index, double spread, PaymentSchedule schedule, DaycountConvention daycountConvention) {
        super(currency, notional, schedule, daycountConvention);
        if(!Double.isFinite(spread)) throw new IllegalArgumentException("Invalid spread: " + spread);

        this.index = index;
        this.spread = spread;
    }

    public RateIndex getIndex() {
        return index;
    }

    public double getSpread() {
        return spread;
    }

    @Override
    public double getRate(InterestPeriod period, RateMarket market) throws DaycountException, CurveInterpolationException, ValuationException {
        return market.getRate(this.index, period.start(), period.end()) + this.spread;
    }
}
