package net.finmath.marketdata.model.cds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.time.Period;
import net.finmath.time.Schedule;
import net.finmath.time.businessdaycalendar.BusinessdayCalendar;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarAny;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarExcludingTARGETHolidays;

/**
 * Standard single-name CDS examples from issue #72 and the ISDA roll FAQ.
 *
 * @author Christian Fries
 */
public class CDSScheduleGeneratorTest {

	private static final BusinessdayCalendar CALENDAR = new BusinessdayCalendarExcludingTARGETHolidays();

	@Test
	public void maturityRollsOnMarchAndSeptemberTwentieth() {
		final LocalDate march = LocalDate.of(2016, 3, 20);
		final LocalDate september = LocalDate.of(2016, 9, 20);
		assertEquals(LocalDate.of(2015, 9, 20), CDSScheduleGenerator.getPreviousRollDate(march.minusDays(1)));
		assertEquals(march, CDSScheduleGenerator.getPreviousRollDate(september.minusDays(1)));
		assertEquals(LocalDate.of(2020, 12, 20), CDSScheduleGenerator.getMaturityDate(march.minusDays(1), "5Y"));
		assertEquals(LocalDate.of(2021, 6, 20), CDSScheduleGenerator.getMaturityDate(september.minusDays(1), "5Y"));
		for(final LocalDate roll : new LocalDate[] { march, september }) {
			assertEquals(roll, CDSScheduleGenerator.getPreviousRollDate(roll));
			assertEquals(roll.plusMonths(3), CDSScheduleGenerator.getFirstImmDateAfterRoll(roll));
			assertEquals(roll.plusMonths(3).plusYears(5), CDSScheduleGenerator.getMaturityDate(roll, "5Y"));
			assertEquals(roll.plusMonths(3).plusYears(5), CDSScheduleGenerator.getMaturityDate(roll.plusDays(1), "5Y"));
		}
	}

	@Test
	public void shortTenorsFollowTheSameRoll() {
		final LocalDate trade = LocalDate.of(2016, 6, 20);
		assertEquals(trade, CDSScheduleGenerator.getMaturityDate(trade.minusDays(1), "0M"));
		assertEquals(LocalDate.of(2016, 9, 20), CDSScheduleGenerator.getMaturityDate(trade, "3M"));
		assertEquals(LocalDate.of(2016, 12, 20), CDSScheduleGenerator.getMaturityDate(trade, "6M"));
		assertEquals(LocalDate.of(2017, 9, 20), CDSScheduleGenerator.getMaturityDate(trade, "1Y 3M"));
		assertThrows(IllegalArgumentException.class, () -> CDSScheduleGenerator.createSchedule(trade, "0M", CALENDAR));
	}

	@Test
	public void rejectsInvalidTenors() {
		final LocalDate trade = LocalDate.of(2016, 3, 21);
		for(final String tenor : new String[] { "", "NaN", "1", "-3M", "1M" }) {
			assertThrows(IllegalArgumentException.class, () -> CDSScheduleGenerator.createSchedule(trade, tenor, CALENDAR), tenor);
		}
	}

	@Test
	public void firstCouponIsTheFirstAdjustedDateAfterTradePlusOneCalendarDay() {
		final LocalDate reference = LocalDate.of(2016, 1, 1);
		final Schedule before = CDSScheduleGenerator.createSchedule(reference, LocalDate.of(2016, 3, 18), "5Y", CALENDAR);
		assertEquals(reference, before.getReferenceDate());
		assertEquals(LocalDate.of(2015, 12, 21), before.getPeriod(0).getPeriodStart());
		assertEquals(LocalDate.of(2016, 3, 21), before.getPeriod(0).getPayment());

		final Schedule onRoll = CDSScheduleGenerator.createSchedule(LocalDate.of(2016, 3, 20), "5Y", CALENDAR);
		assertEquals(21, onRoll.getNumberOfPeriods());
		assertEquals(LocalDate.of(2016, 3, 21), onRoll.getPeriod(0).getPeriodStart());
		assertEquals(LocalDate.of(2016, 6, 20), onRoll.getPeriod(0).getPayment());
	}

	@Test
	public void cleanPremiumStartsOneCalendarDayAfterFridayTrade() {
		final LocalDate trade = LocalDate.of(2025, 12, 19);
		final Schedule schedule = CDSScheduleGenerator.createSchedule(trade, "0M", CALENDAR);
		assertEquals(trade.plusDays(1), schedule.getPeriod(0).getPeriodEnd());
		assertEquals(trade.plusDays(3), schedule.getPeriod(0).getPayment());

		final Curve unit = DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("unit", new double[] { 0, 1 }, new double[] { 1, 1 });
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols(new Curve[] { unit });
		for(final CDS.ValuationModel valuation : CDS.ValuationModel.values()) {
			final CDS cds = new CDS(schedule, "unit", "unit", "unit", 0.01, trade, valuation, CDS.DirtyCleanPrice.CLEAN, false);
			assertEquals(-0.01/360, cds.getValue(0.0, model).doubleValue(), 1E-15);
		}
	}

	@Test
	public void weekendMaturityKeepsTheFinalAccrualDayAndRollsOnlyPayment() {
		final LocalDate trade = LocalDate.of(2015, 12, 20);
		final Schedule schedule = CDSScheduleGenerator.createSchedule(trade, "5Y", CALENDAR);
		assertEquals(trade, schedule.getReferenceDate());
		assertEquals(20, schedule.getNumberOfPeriods());
		assertEquals(LocalDate.of(2015, 12, 21), schedule.getPeriod(0).getPeriodStart());
		for(int i = 1; i < schedule.getNumberOfPeriods(); i++) {
			assertEquals(schedule.getPeriod(i-1).getPayment(), schedule.getPeriod(i).getPeriodStart());
		}
		final Period last = schedule.getPeriod(19);
		assertEquals(LocalDate.of(2020, 9, 21), last.getPeriodStart());
		assertEquals(LocalDate.of(2020, 12, 20), last.getPeriodEnd());
		assertEquals(LocalDate.of(2020, 12, 21), last.getPayment());
		assertEquals(90.0/360, schedule.getPeriodLength(19), 1E-15);
		final Schedule unadjusted = CDSScheduleGenerator.createSchedule(trade, "5Y", new BusinessdayCalendarAny());
		assertEquals(last.getPeriodEnd(), unadjusted.getPeriod(19).getPayment());

		// Isolate the last premium with unit discount and survival factors. CDS adds the inclusive day.
		final Curve unit = DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("unit", new double[] { 0, 6 }, new double[] { 1, 1 });
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols(new Curve[] { unit });
		for(final CDS.ValuationModel valuation : CDS.ValuationModel.values()) {
			final CDS cds = new CDS(schedule, "unit", "unit", "unit", 0.01, trade, valuation, CDS.DirtyCleanPrice.DIRTY, false);
			assertEquals(-0.01 * 91/360, cds.getValue(schedule.getPeriodStart(19), model).doubleValue(), 1E-15);
		}
	}
}
