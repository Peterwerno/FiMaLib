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
 * This class derives a zero curve from par rates (bootstrapping), i.e. from the
 * coupons of bonds that are worth 100, or from swap rates.
 * 
 * Every par rate is treated as a FixedRateBond that accrues interest from the
 * trade date and has this rate as its coupon. The zero rates are chosen so that
 * each of these bonds is worth 100 on the trade date.
 * 
 * - The curve has one zero rate for the maturity of each par rate. Between the
 *   maturities, the zero rates (not the par rates and not the discount factors)
 *   are interpolated with the given interpolator. The coupons that fall between
 *   two maturities are discounted with these interpolated rates, so that the
 *   result depends on the interpolation where maturities are missing.
 *   For smooth curves, cubic splines are more accurate than linear interpolation.
 * - The interpolator must extrapolate if coupons are paid before the shortest
 *   maturity.
 * - If the time to maturity is not a multiple of the coupon period, the first
 *   coupon is short. Below one coupon period, there is only the redemption with
 *   the interest until maturity, as for a deposit.
 * - Coupon dates are not moved on weekends and holidays. Settlement is on the
 *   trade date.
 * - The fixed side of a swap is only equivalent to a par bond if the floating
 *   side is projected and discounted with the same curve. Separate curves for
 *   discounting (e.g. OIS) are not supported.
 * 
 * @author Peter Werno
 */
public class ZeroCurveBootstrapper {
    private static final double PAR = 100.0;
    private static final double PRICE_ACCURACY = 1e-10;
    private static final int MAX_SWEEPS = 100;
    private static final int MAX_ITERATIONS = 50;

    private final LocalDate tradeDate;
    private final CurveInterpolator interpolator;
    private final DaycountConvention timeConvention;
    private final Compounding compounding;
    private final List<ParBond> bonds = new ArrayList<>();

    /**
     * Creates a new bootstrapper without par rates.
     * 
     * @param tradeDate (LocalDate) the date of the curve
     * @param interpolator (CurveInterpolator) the interpolator for the zero
     * rates. It becomes part of the curve and must not be used elsewhere.
     * @param timeConvention (DaycountConvention) the convention for the time in
     * years of the zero rates. Act/Act ICMA is not possible.
     * @param compounding (Compounding) the compounding of the zero rates
     */
    public ZeroCurveBootstrapper(LocalDate tradeDate, CurveInterpolator interpolator, DaycountConvention timeConvention, Compounding compounding) {
        this.tradeDate = tradeDate;
        this.interpolator = interpolator;
        this.timeConvention = timeConvention;
        this.compounding = compounding;
    }

    /**
     * Adds a par rate. Rates with different conventions can be combined, e.g.
     * money market rates and swap rates.
     * 
     * @param maturity (LocalDate) the maturity date
     * @param rate (double) the par rate per year, e.g. 0.05 for 5%, in the
     * compounding given by the coupon frequency. It can be negative.
     * @param frequency (int) the number of coupons per year (1, 2, 3, 4, 6, 12)
     * @param daycountConvention (DaycountConvention) the convention for the
     * coupons. Regular coupons always are the rate divided by the frequency.
     * @return this bootstrapper (ZeroCurveBootstrapper)
     * @throws DaycountException if the days cannot be calculated
     */
    public ZeroCurveBootstrapper addParRate(LocalDate maturity, double rate, int frequency, DaycountConvention daycountConvention) throws DaycountException {
        if(!maturity.isAfter(this.tradeDate)) throw new IllegalArgumentException("Maturity must be after the trade date: " + maturity);
        if(!(rate > -frequency) || Double.isInfinite(rate)) throw new IllegalArgumentException("Invalid par rate: " + rate);
        for(ParBond bond : this.bonds) {
            if(bond.maturity.equals(maturity)) throw new IllegalArgumentException("Second par rate for " + maturity);
        }

        this.bonds.add(new ParBond(maturity, rate, frequency, daycountConvention));
        return this;
    }

    /**
     * Adds par rates with the same conventions.
     * 
     * @param rates (List of TermRate) the par rates with their maturity dates as
     * settlement dates
     * @param frequency (int) the number of coupons per year (1, 2, 3, 4, 6, 12)
     * @param daycountConvention (DaycountConvention) the convention for the
     * coupons
     * @return this bootstrapper (ZeroCurveBootstrapper)
     * @throws DaycountException if the days cannot be calculated
     */
    public ZeroCurveBootstrapper addParRates(List<TermRate> rates, int frequency, DaycountConvention daycountConvention) throws DaycountException {
        for(TermRate rate : rates) this.addParRate(rate.getSettlementDate(), rate.getRate(), frequency, daycountConvention);
        return this;
    }

    /**
     * Derives the zero curve.
     * 
     * @return the zero curve (ZeroCurve)
     * @throws CurveInterpolationException if there are no par rates, if no zero
     * curve fits them or if the interpolator has no rate for a coupon date
     * @throws DaycountException if the days cannot be calculated
     */
    public ZeroCurve build() throws CurveInterpolationException, DaycountException {
        if(this.bonds.isEmpty()) throw new CurveInterpolationException("No par rates available");

        this.bonds.sort(Comparator.comparing(bond -> bond.maturity));
        double[] zeroRates = new double[this.bonds.size()];
        for(int i=0; i<zeroRates.length; i++) zeroRates[i] = this.bonds.get(i).estimateZeroRate();

        // With linear interpolation, a rate only affects bonds with the same or a
        // longer maturity, so that the first sweep gives the result. With splines,
        // it affects all bonds and the sweeps are repeated until all prices fit.
        for(int sweep=0; sweep<MAX_SWEEPS; sweep++) {
            for(int i=0; i<zeroRates.length; i++) this.solve(zeroRates, i);

            ZeroCurve curve = this.createCurve(zeroRates);
            double error = 0.0;
            for(ParBond bond : this.bonds) error = Math.max(error, Math.abs(bond.getPrice(curve) - PAR));
            if(error <= PRICE_ACCURACY) return curve;
        }

        throw new CurveInterpolationException("No zero curve found for the par rates");
    }

    private ZeroCurve createCurve(double[] zeroRates) throws CurveInterpolationException, DaycountException {
        ArrayList<TermRate> pillars = new ArrayList<>();
        for(int i=0; i<zeroRates.length; i++) pillars.add(new TermRate(zeroRates[i], this.tradeDate, this.bonds.get(i).maturity));

        return new ZeroCurve(pillars, this.tradeDate, this.interpolator, this.timeConvention, this.compounding);
    }

    /**
     * Changes one zero rate so that the bond with this maturity is worth 100,
     * using the secant method.
     */
    private void solve(double[] zeroRates, int index) throws CurveInterpolationException, DaycountException {
        ParBond bond = this.bonds.get(index);
        double lastRate = zeroRates[index];
        double lastError = bond.getPrice(this.createCurve(zeroRates)) - PAR;
        if(Math.abs(lastError) <= PRICE_ACCURACY / 10.0) return;

        zeroRates[index] = lastRate + 1e-4;

        for(int i=0; i<MAX_ITERATIONS; i++) {
            double error = bond.getPrice(this.createCurve(zeroRates)) - PAR;
            if(Math.abs(error) <= PRICE_ACCURACY / 10.0) return;

            double rate = zeroRates[index];
            double nextRate = rate - error * (rate - lastRate) / (error - lastError);
            if(!Double.isFinite(nextRate)) break;

            lastRate = rate;
            lastError = error;
            zeroRates[index] = nextRate;
        }

        throw new CurveInterpolationException("No zero rate for the par rate " + bond.rate + " until " + bond.maturity);
    }

    /**
     * A bond that accrues interest from the trade date, with the par rate as its
     * coupon.
     */
    private class ParBond {
        private final LocalDate maturity;
        private final double rate;
        private final int frequency;
        private final List<CashFlow> cashFlows = new ArrayList<>();

        ParBond(LocalDate maturity, double rate, int frequency, DaycountConvention daycountConvention) throws DaycountException {
            this.maturity = maturity;
            this.rate = rate;
            this.frequency = frequency;

            // FixedRateBond has no negative coupons, so that the coupons are scaled
            // from a coupon rate of 100%
            boolean endOfMonth = tradeDate.getDayOfMonth() == tradeDate.lengthOfMonth();
            FixedRateBond unitBond = new FixedRateBond(null, tradeDate, maturity, 1.0, frequency, daycountConvention, endOfMonth);

            for(CashFlow cashFlow : unitBond.getCashFlows(tradeDate)) {
                double redemption = cashFlow.getCashFlowDate().equals(maturity) ? PAR : 0.0;
                double amount = (cashFlow.getCashFlow() - redemption) * rate + redemption;
                this.cashFlows.add(new CashFlow(cashFlow.getCashFlowDate(), amount, null));
            }
        }

        double estimateZeroRate() throws DaycountException {
            double time = timeConvention.getFraction(tradeDate, this.maturity);
            return compounding.getRate(Math.pow(1.0 + this.rate / this.frequency, -time * this.frequency), time);
        }

        double getPrice(ZeroCurve curve) throws CurveInterpolationException, DaycountException {
            double price = 0.0;
            for(CashFlow cashFlow : this.cashFlows) price += cashFlow.getCashFlow() * curve.getDiscountFactor(cashFlow.getCashFlowDate());
            return price;
        }
    }
}
