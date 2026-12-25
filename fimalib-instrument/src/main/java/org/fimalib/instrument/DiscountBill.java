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
import java.time.temporal.ChronoUnit;
import java.util.Currency;
import java.util.List;
import org.fimalib.calc.cal.daycount.DaycountConvention;
import org.fimalib.calc.cal.daycount.DaycountException;

/**
 * This class implements a money market paper without coupons that is redeemed
 * at 100%, such as German Bubills and US Treasury bills.
 * 
 * There is no accrued interest, so clean and dirty prices are the same.
 * 
 * @author Peter Werno
 */
public class DiscountBill extends Bond {
    private static final double REDEMPTION = 100.0;

    private final Currency currency;
    private final LocalDate issueDate;
    private final LocalDate maturity;
    private final DaycountConvention daycountConvention;

    /**
     * Creates a new bill.
     * 
     * @param currency (Currency) the currency
     * @param issueDate (LocalDate) the issue date
     * @param maturity (LocalDate) the maturity date
     * @param daycountConvention (DaycountConvention) the daycount convention of
     * the discount rate and the money market yield, usually Act/360
     */
    public DiscountBill(Currency currency, LocalDate issueDate, LocalDate maturity, DaycountConvention daycountConvention) {
        if(!issueDate.isBefore(maturity)) throw new IllegalArgumentException("Issue date must be before maturity");

        this.currency = currency;
        this.issueDate = issueDate;
        this.maturity = maturity;
        this.daycountConvention = daycountConvention.forMaturity(maturity);
    }

    public Currency getCurrency() {
        return currency;
    }

    public LocalDate getIssueDate() {
        return issueDate;
    }

    public LocalDate getMaturity() {
        return maturity;
    }

    public DaycountConvention getDaycountConvention() {
        return daycountConvention;
    }

    @Override
    public List<CashFlow> getCashFlows(LocalDate settlementDate) {
        if(!settlementDate.isBefore(this.maturity)) return List.of();
        return List.of(new CashFlow(this.maturity, REDEMPTION, this.currency));
    }

    @Override
    public double getAccruedInterest(LocalDate settlementDate) throws BondException {
        checkSettlementDate(settlementDate);
        return 0.0;
    }

    /**
     * Returns the discount rate, i.e. the discount per year relative to the
     * redemption. US Treasury bills are quoted like this.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param price (double) the price per 100 nominal
     * @return the discount rate (double), e.g. 0.05 for 5%
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if the settlement date is invalid
     */
    public double getDiscountRate(LocalDate settlementDate, double price) throws DaycountException, BondException {
        checkSettlementDate(settlementDate);
        return (1.0 - price / REDEMPTION) / this.daycountConvention.getFraction(settlementDate, this.maturity);
    }

    /**
     * Returns the price for a given discount rate.
     * 
     * @param settlementDate (LocalDate) the settlement date
     * @param discountRate (double) the discount rate, e.g. 0.05 for 5%
     * @return the price per 100 nominal (double)
     * @throws DaycountException if the days cannot be calculated
     * @throws BondException if the settlement date is invalid
     */
    public double getPriceForDiscountRate(LocalDate settlementDate, double discountRate) throws DaycountException, BondException {
        checkSettlementDate(settlementDate);
        return REDEMPTION * (1.0 - discountRate * this.daycountConvention.getFraction(settlementDate, this.maturity));
    }

    @Override
    public double getYield(LocalDate settlementDate, double price, YieldMethod method) throws DaycountException, BondException {
        checkSettlementDate(settlementDate);
        if(!(price > 0.0) || Double.isInfinite(price)) throw new BondException("Invalid price: " + price);

        double growth = REDEMPTION / price;

        switch(method) {
            case MONEY_MARKET:
                return (growth - 1.0) / this.daycountConvention.getFraction(settlementDate, this.maturity);
            case BOND_EQUIVALENT:
                double years = getYears(settlementDate);
                if(years <= 0.5) return (growth - 1.0) / years;

                // (1 + y / 2) * (1 + (years - 1 / 2) * y) = growth
                double root = years * years - (2.0 * years - 1.0) * (1.0 - growth);
                if(root < 0.0) throw new BondException("No yield for price " + price);
                return 2.0 * (growth - 1.0) / (years + Math.sqrt(root));
            default:
                throw new BondException("Yield method " + method + " does not apply to bills");
        }
    }

    @Override
    public double getCleanPrice(LocalDate settlementDate, double yield, YieldMethod method) throws DaycountException, BondException {
        checkSettlementDate(settlementDate);
        double growth;

        switch(method) {
            case MONEY_MARKET:
                growth = 1.0 + yield * this.daycountConvention.getFraction(settlementDate, this.maturity);
                break;
            case BOND_EQUIVALENT:
                double years = getYears(settlementDate);
                growth = years <= 0.5 ? 1.0 + yield * years : (1.0 + yield / 2.0) * (1.0 + (years - 0.5) * yield);
                break;
            default:
                throw new BondException("Yield method " + method + " does not apply to bills");
        }

        if(!(growth > 0.0)) throw new BondException("Invalid yield: " + yield);
        return REDEMPTION / growth;
    }

    /**
     * Returns the time to maturity relative to the year that follows the
     * settlement date, which has 365 or 366 days.
     */
    private double getYears(LocalDate settlementDate) {
        return (double)ChronoUnit.DAYS.between(settlementDate, this.maturity)
                / ChronoUnit.DAYS.between(settlementDate, settlementDate.plusYears(1));
    }

    private void checkSettlementDate(LocalDate settlementDate) throws BondException {
        if(settlementDate.isBefore(this.issueDate)) throw new BondException("Settlement date is before the issue date");
        if(!settlementDate.isBefore(this.maturity)) throw new BondException("Settlement date must be before maturity");
    }
}
