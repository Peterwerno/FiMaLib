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
import java.util.Comparator;
import java.util.List;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.Compounding;
import org.fimalib.instrument.curve.CurveInterpolationException;
import org.fimalib.instrument.curve.CurveInterpolator;

/**
 * This class finds the zero curve that reproduces given quotes. The curve has
 * one zero rate for the date of each quote.
 * 
 * @author Peter Werno
 */
class CurveFitter {
    private static final double ACCURACY = 1e-10;
    private static final int MAX_SWEEPS = 100;
    private static final int MAX_ITERATIONS = 50;

    /** The quoted rate of a product, which determines one zero rate. */
    interface Quote {
        /** Returns the last date on which the product depends on the curve. */
        LocalDate getDate();

        /** Returns a first guess of the zero rate. */
        double estimateZeroRate() throws DaycountException;

        /** Returns the difference to the quote per 100 nominal for a curve. */
        double getError(ZeroCurve curve) throws CurveInterpolationException, DaycountException;
    }

    private final LocalDate tradeDate;
    private final CurveInterpolator interpolator;
    private final DaycountConvention timeConvention;
    private final Compounding compounding;

    CurveFitter(LocalDate tradeDate, CurveInterpolator interpolator, DaycountConvention timeConvention, Compounding compounding) {
        this.tradeDate = tradeDate;
        this.interpolator = interpolator;
        this.timeConvention = timeConvention;
        this.compounding = compounding;
    }

    ZeroCurve fit(List<? extends Quote> unsortedQuotes) throws CurveInterpolationException, DaycountException {
        if(unsortedQuotes.isEmpty()) throw new CurveInterpolationException("No rates available for the curve");

        ArrayList<Quote> quotes = new ArrayList<>(unsortedQuotes);
        quotes.sort(Comparator.comparing(Quote::getDate));
        double[] zeroRates = new double[quotes.size()];
        for(int i=0; i<zeroRates.length; i++) zeroRates[i] = quotes.get(i).estimateZeroRate();

        // With linear interpolation, a rate only affects quotes with the same or a
        // later date, so that the first sweep gives the result. With splines, it
        // affects all quotes and the sweeps are repeated until all of them fit.
        for(int sweep=0; sweep<MAX_SWEEPS; sweep++) {
            for(int i=0; i<zeroRates.length; i++) this.solve(quotes, zeroRates, i);

            ZeroCurve curve = this.createCurve(quotes, zeroRates);
            double error = 0.0;
            for(Quote quote : quotes) error = Math.max(error, Math.abs(quote.getError(curve)));
            if(error <= ACCURACY) return curve;
        }

        throw new CurveInterpolationException("No zero curve found for the given rates");
    }

    private ZeroCurve createCurve(List<Quote> quotes, double[] zeroRates) throws CurveInterpolationException, DaycountException {
        ArrayList<TermRate> pillars = new ArrayList<>();
        for(int i=0; i<zeroRates.length; i++) pillars.add(new TermRate(zeroRates[i], this.tradeDate, quotes.get(i).getDate()));

        return new ZeroCurve(pillars, this.tradeDate, this.interpolator, this.timeConvention, this.compounding);
    }

    /**
     * Changes one zero rate so that its quote fits, using the secant method.
     */
    private void solve(List<Quote> quotes, double[] zeroRates, int index) throws CurveInterpolationException, DaycountException {
        Quote quote = quotes.get(index);
        double lastRate = zeroRates[index];
        double lastError = quote.getError(this.createCurve(quotes, zeroRates));
        if(Math.abs(lastError) <= ACCURACY / 10.0) return;

        zeroRates[index] = lastRate + 1e-4;

        for(int i=0; i<MAX_ITERATIONS; i++) {
            double error = quote.getError(this.createCurve(quotes, zeroRates));
            if(Math.abs(error) <= ACCURACY / 10.0) return;

            double rate = zeroRates[index];
            double nextRate = rate - error * (rate - lastRate) / (error - lastError);
            if(!Double.isFinite(nextRate)) break;

            lastRate = rate;
            lastError = error;
            zeroRates[index] = nextRate;
        }

        throw new CurveInterpolationException("No zero rate for the " + quote);
    }
}
