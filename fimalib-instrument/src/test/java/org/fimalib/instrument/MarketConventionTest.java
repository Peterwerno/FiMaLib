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
import java.util.Map;
import org.fimalib.calc.cal.Calendar;
import org.fimalib.calc.cal.GregorianCalendar;
import org.fimalib.calc.cal.HolidayRuleCron;
import org.fimalib.calc.cal.daycount.DAct_Act_ICMA;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 *
 * @author Peter Werno
 */
public class MarketConventionTest {
    private static LocalDate date(String date) {
        return LocalDate.parse(date);
    }

    private static MarketConvention bund() {
        GregorianCalendar gregorian = new GregorianCalendar();
        gregorian.setWeekend(6, true);
        gregorian.setWeekend(7, true);
        Calendar calendar = new Calendar(gregorian);
        calendar.addRule(new HolidayRuleCron(25, 12));

        return new MarketConvention("DE_GOVT", Map.of(
                date("2014-10-06"), new MarketRule(2, calendar, YieldMethod.COMPOUNDED, new DAct_Act_ICMA(), 1),
                date("2027-10-11"), new MarketRule(1, calendar, YieldMethod.COMPOUNDED, new DAct_Act_ICMA(), 1)));
    }

    @Test
    public void testRuleDependsOnTradeDate() throws Exception {
        MarketConvention bund = bund();

        assertEquals(date("2026-12-28"), bund.getRule(date("2026-12-23")).getSettlementDate(date("2026-12-23")));
        assertEquals(date("2027-10-12"), bund.getRule(date("2027-10-08")).getSettlementDate(date("2027-10-08")));
        assertEquals(date("2027-10-12"), bund.getRule(date("2027-10-11")).getSettlementDate(date("2027-10-11")));
        assertThrows(BondException.class, () -> bund.getRule(date("2014-10-05")));
    }

    @Test
    public void testYieldOfTrade() throws Exception {
        FixedRateBond bond = new FixedRateBond(Currency.getInstance("EUR"), date("2025-02-15"), date("2035-02-15"), 0.025, 1, new DAct_Act_ICMA());
        double yield = bond.getYieldOfTrade(date("2026-12-23"), 95.18, bund());

        assertEquals(bond.getYield(date("2026-12-28"), 95.18), yield, 0.0);
        assertEquals(95.18, bond.getCleanPriceOfTrade(date("2026-12-23"), yield, bund()), 1e-10);
    }
}
