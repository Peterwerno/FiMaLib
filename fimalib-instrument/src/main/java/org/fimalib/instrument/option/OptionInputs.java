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

/**
 * The market data of an option on a share or a future for each day from the valuation date until
 * the expiry.
 * 
 * @param spot the price of the share or the future
 * @param future whether the underlying is a future, whose price is not expected
 * to grow with the interest rates
 * @param dividendYield the continuous dividend yield, 0 for a future
 * @param discountFactors the discount factor of each day
 * @param dividends the dividend of each day on which the share goes ex
 * 
 * @author Peter Werno
 */
record OptionInputs(double spot, boolean future, double dividendYield, double[] discountFactors, double[] dividends) {
    static final double DAYS_PER_YEAR = 365.0;

    int days() {
        return this.discountFactors.length - 1;
    }

    /** Returns the time until the expiry in years. */
    double getTime() {
        return this.days() / DAYS_PER_YEAR;
    }

    /** Returns the price of the share minus the present value of the dividends. */
    double getPriceWithoutDividends() {
        double price = this.spot;
        for(int i=1; i<=this.days(); i++) price -= this.getDividendValue(i);
        return price;
    }

    /** Returns the present value of the dividend of a day. */
    double getDividendValue(int day) {
        return this.dividends[day] == 0.0 ? 0.0 : this.dividends[day] * this.discountFactors[day];
    }

    /** Returns the present value of the dividends, each multiplied by its time. */
    double getDividendDuration() {
        double duration = 0.0;
        for(int i=1; i<=this.days(); i++) duration += i / DAYS_PER_YEAR * this.getDividendValue(i);
        return duration;
    }

    /** Returns the discount factor for a time within a day. */
    double getDiscountFactor(double day) {
        int before = Math.min((int)day, this.days());
        if(before == day) return this.discountFactors[before];

        return this.discountFactors[before] * Math.pow(this.discountFactors[before + 1] / this.discountFactors[before], day - before);
    }

    /**
     * Returns the present value of receiving the underlying on a day, as a part of
     * its price without dividends.
     */
    double getYieldFactor(double day) {
        return this.future ? this.getDiscountFactor(day) : Math.exp(-this.dividendYield * day / DAYS_PER_YEAR);
    }

    double getForwardPrice() {
        return this.getPriceWithoutDividends() * this.getYieldFactor(this.days()) / this.discountFactors[this.days()];
    }

    /**
     * Returns the inputs of the next day. The rates follow the forward rates and
     * the price only changes by a dividend.
     */
    OptionInputs getNextDay() {
        double[] nextFactors = new double[this.days()];
        double[] nextDividends = new double[this.days()];
        for(int i=0; i<nextFactors.length; i++) {
            nextFactors[i] = this.discountFactors[i + 1] / this.discountFactors[1];
            nextDividends[i] = this.dividends[i + 1];
        }

        return new OptionInputs(this.spot - this.dividends[1], this.future, this.dividendYield, nextFactors, nextDividends);
    }

    /** Returns the inputs after a parallel shift of the zero rates. */
    OptionInputs shiftRates(double shift) {
        double[] shifted = this.discountFactors.clone();
        for(int i=0; i<shifted.length; i++) shifted[i] *= Math.exp(-shift * i / DAYS_PER_YEAR);

        return new OptionInputs(this.spot, this.future, this.dividendYield, shifted, this.dividends);
    }
}
