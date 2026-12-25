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
import java.util.Currency;
import org.fimalib.calc.cal.daycount.DAct_360;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author Peter Werno
 */
public class DiscountBillTest {
    private static DiscountBill bill(String currency, String issueDate, String maturity) {
        return new DiscountBill(Currency.getInstance(currency), LocalDate.parse(issueDate), LocalDate.parse(maturity), new DAct_360());
    }

    /**
     * Discount rate, price and investment rate must match the auction result
     * published by the US Treasury.
     */
    private static void checkAuction(String issueDate, String maturity, double discountRate, double price, double investmentRate) throws Exception {
        LocalDate settlement = LocalDate.parse(issueDate);
        DiscountBill bill = bill("USD", issueDate, maturity);
        double exactPrice = bill.getPriceForDiscountRate(settlement, discountRate);

        assertEquals(price, exactPrice, 0.0000006);
        assertEquals(discountRate, bill.getDiscountRate(settlement, exactPrice), 1e-14);

        double yield = bill.getYield(settlement, exactPrice, YieldMethod.BOND_EQUIVALENT);
        assertEquals(investmentRate, yield, 0.0000051);
        assertEquals(exactPrice, bill.getCleanPrice(settlement, yield, YieldMethod.BOND_EQUIVALENT), 1e-10);
    }

    @Test
    public void testTreasuryAuctions() throws Exception {
        checkAuction("2024-05-16", "2025-05-15", 0.04895, 95.050611, 0.05155);
        checkAuction("2026-10-01", "2027-09-30", 0.04400, 95.551111, 0.04616);

        // Half a year at most, and settlement on February 29th
        checkAuction("2024-02-29", "2024-08-29", 0.05130, 97.406500, 0.05340);
        checkAuction("2024-02-29", "2024-04-11", 0.05290, 99.382833, 0.05397);
    }

    @Test
    public void testMoneyMarketYield() throws Exception {
        LocalDate settlement = LocalDate.parse("2026-12-28");
        DiscountBill bill = bill("EUR", "2026-10-14", "2027-03-28");

        // 90 days
        assertEquals(100.0 / (1.0 + 0.02 * 90 / 360), bill.getCleanPrice(settlement, 0.02, YieldMethod.MONEY_MARKET), 1e-12);
        assertEquals(0.02, bill.getYield(settlement, 100.0 / 1.005, YieldMethod.MONEY_MARKET), 1e-14);
        assertEquals(0.0, bill.getAccruedInterest(settlement), 0.0);
        assertThrows(BondException.class, () -> bill.getYield(settlement, 99.0, YieldMethod.COMPOUNDED));
        assertThrows(BondException.class, () -> bill.getYield(LocalDate.parse("2027-03-28"), 99.0, YieldMethod.MONEY_MARKET));
    }
}
