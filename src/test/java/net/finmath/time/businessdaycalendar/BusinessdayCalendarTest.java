package net.finmath.time.businessdaycalendar;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Collections;

import org.junit.Assert;
import org.junit.Test;

import net.finmath.time.businessdaycalendar.BusinessdayCalendar.DateRollConvention;

/**
 * Provides a few simple tests for Business Day Calendars.
 *
 * @author Christian Fries
 */
public class BusinessdayCalendarTest {


	/**
	 * Simple tests for date offset codes (1D, 1W, etc.).
	 */
	@Test
	public void testCreateDateFromDateAndOffsetCode() {
		final BusinessdayCalendar bdCalendarAny = new BusinessdayCalendarAny();

		final LocalDate baseDate = LocalDate.of(2016, 4, 27);

		// Test ACT/365 offsets
		for(final float offset : new float[] { 1/365.0f, 2/365.0f, 0.25f, 0.5f, 1.0f }) {
			final String offsetCode = Double.toString(offset);
			final LocalDate targetDate = bdCalendarAny.getDateFromDateAndOffsetCode(baseDate, offsetCode);
			Assert.assertTrue(baseDate.plusDays(Math.round(offset*365)).isEqual(targetDate));
		}

		// Test days
		for(final int days : new int[] { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 100 }) {
			final String offsetCode = days + "D";
			final LocalDate targetDate = bdCalendarAny.getDateFromDateAndOffsetCode(baseDate, offsetCode);
			Assert.assertTrue(baseDate.plusDays(days).isEqual(targetDate));
		}

		// Test weeks
		for(final int weeks : new int[] { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 100 }) {
			final String offsetCode = weeks + "W";
			final LocalDate targetDate = bdCalendarAny.getDateFromDateAndOffsetCode(baseDate, offsetCode);
			Assert.assertTrue(baseDate.plusWeeks(weeks).isEqual(targetDate));
		}


		// Test month
		for(final int months : new int[] { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 100 }) {
			final String offsetCode = months + "M";
			final LocalDate targetDate = bdCalendarAny.getDateFromDateAndOffsetCode(baseDate, offsetCode);
			Assert.assertTrue(baseDate.plusMonths(months).isEqual(targetDate));
		}

		// Test years
		for(final int years : new int[] { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 100 }) {
			final String offsetCode = years + "Y";
			final LocalDate targetDate = bdCalendarAny.getDateFromDateAndOffsetCode(baseDate, offsetCode);
			Assert.assertTrue(baseDate.plusYears(years).isEqual(targetDate));
		}

		// Test business days for BusinessdayCalendarAny
		for(final int days : new int[] { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 100 }) {
			final String offsetCode = days + "BD";
			final LocalDate targetDate = bdCalendarAny.getDateFromDateAndOffsetCode(baseDate, offsetCode);
			Assert.assertTrue(baseDate.plusDays(days).isEqual(targetDate));
		}

		// Test business days for BusinessdayCalendarExcludingWeekends
		final BusinessdayCalendar bdCalendarWeekends = new BusinessdayCalendarExcludingWeekends();
		for(final int days : new int[] { 1, 5, 10, 20, 100 }) {
			final String offsetCode = days + "BD";
			final LocalDate targetDate = bdCalendarWeekends.getDateFromDateAndOffsetCode(baseDate, offsetCode);
			Assert.assertTrue(baseDate.plusDays((int) Math.round(days / 5.0 * 7.0)).isEqual(targetDate));
		}
	}

	@Test
	public void testCalendarWithWeekendsAllowed() {
		final LocalDate holiday = LocalDate.of(2026, 6, 19);
		final BusinessdayCalendar calendar = new BusinessdayCalendarExcludingGivenSetOfHolidays("Custom", false, Collections.singleton(holiday)) {
			private static final long serialVersionUID = 1L;
		};
		Assert.assertTrue(calendar.isBusinessday(holiday.minusDays(1)));
		Assert.assertFalse(calendar.isBusinessday(holiday));
		Assert.assertTrue(calendar.isBusinessday(holiday.plusDays(1)));
		Assert.assertEquals(holiday.plusDays(1), calendar.getAdjustedDate(holiday, DateRollConvention.FOLLOWING));
	}

	/**
	 * Simple tests for combined calendar.
	 */
	@Test
	public void testCombinedCalendar() {
		final BusinessdayCalendar targetCalendar = new BusinessdayCalendarExcludingTARGETHolidays();
		final BusinessdayCalendar targetNewYorkCalendar = new BusinessdayCalendarExcludingNYCHolidays(targetCalendar);
		final BusinessdayCalendar combinedCalendar = new BusinessdayCalendarExcludingLONHolidays(targetNewYorkCalendar);

		// busDay
		LocalDate dateToTest = LocalDate.of(2017, 6, 12);
		Assert.assertTrue(combinedCalendar.isBusinessday(dateToTest));
		// weekend
		dateToTest = LocalDate.of(2017, 6, 10);
		Assert.assertFalse(combinedCalendar.isBusinessday(dateToTest));
		// weekendAndHoliday
		dateToTest = LocalDate.of(2017, 1, 1);
		Assert.assertFalse(combinedCalendar.isBusinessday(dateToTest));
		// labourDay
		dateToTest = LocalDate.of(2017, 5, 1);
		Assert.assertFalse(combinedCalendar.isBusinessday(dateToTest));
		// independence day
		dateToTest = LocalDate.of(2017, 7, 4);
		Assert.assertFalse(combinedCalendar.isBusinessday(dateToTest));
		// summer bank holiday
		dateToTest = LocalDate.of(2017, 8, 28);
		Assert.assertFalse(combinedCalendar.isBusinessday(dateToTest));
	}

	/**
	 * Simple tests for TARGET calendar.
	 */
	@Test
	public void testTargetCalendar() {
		final BusinessdayCalendar targetCalendar = new BusinessdayCalendarExcludingTARGETHolidays();
		// busDay
		LocalDate dateToTest = LocalDate.of(2017, 6, 12);
		Assert.assertTrue(targetCalendar.isBusinessday(dateToTest));
		// weekend
		dateToTest = LocalDate.of(2017, 6, 10);
		Assert.assertFalse(targetCalendar.isBusinessday(dateToTest));
		// weekendAndHoliday
		dateToTest = LocalDate.of(2017, 1, 1);
		Assert.assertFalse(targetCalendar.isBusinessday(dateToTest));
		// newYear
		dateToTest = LocalDate.of(2018, 1, 1);
		Assert.assertFalse(targetCalendar.isBusinessday(dateToTest));
		// goodFriday
		dateToTest = LocalDate.of(2017, 4, 14);
		Assert.assertFalse(targetCalendar.isBusinessday(dateToTest));
		// easterMonday
		dateToTest = LocalDate.of(2017, 4, 17);
		Assert.assertFalse(targetCalendar.isBusinessday(dateToTest));
		// labourDay
		dateToTest = LocalDate.of(2017, 5, 1);
		Assert.assertFalse(targetCalendar.isBusinessday(dateToTest));
		// christmasDay
		dateToTest = LocalDate.of(2017, 12, 25);
		Assert.assertFalse(targetCalendar.isBusinessday(dateToTest));
		// boxingDay
		dateToTest = LocalDate.of(2017, 12, 26);
		Assert.assertFalse(targetCalendar.isBusinessday(dateToTest));
	}

	/**
	 * Simple tests for NYC calendar.
	 */
	@Test
	public void testNycCalendar() {
		final BusinessdayCalendar newYorkCalendar = new BusinessdayCalendarExcludingNYCHolidays();
		// busDay
		LocalDate dateToTest = LocalDate.of(2017, 6, 12);
		Assert.assertTrue(newYorkCalendar.isBusinessday(dateToTest));
		// weekend
		dateToTest = LocalDate.of(2017, 6, 10);
		Assert.assertFalse(newYorkCalendar.isBusinessday(dateToTest));
		// independence day
		dateToTest = LocalDate.of(2017, 7, 4);
		Assert.assertFalse(newYorkCalendar.isBusinessday(dateToTest));
	}

	/**
	 * Tests for Juneteenth in the NYC calendar. It is a holiday since 2022.
	 */
	@Test
	public void testNycCalendarJuneteenth() {
		final BusinessdayCalendar newYorkCalendar = new BusinessdayCalendarExcludingNYCHolidays();
		// juneteenth on a weekday
		LocalDate dateToTest = LocalDate.of(2026, 6, 19);
		Assert.assertFalse(newYorkCalendar.isBusinessday(dateToTest));
		// juneteenth on a Sunday, the holiday is on Monday
		dateToTest = LocalDate.of(2022, 6, 20);
		Assert.assertFalse(newYorkCalendar.isBusinessday(dateToTest));
		// juneteenth on a Saturday, the Friday before is a business day
		dateToTest = LocalDate.of(2027, 6, 18);
		Assert.assertTrue(newYorkCalendar.isBusinessday(dateToTest));
		// no holiday before 2022
		dateToTest = LocalDate.of(2021, 6, 18);
		Assert.assertTrue(newYorkCalendar.isBusinessday(dateToTest));
		dateToTest = LocalDate.of(2020, 6, 19);
		Assert.assertTrue(newYorkCalendar.isBusinessday(dateToTest));
		// every year up to the end of the holiday list
		for(int year = 2022; year <= 2057; year++) {
			LocalDate juneteenth = LocalDate.of(year, 6, 19);
			if(juneteenth.getDayOfWeek() == DayOfWeek.SUNDAY) {
				juneteenth = juneteenth.plusDays(1);
			}
			Assert.assertFalse("Juneteenth " + year, newYorkCalendar.isBusinessday(juneteenth));
		}
		// a date on juneteenth rolls to the next business day
		Assert.assertEquals(LocalDate.of(2026, 6, 22), newYorkCalendar.getAdjustedDate(LocalDate.of(2026, 6, 19), DateRollConvention.FOLLOWING));
	}

	/**
	 * Simple tests for LON calendar.
	 */
	@Test
	public void testLondonCalendar() {
		final BusinessdayCalendar londonCalendar = new BusinessdayCalendarExcludingLONHolidays();
		// busDay
		LocalDate dateToTest = LocalDate.of(2017, 6, 12);
		Assert.assertTrue(londonCalendar.isBusinessday(dateToTest));
		// weekend
		dateToTest = LocalDate.of(2017, 6, 10);
		Assert.assertFalse(londonCalendar.isBusinessday(dateToTest));
		// summer bank holiday
		dateToTest = LocalDate.of(2017, 8, 28);
		Assert.assertFalse(londonCalendar.isBusinessday(dateToTest));
	}
}
