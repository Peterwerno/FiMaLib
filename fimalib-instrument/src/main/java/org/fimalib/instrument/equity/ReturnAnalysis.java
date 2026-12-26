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
package org.fimalib.instrument.equity;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Calculates volatility, correlation, beta and alpha from historical prices.
 * The prices should be adjusted for splits and dividends before, see
 * PriceHistory.adjust. Two histories are compared on their common dates only.
 * 
 * @author Peter Werno
 */
public final class ReturnAnalysis {
    /** Variance of returns below which prices count as unchanged, because only rounding is left */
    private static final double MIN_VARIANCE = 1e-20;

    /**
     * @param value (double) the result
     * @param observations (int) the number of returns it was calculated from
     */
    public record Estimate(double value, int observations) {
    }

    /**
     * The regression of the returns of a share on those of the market.
     * 
     * @param beta (double) change of the share for a change of the market by 1
     * @param alpha (double) return per year that the market does not explain
     * @param rSquared (double) share of the variance that the market explains
     * @param betaError (double) standard error of beta
     * @param alphaError (double) standard error of alpha per year
     * @param observations (int) the number of returns
     */
    public record MarketModel(double beta, double alpha, double rSquared, double betaError, double alphaError,
            int observations) {
    }

    private final ReturnPeriod period;
    private final double periodsPerYear;
    private final LocalDate end;

    /**
     * @param period (ReturnPeriod) daily, weekly or monthly returns
     * @param periodsPerYear (double) the number of periods in a year, e.g. 252
     * @param end (LocalDate) the last day of the time that is analysed. A week or
     * month that is not over on this day is left out.
     */
    public ReturnAnalysis(ReturnPeriod period, double periodsPerYear, LocalDate end) {
        if (!(periodsPerYear > 0) || Double.isInfinite(periodsPerYear)) {
            throw new IllegalArgumentException("Invalid number of periods per year: " + periodsPerYear);
        }
        this.period = period;
        this.periodsPerYear = periodsPerYear;
        this.end = end;
    }

    public ReturnAnalysis(ReturnPeriod period, LocalDate end) {
        this(period, period.getPeriodsPerYear(), end);
    }

    /**
     * Returns the volatility per year: the standard deviation of the logarithmic
     * returns (with n - 1) times the square root of the periods per year.
     */
    public Estimate getVolatility(PriceHistory prices) {
        double[] returns = logarithmic(this.select(prices));
        requireReturns(returns.length, 2);

        return new Estimate(Math.sqrt(products(returns, returns) / (returns.length - 1) * this.periodsPerYear),
                returns.length);
    }

    /**
     * Returns the correlation of the logarithmic returns.
     */
    public Estimate getCorrelation(PriceHistory first, PriceHistory second) {
        double[] a = logarithmic(this.select(first.onDatesOf(second)));
        double[] b = logarithmic(this.select(second.onDatesOf(first)));
        requireReturns(a.length, 3);
        double squaresA = products(a, a);
        double squaresB = products(b, b);
        requireChanges(squaresA, squaresB, a.length);

        double correlation = products(a, b) / Math.sqrt(squaresA * squaresB);
        return new Estimate(Math.max(-1, Math.min(1, correlation)), a.length);
    }

    /**
     * Returns beta and alpha of a share (Jensen's alpha), calculated from simple
     * returns above the risk free rate. Alpha is multiplied by the periods per
     * year, without compounding.
     * 
     * @param riskFreeRate (ToDoubleFunction) the rate per year for the period
     * that starts on a date, as simple interest with Act/365
     */
    public MarketModel getMarketModel(PriceHistory share, PriceHistory market, ToDoubleFunction<LocalDate> riskFreeRate) {
        double[] y = excess(this.select(share.onDatesOf(market)), riskFreeRate);
        double[] x = excess(this.select(market.onDatesOf(share)), riskFreeRate);
        int count = x.length;
        requireReturns(count, 3);
        double squaresX = products(x, x);
        double squaresY = products(y, y);
        requireChanges(squaresX, squaresY, count);

        double beta = products(x, y) / squaresX;
        double meanX = mean(x);
        double alpha = mean(y) - beta * meanX;
        double unexplained = 0;
        for (int i = 0; i < count; i++) {
            double residual = y[i] - alpha - beta * x[i];
            unexplained += residual * residual;
        }
        double variance = unexplained / (count - 2);

        return new MarketModel(beta, alpha * this.periodsPerYear, 1 - unexplained / squaresY,
                Math.sqrt(variance / squaresX),
                Math.sqrt(variance * (1.0 / count + meanX * meanX / squaresX)) * this.periodsPerYear, count);
    }

    private PriceHistory select(PriceHistory prices) {
        return prices.atEndOf(this.period, this.end);
    }

    private static double[] logarithmic(PriceHistory history) {
        double[] prices = history.getPrices().values().stream().mapToDouble(Double::doubleValue).toArray();
        double[] returns = new double[Math.max(0, prices.length - 1)];
        for (int i = 0; i < returns.length; i++) returns[i] = Math.log(prices[i + 1] / prices[i]);

        return returns;
    }

    private static double[] excess(PriceHistory history, ToDoubleFunction<LocalDate> riskFreeRate) {
        List<LocalDate> dates = new ArrayList<>(history.getPrices().keySet());
        List<Double> prices = new ArrayList<>(history.getPrices().values());
        double[] returns = new double[Math.max(0, prices.size() - 1)];
        for (int i = 0; i < returns.length; i++) {
            double interest = riskFreeRate.applyAsDouble(dates.get(i))
                    * ChronoUnit.DAYS.between(dates.get(i), dates.get(i + 1)) / 365;
            returns[i] = prices.get(i + 1) / prices.get(i) - 1 - interest;
        }

        return returns;
    }

    private static double mean(double[] values) {
        return Arrays.stream(values).average().orElseThrow();
    }

    /** Sum of the products of the differences from the means. */
    private static double products(double[] a, double[] b) {
        double meanA = mean(a);
        double meanB = mean(b);
        double sum = 0;
        for (int i = 0; i < a.length; i++) sum += (a[i] - meanA) * (b[i] - meanB);

        return sum;
    }

    private static void requireReturns(int count, int minimum) {
        if (count < minimum) {
            throw new IllegalArgumentException("At least " + minimum + " returns are needed, but there are only " + count);
        }
    }

    private static void requireChanges(double squaresA, double squaresB, int count) {
        if (Math.min(squaresA, squaresB) <= MIN_VARIANCE * count) {
            throw new IllegalArgumentException("The returns of one of the instruments never change");
        }
    }
}
