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

/**
 * The formulas that markets use to calculate a yield from a price.
 * 
 * @author Peter Werno
 */
public enum YieldMethod {
    /**
     * Bonds: compounded with the coupon frequency until maturity (ICMA), e.g.
     * German government bonds.
     */
    COMPOUNDED("compounded"),

    /**
     * Bonds: like COMPOUNDED, but with simple interest once only the last
     * payment is left, e.g. US Treasury notes and bonds.
     */
    SIMPLE_LAST_PERIOD("simpleLastPeriod"),

    /**
     * Bonds: like COMPOUNDED, but with simple interest from settlement to the
     * next coupon date. The US Treasury calculates the price of notes and bonds
     * from the yield of the auction like this (31 CFR 356, appendix B).
     */
    SIMPLE_FIRST_PERIOD("simpleFirstPeriod"),

    /** Bills: simple interest on the price, e.g. German Bubills (Act/360). */
    MONEY_MARKET("moneyMarket"),

    /**
     * Bills: the investment rate of the US Treasury (31 CFR 356, appendix B),
     * which is comparable to the yield of a bond with semi-annual coupons.
     */
    BOND_EQUIVALENT("bondEquivalent");

    private final String code;

    YieldMethod(String code) {
        this.code = code;
    }

    /**
     * Returns the code of this method in the FiMaLib database.
     * 
     * @return the code (String)
     */
    public String getCode() {
        return code;
    }

    /**
     * Returns the method for a code of the FiMaLib database.
     * 
     * @param code (String) the code
     * @return the method (YieldMethod)
     */
    public static YieldMethod ofCode(String code) {
        for(YieldMethod method : values()) {
            if(method.code.equals(code)) return method;
        }

        throw new IllegalArgumentException("Unknown yield method: " + code);
    }
}
