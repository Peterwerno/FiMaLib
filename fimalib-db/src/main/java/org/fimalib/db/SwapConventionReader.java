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
package org.fimalib.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Currency;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

import org.fimalib.calc.cal.Calendar;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.instrument.BusinessDayRule;
import org.fimalib.instrument.RateIndex;
import org.fimalib.instrument.SwapConvention;
import org.fimalib.instrument.SwapRule;

/**
 * Reads reference rates and the conventions of swaps from the FiMaLib database.
 * They are read once and kept: create a new reader to see changes.
 */
public class SwapConventionReader {

    private final Connection connection;
    private final BondReader reader;
    private final Map<String, SwapConvention> conventions = new HashMap<>();

    /**
     * @param reader provides calendars and daycount conventions
     */
    public SwapConventionReader(Connection connection, BondReader reader) {
        this.connection = connection;
        this.reader = reader;
    }

    /**
     * Returns the conventions of swaps with all their rules over time.
     *
     * @param code the code in tblConventions, e.g. EUR_EURIBOR_6M
     * @return the convention, or null if there are no rules for swaps with this code
     * @throws SQLException if a rule is not supported or the database cannot be read
     */
    public SwapConvention readConvention(String code) throws SQLException {
        SwapConvention convention = conventions.get(code);
        if (convention != null) {
            return convention;
        }
        TreeMap<LocalDate, SwapRule> rules = new TreeMap<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT r.*, i.fldDescription, f.fldRateKind, f.fldTenor, f.fldDaycount, f.fldFixingDays,
                    f.fkCalendarID AS fldRateCalendar, u.fldISOCode
                FROM fimalib_static.tblConventions c
                JOIN fimalib_static.tblSwapRules r ON r.pkfkConventionID = c.pkConventionID
                JOIN fimalib_static.tblInstruments i ON i.pkInstrumentID = r.fkReferenceRateID
                JOIN fimalib_static.tblReferenceRates f ON f.pkfkInstrumentID = r.fkReferenceRateID
                LEFT JOIN fimalib_static.tblCurrencies u ON u.pkfkInstrumentID = f.fkCurrencyID
                WHERE c.fldConventionCode = ?""")) {
            statement.setString(1, code);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    rules.put(result.getObject("pkStartDate", LocalDate.class), rule(result));
                }
            }
        }
        if (rules.isEmpty()) {
            return null;
        }
        convention = new SwapConvention(code, rules);
        conventions.put(code, convention);
        return convention;
    }

    private SwapRule rule(ResultSet result) throws SQLException {
        String name = result.getString("fldDescription");
        String currency = result.getString("fldISOCode");
        String daycountCode = result.getString("fldDaycount");
        Long calendarId = result.getObject("fldRateCalendar", Long.class);
        if (currency == null || daycountCode == null || calendarId == null) {
            throw new SQLException("Reference rate " + name + " needs a currency, a daycount convention and a calendar");
        }
        Calendar calendar = reader.readCalendar(calendarId);
        DaycountConvention daycount = reader.readDaycount(daycountCode).forCalendar(calendar);
        RateIndex index;
        int tenorMonths = 0;
        switch (result.getString("fldRateKind")) {
            case "overnight" -> index = RateIndex.overnight(name, calendar, daycount);
            case "term" -> {
                Integer fixingDays = result.getObject("fldFixingDays", Integer.class);
                if (fixingDays == null) {
                    throw new SQLException("Reference rate " + name + " has no fixing days");
                }
                tenorMonths = months(name, result.getString("fldTenor"));
                index = RateIndex.term(name, fixingDays, calendar, daycount);
            }
            default -> throw new SQLException("Reference rate " + name + " is not supported in swaps");
        }
        Calendar swapCalendar = reader.readCalendar(result.getLong("fkCalendarID"));
        return new SwapRule(Currency.getInstance(currency), index, tenorMonths, result.getInt("fldSettlementDays"),
                swapCalendar, result.getInt("fldFixedFrequency"),
                reader.readDaycount(result.getString("fldFixedDaycount")).forCalendar(swapCalendar),
                result.getInt("fldFloatingFrequency"), businessDayRule(result.getString("fldBusinessDayRule")),
                result.getInt("fldPaymentLag"));
    }

    private static int months(String name, String tenor) throws SQLException {
        if (tenor == null || !tenor.matches("[1-9][0-9]?[MY]")) {
            throw new SQLException("Reference rate " + name + " has a term that is not supported: " + tenor);
        }
        int number = Integer.parseInt(tenor.substring(0, tenor.length() - 1));
        return tenor.endsWith("Y") ? 12 * number : number;
    }

    private static BusinessDayRule businessDayRule(String code) throws SQLException {
        return switch (code) {
            case "none" -> BusinessDayRule.NONE;
            case "following" -> BusinessDayRule.FOLLOWING;
            case "modifiedFollowing" -> BusinessDayRule.MODIFIED_FOLLOWING;
            case "preceding" -> BusinessDayRule.PRECEDING;
            default -> throw new SQLException("Unknown business day rule: " + code);
        };
    }
}
