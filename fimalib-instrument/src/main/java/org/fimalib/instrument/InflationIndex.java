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
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.TreeMap;

/**
 * A price index for inflation linked bonds, with one level per month.
 * 
 * Conventions:
 * - The reference index of the first day of a month is the level of an earlier
 *   month, e.g. of the third month before. Between two such days it is
 *   interpolated by days. This rule is used by Germany, the USA, France, Italy
 *   and others.
 * - Reference index and index ratio are rounded to 5 decimals, but not if they
 *   depend on future levels.
 * - A change of the base year does not change index ratios. The former index is
 *   used as long as the new one has no level for a day. Both need a level for
 *   one common month.
 * - Future levels grow with a constant rate per year after the last known month.
 *   There is no seasonal pattern.
 * 
 * Objects of this class cannot be changed.
 * 
 * @author Peter Werno
 */
public final class InflationIndex {
    private static final double ROUNDING = 1e5;

    private final TreeMap<YearMonth, Double> levels;
    private final InflationIndex former;
    /** One point of this index in points of the former one */
    private final double formerFactor;
    /** Converts base indices of the newest base year into those of this index */
    private final double baseFactor;
    private final Double inflation;

    /**
     * @param levels (Map) the levels by their month
     */
    public InflationIndex(Map<YearMonth, Double> levels) {
        this(levels, null);
    }

    /**
     * @param levels (Map) the levels by their month
     * @param former (InflationIndex) the same index with the base year used
     * before, or null. Its last month must have a level with both base years
     */
    public InflationIndex(Map<YearMonth, Double> levels, InflationIndex former) {
        this(check(levels), former, former == null ? 1.0 : factor(levels, former), 1.0, null);
    }

    private InflationIndex(TreeMap<YearMonth, Double> levels, InflationIndex former, double formerFactor, double baseFactor, Double inflation) {
        this.levels = levels;
        this.former = former;
        this.formerFactor = formerFactor;
        this.baseFactor = baseFactor;
        this.inflation = inflation;
    }

    private static TreeMap<YearMonth, Double> check(Map<YearMonth, Double> levels) {
        if(levels.isEmpty()) throw new IllegalArgumentException("The index has no levels");
        for(double level : levels.values()) {
            if(!(level > 0.0) || Double.isInfinite(level)) throw new IllegalArgumentException("Invalid index level: " + level);
        }

        return new TreeMap<>(levels);
    }

    private static double factor(Map<YearMonth, Double> levels, InflationIndex former) {
        YearMonth month = former.getLastMonth();
        Double level = levels.get(month);
        if(level == null) throw new IllegalArgumentException("The new index has no level for " + month + ", the last month of the former one");

        return former.levels.get(month) / level;
    }

    /**
     * Returns the last month with a known level.
     * 
     * @return the month (YearMonth)
     */
    public YearMonth getLastMonth() {
        return this.levels.lastKey();
    }

    /**
     * Returns the index as it was known when the level of a month was the last
     * one.
     * 
     * @param month (YearMonth) the last month to keep
     * @return the index (InflationIndex)
     */
    public InflationIndex until(YearMonth month) {
        if(!month.isBefore(getLastMonth())) return this;
        // The new base year was not needed yet. Base indices remain those of this index.
        if((this.former != null) && !month.isAfter(this.former.getLastMonth())) {
            InflationIndex known = this.former.until(month);
            return new InflationIndex(known.levels, known.former, known.formerFactor, this.baseFactor * this.formerFactor * known.baseFactor, null);
        }

        TreeMap<YearMonth, Double> known = new TreeMap<>(this.levels.headMap(month, true));
        if(known.isEmpty()) throw new IllegalArgumentException("The index has no level until " + month);

        return new InflationIndex(known, this.former, this.formerFactor, this.baseFactor, null);
    }

    /**
     * Returns the index with future levels.
     * 
     * @param rate (double) the inflation per year after the last known month,
     * e.g. 0.02 for 2%
     * @return the index (InflationIndex)
     */
    public InflationIndex withInflation(double rate) {
        if(!(rate > -1.0) || Double.isInfinite(rate)) throw new IllegalArgumentException("Invalid inflation rate: " + rate);

        return new InflationIndex(this.levels, this.former, this.formerFactor, this.baseFactor, rate);
    }

    /**
     * Returns the reference index of a day, with the base year used on this day.
     * 
     * @param date (LocalDate) the day
     * @param lag (int) the number of months between the level and the first day
     * of the month for which it is used, e.g. 3
     * @return the reference index (double)
     * @throws BondException if a level is missing
     */
    public double getReferenceIndex(LocalDate date, int lag) throws BondException {
        if(isFormer(date, lag)) return this.former.getReferenceIndex(date, lag);

        double index = interpolate(date, lag);
        return isKnown(date, lag) ? round(index) : index;
    }

    /**
     * Returns the index ratio of a day, i.e. the factor for amounts of an
     * inflation linked bond.
     * 
     * @param date (LocalDate) the day
     * @param lag (int) see getReferenceIndex
     * @param baseIndex (double) the reference index at the start of the bond,
     * converted to the base year of this index. A converted value should not be
     * rounded, because it has to be converted back for earlier days.
     * @return the index ratio (double)
     * @throws BondException if a level is missing
     */
    public double getIndexRatio(LocalDate date, int lag, double baseIndex) throws BondException {
        double base = baseIndex * this.baseFactor;
        if(isFormer(date, lag)) return this.former.getIndexRatio(date, lag, base * this.formerFactor);

        double ratio = getReferenceIndex(date, lag) / round(base);
        return isKnown(date, lag) ? round(ratio) : ratio;
    }

    private boolean isFormer(LocalDate date, int lag) {
        return (this.former != null) && getMonth(date, lag).isBefore(this.levels.firstKey());
    }

    /**
     * Returns the month whose level applies to the first day of the month of a
     * date.
     */
    private static YearMonth getMonth(LocalDate date, int lag) {
        if(lag < 1) throw new IllegalArgumentException("The lag must be at least one month: " + lag);
        return YearMonth.from(date).minusMonths(lag);
    }

    private boolean isKnown(LocalDate date, int lag) {
        YearMonth month = getMonth(date, lag);
        return !(date.getDayOfMonth() == 1 ? month : month.plusMonths(1)).isAfter(getLastMonth());
    }

    private double interpolate(LocalDate date, int lag) throws BondException {
        YearMonth month = getMonth(date, lag);
        double level = getLevel(month);
        if(date.getDayOfMonth() == 1) return level;

        return level + (date.getDayOfMonth() - 1.0) / date.lengthOfMonth() * (getLevel(month.plusMonths(1)) - level);
    }

    private double getLevel(YearMonth month) throws BondException {
        Double level = this.levels.get(month);
        if(level != null) return level;

        YearMonth last = getLastMonth();
        if((this.inflation == null) || month.isBefore(last)) throw new BondException("The price index has no level for " + month);

        long months = last.until(month, ChronoUnit.MONTHS);
        return this.levels.get(last) * Math.pow(1.0 + this.inflation, months / 12.0);
    }

    private static double round(double value) {
        return Math.round(value * ROUNDING) / ROUNDING;
    }
}
