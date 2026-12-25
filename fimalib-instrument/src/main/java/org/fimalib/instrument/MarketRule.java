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
import org.fimalib.calc.cal.Calendar;
import org.fimalib.calc.cal.daycount.DaycountConvention;

/**
 * The rules of a market during a certain time, see MarketConvention.
 * 
 * Settlement and yield methods apply to trades and auctions. Daycount convention and coupon
 * frequency are the usual terms of bonds whose interest starts in this time.
 * They are fixed for the life of a bond.
 * 
 * @author Peter Werno
 */
public class MarketRule {
    private final int settlementDays;
    private final Calendar settlementCalendar;
    private final YieldMethod yieldMethod;
    private final YieldMethod auctionYieldMethod;
    private final DaycountConvention daycountConvention;
    private final int frequency;

    /**
     * Creates a new rule for a market whose auctions use the same formula for
     * yields as trades.
     * 
     * @param settlementDays (int) the business days from trade to settlement,
     * e.g. 2 for T+2
     * @param settlementCalendar (Calendar) the calendar of the business days
     * @param yieldMethod (YieldMethod) the formula for yields
     * @param daycountConvention (DaycountConvention) the usual daycount
     * convention of new bonds
     * @param frequency (int) the usual number of coupons per year of new bonds,
     * 0 for bills
     */
    public MarketRule(int settlementDays, Calendar settlementCalendar, YieldMethod yieldMethod, DaycountConvention daycountConvention, int frequency) {
        this(settlementDays, settlementCalendar, yieldMethod, yieldMethod, daycountConvention, frequency);
    }

    /**
     * Creates a new rule.
     * 
     * @param settlementDays (int) the business days from trade to settlement,
     * e.g. 2 for T+2
     * @param settlementCalendar (Calendar) the calendar of the business days
     * @param yieldMethod (YieldMethod) the formula for yields of trades
     * @param auctionYieldMethod (YieldMethod) the formula for yields of
     * auctions
     * @param daycountConvention (DaycountConvention) the usual daycount
     * convention of new bonds
     * @param frequency (int) the usual number of coupons per year of new bonds,
     * 0 for bills
     */
    public MarketRule(int settlementDays, Calendar settlementCalendar, YieldMethod yieldMethod, YieldMethod auctionYieldMethod, DaycountConvention daycountConvention, int frequency) {
        if(settlementDays < 0) throw new IllegalArgumentException("Invalid settlement days: " + settlementDays);

        this.settlementDays = settlementDays;
        this.settlementCalendar = settlementCalendar;
        this.yieldMethod = yieldMethod;
        this.auctionYieldMethod = auctionYieldMethod;
        this.daycountConvention = daycountConvention;
        this.frequency = frequency;
    }

    /**
     * Returns the date on which a trade is settled.
     * 
     * @param tradeDate (LocalDate) the trade date
     * @return the settlement date (LocalDate)
     */
    public LocalDate getSettlementDate(LocalDate tradeDate) {
        return settlementCalendar.calcBusinessDayOffset(tradeDate, settlementDays);
    }

    public int getSettlementDays() {
        return settlementDays;
    }

    public Calendar getSettlementCalendar() {
        return settlementCalendar;
    }

    public YieldMethod getYieldMethod() {
        return yieldMethod;
    }

    /**
     * Returns the formula for yields of auctions, which can differ from the one
     * for trades, e.g. for US Treasury notes and bonds.
     * 
     * @return the formula (YieldMethod)
     */
    public YieldMethod getAuctionYieldMethod() {
        return auctionYieldMethod;
    }

    public DaycountConvention getDaycountConvention() {
        return daycountConvention;
    }

    public int getFrequency() {
        return frequency;
    }
}
