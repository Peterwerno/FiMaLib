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
import java.util.List;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.CurveInterpolationException;

/**
 * This class implements a bond whose coupons and redemption are multiplied with
 * the index ratio of their payment date, such as the inflation linked bonds of
 * Germany and the USA.
 * 
 * Conventions:
 * - All methods of the class Bond refer to real amounts, i.e. without the index
 *   ratio. This applies to quoted prices, accrued interest, yields and also to
 *   curves: they need a curve of real rates.
 * - Methods with an InflationIndex work with the amounts that are really paid
 *   and need a curve of nominal rates. Prices and accrued interest remain those
 *   without the index ratio, because the market quotes them in this way.
 * - The redemption can have a minimum. It is applied to the expected index
 *   ratio. The value of the option that the index falls below it is not
 *   included.
 * 
 * @author Peter Werno
 */
public class InflationLinkedBond extends Bond {
    private static final double REDEMPTION = 100.0;
    /** The limits for the search of an inflation rate */
    private static final double MIN_INFLATION = -0.5;
    private static final double MAX_INFLATION = 100.0;

    private final FixedRateBond realBond;
    private final double baseIndex;
    private final int indexLag;
    private final double minimumRedemption;

    /**
     * @param realBond (FixedRateBond) the bond without inflation
     * @param baseIndex (double) the reference index at the start of the bond,
     * see InflationIndex.getIndexRatio
     * @param indexLag (int) the lag of the reference index in months, e.g. 3
     * @param minimumRedemption (double) the least redemption per 100 nominal,
     * e.g. 100, or 0 if there is no minimum
     */
    public InflationLinkedBond(FixedRateBond realBond, double baseIndex, int indexLag, double minimumRedemption) {
        if(!(baseIndex > 0.0) || Double.isInfinite(baseIndex)) throw new IllegalArgumentException("Invalid base index: " + baseIndex);
        if(indexLag < 1) throw new IllegalArgumentException("Invalid lag of the index: " + indexLag);
        if(!(minimumRedemption >= 0.0) || Double.isInfinite(minimumRedemption)) throw new IllegalArgumentException("Invalid minimum redemption: " + minimumRedemption);

        this.realBond = realBond;
        this.baseIndex = baseIndex;
        this.indexLag = indexLag;
        this.minimumRedemption = minimumRedemption;
    }

    /**
     * Returns the bond without inflation, e.g. for the terms or the duration.
     * 
     * @return the bond (FixedRateBond)
     */
    public FixedRateBond getRealBond() {
        return realBond;
    }

    public double getBaseIndex() {
        return baseIndex;
    }

    public int getIndexLag() {
        return indexLag;
    }

    public double getMinimumRedemption() {
        return minimumRedemption;
    }

    @Override
    public List<CashFlow> getCashFlows(LocalDate settlementDate) throws DaycountException {
        return this.realBond.getCashFlows(settlementDate);
    }

    @Override
    public double getAccruedInterest(LocalDate settlementDate) throws DaycountException, BondException {
        return this.realBond.getAccruedInterest(settlementDate);
    }

    @Override
    public double getYield(LocalDate settlementDate, double cleanPrice, YieldMethod method) throws DaycountException, BondException {
        return this.realBond.getYield(settlementDate, cleanPrice, method);
    }

    @Override
    public double getCleanPrice(LocalDate settlementDate, double yield, YieldMethod method) throws DaycountException, BondException {
        return this.realBond.getCleanPrice(settlementDate, yield, method);
    }

    /**
     * Returns the index ratio, i.e. the factor for amounts on this date.
     * 
     * @param date (LocalDate) the settlement or payment date
     * @param index (InflationIndex) the price index of the bond
     * @return the index ratio (double)
     * @throws BondException if the index has no level for this date
     */
    public double getIndexRatio(LocalDate date, InflationIndex index) throws BondException {
        return index.getIndexRatio(date, this.indexLag, this.baseIndex);
    }

    /**
     * Returns the amount that a buyer pays, including accrued interest and
     * inflation.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param cleanPrice (double) the quoted price per 100 nominal
     * @param index (InflationIndex) the price index of the bond
     * @return the amount per 100 nominal (double)
     * @throws DaycountException if the accrued interest cannot be calculated
     * @throws BondException if the settlement date is invalid or the index has
     * no level for it
     */
    public double getSettlementAmount(LocalDate settlementDate, double cleanPrice, InflationIndex index) throws DaycountException, BondException {
        return (cleanPrice + getAccruedInterest(settlementDate)) * getIndexRatio(settlementDate, index);
    }

    /**
     * Returns the amounts that are really paid after a settlement date, in
     * chronological order and per 100 units of nominal value.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param index (InflationIndex) the price index of the bond, usually with
     * future levels
     * @return the cash flows (List of CashFlow)
     * @throws DaycountException if a coupon cannot be calculated
     * @throws BondException if the index has no level for a payment date
     */
    public List<CashFlow> getIndexedCashFlows(LocalDate settlementDate, InflationIndex index) throws DaycountException, BondException {
        List<CashFlow> cashFlows = new ArrayList<>();
        for(CashFlow real : getCashFlows(settlementDate)) {
            LocalDate date = real.getCashFlowDate();
            double ratio = getIndexRatio(date, index);
            double amount = real.getCashFlow() * ratio;
            if(date.equals(this.realBond.getMaturity())) amount += Math.max(this.minimumRedemption - REDEMPTION * ratio, 0.0);
            cashFlows.add(new CashFlow(date, amount, real.getCurrency()));
        }

        return cashFlows;
    }

    /**
     * Returns the quoted price for a curve of nominal rates and an expected
     * inflation.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param curve (ZeroCurve) the zero curve with nominal rates
     * @param spread (double) the spread added to all zero rates
     * @param index (InflationIndex) the price index with its known levels
     * @param inflation (double) the inflation per year after the last known
     * month, e.g. 0.02 for 2%
     * @return the clean price per 100 nominal without inflation (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if the curve has no rate for a date
     * @throws BondException if the settlement date or the spread is invalid or
     * the index has no level for the settlement date
     */
    public double getCleanPrice(LocalDate settlementDate, ZeroCurve curve, double spread, InflationIndex index, double inflation) throws DaycountException, CurveInterpolationException, BondException {
        double accrued = getAccruedInterest(settlementDate);
        double ratio = getIndexRatio(settlementDate, index);
        return createValuation(settlementDate, curve, index, inflation).calculate(spread) / ratio - accrued;
    }

    /**
     * Returns the constant spread over all nominal zero rates that results in a
     * given price with an expected inflation.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param curve (ZeroCurve) the zero curve with nominal rates
     * @param cleanPrice (double) the quoted price per 100 nominal
     * @param index (InflationIndex) the price index with its known levels
     * @param inflation (double) the inflation per year after the last known month
     * @return the spread (double) in the compounding of the curve
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if the curve has no rate for a date
     * @throws BondException if there is no spread for this price
     */
    public double getZSpread(LocalDate settlementDate, ZeroCurve curve, double cleanPrice, InflationIndex index, double inflation) throws DaycountException, CurveInterpolationException, BondException {
        return createValuation(settlementDate, curve, index, inflation).solveSpread(getSettlementAmount(settlementDate, cleanPrice, index));
    }

    /**
     * Returns the breakeven inflation, i.e. the constant inflation per year
     * after the last known month with which the bond is worth as much as nominal
     * bonds on the curve.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param curve (ZeroCurve) the zero curve with nominal rates
     * @param cleanPrice (double) the quoted price per 100 nominal
     * @param index (InflationIndex) the price index with its known levels
     * @return the inflation per year (double), e.g. 0.02 for 2%
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if the curve has no rate for a date
     * @throws BondException if there is no inflation rate for this price
     */
    public double getBreakevenInflation(LocalDate settlementDate, ZeroCurve curve, double cleanPrice, InflationIndex index) throws DaycountException, CurveInterpolationException, BondException {
        double low = MIN_INFLATION;
        double high = 1.0;

        // With the lowest rate, the price may depend on the minimum redemption only
        if(!(getCleanPrice(settlementDate, curve, 0.0, index, low) < cleanPrice)) throw new BondException("No inflation rate for price " + cleanPrice);
        while(getCleanPrice(settlementDate, curve, 0.0, index, high) < cleanPrice) {
            high *= 2.0;
            if(high > MAX_INFLATION) throw new BondException("No inflation rate for price " + cleanPrice);
        }

        while(true) {
            double middle = (low + high) / 2.0;
            if((middle <= low) || (middle >= high) || (high - low < 1e-13)) return middle;

            if(getCleanPrice(settlementDate, curve, 0.0, index, middle) < cleanPrice) low = middle;
            else high = middle;
        }
    }

    private CurveValuation createValuation(LocalDate settlementDate, ZeroCurve curve, InflationIndex index, double inflation) throws DaycountException, CurveInterpolationException, BondException {
        // Also checks that the settlement date is within the bond's life
        getAccruedInterest(settlementDate);

        return new CurveValuation(settlementDate, curve, getIndexedCashFlows(settlementDate, index.withInflation(inflation)));
    }
}
