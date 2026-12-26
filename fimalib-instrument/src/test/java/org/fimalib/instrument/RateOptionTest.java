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
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import org.fimalib.calc.cal.Calendar;
import org.fimalib.calc.cal.daycount.D30_360_ISDA;
import org.fimalib.calc.cal.daycount.DAct_360;
import org.fimalib.calc.cal.daycount.DAct_365;
import org.fimalib.instrument.curve.Compounding;
import org.fimalib.instrument.curve.LinearCurveInterpolatorExtrapolator;
import org.fimalib.instrument.option.OptionType;
import org.fimalib.instrument.option.OptionValuation;
import org.fimalib.instrument.option.Volatility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests caps, floors and swaptions. The reference values were calculated with
 * QuantLib 1.44.1 and the same invented curves. Theta is the difference of its
 * values on two days, rho and the vega of caps are differences for small shifts.
 * 
 * @author Peter Werno
 */
public class RateOptionTest {
    private static final Currency EUR = Currency.getInstance("EUR");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);
    private static final Calendar TARGET = InterestRateSwapTest.target();
    private static final RateIndex ESTR = RateIndex.overnight("ESTR", TARGET, new DAct_360());
    private static final RateIndex EURIBOR = RateIndex.term("Euribor 6M", 2, TARGET, new DAct_360());
    private static final SwapRule RULE = new SwapRule(EUR, EURIBOR, 6, 2, TARGET, 1, new D30_360_ISDA(), 2, BusinessDayRule.MODIFIED_FOLLOWING, 0);

    private RateMarket market;

    private static ZeroCurve curve(double shift, double... rates) throws Exception {
        String[] dates = {"2027-06-28", "2028-12-28", "2031-12-29", "2036-12-29", "2041-12-30"};
        ArrayList<TermRate> pillars = new ArrayList<>();
        for(int i=0; i<dates.length; i++) pillars.add(new TermRate(rates[i] + shift, TODAY, LocalDate.parse(dates[i])));
        return new ZeroCurve(pillars, TODAY, new LinearCurveInterpolatorExtrapolator(new DAct_365(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT),
                new DAct_365(), Compounding.CONTINUOUS);
    }

    private static RateMarket market(double discountShift) throws Exception {
        return new RateMarket(curve(discountShift, 0.0200, 0.0212, 0.0238, 0.0270, 0.0285))
                .setForwardCurve(EURIBOR, curve(0.0, 0.0215, 0.0228, 0.0255, 0.0283, 0.0296))
                .addFixing(EURIBOR, LocalDate.of(2026, 9, 11), 0.0307);
    }

    @BeforeEach
    public void createMarket() throws Exception {
        this.market = market(0.0);
    }

    private static CapFloor capFloor(OptionType type, String start, String end, double strike) {
        return RULE.createCapFloor(type, LocalDate.parse(start), LocalDate.parse(end), strike, 1e7);
    }

    private static Swaption swaption(boolean payer, String end, double strike) {
        return new Swaption(RULE.createSwap(LocalDate.of(2027, 12, 28), LocalDate.parse(end), strike, 0.0, 1e7, payer), LocalDate.of(2027, 12, 23));
    }

    private void assertCapFloor(double value, double vega, double theta, double rho, CapFloor option, Volatility volatility) throws Exception {
        OptionValuation actual = option.getValue(this.market, volatility);
        assertEquals(value, actual.value(), 1e-4);
        assertEquals(vega, actual.vega(), 1e-6 * vega);
        assertEquals(theta, actual.theta(), 1e-4);
        assertEquals(rho, actual.rho(), 1e-2);
        assertEquals(volatility.value(), option.getImpliedVolatility(this.market, value, volatility).value(), 1e-9);
    }

    @Test
    public void testCapsAndFloorsLikeQuantLib() throws Exception {
        assertCapFloor(113997.04616081691, 619127.93869, -78.00467107447912, -444957.4850092,
                capFloor(OptionType.CALL, "2027-06-28", "2031-12-28", 0.03), Volatility.lognormal(0.25));
        assertCapFloor(94956.28379696228, 22537976.95, -111.91396362154046, -307589.9636082,
                capFloor(OptionType.PUT, "2027-06-28", "2031-12-28", 0.02), Volatility.normal(0.0075));
        assertCapFloor(139590.11097301057, 1339072.07439, -100.33218835250591, -533290.7973658,
                capFloor(OptionType.CALL, "2027-06-28", "2031-12-28", 0.03), Volatility.shiftedLognormal(0.14, 0.03));
        // The first period has been fixed at 3.07%
        assertCapFloor(179788.61311103837, 19495109.81, -117.70390315115219, -478132.9602702,
                capFloor(OptionType.CALL, "2026-09-15", "2031-03-15", 0.025), Volatility.normal(0.0075));
    }

    @Test
    public void testSwaptionsLikeQuantLib() throws Exception {
        double[][] expected = {
            {87136.55760445907, 16408149.341362584, 17048243.189631924, -177.50345080222178},
            {217443.1851784003, -26555744.701361086, 483850.05882511474, -173.795726245502},
            {518356.8399615579, 61523543.890391536, 1689927.6317911204, -319.0357864408288}};
        Swaption[] options = {swaption(true, "2032-12-28", 0.03), swaption(false, "2032-12-28", 0.03), swaption(true, "2037-12-28", 0.025)};
        Volatility[] volatilities = {Volatility.normal(0.0078), Volatility.lognormal(0.28), Volatility.shiftedLognormal(0.15, 0.03)};

        for(int i=0; i<options.length; i++) {
            OptionValuation actual = options[i].getValue(this.market, volatilities[i]);
            assertEquals(expected[i][0], actual.value(), 1e-4);
            assertEquals(expected[i][1], actual.delta(), 0.1);
            assertEquals(expected[i][2], actual.vega(), 0.1);
            assertEquals(expected[i][3], actual.theta(), 1e-4);
            assertEquals(volatilities[i].value(), options[i].getImpliedVolatility(this.market, expected[i][0], volatilities[i]).value(), 1e-9);
        }
    }

    /** A cap minus a floor is a swap, and a payer minus a receiver swaption is a forward swap. */
    @Test
    public void testParity() throws Exception {
        Volatility volatility = Volatility.normal(0.008);
        CapFloor cap = capFloor(OptionType.CALL, "2027-06-28", "2031-12-28", 0.026);
        double difference = cap.getValue(this.market, volatility).value()
                - capFloor(OptionType.PUT, "2027-06-28", "2031-12-28", 0.026).getValue(this.market, volatility).value();
        assertEquals(cap.getLeg().getPresentValue(this.market) - 0.026 * cap.getLeg().getAnnuity(this.market), difference, 1e-6);

        Swaption payer = swaption(true, "2032-12-28", 0.026);
        assertEquals(payer.getSwap().getPresentValue(this.market),
                payer.getValue(this.market, volatility).value() - swaption(false, "2032-12-28", 0.026).getValue(this.market, volatility).value(), 1e-6);
    }

    /** Delta and gamma are derivatives for the forward rate, rho for the discount curve. */
    @Test
    public void testDerivatives() throws Exception {
        Volatility volatility = Volatility.normal(0.008);
        double step = 1e-5;

        // In the Bachelier model, a lower strike is the same as higher forward rates
        double up = capFloor(OptionType.CALL, "2027-06-28", "2031-12-28", 0.03 - step).getValue(this.market, volatility).value();
        double down = capFloor(OptionType.CALL, "2027-06-28", "2031-12-28", 0.03 + step).getValue(this.market, volatility).value();
        OptionValuation cap = capFloor(OptionType.CALL, "2027-06-28", "2031-12-28", 0.03).getValue(this.market, volatility);
        assertEquals((up - down) / (2.0 * step), cap.delta(), cap.delta() * 1e-6);
        assertEquals((up - 2.0 * cap.value() + down) / (step * step), cap.gamma(), cap.gamma() * 1e-4);

        Swaption option = swaption(true, "2032-12-28", 0.03);
        OptionValuation swaption = option.getValue(this.market, volatility);
        double unchanged = swaption.value() / ((FixedLeg)option.getSwap().getPayLeg()).getAnnuity(this.market);
        double annuityUp = option.getSwap().getPayLeg().getAnnuity(market(step));
        double annuityDown = option.getSwap().getPayLeg().getAnnuity(market(-step));
        assertEquals(unchanged * (annuityUp - annuityDown) / (2.0 * step), swaption.rho(), Math.abs(swaption.rho()) * 1e-6);
    }

    @Test
    public void testExpiryAndFixedPeriods() throws Exception {
        LocalDate start = LocalDate.of(2026, 12, 28);
        Volatility volatility = Volatility.lognormal(0.2);
        InterestRateSwap swap = RULE.createSwap(start, LocalDate.of(2031, 12, 28), 0.02, 0.0, 1e7, true);

        // On the day of the expiry, the option is worth its swap
        assertEquals(swap.getPresentValue(this.market), new Swaption(swap, TODAY).getValue(this.market, volatility).value(), 1e-6);
        assertThrows(ValuationException.class, () -> new Swaption(swap, TODAY.minusDays(1)).getValue(this.market, volatility));

        // Only the fixed period is left
        CapFloor fixed = capFloor(OptionType.CALL, "2026-09-15", "2027-03-15", 0.025);
        OptionValuation valuation = fixed.getValue(this.market, volatility);
        assertEquals(1e7 * 0.0057 * 181 / 360 * this.market.getDiscountCurve().getDiscountFactor(LocalDate.of(2027, 3, 15)), valuation.value(), 1e-6);
        assertEquals(0.0, valuation.delta());
        assertEquals(0.0, valuation.vega());
        assertEquals(0.0, capFloor(OptionType.CALL, "2024-03-15", "2026-03-15", 0.025).getValue(this.market, volatility).value());
    }

    @Test
    public void testInvalidInput() throws Exception {
        LocalDate start = LocalDate.of(2027, 12, 28);
        LocalDate end = LocalDate.of(2032, 12, 28);
        PaymentSchedule schedule = new PaymentSchedule(start, end, 1, TARGET, BusinessDayRule.MODIFIED_FOLLOWING);

        assertThrows(IllegalArgumentException.class, () -> new CapFloor(OptionType.CALL, new FloatingLeg(EUR, 1e7, ESTR, 0.0, schedule), 0.03));
        assertThrows(IllegalArgumentException.class, () -> new CapFloor(OptionType.CALL, new FloatingLeg(EUR, 1e7, EURIBOR, 0.001, schedule), 0.03));
        assertThrows(IllegalArgumentException.class, () -> new Swaption(RULE.createSwap(start, end, 0.03, 0.001, 1e7, true), TODAY));
        assertThrows(IllegalArgumentException.class, () -> new Swaption(RULE.createSwap(start, end, 0.03, 0.0, 1e7, true), start.plusDays(1)));
        assertThrows(IllegalArgumentException.class, () -> new Volatility(Volatility.Model.BACHELIER, 0.01, 0.03));

        // A negative strike needs a shift or the Bachelier model
        CapFloor floor = capFloor(OptionType.PUT, "2027-06-28", "2031-12-28", -0.005);
        String message = assertThrows(ValuationException.class, () -> floor.getValue(this.market, Volatility.lognormal(0.2))).getMessage();
        assertTrue(message.contains("Use a greater shift or a normal volatility"), message);
        assertTrue(floor.getValue(this.market, Volatility.shiftedLognormal(0.2, 0.03)).value() > 0.0);
        assertTrue(floor.getValue(this.market, Volatility.normal(0.008)).value() > 0.0);
    }
}
