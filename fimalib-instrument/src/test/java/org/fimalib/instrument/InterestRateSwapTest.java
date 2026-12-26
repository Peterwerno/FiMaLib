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
import org.fimalib.calc.cal.GregorianCalendar;
import org.fimalib.calc.cal.HolidayRuleCron;
import org.fimalib.calc.cal.HolidayRuleEaster;
import org.fimalib.calc.cal.daycount.D30E_360_ISMA;
import org.fimalib.calc.cal.daycount.D30_360_ISDA;
import org.fimalib.calc.cal.daycount.DAct_360;
import org.fimalib.calc.cal.daycount.DAct_365;
import org.fimalib.calc.cal.daycount.DAct_Act_ICMA;
import org.fimalib.instrument.curve.Compounding;
import org.fimalib.instrument.curve.CubicSplinesInterpolator;
import org.fimalib.instrument.curve.CurveInterpolator;
import org.fimalib.instrument.curve.LinearCurveInterpolatorExtrapolator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests swaps, FRAs and floating rate notes with separate curves for discounting
 * and forward rates. The reference values were calculated with QuantLib 1.44.1,
 * using the same invented quotes and the same interpolation.
 * 
 * @author Peter Werno
 */
public class InterestRateSwapTest {
    private static final Currency EUR = Currency.getInstance("EUR");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);
    private static final LocalDate SPOT = LocalDate.of(2026, 12, 28);
    private static final Calendar TARGET = target();
    private static final RateIndex ESTR = RateIndex.overnight("ESTR", TARGET, new DAct_360());
    private static final RateIndex EURIBOR = RateIndex.term("Euribor 6M", 2, TARGET, new DAct_360());

    private ZeroCurve discountCurve;
    private ZeroCurve forwardCurve;
    private RateMarket market;

    private static Calendar target() {
        GregorianCalendar base = new GregorianCalendar();
        base.setWeekend(6, true);
        base.setWeekend(7, true);
        Calendar calendar = new Calendar(base);
        for(int[] day : new int[][] {{1, 1}, {1, 5}, {25, 12}, {26, 12}}) calendar.addRule(new HolidayRuleCron(day[0], day[1]));
        calendar.addRule(new HolidayRuleEaster(-2));
        calendar.addRule(new HolidayRuleEaster(1));
        return calendar;
    }

    private static CurveInterpolator linear() {
        return new LinearCurveInterpolatorExtrapolator(new DAct_365(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT);
    }

    private static CurveInterpolator splines() {
        return new CubicSplinesInterpolator(new DAct_365(), LinearCurveInterpolatorExtrapolator.EXTRAPOLATE_CONSTANT);
    }

    private static InterestRateSwap ois(LocalDate start, LocalDate end, double rate) {
        PaymentSchedule schedule = new PaymentSchedule(start, end, 1, TARGET, BusinessDayRule.MODIFIED_FOLLOWING, true, false, 1);
        return new InterestRateSwap(new FixedLeg(EUR, 1e7, rate, schedule, new DAct_360()), new FloatingLeg(EUR, 1e7, ESTR, 0.0, schedule));
    }

    private static InterestRateSwap swap(LocalDate start, LocalDate end, double rate, double spread) {
        return new InterestRateSwap(
                new FixedLeg(EUR, 1e7, rate, new PaymentSchedule(start, end, 1, TARGET, BusinessDayRule.MODIFIED_FOLLOWING), new D30_360_ISDA()),
                new FloatingLeg(EUR, 1e7, EURIBOR, spread, new PaymentSchedule(start, end, 2, TARGET, BusinessDayRule.MODIFIED_FOLLOWING)));
    }

    private static List<InterestRateSwap> oisQuotes() {
        return List.of(ois(SPOT, SPOT.plusMonths(1), 0.0193), ois(SPOT, SPOT.plusMonths(6), 0.0196), ois(SPOT, SPOT.plusYears(1), 0.0201),
                ois(SPOT, SPOT.plusYears(2), 0.0212), ois(SPOT, SPOT.plusYears(5), 0.0238), ois(SPOT, SPOT.plusYears(10), 0.0269));
    }

    private static List<InterestRateSwap> swapQuotes() {
        return List.of(swap(SPOT, SPOT.plusYears(2), 0.0229, 0.0), swap(SPOT, SPOT.plusYears(5), 0.0254, 0.0), swap(SPOT, SPOT.plusYears(10), 0.0282, 0.0));
    }

    private static ZeroCurve buildDiscountCurve(CurveInterpolator interpolator) throws Exception {
        SwapCurveBootstrapper bootstrapper = new SwapCurveBootstrapper(ESTR, TODAY, null, interpolator, new DAct_365(), Compounding.CONTINUOUS);
        for(InterestRateSwap swap : oisQuotes()) bootstrapper.addSwap(swap);
        return bootstrapper.build();
    }

    private static ZeroCurve buildForwardCurve(ZeroCurve discountCurve, CurveInterpolator interpolator) throws Exception {
        SwapCurveBootstrapper bootstrapper = new SwapCurveBootstrapper(EURIBOR, TODAY, discountCurve, interpolator, new DAct_365(), Compounding.CONTINUOUS)
                .addRate(SPOT, LocalDate.of(2027, 6, 28), 0.0213)
                .addRate(LocalDate.of(2027, 6, 28), LocalDate.of(2027, 12, 28), 0.0218);
        for(InterestRateSwap swap : swapQuotes()) bootstrapper.addSwap(swap);
        return bootstrapper.build();
    }

    @BeforeEach
    public void createMarket() throws Exception {
        this.discountCurve = buildDiscountCurve(linear());
        this.forwardCurve = buildForwardCurve(this.discountCurve, linear());
        this.market = new RateMarket(this.discountCurve).setForwardCurve(ESTR, this.discountCurve).setForwardCurve(EURIBOR, this.forwardCurve);
    }

    @Test
    public void testCurvesLikeQuantLib() throws Exception {
        String[] dates = {"2027-06-28", "2027-12-28", "2028-12-28", "2030-06-28", "2031-12-29", "2036-12-29"};
        double[] discount = {0.989923164166488, 0.9797654004194186, 0.9580240701969933, 0.9236660936860138, 0.8868798210826362, 0.7613048059779705};
        double[] forward = {0.9890553141198436, 0.9782150608866279, 0.955413383468852, 0.9194832620253007, 0.8814233534950437, 0.7548118427622};

        for(int i=0; i<dates.length; i++) {
            assertEquals(discount[i], this.discountCurve.getDiscountFactor(LocalDate.parse(dates[i])), 1e-10, dates[i]);
            assertEquals(forward[i], this.forwardCurve.getDiscountFactor(LocalDate.parse(dates[i])), 1e-10, dates[i]);
        }
    }

    @Test
    public void testQuotedSwapsAreWorthNothing() throws Exception {
        for(CurveInterpolator[] interpolators : new CurveInterpolator[][] {{linear(), linear()}, {splines(), splines()}}) {
            ZeroCurve discount = buildDiscountCurve(interpolators[0]);
            RateMarket fitted = new RateMarket(discount).setForwardCurve(ESTR, discount)
                    .setForwardCurve(EURIBOR, buildForwardCurve(discount, interpolators[1]));

            for(InterestRateSwap swap : oisQuotes()) assertEquals(0.0, swap.getPresentValue(fitted), 1e-4);
            for(InterestRateSwap swap : swapQuotes()) {
                assertEquals(0.0, swap.getPresentValue(fitted), 1e-4);
                assertEquals(((FixedLeg)swap.getPayLeg()).getRate(), swap.getParRate(fitted), 1e-11);
            }
        }
    }

    /**
     * A swap from 2024 whose current Euribor is already fixed.
     */
    @Test
    public void testRunningSwapLikeQuantLib() throws Exception {
        InterestRateSwap swap = swap(LocalDate.of(2024, 3, 15), LocalDate.of(2033, 3, 15), 0.025, 0.001);
        assertEquals("No fixing of Euribor 6M for 2026-09-11", assertThrows(ValuationException.class, () -> swap.getPresentValue(this.market)).getMessage());

        this.market.addFixing(EURIBOR, LocalDate.of(2026, 9, 11), 0.0207);
        assertEquals(-13638.693178681191, swap.getPresentValue(this.market), 0.01);
        assertEquals(0.02479009273868205, swap.getParRate(this.market), 1e-9);
        assertEquals(6497.485171807486, swap.getPayLeg().getAnnuity(this.market) / 1e4, 1e-5);

        InterestRateSwap receiver = new InterestRateSwap(swap.getReceiveLeg(), swap.getPayLeg());
        assertEquals(-swap.getPresentValue(this.market), receiver.getPresentValue(this.market), 1e-9);
        assertEquals(swap.getParRate(this.market), receiver.getParRate(this.market), 1e-15);
    }

    /**
     * An overnight index swap whose first period has already started.
     */
    @Test
    public void testRunningOisLikeQuantLib() throws Exception {
        InterestRateSwap swap = ois(LocalDate.of(2026, 12, 7), LocalDate.of(2028, 12, 7), 0.0205);
        int count = 0;
        for(LocalDate date = LocalDate.of(2026, 12, 7); date.isBefore(TODAY); date = TARGET.calcBusinessDayOffset(date, 1)) {
            this.market.addFixing(ESTR, date, 0.0193 + 0.00001 * (count++ % 3));
        }

        assertEquals(11602.774483398534, swap.getPresentValue(this.market), 0.01);
        assertEquals(0.02108904660661457, swap.getParRate(this.market), 1e-9);
    }

    @Test
    public void testForwardRateAgreementLikeQuantLib() throws Exception {
        ForwardRateAgreement fra = new ForwardRateAgreement(EUR, 1e7, EURIBOR, LocalDate.of(2027, 9, 28), LocalDate.of(2028, 3, 28), 0.02);

        assertEquals(11300.395367688445, fra.getPresentValue(this.market), 0.01);
        assertEquals(0.022295203491991038, fra.getParRate(this.market), 1e-9);

        // It is paid at the start of the period
        ForwardRateAgreement started = new ForwardRateAgreement(EUR, 1e7, EURIBOR, TODAY, TODAY.plusMonths(6), 0.02);
        assertEquals(0.0, started.getPresentValue(this.market));
    }

    @Test
    public void testFloatingRateNoteLikeQuantLib() throws Exception {
        PaymentSchedule schedule = new PaymentSchedule(LocalDate.of(2024, 3, 15), LocalDate.of(2033, 3, 15), 2, TARGET, BusinessDayRule.MODIFIED_FOLLOWING);
        FloatingRateNote note = new FloatingRateNote(EUR, EURIBOR, 0.001, schedule);
        this.market.addFixing(EURIBOR, LocalDate.of(2026, 9, 11), 0.0207);

        assertEquals(98.91939241447969, note.getCleanPrice(SPOT, this.market, 0.004), 1e-8);
        assertEquals(99.54628130336857, note.getDirtyPrice(SPOT, this.market, 0.004), 1e-8);
        assertEquals(0.6268888888888888, note.getAccruedInterest(SPOT, this.market), 1e-12);
        assertEquals(0.004, note.getZSpread(SPOT, this.market, 98.91939241447969), 1e-10);
    }

    /**
     * Without margin and spread, a note is worth 100 at the start of a period if
     * interest is projected and discounted with the same curve.
     */
    @Test
    public void testFloatingRateNoteWorth100() throws Exception {
        PaymentSchedule schedule = new PaymentSchedule(SPOT, SPOT.plusYears(4), 4, TARGET, BusinessDayRule.MODIFIED_FOLLOWING);
        FloatingRateNote note = new FloatingRateNote(EUR, ESTR, 0.0, schedule);

        assertEquals(100.0, note.getCleanPrice(SPOT, this.market, 0.0), 1e-10);

        // Within the first period, the accrued interest is compounded until settlement
        LocalDate settlement = LocalDate.of(2027, 2, 10);
        double growth = this.discountCurve.getDiscountFactor(SPOT) / this.discountCurve.getDiscountFactor(settlement);
        assertEquals(100.0 * (growth - 1.0), note.getAccruedInterest(settlement, this.market), 1e-10);
        assertEquals(100.0, note.getCleanPrice(settlement, this.market, 0.0), 1e-10);

        assertEquals(0.0, note.getAccruedInterest(SPOT, this.market));
        assertThrows(ValuationException.class, () -> note.getCleanPrice(TODAY, this.market, 0.0));
        assertThrows(ValuationException.class, () -> note.getCleanPrice(schedule.getEnd(), this.market, 0.0));
    }

    /**
     * On the fixing date itself, the fixing is used as soon as it is known.
     */
    @Test
    public void testFixingOnValuationDate() throws Exception {
        LocalDate end = LocalDate.of(2027, 6, 28);
        assertEquals(TODAY, EURIBOR.getFixingDate(SPOT));
        assertEquals(0.0213, this.market.getRate(EURIBOR, SPOT, end), 1e-11);

        this.market.addFixing(EURIBOR, TODAY, 0.0215);
        assertEquals(0.0215, this.market.getRate(EURIBOR, SPOT, end));
    }

    /**
     * The fixing of a Friday applies for three days, also if the valuation date
     * is on this weekend.
     */
    @Test
    public void testOvernightRateOnWeekend() throws Exception {
        LocalDate friday = LocalDate.of(2027, 1, 15);
        LocalDate monday = friday.plusDays(3);
        ZeroCurve curve = new ZeroCurve(new ArrayList<>(List.of(new TermRate(0.05, friday.plusDays(1), friday.plusYears(1)))),
                friday.plusDays(1), linear(), new DAct_365(), Compounding.CONTINUOUS);
        RateMarket weekend = new RateMarket(curve).setForwardCurve(ESTR, curve).addFixing(ESTR, friday, 0.02);

        assertEquals(0.02, weekend.getRate(ESTR, friday, monday), 1e-14);

        double growth = (1.0 + 0.02 * 3 / 360) * curve.getDiscountFactor(monday) / curve.getDiscountFactor(monday.plusDays(7));
        assertEquals((growth - 1.0) * 360 / 10, weekend.getRate(ESTR, friday, monday.plusDays(7)), 1e-14);
    }

    @Test
    public void testBasisSwap() throws Exception {
        PaymentSchedule schedule = new PaymentSchedule(SPOT, SPOT.plusYears(5), 2, TARGET, BusinessDayRule.MODIFIED_FOLLOWING);
        FloatingLeg estr = new FloatingLeg(EUR, 1e6, ESTR, 0.0, schedule);
        InterestRateSwap swap = new InterestRateSwap(estr, new FloatingLeg(EUR, 1e6, EURIBOR, 0.0, schedule));

        // Euribor is quoted above €STR, so that the receiver would pay a spread
        double value = swap.getPresentValue(this.market);
        assertTrue(value > 0.0);

        FloatingLeg withSpread = new FloatingLeg(EUR, 1e6, ESTR, value / estr.getAnnuity(this.market), schedule);
        assertEquals(0.0, new InterestRateSwap(withSpread, swap.getReceiveLeg()).getPresentValue(this.market), 1e-8);
        assertThrows(ValuationException.class, () -> swap.getParRate(this.market));
    }

    @Test
    public void testMissingAndWrongCurves() throws Exception {
        RateMarket incomplete = new RateMarket(this.discountCurve);
        InterestRateSwap swap = swapQuotes().get(0);
        assertEquals("No forward curve for Euribor 6M", assertThrows(ValuationException.class, () -> swap.getPresentValue(incomplete)).getMessage());

        ZeroCurve later = this.forwardCurve.getForwardCurve(TODAY.plusDays(1));
        assertThrows(IllegalArgumentException.class, () -> incomplete.setForwardCurve(EURIBOR, later));

        SwapCurveBootstrapper bootstrapper = new SwapCurveBootstrapper(EURIBOR, TODAY, this.discountCurve, linear(), new DAct_365(), Compounding.CONTINUOUS);
        assertThrows(IllegalArgumentException.class, () -> bootstrapper.addSwap(oisQuotes().get(0)));
        bootstrapper.addSwap(swap);
        assertThrows(IllegalArgumentException.class, () -> bootstrapper.addSwap(swap));
        assertThrows(IllegalArgumentException.class, () -> bootstrapper.addSwap(swap(TODAY.minusDays(5), TODAY.plusYears(3), 0.02, 0.0)));
    }

    @Test
    public void testForwardRates() throws Exception {
        LocalDate start = TODAY.plusYears(5);
        LocalDate end = TODAY.plusYears(6);
        double ratio = this.discountCurve.getDiscountFactor(start) / this.discountCurve.getDiscountFactor(end);

        assertEquals((ratio - 1.0) * 360 / 366, this.discountCurve.getForwardRate(start, end, new DAct_360()), 1e-14);
        assertEquals(Math.log(ratio) * 365 / 366, this.discountCurve.getForwardRate(start, end, Compounding.CONTINUOUS), 1e-14);
        assertThrows(Exception.class, () -> this.discountCurve.getForwardRate(end, start, Compounding.CONTINUOUS));

        // From today, a forward rate is the zero rate
        assertEquals(this.discountCurve.interpolateRate(end).getRate(), this.discountCurve.getForwardRate(TODAY, end, Compounding.CONTINUOUS), 1e-14);
    }

    @Test
    public void testForwardCurve() throws Exception {
        LocalDate start = TODAY.plusYears(2);
        LocalDate middle = TODAY.plusYears(5);
        LocalDate end = TODAY.plusYears(8);
        ZeroCurve forward = this.discountCurve.getForwardCurve(start);

        assertEquals(start, forward.getTradeDate());
        assertEquals(1.0, forward.getDiscountFactor(start));
        assertEquals(this.discountCurve.getDiscountFactor(end) / this.discountCurve.getDiscountFactor(start), forward.getDiscountFactor(end), 1e-14);
        assertEquals(this.discountCurve.getForwardRate(middle, end, Compounding.ANNUAL), forward.getForwardRate(middle, end, Compounding.ANNUAL), 1e-13);

        // A bond bought forward costs its value then
        FixedRateBond bond = new FixedRateBond(EUR, TODAY, end, 0.03, 1, new DAct_Act_ICMA());
        assertEquals(bond.getDirtyPrice(start, this.discountCurve, 0.0), bond.getDirtyPrice(start, forward, 0.0), 1e-11);
    }

    @Test
    public void testSchedule() {
        // The first period is short. 2027-05-01 is a Saturday and a holiday
        PaymentSchedule schedule = new PaymentSchedule(LocalDate.of(2026, 9, 15), LocalDate.of(2027, 5, 1), 4, TARGET, BusinessDayRule.FOLLOWING);
        assertEquals(List.of(
                new InterestPeriod(LocalDate.of(2026, 9, 15), LocalDate.of(2026, 11, 2), LocalDate.of(2026, 8, 1), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 2)),
                new InterestPeriod(LocalDate.of(2026, 11, 2), LocalDate.of(2027, 2, 1), LocalDate.of(2026, 11, 1), LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 1)),
                new InterestPeriod(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 5, 3), LocalDate.of(2027, 2, 1), LocalDate.of(2027, 5, 1), LocalDate.of(2027, 5, 3))),
                schedule.getPeriods());

        PaymentSchedule modified = new PaymentSchedule(LocalDate.of(2026, 10, 31), LocalDate.of(2027, 10, 31), 1, TARGET, BusinessDayRule.MODIFIED_FOLLOWING, false, false, 2);
        InterestPeriod period = modified.getPeriods().get(0);
        assertEquals(LocalDate.of(2026, 10, 31), period.start());
        assertEquals(LocalDate.of(2027, 10, 31), period.end());
        assertEquals(LocalDate.of(2027, 11, 2), period.paymentDate());

        PaymentSchedule monthEnd = new PaymentSchedule(LocalDate.of(2026, 8, 31), LocalDate.of(2027, 2, 28), 4, null, BusinessDayRule.NONE, true, true, 0);
        assertEquals(LocalDate.of(2026, 11, 30), monthEnd.getPeriods().get(0).end());

        assertThrows(IllegalArgumentException.class, () -> new PaymentSchedule(TODAY, SPOT, 1, null, BusinessDayRule.FOLLOWING));
        assertThrows(IllegalArgumentException.class, () -> new PaymentSchedule(TODAY, SPOT, 5, TARGET, BusinessDayRule.NONE));
    }

    /**
     * Regular fixed interest with Act/Act ICMA does not depend on the days.
     */
    @Test
    public void testFixedLegWithIcma() throws Exception {
        PaymentSchedule schedule = new PaymentSchedule(SPOT, SPOT.plusYears(2), 2, null, BusinessDayRule.NONE);
        for(CashFlow cashFlow : new FixedLeg(EUR, 1000.0, 0.03, schedule, new DAct_Act_ICMA()).getCashFlows(this.market)) {
            assertEquals(15.0, cashFlow.getCashFlow(), 1e-12);
        }
        assertEquals(4, new FixedLeg(EUR, 1000.0, 0.03, schedule, new D30E_360_ISMA()).getCashFlows(this.market).size());
    }
}
