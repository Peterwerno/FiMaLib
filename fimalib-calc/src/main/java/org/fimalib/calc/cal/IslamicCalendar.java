/*
 * Copyright (C) 2025 peter.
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
package org.fimalib.calc.cal;

import java.time.LocalDate;
import java.time.chrono.HijrahDate;
import java.time.temporal.ChronoField;

/**
 * This class implements the islamic calendar (Umm al-Qura variant as provided
 * by java.time.chrono.HijrahDate).
 *
 * @author Peter Werno
 */
public class IslamicCalendar extends GregorianCalendar {
    private static final String[] MONTH_NAMES = {
        "al-Muḥarram", "Ṣafar", "Rabīʿ al-ʾAwwal", "Rabīʿ ath-Thānī", "Jumādā al-ʾŪlā", "Jumādā ath-Thāniyah", "Rajab", "Shaʿbān", "Ramaḍān", "Shawwāl", "Ḏū al-Qaʿdah", "Ḏū al-Ḥijjah"
    };

    // Starts with Monday, as in all calendars
    private static final String[] WEEKDAY_NAMES = {
        "al-Ithnayn", "ath-Thulāthāʾ", "al-ʾArbiʿāʾ", "al-Khamīs", "al-Jumʿah", "as-Sabt", "al-Ahad"
    };

    @Override
    public int getYear(LocalDate date) {
        return HijrahDate.from(date).get(ChronoField.YEAR);
    }

    @Override
    public int getMonth(LocalDate date) {
        return HijrahDate.from(date).get(ChronoField.MONTH_OF_YEAR);
    }

    @Override
    public int getDayOfMonth(LocalDate date) {
        return HijrahDate.from(date).get(ChronoField.DAY_OF_MONTH);
    }

    @Override
    public String[] getMonthNames() {
        return MONTH_NAMES.clone();
    }

    @Override
    public String[] getWeekdayNames() {
        return WEEKDAY_NAMES.clone();
    }
}
