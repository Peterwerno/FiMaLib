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
package org.fimalib.imports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class FormatTest {

    @Test
    void workbookRowsKeepEmptyCells() throws IOException {
        byte[] file = Files.workbook(List.of("A\t\t1.5", "", "\tÄ & B"));
        assertEquals(List.of("A\t\t1.5", "\tÄ & B"), Workbook.rows(file));
    }

    @Test
    void otherFilesAreNoWorkbook() {
        assertThrows(IOException.class, () -> Workbook.rows("<html>".getBytes()));
    }

    @Test
    void numbersAndDates() throws ConversionException {
        assertEquals(new BigDecimal("1234.56"), Values.germanNumber("1.234,56"));
        assertEquals(new BigDecimal("99.46147"), Values.excelNumber("99.461470000000006"));
        assertEquals(LocalDate.of(2026, 1, 5), Values.excelDate("46027"));
        assertEquals("2.5", Values.plain(new BigDecimal("2.500")));
        assertThrows(ConversionException.class, () -> Values.germanDate("31.02.2026"));
        assertThrows(ConversionException.class, () -> Values.number("n/a"));
    }

    @Test
    void pricesAreReadFromThePdf() throws IOException {
        List<String> lines = new BundPrices().split(Files.pdf(
                "Kurse/Renditen börsennotierter Bundeswertpapiere vom 23.12.2026",
                "DE0000000001   2,500 DBR 2.5 02/15/35 TWIN   15.02.2035   8/1   35,00   95,180   3,18   97,344"));
        assertEquals(2, lines.size());
        assertEquals("Kurse/Renditen börsennotierter Bundeswertpapiere vom 23.12.2026", lines.get(0));
    }

    /** Coupon 2 % on 16 December, interest from 16 October 2025: 354 days on 5 October 2026. */
    @Test
    void longFirstCouponIsRecognisedByTheAccruedInterest() {
        LocalDate maturity = LocalDate.of(2027, 12, 16);
        BigDecimal coupon = new BigDecimal("2.000");
        assertEquals(LocalDate.of(2026, 12, 16),
                BundPrices.longFirstCoupon(LocalDate.of(2026, 10, 1), maturity, coupon, new BigDecimal("1.940")));
        // Regular period: 293 days since 16 December 2025.
        assertNull(BundPrices.longFirstCoupon(LocalDate.of(2026, 10, 1), maturity, coupon, new BigDecimal("1.605")));
        // The day before and after a coupon date.
        assertNull(BundPrices.longFirstCoupon(LocalDate.of(2026, 12, 15), maturity, coupon, new BigDecimal("0.005")));
        assertNull(BundPrices.longFirstCoupon(LocalDate.of(2026, 12, 16), maturity, coupon, new BigDecimal("0.011")));
    }

    @Test
    void idsAreTimeOrdered() throws InterruptedException {
        String first = Import.newId().toString();
        Thread.sleep(2);
        String second = Import.newId().toString();
        assertEquals('7', first.charAt(14));
        assertEquals(true, first.compareTo(second) < 0);
    }

    @Test
    void additionsOfHistoricalPrices() {
        for (String trade : List.of("bez", "bez G", "etw bez B", "a 112 bez", "P bz G", "(20%) bez", "etw bez Br")) {
            assertEquals("trade", HistoryDb.priceType(trade), trade);
        }
        for (String ask : List.of("B", "Br excl", "etw Br", "(20%) Br", "br")) {
            assertEquals("ask", HistoryDb.priceType(ask), ask);
        }
        for (String bid : List.of("G", "G excl", "etw G", "Gld excl", "12 G")) {
            assertEquals("bid", HistoryDb.priceType(bid), bid);
        }
        for (String unclear : List.of("X", "T", "-", "48-80", "Br 103.5 G", "bez Q", "v. 61 a 62.25 g. 65.25 bez", "v. 90.25 Q")) {
            assertNull(HistoryDb.priceType(unclear), unclear);
        }
        assertNull(HistoryDb.priceType(null));
    }

    @Test
    void correctionsOfHistoricalQuotations() {
        Map<Long, String> corrections = HistoryDb.readCorrections();
        assertEquals(147, corrections.size());
        assertEquals(33, corrections.values().stream().filter(reason -> reason.contains("assumed")).count());
    }

    @Test
    void rowsOfADump() {
        assertEquals(Arrays.asList("1", null, "NULL", "a, 'b' (c)", "", "-2.5"),
                HistoryDb.values("(1,NULL,'NULL','a, \\'b'' (c)','',-2.5)"));
    }
}
