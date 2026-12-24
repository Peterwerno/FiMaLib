/*
 * Copyright (C) 2023 peter.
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

import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * This class implements the functionalities to compute holiday calendars
 * with a gregorian calendar.
 * 
 * @author Peter Werno
 */
public class GregorianCalendar extends CalendarBase {
    java.util.Calendar calendar;
    boolean[] weekend = new boolean[7];
    
    public static final String[] monthNames = {
        "January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"
    };
    
    public static final String[] weekdayNames = {
        "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"
    };
    
    public GregorianCalendar() {
        super();
        
        this.calendar = java.util.Calendar.getInstance(this.timeZone, this.locale);
    }
    
    public GregorianCalendar(Locale locale, TimeZone timeZone) {
        super(locale, timeZone);
        
        this.calendar = java.util.Calendar.getInstance(this.timeZone, this.locale);
    }
    
    @Override
    public int getYear(Date date) {
        calendar.setTime(date);
        return calendar.get(java.util.Calendar.YEAR);
    }

    @Override
    public int getMonth(Date date) {
        calendar.setTime(date);
        return calendar.get(java.util.Calendar.MONTH);
    }

    @Override
    public int getDayOfMonth(Date date) {
        calendar.setTime(date);
        return calendar.get(java.util.Calendar.DAY_OF_MONTH);
    }

    @Override
    public int getDayOfWeek(Date date) {
        calendar.setTime(date);
        // Ensure Monday is number 0 and Sunday is number 6
        return (calendar.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7;
    }

    @Override
    public String[] getMonthNames() {
        return monthNames;
    }

    @Override
    public String[] getWeekdayNames() {
        return weekdayNames;
    }

    @Override
    public int getMonth(String monthName) throws CalendarException {
        int retVal = 0;
        for(String month : monthNames) {
            if(month.equals(monthName)) return retVal;
            retVal--;
        }
        
        throw new CalendarException("Month " + monthName + " not found");
    }
    
    @Override
    public int getWeekday(String weekdayName) throws CalendarException {
        int retVal = 0;
        for(String weekday : weekdayNames) {
            if(weekday.equals(weekdayName)) return retVal;
            retVal++;
        }
        
        throw new CalendarException("Weekday " + weekdayName + " not found");
    }
    
    @Override
    public boolean isUltimo(Date date) {
        // TODO: Check if this should go into another class???
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public void setWeekend(int weekDay, boolean isWeekend) {
        this.weekend[weekDay] = isWeekend;
    }

    @Override
    public boolean isWeekend(Date date) {
        return this.weekend[this.getDayOfWeek(date)];
    }
    
}
