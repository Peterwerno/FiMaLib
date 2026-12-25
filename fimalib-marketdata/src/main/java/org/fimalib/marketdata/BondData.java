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
import org.fimalib.calc.cal.daycount.DaycountException;
import org.fimalib.instrument.Bond;
import org.fimalib.instrument.BondException;
import org.fimalib.instrument.DiscountBill;
import org.fimalib.instrument.FixedRateBond;
import org.fimalib.instrument.MarketConvention;
import org.fimalib.script.ScriptException;

/**
 * A bond with the convention of its market.
 * 
 * @author Peter Werno
 */
record BondData(String name, Bond bond, MarketConvention convention) {
    /**
     * @param value the yield or the clean price
     */
    record Valuation(double value, LocalDate settlement, double accrued) {
    }

    String currency() {
        return this.bond instanceof FixedRateBond fixed ? fixed.getCurrency().getCurrencyCode()
                : this.bill().getCurrency().getCurrencyCode();
    }

    double coupon() {
        return this.bond instanceof FixedRateBond fixed ? fixed.getCouponRate() : 0;
    }

    LocalDate start() {
        return this.bond instanceof FixedRateBond fixed ? fixed.getInterestStart() : this.bill().getIssueDate();
    }

    LocalDate maturity() {
        return this.bond instanceof FixedRateBond fixed ? fixed.getMaturity() : this.bill().getMaturity();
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
