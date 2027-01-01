package net.finmath.marketdata.model.cds;

import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import net.finmath.time.Period;
import net.finmath.time.ScheduleFromPeriods;
import net.finmath.time.businessdaycalendar.BusinessdayCalendar;
import net.finmath.time.businessdaycalendar.BusinessdayCalendar.DateRollConvention;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarAny;
import net.finmath.time.daycount.DayCountConvention_ACT_360;

/**
 * Generates quarterly ACT/360 premium schedules for standard single-name {@link CDS} contracts.
 * The <a href="https://www.isda.org/a/vGiDE/amend-single-name-on-the-run-frequency-faq-revised-as-of-12-10.pdf">2015 ISDA roll convention</a>
 * applies to all supplied trade dates. The maturity calculation follows Alessandro Gnoatto's
 * <a href="https://github.com/finmath/finmath-lib/issues/72">example in issue 72</a>.
 *
 * @author Christian Fries
 */
public final class CDSScheduleGenerator {

	// Require explicit units. The general calendar parser also accepts ACT/365 year fractions.
	private static final Pattern TENOR = Pattern.compile("(?i)(\\d+(DAYS|WEEKS|MONTHS|YEARS|[DWMY])(\\s+|$))+");

	private CDSScheduleGenerator() { }

	/**
	 * @param tradeDate The trade date.
	 * @return The most recent March 20 or September 20 on or before the trade date.
	 */
	public static LocalDate getPreviousRollDate(final LocalDate tradeDate) {
		final LocalDate march = LocalDate.of(tradeDate.getYear(), Month.MARCH, 20);
		if(tradeDate.isBefore(march)) {
			return march.minusMonths(6);
		}
		final LocalDate september = march.plusMonths(6);
		return tradeDate.isBefore(september) ? march : september;
	}

	/**
	 * @param tradeDate The trade date.
	 * @return The unadjusted June 20 or December 20 from which the tenor is measured.
	 */
	public static LocalDate getFirstImmDateAfterRoll(final LocalDate tradeDate) {
		return getPreviousRollDate(tradeDate).plusMonths(3);
	}

	/**
	 * @param tradeDate The trade date.
	 * @param tenor A date offset to a quarterly CDS date, e.g. "3M", "5Y" or "1Y 3M".
	 *              The "0M" contract is available only until its maturity.
	 * @return The unadjusted maturity date.
	 * @throws IllegalArgumentException If the maturity is not a quarterly CDS date after the trade date.
	 */
	public static LocalDate getMaturityDate(final LocalDate tradeDate, final String tenor) {
		if(tenor == null || !TENOR.matcher(tenor.trim()).matches()) {
			throw new IllegalArgumentException("Invalid CDS tenor " + tenor);
		}
		final LocalDate anchor = getFirstImmDateAfterRoll(tradeDate);
		final LocalDate maturity = new BusinessdayCalendarAny().getDateFromDateAndOffsetCode(anchor, tenor);
		if(maturity.getDayOfMonth() != 20 || maturity.getMonthValue() % 3 != 0) {
			throw new IllegalArgumentException("Expected a quarterly CDS maturity for tenor " + tenor);
		}
		if(!maturity.isAfter(tradeDate)) {
			throw new IllegalArgumentException("CDS has already matured on " + maturity);
		}
		return maturity;
	}

	/**
	 * Creates a premium schedule with the trade date as reference date.
	 *
	 * @param tradeDate The trade date.
	 * @param tenor The CDS tenor, e.g. "5Y".
	 * @param calendar The business day calendar for coupon payments.
	 * @return The schedule for use with {@link CDS}.
	 */
	public static ScheduleFromPeriods createSchedule(final LocalDate tradeDate, final String tenor, final BusinessdayCalendar calendar) {
		return createSchedule(tradeDate, tradeDate, tenor, calendar);
	}

	/**
	 * Creates a <a href="https://www.cdsmodel.com/assets/cds-model/docs/Standard%20CDS%20Contract%20Specification.pdf">standard CDS premium schedule</a>.
	 * Accrual starts on the last adjusted coupon date on or before trade plus one calendar day.
	 * Payments and intermediate accrual boundaries move to the next business day if necessary.
	 * The final period ends on the unadjusted maturity. {@link CDS} includes that day
	 * when valuing the final premium.
	 *
	 * @param referenceDate The date corresponding to time zero.
	 * @param tradeDate The trade date used to select the contract and first coupon.
	 * @param tenor The CDS tenor, e.g. "5Y".
	 * @param calendar The business day calendar for coupon payments.
	 * @return The schedule for use with {@link CDS}.
	 */
	public static ScheduleFromPeriods createSchedule(final LocalDate referenceDate, final LocalDate tradeDate, final String tenor, final BusinessdayCalendar calendar) {
		final LocalDate stepInDate = tradeDate.plusDays(1);
		final List<Period> periods = new ArrayList<>();
		LocalDate couponDate = getMaturityDate(tradeDate, tenor);
		LocalDate periodEnd = couponDate;
		LocalDate payment = calendar.getAdjustedDate(couponDate, DateRollConvention.FOLLOWING);
		do {
			couponDate = couponDate.minusMonths(3);
			final LocalDate periodStart = calendar.getAdjustedDate(couponDate, DateRollConvention.FOLLOWING);
			periods.add(new Period(periodStart, payment, periodStart, periodEnd));
			periodEnd = periodStart;
			payment = periodStart;
		} while(periodEnd.isAfter(stepInDate));

		Collections.reverse(periods);
		return new ScheduleFromPeriods(referenceDate, periods, new DayCountConvention_ACT_360());
	}
}
