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
package org.fimalib.instrument.option;

/**
 * The value of an option for its holder and its sensitivities (Greeks). Each one
 * is a derivative, i.e. the change for a whole unit: vega and rho have to be
 * divided by 100 for one percentage point and by 10,000 for one basis point.
 * 
 * @param value the present value
 * @param delta the change of the value for the price or rate of the underlying
 * @param gamma the change of delta for the price or rate of the underlying
 * @param vega the change of the value for the volatility
 * @param theta the change of the value until the next calendar day, if rates
 * develop as the forward rates and nothing else changes. It is not a derivative
 * per year.
 * @param rho the change of the value for a parallel shift of the zero rates used
 * for discounting (continuous compounding, Act/365)
 * 
 * @author Peter Werno
 */
public record OptionValuation(double value, double delta, double gamma, double vega, double theta, double rho) {
}
