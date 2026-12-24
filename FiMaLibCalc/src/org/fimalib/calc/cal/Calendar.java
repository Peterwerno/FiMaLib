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

import java.util.Collection;
import java.util.Date;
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
    
    public boolean isHoliday(Date date) {
        for(HolidayRule rule : rules) {
            if(rule.isHoliday(date, this.calendar))
                return true;
        }
        
        return false;
    }
    
    public boolean isWeekend(Date date) {
        return this.calendar.isWeekend(date);
    }
    
    public boolean isHolidayOrWeekend(Date date) {
        if(this.isWeekend(date)) return true;
        return this.isHoliday(date);
    }
    
    public Date calcBusinessDayOffset(Date date, int offset) {
        java.util.Calendar cal = java.util.Calendar.getInstance(this.calendar.timeZone, this.calendar.locale);
        int step = 1;
        
        cal.setTime(date);
        
        if(offset < 0) { 
            step = -1;
            offset = -offset;
        }
        
        while(offset > 0) {
            cal.add(java.util.Calendar.DAY_OF_YEAR, step);
            if(!isHolidayOrWeekend(cal.getTime())) {
                offset--;
            }
        }
        
        return cal.getTime();
    }
    
    public int calcBusinessDays(Date startDate, Date endDate) {
        if(startDate.after(endDate)) return -calcBusinessDays(endDate, startDate);
        
        int businessDays = 0;
        
        java.util.Calendar cal = java.util.Calendar.getInstance(this.calendar.timeZone, this.calendar.locale);
        cal.setTime(startDate);
        
        while(cal.getTime().before(endDate)) {
            if(!this.isHolidayOrWeekend(cal.getTime())) businessDays++;
            cal.add(java.util.Calendar.DAY_OF_YEAR, 1);
        }
        
        return businessDays;
    }
    
    public static void main(String[] args) throws Exception {
        // Test this
        GregorianCalendar gc = new GregorianCalendar();
        gc.setWeekend(gc.getWeekday("Saturday"), true);
        gc.setWeekend(gc.getWeekday("Sunday"), true);
        
        Calendar hc = new Calendar(gc);
        HolidayRule rule = new HolidayRuleEaster(1);    // Easter Monday
        hc.addRule(rule);
        hc.addRule(new HolidayRuleCron(25, java.util.Calendar.DECEMBER)); // Xmas
        hc.addRule(new HolidayRuleCron(26, java.util.Calendar.DECEMBER)); // Boxing Day
        
        // Test just one random day
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(2025, java.util.Calendar.NOVEMBER, 12, 0, 0, 0);
        System.out.println("Date: " + cal.getTime());
        
        System.out.println("Date + 5b: " + hc.calcBusinessDayOffset(cal.getTime(), 5));
        
        // Test easter:
        cal.set(2025, java.util.Calendar.APRIL, 18, 0, 0, 0);
        System.out.println("Good Friday 2025: " + cal.getTime());
        System.out.println("Good Friday 2025 + 2b: " + hc.calcBusinessDayOffset(cal.getTime(), 2));
        
        // Test calcBusinessDays:
        System.out.println("Easter 2025: " + gc.getEaster(2025));
        System.out.println("Easter 2026: " + gc.getEaster(2026));
        System.out.println("Number of Business Days between Easter 2025 and Easter 2026: " + hc.calcBusinessDays(gc.getEaster(2025), gc.getEaster(2026)));
    }
}
