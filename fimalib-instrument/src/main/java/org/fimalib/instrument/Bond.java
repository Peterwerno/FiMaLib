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
 * This class is the base class for all bonds. It contains the valuation with a
 * zero curve, which only depends on the cash flows and the accrued interest.
 * 
 * The prices apply to payment on the settlement date, which may be later than
 * the date of the curve.
 * 
 * @author Peter Werno
 */
public abstract class Bond extends Instrument {
    /** The limits for the search of a spread */
    private static final double MIN_SPREAD = -0.5;
    private static final double MAX_SPREAD = 1000.0;

    /**
     * Returns the cash flows that a buyer receives after a settlement date, in
     * chronological order and per 100 units of nominal value.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @return the cash flows (List of CashFlow)
     * @throws DaycountException if a coupon cannot be calculated
     */
    public abstract List<CashFlow> getCashFlows(LocalDate settlementDate) throws DaycountException;

    /**
     * Returns the interest accrued since the last coupon date.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @return the accrued interest per 100 nominal (double)
     * @throws DaycountException if the accrued interest cannot be calculated
     * @throws BondException if the settlement date is outside of the bond's life
     */
    public abstract double getAccruedInterest(LocalDate settlementDate) throws DaycountException, BondException;

    /**
     * Returns the yield for a given price without accrued interest.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param cleanPrice (double) the clean price per 100 nominal
     * @param method (YieldMethod) the formula of the market
     * @return the yield (double), e.g. 0.05 for 5%
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if there is no yield for this price or the method
     * does not apply to this bond
     */
    public abstract double getYield(LocalDate settlementDate, double cleanPrice, YieldMethod method) throws DaycountException, BondException;

    /**
     * Returns the price without accrued interest (as quoted) for a given yield.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param yield (double) the yield, e.g. 0.05 for 5%
     * @param method (YieldMethod) the formula of the market
     * @return the clean price per 100 nominal (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if the settlement date or the yield is invalid or
     * the method does not apply to this bond
     */
    public abstract double getCleanPrice(LocalDate settlementDate, double yield, YieldMethod method) throws DaycountException, BondException;

    /**
     * Returns the yield of a trade. The settlement date and the formula follow
     * from the rule that is in force on the trade date, no matter when the
     * calculation is made.
     * 
     * @param tradeDate (LocalDate) the trade date
     * @param cleanPrice (double) the clean price per 100 nominal
     * @param convention (MarketConvention) the convention of the market
     * @return the yield (double), e.g. 0.05 for 5%
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if there is no yield for this price or no rule for
     * this date
     */
    public double getYieldOfTrade(LocalDate tradeDate, double cleanPrice, MarketConvention convention) throws DaycountException, BondException {
        MarketRule rule = convention.getRule(tradeDate);
        return getYield(rule.getSettlementDate(tradeDate), cleanPrice, rule.getYieldMethod());
    }

    /**
     * Returns the clean price of a trade for a given yield. The settlement date
     * and the formula follow from the rule in force on the trade date.
     * 
     * @param tradeDate (LocalDate) the trade date
     * @param yield (double) the yield, e.g. 0.05 for 5%
     * @param convention (MarketConvention) the convention of the market
     * @return the clean price per 100 nominal (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if the yield is invalid or there is no rule for this
     * date
     */
    public double getCleanPriceOfTrade(LocalDate tradeDate, double yield, MarketConvention convention) throws DaycountException, BondException {
        MarketRule rule = convention.getRule(tradeDate);
        return getCleanPrice(rule.getSettlementDate(tradeDate), yield, rule.getYieldMethod());
    }

    /**
     * Returns the yield of an auction result. The formula follows from the rule
     * that is in force on the auction date and can differ from the formula for
     * trades.
     * 
     * @param auctionDate (LocalDate) the auction date
     * @param settlementDate (LocalDate) the date of payment, which the issuer
     * announces for each auction
     * @param cleanPrice (double) the clean price per 100 nominal
     * @param convention (MarketConvention) the convention of the market
     * @return the yield (double), e.g. 0.05 for 5%
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if there is no yield for this price or no rule for
     * this date
     */
    public double getYieldOfAuction(LocalDate auctionDate, LocalDate settlementDate, double cleanPrice, MarketConvention convention) throws DaycountException, BondException {
        return getYield(settlementDate, cleanPrice, convention.getRule(auctionDate).getAuctionYieldMethod());
    }

    /**
     * Returns the clean price of an auction for a given yield, see
     * getYieldOfAuction.
     * 
     * @param auctionDate (LocalDate) the auction date
     * @param settlementDate (LocalDate) the date of payment
     * @param yield (double) the yield, e.g. 0.05 for 5%
     * @param convention (MarketConvention) the convention of the market
     * @return the clean price per 100 nominal (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if the yield is invalid or there is no rule for this
     * date
     */
    public double getCleanPriceOfAuction(LocalDate auctionDate, LocalDate settlementDate, double yield, MarketConvention convention) throws DaycountException, BondException {
        return getCleanPrice(settlementDate, yield, convention.getRule(auctionDate).getAuctionYieldMethod());
    }

    /**
     * Returns the price including accrued interest for a zero curve.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param curve (ZeroCurve) the zero curve
     * @param spread (double) the spread added to all zero rates (z-spread), in
     * the compounding of the curve, e.g. 0.01 for 100 basis points
     * @return the dirty price per 100 nominal (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if the curve has no rate for a date
     * @throws BondException if the settlement date or the spread is invalid
     */
    public double getDirtyPrice(LocalDate settlementDate, ZeroCurve curve, double spread) throws DaycountException, CurveInterpolationException, BondException {
        return new CurveValuation(settlementDate, curve).calculate(spread);
    }

    /**
     * Returns the price without accrued interest (as quoted) for a zero curve.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param curve (ZeroCurve) the zero curve
     * @param spread (double) the spread added to all zero rates (z-spread), in
     * the compounding of the curve, e.g. 0.01 for 100 basis points
     * @return the clean price per 100 nominal (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if the curve has no rate for a date
     * @throws BondException if the settlement date or the spread is invalid
     */
    public double getCleanPrice(LocalDate settlementDate, ZeroCurve curve, double spread) throws DaycountException, CurveInterpolationException, BondException {
        return getDirtyPrice(settlementDate, curve, spread) - getAccruedInterest(settlementDate);
    }

    /**
     * Returns the z-spread, i.e. the constant spread over all zero rates of a
     * curve that results in a given price.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param curve (ZeroCurve) the zero curve
     * @param cleanPrice (double) the clean price per 100 nominal
     * @return the spread (double) in the compounding of the curve, e.g. 0.01 for
     * 100 basis points
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if the curve has no rate for a date
     * @throws BondException if there is no spread for this price
     */
    public double getZSpread(LocalDate settlementDate, ZeroCurve curve, double cleanPrice) throws DaycountException, CurveInterpolationException, BondException {
        return new CurveValuation(settlementDate, curve).solveSpread(cleanPrice + getAccruedInterest(settlementDate));
    }

    /**
     * The remaining cash flows with their zero rates and times. The first entry
     * is the settlement date itself.
     */
    private class CurveValuation {
        private final Compounding compounding;
        private final double[] amounts;
        private final double[] rates;
        private final double[] times;

        CurveValuation(LocalDate settlementDate, ZeroCurve curve) throws DaycountException, CurveInterpolationException, BondException {
            // Also checks that the settlement date is within the bond's life
            getAccruedInterest(settlementDate);

            List<CashFlow> cashFlows = getCashFlows(settlementDate);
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
}
