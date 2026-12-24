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
import java.util.ArrayList;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.Compounding;
import org.fimalib.instrument.curve.CurveInterpolationException;
import org.fimalib.instrument.curve.CurveInterpolator;

/**
 * This class implements a curve of zero rates that is used to discount cash
 * flows. The zero rates are interpolated, not the discount factors.
 * 
 * The pillars must be zero rates. Par rates (e.g. swap rates) have to be
 * converted first.
 * 
 * @author Peter Werno
 */
public class ZeroCurve extends Curve {
    private final DaycountConvention daycountConvention;
    private final Compounding compounding;

    /**
     * Creates a new zero curve.
     * 
     * @param pillars (ArrayList of TermRate) the zero rates
     * @param tradeDate (LocalDate) the date of the curve (discount factor 1)
     * @param interpolator (CurveInterpolator) the interpolator
     * @param daycountConvention (DaycountConvention) the convention for the time
     * in years. Act/Act ICMA is not possible as it needs a coupon period.
     * @param compounding (Compounding) the compounding of the zero rates
     * @throws CurveInterpolationException if the interpolator cannot be set up
     * @throws DaycountException if the days cannot be calculated
     */
    public ZeroCurve(ArrayList<TermRate> pillars, LocalDate tradeDate, CurveInterpolator interpolator, DaycountConvention daycountConvention, Compounding compounding) throws CurveInterpolationException, DaycountException {
        super(pillars, tradeDate, interpolator);

        this.daycountConvention = daycountConvention;
        this.compounding = compounding;
    }

    public Compounding getCompounding() {
        return compounding;
    }

    /**
     * Returns the time from the date of the curve to another date.
     * 
     * @param date (LocalDate) the date
     * @return the time in years (double)
     * @throws DaycountException if the date is before the date of the curve
     */
    public double getTime(LocalDate date) throws DaycountException {
        return this.daycountConvention.getFraction(this.tradeDate, date);
    }

    /**
     * Returns the discount factor for a date.
     * 
     * @param date (LocalDate) the date
     * @return the discount factor (double)
     * @throws CurveInterpolationException if there is no rate for the date
     * @throws DaycountException if the date is before the date of the curve
     */
    public double getDiscountFactor(LocalDate date) throws CurveInterpolationException, DaycountException {
        if(date.equals(this.tradeDate)) return 1.0;

        return this.compounding.getDiscountFactor(this.interpolateRate(date).getRate(), this.getTime(date));
    }
}
