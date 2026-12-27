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

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Currency;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.fimalib.calc.cal.Calendar;
import org.fimalib.calc.cal.CalendarBase;
import org.fimalib.calc.cal.GregorianCalendar;
import org.fimalib.calc.cal.HolidayRule;
import org.fimalib.calc.cal.HolidayRuleCron;
import org.fimalib.calc.cal.HolidayRuleDOW;
import org.fimalib.calc.cal.HolidayRuleEaster;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.instrument.Bond;
import org.fimalib.instrument.BondException;
import org.fimalib.instrument.DiscountBill;
import org.fimalib.instrument.FixedRateBond;
import org.fimalib.instrument.InflationLinkedBond;
import org.fimalib.instrument.MarketConvention;
import org.fimalib.instrument.MarketRule;
import org.fimalib.instrument.YieldMethod;

/**
 * Reads bonds and their market conventions from the FiMaLib database, so that
 * the database decides which formulas are used. Calendars and conventions are
 * read once and kept: create a new reader to see changes.
 *
 * A bond can be described by several sources, therefore each bond is identified
 * by the numbers of the instrument and of the source.
 */
public class BondReader {

    private final Connection connection;
    private final Map<Long, Calendar> calendars = new HashMap<>();
    private final Map<String, DaycountConvention> daycounts = new HashMap<>();
    private final Map<Long, TreeMap<LocalDate, MarketRule>> rules = new HashMap<>();

    public BondReader(Connection connection) {
        this.connection = connection;
    }

    /**
     * Returns the market convention of a bond with all its rules over time.
     * Settlement days and calendar of the bond itself take precedence.
     *
     * @throws BondException if the bond is unknown or has no convention
     */
    public MarketConvention readConvention(long instrumentId, long sourceId) throws SQLException, BondException {
        try (PreparedStatement statement = prepare("""
                SELECT c.pkConventionID, c.fldConventionCode, b.fldSettlementDays, b.fkSettlementCalendarID
                FROM fimalib_static.tblBonds b
                JOIN fimalib_static.tblConventions c ON c.pkConventionID = b.fkConventionID
                WHERE b.pkfkInstrumentID = ? AND b.pkfkDataSourceID = ?""", instrumentId, sourceId);
                ResultSet result = statement.executeQuery()) {
            if (!result.next()) {
                throw new BondException("Bond " + instrumentId + " of source " + sourceId + " has no convention");
            }
            Integer days = result.getObject("fldSettlementDays", Integer.class);
            Long calendarId = result.getObject("fkSettlementCalendarID", Long.class);
            Map<LocalDate, MarketRule> adapted = new TreeMap<>(readRules(result.getLong("pkConventionID")));
            if (days != null || calendarId != null) {
                Calendar calendar = calendarId == null ? null : readCalendar(calendarId);
                adapted.replaceAll((start, rule) -> new MarketRule(days == null ? rule.getSettlementDays() : days,
                        calendar == null ? rule.getSettlementCalendar() : calendar, rule.getYieldMethod(),
                        rule.getAuctionYieldMethod(), rule.getDaycountConvention(), rule.getFrequency()));
            }
            return new MarketConvention(result.getString("fldConventionCode"), adapted);
        }
    }

    /**
     * Returns a bond with fixed coupons, an inflation linked bond or a bill. If daycount convention or
     * frequency are empty, the convention at the start of interest provides them.
     * Daycount conventions that count business days use the payment calendar of
     * the leg, or the settlement calendar if they come from the convention.
     *
     * @throws BondException if the bond is unknown or its terms are not supported
     */
    public Bond readBond(long instrumentId, long sourceId) throws SQLException, BondException {
        String name = "Bond " + instrumentId + " of source " + sourceId;
        try (PreparedStatement statement = prepare("""
                SELECT l.*, p.fldRateKind, p.fldRate, p.fldIndexBase, p.fldIndexLag, c.fldISOCode, count(*) OVER () AS fldPeriods,
                    (SELECT count(*) FROM fimalib_static.tblExerciseRights x WHERE x.fkInstrumentID = l.pkfkInstrumentID
                        AND x.fkDataSourceID = l.pkfkDataSourceID) AS fldRights
                FROM fimalib_static.tblLegs l
                JOIN fimalib_static.tblBonds b USING (pkfkInstrumentID, pkfkDataSourceID)
                JOIN fimalib_static.tblCurrencies c ON c.pkfkInstrumentID = l.fkCurrencyID
                JOIN fimalib_static.tblLegPeriods p ON p.pkfkInstrumentID = l.pkfkInstrumentID
                    AND p.pkfkDataSourceID = l.pkfkDataSourceID AND p.pkfkLegNumber = l.pkLegNumber
                WHERE l.pkfkInstrumentID = ? AND l.pkfkDataSourceID = ?""", instrumentId, sourceId);
                ResultSet result = statement.executeQuery()) {
            if (!result.next()) {
                throw new BondException(name + " is unknown");
            }
            String kind = result.getString("fldRateKind");
            if (result.getInt("fldPeriods") > 1 || result.getInt("fldRights") > 0
                    || !kind.equals("fixed") && !kind.equals("zero") && !kind.equals("inflation")) {
                throw new BondException(name + " is not supported: only fixed or inflation linked coupons without exercise rights");
            }
            LocalDate start = result.getObject("fldInterestStart", LocalDate.class);
            LocalDate end = result.getObject("fldEndDate", LocalDate.class);
            if (end == null) {
                throw new BondException(name + " is not supported: perpetual");
            }
            String daycountCode = result.getString("fldDaycount");
            Integer frequency = result.getObject("fldFrequency", Integer.class);
            MarketRule terms = daycountCode == null || frequency == null
                    ? readConvention(instrumentId, sourceId).getRule(start) : null;
            DaycountConvention daycount = daycountCode == null ? terms.getDaycountConvention()
                    : readDaycount(daycountCode);
            Long calendarId = result.getObject("fkPaymentCalendarID", Long.class);
            if (calendarId != null) {
                daycount = daycount.forCalendar(readCalendar(calendarId));
            }
            if (frequency == null) {
                frequency = terms.getFrequency();
            }
            Currency currency = Currency.getInstance(result.getString("fldISOCode"));
            if (frequency == 0) {
                if (!kind.equals("zero")) {
                    throw new BondException(name + " has a coupon, but no payments");
                }
                return new DiscountBill(currency, start, end, daycount);
            }
            BigDecimal rate = result.getBigDecimal("fldRate");
            if (rate == null && !kind.equals("zero")) {
                throw new BondException(name + " has no coupon rate");
            }
            FixedRateBond bond = new FixedRateBond(currency, start, result.getObject("fldFirstPayment", LocalDate.class),
                    result.getObject("fldLastRegularPayment", LocalDate.class), end,
                    rate == null ? 0 : rate.doubleValue(), frequency, daycount, result.getBoolean("fldEndOfMonth"));
            return kind.equals("inflation") ? linkToIndex(bond, name, result) : bond;
        }
    }

    /** Only this needs schema 1.14.0, so that other bonds can still be read from older installations. */
    private InflationLinkedBond linkToIndex(FixedRateBond bond, String name, ResultSet leg)
            throws SQLException, BondException {
        BigDecimal base = leg.getBigDecimal("fldIndexBase");
        Integer lag = leg.getObject("fldIndexLag", Integer.class);
        if (base == null || lag == null) {
            throw new BondException(name + " has no base index or no lag of the index");
        }
        try (PreparedStatement statement = prepare("""
                SELECT count(*), min(fldIndexed AND fldAmount = 100 AND fldPrice = 100), min(fldMinimumPrice)
                FROM fimalib_static.tblLegNotionals
                WHERE pkfkInstrumentID = ? AND pkfkDataSourceID = ? AND pkfkLegNumber = ?""",
                leg.getLong("pkfkInstrumentID"), leg.getLong("pkfkDataSourceID"), leg.getInt("pkLegNumber"));
                ResultSet redemption = statement.executeQuery()) {
            redemption.next();
            if (redemption.getInt(1) != 1 || !redemption.getBoolean(2)) {
                throw new BondException(name + " is not supported: only one indexed redemption at 100");
            }
            return new InflationLinkedBond(bond, base.doubleValue(), lag, redemption.getDouble(3));
        }
    }

    private Map<LocalDate, MarketRule> readRules(long conventionId) throws SQLException {
        TreeMap<LocalDate, MarketRule> known = rules.get(conventionId);
        if (known != null) {
            return known;
        }
        known = new TreeMap<>();
        try (PreparedStatement statement = prepare(
                "SELECT * FROM fimalib_static.tblConventionRules WHERE pkfkConventionID = ?", conventionId);
                ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                Calendar calendar = readCalendar(result.getLong("fkSettlementCalendarID"));
                YieldMethod yieldMethod = YieldMethod.ofCode(result.getString("fldYieldMethod"));
                String auctionCode = result.getString("fldAuctionYieldMethod");
                known.put(result.getObject("pkStartDate", LocalDate.class),
                        new MarketRule(result.getInt("fldSettlementDays"), calendar,
                                yieldMethod, auctionCode == null ? yieldMethod : YieldMethod.ofCode(auctionCode),
                                readDaycount(result.getString("fldDaycount")).forCalendar(calendar),
                                result.getInt("fldFrequency")));
            }
        }
        rules.put(conventionId, known);
        return known;
    }

    /**
     * Returns a daycount convention.
     *
     * @param code the code in tblCodeValues, e.g. ACT_365
     * @throws SQLException if the convention is unknown or the database cannot be read
     */
    public DaycountConvention readDaycount(String code) throws SQLException {
        DaycountConvention daycount = daycounts.get(code);
        if (daycount == null) {
            try (PreparedStatement statement = prepare("SELECT min(fldClassName) FROM fimalib_static.tblCodeValues "
                    + "WHERE pkCodeList = 'daycount' AND pkCode = ?", code);
                    ResultSet result = statement.executeQuery()) {
                result.next();
                String className = result.getString(1);
                if (className == null) {
                    throw new SQLException("Unknown daycount convention: " + code);
                }
                daycount = Class.forName(className).asSubclass(DaycountConvention.class)
                        .getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException | ClassCastException e) {
                throw new SQLException("Daycount convention " + code + " cannot be used", e);
            }
            daycounts.put(code, daycount);
        }
        return daycount;
    }

    Calendar readCalendar(long calendarId) throws SQLException {
        Calendar calendar = calendars.get(calendarId);
        if (calendar != null) {
            return calendar;
        }
        CalendarBase base = new GregorianCalendar();
        try (PreparedStatement statement = prepare(
                "SELECT fldWeekendDays FROM fimalib_static.tblCalendars WHERE pkCalendarID = ?", calendarId);
                ResultSet result = statement.executeQuery()) {
            result.next();
            for (int day : numbers(result.getString(1))) {
                base.setWeekend(day, true);
            }
        }
        Set<LocalDate> businessDays = new HashSet<>();
        Set<LocalDate> holidays = new HashSet<>();
        try (PreparedStatement statement = prepare("SELECT pkDate, fldBusinessDay "
                + "FROM fimalib_static.tblCalendarExceptions WHERE pkfkCalendarID = ?", calendarId);
                ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                (result.getBoolean(2) ? businessDays : holidays).add(result.getObject(1, LocalDate.class));
            }
        }
        calendar = new Calendar(base) {
            @Override
            public boolean isHoliday(LocalDate date) {
                return holidays.contains(date) || !businessDays.contains(date) && super.isHoliday(date);
            }

            @Override
            public boolean isWeekend(LocalDate date) {
                return !businessDays.contains(date) && super.isWeekend(date);
            }
        };
        try (PreparedStatement statement = prepare(
                "SELECT * FROM fimalib_static.tblHolidayRules WHERE fkCalendarID = ?", calendarId);
                ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                calendar.addRule(holidayRule(result));
            }
        }
        calendars.put(calendarId, calendar);
        return calendar;
    }

    /** A rule that is not understood is an error, a missing holiday would give wrong dates. */
    private static HolidayRule holidayRule(ResultSet result) throws SQLException {
        String name = "Holiday rule " + result.getLong("pkHolidayRuleID");
        if (!result.getString("fldChronology").equals("gregorian") || result.getString("fldYears") != null
                || !result.getString("fldObservation").equals("none")
                || result.getInt("fldOffsetBusinessDays") != 0) {
            throw new SQLException(name + " uses a feature that is not supported yet");
        }
        int[] months = numbers(result.getString("fldMonths"));
        Integer weekday = result.getObject("fldWeekday", Integer.class);
        int offset = result.getInt("fldOffset");
        HolidayRule rule;
        switch (result.getString("fldRuleKind")) {
            case "cron" -> {
                if (offset != 0) {
                    throw new SQLException(name + " uses a feature that is not supported yet");
                }
                rule = new HolidayRuleCron(numbers(result.getString("fldDaysOfMonth")), months,
                        weekday == null ? null : new int[] {weekday});
            }
            case "easter" -> rule = new HolidayRuleEaster(offset);
            case "dayOfWeek" -> {
                if (weekday == null || months == null || months.length != 1) {
                    throw new SQLException(name + " needs a weekday and one month");
                }
                rule = new HolidayRuleDOW(weekday, result.getInt("fldCountInMonth"), months[0], offset);
            }
            default -> throw new SQLException(name + " has a kind that is not supported yet");
        }
        rule.setDescription(result.getString("fldDescription"));
        rule.setStartDate(result.getObject("fldStartDate", LocalDate.class));
        rule.setEndDate(result.getObject("fldEndDate", LocalDate.class));
        return rule;
    }

    /** Returns the numbers of a list such as 6,7 or null if it is empty. */
    private static int[] numbers(String list) {
        return list == null || list.isBlank() ? null
                : Arrays.stream(list.split(",")).map(String::trim).mapToInt(Integer::parseInt).toArray();
    }

    private PreparedStatement prepare(String sql, Object... parameters) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        for (int i = 0; i < parameters.length; i++) {
            statement.setObject(i + 1, parameters[i]);
        }
        return statement;
    }
}
