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
import java.util.Collection;
import java.util.HashSet;

/**
 * This class can be used as a container to calculate dates based on a holiday
 * calendar. The class requires a calendar object which defines the calendar 
 * that should be used (Gregorian, Julian, etc.) and then a set of rules can be
 * added.
 * 
 * @author peter
 */
public class Calendar {
    CalendarBase calendar;
    Collection<HolidayRule> rules;
    
    public Calendar(CalendarBase calendar) {
        this.rules = new HashSet<>();
        this.calendar = calendar;
    }
    
    public Calendar(CalendarBase calendar, Collection<HolidayRule> rules) {
        this.calendar = calendar;
        this.rules = rules;
    }
    
    public void addRule(HolidayRule rule) {
        this.rules.add(rule);
    }
    
    public void removeRule(HolidayRule rule) {
        this.rules.remove(rule);
    }
    
    public boolean isHoliday(LocalDate date) {
        for(HolidayRule rule : rules) {
            if(rule.isHoliday(date, this.calendar))
                return true;
        }
        
        return false;
    }
    
    public boolean isWeekend(LocalDate date) {
        return this.calendar.isWeekend(date);
    }
    
    public boolean isHolidayOrWeekend(LocalDate date) {
        if(this.isWeekend(date)) return true;
        return this.isHoliday(date);
    }
    
    /**
     * Moves a date by a number of business days.
     *
     * @param date (LocalDate) the date
     * @param offset (int) the number of business days (- before, + after)
     * @return the resulting date (LocalDate), the unchanged date for offset 0
     */
    public LocalDate calcBusinessDayOffset(LocalDate date, int offset) {
        int step = offset < 0 ? -1 : 1;
        int remaining = Math.abs(offset);
        LocalDate result = date;

        while(remaining > 0) {
            result = result.plusDays(step);
            if(!isHolidayOrWeekend(result)) remaining--;
        }

        return result;
    }

    /**
     * Counts the business days from startDate (included) to endDate (excluded).
     *
     * @param startDate (LocalDate) the start date
     * @param endDate (LocalDate) the end date
     * @return the number of business days (int), negative if startDate is after
     * endDate
     */
    public int calcBusinessDays(LocalDate startDate, LocalDate endDate) {
        if(startDate.isAfter(endDate)) return -calcBusinessDays(endDate, startDate);

        int businessDays = 0;

        for(LocalDate date = startDate; date.isBefore(endDate); date = date.plusDays(1)) {
            if(!this.isHolidayOrWeekend(date)) businessDays++;
        }

        return businessDays;
    }
}
