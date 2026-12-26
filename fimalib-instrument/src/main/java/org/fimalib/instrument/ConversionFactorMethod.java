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
import java.time.temporal.ChronoUnit;

/**
 * The formulas of the exchanges for the conversion factors of bond futures. A
 * conversion factor is about the price per 1 nominal with which the bond has the
 * notional coupon of the future as its yield on delivery.
 * 
 * @author Peter Werno
 */
public enum ConversionFactorMethod {
    /**
     * Eurex, for futures on bonds in euro with annual coupons such as Euro-Bund,
     * Euro-Bobl, Euro-Schatz and Euro-Buxl. Rounded to 6 decimals.
     */
    EUREX_ANNUAL(1, 6) {
        @Override
        double calculate(FixedRateBond bond, LocalDate deliveryDate, double notionalCoupon) {
            LocalDate next = bond.getNextPaymentDate(deliveryDate);
            LocalDate last = bond.getLastPaymentDate(deliveryDate);
            LocalDate oneYearBefore = next.minusYears(1);
            LocalDate twoYearsBefore = next.minusYears(2);

            double toDelivery = ChronoUnit.DAYS.between(deliveryDate, oneYearBefore);
            double toLast = ChronoUnit.DAYS.between(last, oneYearBefore);
            double yearBeforeNext = ChronoUnit.DAYS.between(oneYearBefore, next);
            double yearBeforeThat = ChronoUnit.DAYS.between(twoYearsBefore, oneYearBefore);
            double act1 = toDelivery < 0.0 ? yearBeforeNext : yearBeforeThat;
            double act2 = toLast < 0.0 ? yearBeforeNext : yearBeforeThat;

            double coupon = bond.getCouponRate();
            double untilNext = 1.0 + toDelivery / act1;
            double redemption = Math.pow(1.0 + notionalCoupon, -ChronoUnit.YEARS.between(next, bond.getMaturity()));

            return Math.pow(1.0 + notionalCoupon, -untilNext)
                    * (coupon * toLast / act2 + coupon / notionalCoupon * (1.0 + notionalCoupon - redemption) + redemption)
                    - coupon * (toLast / act2 - toDelivery / act1);
        }
    },

    /**
     * CBOT (CME Group), for futures on US Treasury notes and bonds from 10 years.
     * The remaining term is rounded down to quarters, the factor is rounded to 4
     * decimals.
     */
    CBOT_QUARTERS(2, 4) {
        @Override
        double calculate(FixedRateBond bond, LocalDate deliveryDate, double notionalCoupon) {
            return calculateCbot(bond, deliveryDate, notionalCoupon, 3);
        }
    },

    /**
     * CBOT (CME Group), for futures on US Treasury notes of 2, 3 and 5 years. The
     * remaining term is rounded down to months, the factor is rounded to 4
     * decimals.
     */
    CBOT_MONTHS(2, 4) {
        @Override
        double calculate(FixedRateBond bond, LocalDate deliveryDate, double notionalCoupon) {
            return calculateCbot(bond, deliveryDate, notionalCoupon, 1);
        }
    };

    private final int frequency;
    private final double rounding;

    private ConversionFactorMethod(int frequency, int decimals) {
        this.frequency = frequency;
        this.rounding = Math.pow(10.0, decimals);
    }

    abstract double calculate(FixedRateBond bond, LocalDate deliveryDate, double notionalCoupon);

    /**
     * Returns the conversion factor of a bond.
     * 
     * @param bond (FixedRateBond) the bond
     * @param deliveryDate (LocalDate) the delivery date. For CBOT, only its month
     * matters.
     * @param notionalCoupon (double) the notional coupon of the future, e.g. 0.06
     * for 6%
     * @return the conversion factor (double), rounded as by the exchange
     * @throws BondException if the bond has another coupon frequency or does not
     * exist on the delivery date
     */
    public double getConversionFactor(FixedRateBond bond, LocalDate deliveryDate, double notionalCoupon) throws BondException {
        if(bond.getFrequency() != this.frequency) throw new BondException(this + " needs bonds with " + this.frequency + " coupons per year");
        if(deliveryDate.isBefore(bond.getInterestStart()) || !deliveryDate.isBefore(bond.getMaturity())) {
            throw new BondException("Bond cannot be delivered on " + deliveryDate);
        }

        return Math.round(this.calculate(bond, deliveryDate, notionalCoupon) * this.rounding) / this.rounding;
    }

    private static double calculateCbot(FixedRateBond bond, LocalDate deliveryDate, double notionalCoupon, int step) {
        long remaining = ChronoUnit.MONTHS.between(deliveryDate.withDayOfMonth(1), bond.getMaturity());
        remaining -= remaining % step;

        long halfYears = remaining / 12 * 2;
        long months = remaining % 12;
        // From 7 months on, the first coupon is paid within half a year. With
        // quarters, these are always 3 months, also for 9 months.
        if(months >= 7) {
            halfYears++;
            months -= 6;
        }

        double halfCoupon = bond.getCouponRate() / 2.0;
        double growth = 1.0 + notionalCoupon / 2.0;
        double redemption = Math.pow(growth, -halfYears);
        double annuity = bond.getCouponRate() / notionalCoupon * (1.0 - redemption);

        return Math.pow(growth, -months / 6.0) * (halfCoupon + redemption + annuity) - halfCoupon * (6.0 - months) / 6.0;
    }
}
