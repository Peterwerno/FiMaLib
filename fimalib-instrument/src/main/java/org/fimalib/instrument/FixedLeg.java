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

/**
 * Interest payments with a fixed rate.
 * 
 * @author Peter Werno
 */
public class FixedLeg extends InterestLeg {
    private final double rate;

    /**
     * Creates a new leg.
     * 
     * @param currency (Currency) the currency
     * @param notional (double) the notional
     * @param rate (double) the rate per year, e.g. 0.03 for 3%. It can be
     * negative.
     * @param schedule (PaymentSchedule) the interest periods
     * @param daycountConvention (DaycountConvention) the convention for the
     * interest
     */
    public FixedLeg(Currency currency, double notional, double rate, PaymentSchedule schedule, DaycountConvention daycountConvention) {
        super(currency, notional, schedule, daycountConvention);
        if(!Double.isFinite(rate)) throw new IllegalArgumentException("Invalid rate: " + rate);

        this.rate = rate;
    }

    public double getRate() {
        return rate;
    }

    @Override
    public double getRate(InterestPeriod period, RateMarket market) {
        return rate;
    }
}
