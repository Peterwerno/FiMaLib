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

/**
 * Defines how a date is moved if it is not a business day.
 * 
 * @author Peter Werno
 */
public enum BusinessDayRule {
    /** The date is not moved */
    NONE {
        @Override
        public LocalDate adjust(LocalDate date, Calendar calendar) {
            return date;
        }
    },

    /** The next business day */
    FOLLOWING {
        @Override
        public LocalDate adjust(LocalDate date, Calendar calendar) {
            return calendar.isHolidayOrWeekend(date) ? calendar.calcBusinessDayOffset(date, 1) : date;
        }
    },

    /** The next business day, or the previous one if the next is in another month */
    MODIFIED_FOLLOWING {
        @Override
        public LocalDate adjust(LocalDate date, Calendar calendar) {
            LocalDate next = FOLLOWING.adjust(date, calendar);
            return next.getMonth() == date.getMonth() ? next : PRECEDING.adjust(date, calendar);
        }
    },

    /** The previous business day */
    PRECEDING {
        @Override
        public LocalDate adjust(LocalDate date, Calendar calendar) {
            return calendar.isHolidayOrWeekend(date) ? calendar.calcBusinessDayOffset(date, -1) : date;
        }
    };

    /**
     * Moves a date to a business day.
     * 
     * @param date (LocalDate) the date
     * @param calendar (Calendar) the calendar, not used by NONE
     * @return the date (LocalDate), unchanged if it is a business day
     */
    public abstract LocalDate adjust(LocalDate date, Calendar calendar);
}
