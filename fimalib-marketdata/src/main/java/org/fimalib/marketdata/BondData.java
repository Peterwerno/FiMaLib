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
package org.fimalib.marketdata;

import java.time.LocalDate;
import java.util.List;
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.Bond;
import org.fimalib.instrument.BondException;
import org.fimalib.instrument.DiscountBill;
import org.fimalib.instrument.FixedRateBond;
import org.fimalib.instrument.InflationIndex;
import org.fimalib.instrument.InflationLinkedBond;
import org.fimalib.instrument.MarketConvention;
import org.fimalib.instrument.ZeroCurve;
import org.fimalib.instrument.curve.CurveInterpolationException;
import org.fimalib.script.ScriptException;

/**
 * A bond with the convention of its market.
 * 
 * @param furtherSources the numbers of the sources of single terms, if they
 * differ from the source of the bond
 * @param indexId the number of the price index of an inflation linked bond,
 * otherwise null
 * 
 * @author Peter Werno
 */
record BondData(String name, List<Long> furtherSources, Bond bond, MarketConvention convention, Long indexId) {
    /**
     * @param value the yield, the clean price or the spread
     */
    record Valuation(double value, LocalDate settlement, double accrued) {
    }

    /** Returns the terms of the coupons, or null for a bill. */
    private FixedRateBond fixed() {
        if (this.bond instanceof InflationLinkedBond linked) return linked.getRealBond();

        return this.bond instanceof FixedRateBond fixed ? fixed : null;
    }

    String currency() {
        FixedRateBond fixed = this.fixed();
        return (fixed == null ? this.bill().getCurrency() : fixed.getCurrency()).getCurrencyCode();
    }

    double coupon() {
        FixedRateBond fixed = this.fixed();
        return fixed == null ? 0 : fixed.getCouponRate();
    }

    LocalDate start() {
        FixedRateBond fixed = this.fixed();
        return fixed == null ? this.bill().getIssueDate() : fixed.getInterestStart();
    }

    LocalDate maturity() {
        FixedRateBond fixed = this.fixed();
        return fixed == null ? this.bill().getMaturity() : fixed.getMaturity();
    }

    /** Returns the bond if it is linked to an index, otherwise null. */
    InflationLinkedBond linked() {
        return this.bond instanceof InflationLinkedBond linked ? linked : null;
    }

    LocalDate settlement(LocalDate tradeDate) {
        try {
            return this.convention.getRule(tradeDate).getSettlementDate(tradeDate);
        }
        catch (BondException ex) {
            throw new ScriptException(this.name + ": " + ex.getMessage(), 0, ex);
        }
    }

    private void checkCurrency(CurveData curve) {
        if (!this.currency().equals(curve.currency())) {
            throw new ScriptException(this.name + " is in " + this.currency() + ", but " + curve.name() + " in " + curve.currency());
        }
    }

    /**
     * Calculates the clean price from a zero curve and a spread or the spread
     * (z-spread) from a clean price.
     *
     * @param index the price index of an inflation linked bond, otherwise null
     * @param inflation the expected inflation for such a bond
     */
    Valuation value(LocalDate tradeDate, CurveData curve, double given, boolean toSpread, InflationIndex index, double inflation) {
        this.checkCurrency(curve);
        try {
            LocalDate settlement = this.settlement(tradeDate);
            ZeroCurve zeroCurve = curve.toZeroCurve(tradeDate);
            double value;
            if (index == null) {
                value = toSpread ? this.bond.getZSpread(settlement, zeroCurve, given)
                        : this.bond.getCleanPrice(settlement, zeroCurve, given);
            }
            else {
                value = toSpread ? this.linked().getZSpread(settlement, zeroCurve, given, index, inflation)
                        : this.linked().getCleanPrice(settlement, zeroCurve, given, index, inflation);
            }
            return new Valuation(value, settlement, this.bond.getAccruedInterest(settlement));
        }
        catch (BondException | CurveInterpolationException | DaycountException | IllegalArgumentException ex) {
            throw new ScriptException(this.name + ": " + ex.getMessage(), 0, ex);
        }
    }

    double breakevenInflation(LocalDate tradeDate, CurveData curve, double price, InflationIndex index) {
        this.checkCurrency(curve);
        try {
            return this.linked().getBreakevenInflation(this.settlement(tradeDate), curve.toZeroCurve(tradeDate), price, index);
        }
        catch (BondException | CurveInterpolationException | DaycountException ex) {
            throw new ScriptException(this.name + ": " + ex.getMessage(), 0, ex);
        }
    }

    double indexRatio(LocalDate date, InflationIndex index) {
        try {
            return this.linked().getIndexRatio(date, index);
        }
        catch (BondException ex) {
            throw new ScriptException(this.name + ": " + ex.getMessage(), 0, ex);
        }
    }

    double referenceIndex(LocalDate date, InflationIndex index) {
        try {
            return index.getReferenceIndex(date, this.linked().getIndexLag());
        }
        catch (BondException ex) {
            throw new ScriptException(this.name + ": " + ex.getMessage(), 0, ex);
        }
    }

    private DiscountBill bill() {
        return (DiscountBill) this.bond;
    }

    /**
     * Calculates the yield of a clean price or the clean price of a yield, with
     * the rules of the market on the trade date.
     */
    Valuation value(LocalDate tradeDate, double given, boolean toYield) {
        try {
            LocalDate settlement = this.convention.getRule(tradeDate).getSettlementDate(tradeDate);
            double accrued = this.bond.getAccruedInterest(settlement);
            double value = toYield ? this.bond.getYieldOfTrade(tradeDate, given, this.convention)
                    : this.bond.getCleanPriceOfTrade(tradeDate, given, this.convention);
            return new Valuation(value, settlement, accrued);
        }
        catch (BondException | DaycountException ex) {
            throw new ScriptException(this.name + ": " + ex.getMessage(), 0, ex);
        }
    }
}
