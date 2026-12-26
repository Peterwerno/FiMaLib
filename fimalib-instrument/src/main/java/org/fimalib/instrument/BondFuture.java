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
import org.fimalib.calc.cal.daycount.DAct_360;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.curve.CurveInterpolationException;

/**
 * This class implements a future on bonds with physical delivery, such as
 * Euro-Bund futures or futures on US Treasury notes.
 * 
 * - Prices are per 100 nominal. The buyer pays the futures price times the
 *   conversion factor plus the accrued interest of the delivered bond.
 * - Which bonds can be delivered is not checked. The exchanges publish the list.
 * - There is one delivery date. If the seller can choose the day, as for US
 *   Treasury futures, the last day is usual if the coupon is higher than the
 *   financing costs, otherwise the first one.
 * - Financing costs are simple interest with Act/360, also on coupons that are
 *   paid before delivery.
 * - The options of the seller, i.e. that another bond can become the cheapest or
 *   the choice of the day, are not valued. They make the future cheaper than the
 *   fair price given here.
 * 
 * @author Peter Werno
 */
public class BondFuture extends Instrument {
    private static final DaycountConvention REPO_CONVENTION = new DAct_360();

    private final LocalDate deliveryDate;
    private final double notionalCoupon;
    private final ConversionFactorMethod method;

    /**
     * Creates a new future.
     * 
     * @param deliveryDate (LocalDate) the delivery date
     * @param notionalCoupon (double) the coupon of the notional bond, e.g. 0.06
     * for 6%
     * @param method (ConversionFactorMethod) the formula of the exchange
     */
    public BondFuture(LocalDate deliveryDate, double notionalCoupon, ConversionFactorMethod method) {
        if(!(notionalCoupon > 0.0) || Double.isInfinite(notionalCoupon)) throw new IllegalArgumentException("Invalid notional coupon: " + notionalCoupon);

        this.deliveryDate = deliveryDate;
        this.notionalCoupon = notionalCoupon;
        this.method = method;
    }

    public LocalDate getDeliveryDate() {
        return deliveryDate;
    }

    public double getNotionalCoupon() {
        return notionalCoupon;
    }

    public ConversionFactorMethod getMethod() {
        return method;
    }

    /**
     * Returns the conversion factor of a bond.
     * 
     * @param bond (FixedRateBond) the bond
     * @return the conversion factor (double)
     * @throws BondException if the formula does not apply to the bond
     */
    public double getConversionFactor(FixedRateBond bond) throws BondException {
        return this.method.getConversionFactor(bond, this.deliveryDate, this.notionalCoupon);
    }

    /**
     * Returns the gross basis, i.e. how much more the bond costs than the future
     * pays for it, without accrued interest.
     * 
     * @param bond (DeliverableBond) the bond and its price
     * @param futurePrice (double) the price of the future
     * @return the gross basis per 100 nominal (double)
     * @throws BondException if the formula does not apply to the bond
     */
    public double getGrossBasis(DeliverableBond bond, double futurePrice) throws BondException {
        return bond.cleanPrice() - futurePrice * this.getConversionFactor(bond.bond());
    }

    /**
     * Returns the net basis, i.e. the clean forward price of the bond minus the
     * amount that the future pays for it. It is the gross basis minus the carry.
     * 
     * @param bond (DeliverableBond) the bond and its price
     * @param settlementDate (LocalDate) the payment date of the bond
     * @param futurePrice (double) the price of the future
     * @param repoRate (double) the financing rate, e.g. 0.02 for 2%
     * @return the net basis per 100 nominal (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if the bond does not exist on one of the dates
     */
    public double getNetBasis(DeliverableBond bond, LocalDate settlementDate, double futurePrice, double repoRate) throws DaycountException, BondException {
        return new Carry(bond, settlementDate).getForwardPrice(repoRate) - futurePrice * this.getConversionFactor(bond.bond());
    }

    /**
     * Returns the implied repo rate, i.e. the return of buying the bond, selling
     * the future and delivering the bond.
     * 
     * @param bond (DeliverableBond) the bond and its price
     * @param settlementDate (LocalDate) the payment date of the bond, before the
     * delivery date
     * @param futurePrice (double) the price of the future
     * @return the rate per year (double), e.g. 0.02 for 2%
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if the bond does not exist on one of the dates or if
     * the settlement date is not before the delivery date
     */
    public double getImpliedRepoRate(DeliverableBond bond, LocalDate settlementDate, double futurePrice) throws DaycountException, BondException {
        if(!settlementDate.isBefore(this.deliveryDate)) throw new BondException("Settlement date must be before the delivery date");
        return new Carry(bond, settlementDate).getRepoRate(futurePrice * this.getConversionFactor(bond.bond()));
    }

    /**
     * Returns the bond with the highest implied repo rate, which is the cheapest
     * to deliver (CTD).
     * 
     * @param bonds (List of DeliverableBond) the bonds that can be delivered
     * @param settlementDate (LocalDate) the payment date of the bonds
     * @param futurePrice (double) the price of the future
     * @return the cheapest bond (DeliverableBond)
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if there are no bonds or if one does not exist on one
     * of the dates
     */
    public DeliverableBond getCheapestToDeliver(List<DeliverableBond> bonds, LocalDate settlementDate, double futurePrice) throws DaycountException, BondException {
        DeliverableBond cheapest = null;
        double highestRate = 0.0;

        for(DeliverableBond bond : bonds) {
            double rate = this.getImpliedRepoRate(bond, settlementDate, futurePrice);
            if((cheapest == null) || (rate > highestRate)) {
                cheapest = bond;
                highestRate = rate;
            }
        }

        if(cheapest == null) throw new BondException("There are no deliverable bonds");
        return cheapest;
    }

    /**
     * Returns the price of the future at which buying a bond, financing it and
     * delivering it gives no profit.
     * 
     * @param bond (DeliverableBond) the bond and its price
     * @param settlementDate (LocalDate) the payment date of the bond
     * @param repoRate (double) the financing rate, e.g. 0.02 for 2%
     * @return the price of the future (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if the bond does not exist on one of the dates
     */
    public double getFairPrice(DeliverableBond bond, LocalDate settlementDate, double repoRate) throws DaycountException, BondException {
        return new Carry(bond, settlementDate).getForwardPrice(repoRate) / this.getConversionFactor(bond.bond());
    }

    /**
     * Returns the fair price of the future, which is the lowest one of all bonds
     * that can be delivered.
     * 
     * @param bonds (List of DeliverableBond) the bonds that can be delivered
     * @param settlementDate (LocalDate) the payment date of the bonds
     * @param repoRate (double) the financing rate, e.g. 0.02 for 2%
     * @return the price of the future (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if there are no bonds or if one does not exist on one
     * of the dates
     */
    public double getFairPrice(List<DeliverableBond> bonds, LocalDate settlementDate, double repoRate) throws DaycountException, BondException {
        if(bonds.isEmpty()) throw new BondException("There are no deliverable bonds");

        double lowest = Double.POSITIVE_INFINITY;
        for(DeliverableBond bond : bonds) lowest = Math.min(lowest, this.getFairPrice(bond, settlementDate, repoRate));
        return lowest;
    }

    /**
     * Returns the fair price of the future for a bond that is valued with a zero
     * curve instead of a market price and a repo rate.
     * 
     * @param bond (FixedRateBond) the bond
     * @param curve (ZeroCurve) the zero curve
     * @param spread (double) the spread of the bond over the zero rates
     * (z-spread), e.g. 0.01 for 100 basis points
     * @return the price of the future (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws CurveInterpolationException if the curve has no rate for a date
     * @throws BondException if the bond does not exist on the delivery date or
     * the spread is invalid
     */
    public double getFairPrice(FixedRateBond bond, ZeroCurve curve, double spread) throws DaycountException, CurveInterpolationException, BondException {
        return bond.getCleanPrice(this.deliveryDate, curve, spread) / this.getConversionFactor(bond);
    }

    /**
     * Buying a bond, financing it and holding it until delivery. The clean forward
     * price is a linear function of the repo rate.
     */
    private class Carry {
        /** The clean forward price without financing costs */
        private final double freePrice;
        /** The financing costs for a repo rate of 100% */
        private final double costs;

        Carry(DeliverableBond bond, LocalDate settlementDate) throws DaycountException, BondException {
            FixedRateBond fixedRateBond = bond.bond();
            double dirtyPrice = bond.cleanPrice() + fixedRateBond.getAccruedInterest(settlementDate);
            double price = dirtyPrice - fixedRateBond.getAccruedInterest(deliveryDate);
            double financing = dirtyPrice * REPO_CONVENTION.getFraction(settlementDate, deliveryDate);

            for(CashFlow cashFlow : fixedRateBond.getCashFlows(settlementDate)) {
                if(cashFlow.getCashFlowDate().isAfter(deliveryDate)) break;
                price -= cashFlow.getCashFlow();
                financing -= cashFlow.getCashFlow() * REPO_CONVENTION.getFraction(cashFlow.getCashFlowDate(), deliveryDate);
            }

            this.freePrice = price;
            this.costs = financing;
        }

        double getForwardPrice(double repoRate) {
            return this.freePrice + this.costs * repoRate;
        }

        double getRepoRate(double forwardPrice) {
            return (forwardPrice - this.freePrice) / this.costs;
        }
    }
}
