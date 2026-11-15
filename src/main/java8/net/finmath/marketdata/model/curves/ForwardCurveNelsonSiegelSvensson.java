/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 20.05.2005
 */
package net.finmath.marketdata.model.curves;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.io.Serializable;
import java.time.LocalDate;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.stochastic.RandomVariable;
import net.finmath.time.FloatingpointDate;
import net.finmath.time.businessdaycalendar.BusinessdayCalendar;
import net.finmath.time.daycount.DayCountConvention;

/**
 * Implementation of a forward given by a Nelson-Siegel-Svensson (NSS) parameterization.
 * In the NSS parameterization the zero rate \( r(T) \) is given by
 *
 * \[ r(T) = \beta_0 + \beta_1 \frac{1-x_0}{T/\tau_0} + \beta_2 ( \frac{1-x_0}{T/\tau_0} - x_0) + \beta_3 ( \frac{1-x_1}{T/\tau_1} - x_1) \]
 *
 * where \( x_0 = \exp(-T/\tau_0) \) and \( x_1 = \exp(-T/\tau_1) \).
 *
 * The sub-family of curves with \( \beta_3 = 0 \) is called Nelson-Siegel parameterization.
 *
 * @see net.finmath.marketdata.model.curves.DiscountCurveNelsonSiegelSvensson
 * @author Christian Fries
 * @version 1.0
 */
public class ForwardCurveNelsonSiegelSvensson extends AbstractCurve implements Serializable, ForwardCurve {

	private static final long serialVersionUID = 8024640795839972709L;

	private final String paymentOffsetCode;
	private final BusinessdayCalendar paymentBusinessdayCalendar;
	private final BusinessdayCalendar.DateRollConvention paymentDateRollConvention;
	private final DayCountConvention daycountConvention;
	private double periodOffset = 0.0;

	private final DiscountCurveNelsonSiegelSvensson discountCurve;

	/**
	 * @param name The name of the curve. The curve can be fetched under this name when being part of an {@link net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols}.
	 * @param referenceDate The reference date to the curve, i.e., the date associated with t=0.
	 * @param paymentOffsetCode The payment offset code, like 3M, 6M, 12M, etc., used in calculating forwards from discount factors.
	 * @param paymentBusinessdayCalendar The payment businessday calendar.
	 * @param paymentDateRollConvention The payment date roll convention.
	 * @param daycountConvention The daycount convention.
	 * @param parameter The Nelson-Siegel-Svensson parameters in the order \( ( \beta_0, \beta_1, \beta_2, \beta_3, \tau_0, \tau_1 ) \).
	 * @param timeScaling A scaling factor applied to t when converting from global double time to the parametric function argument t.
	 * @param periodOffset An offset in ACT/365 applied to the fixing to construct the period start (the negative of the fixingOffset of the period).
	 */
	public ForwardCurveNelsonSiegelSvensson(final String name, final LocalDate referenceDate, final String paymentOffsetCode, final BusinessdayCalendar paymentBusinessdayCalendar, final BusinessdayCalendar.DateRollConvention paymentDateRollConvention, final DayCountConvention daycountConvention, final RandomVariable[] parameter, final double timeScaling, final double periodOffset) {
		super(name, referenceDate);
		this.paymentOffsetCode = paymentOffsetCode;
		this.paymentBusinessdayCalendar = paymentBusinessdayCalendar;
		this.paymentDateRollConvention = paymentDateRollConvention;
		this.daycountConvention = daycountConvention;
		this.periodOffset = periodOffset;

		discountCurve = new DiscountCurveNelsonSiegelSvensson(name, referenceDate, parameter, timeScaling);
	}

	/**
	 * @param name The name of the curve. The curve can be fetched under this name when being part of an {@link net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols}.
	 * @param referenceDate The reference date to the curve, i.e., the date associated with t=0.
	 * @param paymentOffsetCode The payment offset code, like 3M, 6M, 12M, etc., used in calculating forwards from discount factors.
	 * @param paymentBusinessdayCalendar The payment businessday calendar.
	 * @param paymentDateRollConvention The payment date roll convention.
	 * @param daycountConvention The daycount convention.
	 * @param parameter The Nelson-Siegel-Svensson parameters in the order \( ( \beta_0, \beta_1, \beta_2, \beta_3, \tau_0, \tau_1 ) \).
	 * @param timeScaling A scaling factor applied to t when converting from global double time to the parametric function argument t.
	 */
	public ForwardCurveNelsonSiegelSvensson(final String name, final LocalDate referenceDate, final String paymentOffsetCode, final BusinessdayCalendar paymentBusinessdayCalendar, final BusinessdayCalendar.DateRollConvention paymentDateRollConvention, final DayCountConvention daycountConvention, final RandomVariable[] parameter, final double timeScaling) {
		this(name, referenceDate, paymentOffsetCode, paymentBusinessdayCalendar, paymentDateRollConvention, daycountConvention, parameter, timeScaling, 0.0);
	}

	@Override
	public RandomVariable getForwardAsRandomVariable(final AnalyticModel model, final double fixingTime) {
		return getForwardAsRandomVariable(model, fixingTime, getPaymentOffset(fixingTime+periodOffset));
	}

	@Override
	public RandomVariable getForwardAsRandomVariable(final AnalyticModel model, final double fixingTime, final double paymentOffset) {
		double daycountFraction = (paymentOffset*discountCurve.getTimeScaling());
		if(daycountConvention != null) {
			final LocalDate fixingDate		= getDateFromModelTime(fixingTime+periodOffset);
			final LocalDate paymentDate		= getDateFromModelTime(fixingTime+periodOffset + paymentOffset);
			daycountFraction = Math.max(daycountConvention.getDaycountFraction(fixingDate, paymentDate), 1.0/365.0);
		}

		return discountCurve.getDiscountFactorAsRandomVariable(model, fixingTime+periodOffset).div(discountCurve.getDiscountFactorAsRandomVariable(model, fixingTime+periodOffset + paymentOffset)).sub(1).div(daycountFraction);
	}

	@Override
	public String getDiscountCurveName() {
		return null;
	}

	@Override
	public CurveBuilder getCloneBuilder() {
		return new CurveBuilder() {
			@Override
			public Curve build() {
				return ForwardCurveNelsonSiegelSvensson.this;
			}

			@Override
			public CurveBuilder addPoint(final double time, final RandomVariable value, final boolean isParameter) {
				throw new UnsupportedOperationException("NSS curve does not support adding points.");
			}

			/** Legacy passive scalar adapter to the RV implementation. */
			public CurveBuilder addPoint(final double time, final double value, final boolean isParameter) { return addPoint(time, ScalarAdapter.toRandomVariable(value), isParameter); }
		};
	}

	@Override
	public ForwardCurveNelsonSiegelSvensson clone() throws CloneNotSupportedException {
		return (ForwardCurveNelsonSiegelSvensson)super.clone();
	}

	@Override
	public ForwardCurveNelsonSiegelSvensson getCloneForParameter(final RandomVariable[] value) throws CloneNotSupportedException {
		return new ForwardCurveNelsonSiegelSvensson(getName(), getReferenceDate(), paymentOffsetCode, paymentBusinessdayCalendar, paymentDateRollConvention, daycountConvention, value, discountCurve.getTimeScaling(), periodOffset);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double time) {
		return getForwardAsRandomVariable(model, time, getPaymentOffset(time));
	}

	@Override
	public RandomVariable[] getParameterAsRandomVariable() {
		return discountCurve.getParameterAsRandomVariable();
	}

	/**
	 * Returns the forwards for a given vector fixing times.
	 *
	 * @param model An analytic model providing a context. The discount curve (if needed) is obtained from this model.
	 * @param fixingTimes The given fixing times.
	 * @return The forward rates.
	 */
	public RandomVariable[] getForwardsAsRandomVariable(final AnalyticModel model, final double[] fixingTimes)
	{
		final RandomVariable[] values = new RandomVariable[fixingTimes.length];

		for(int i=0; i<fixingTimes.length; i++) {
			values[i] = getForwardAsRandomVariable(model, fixingTimes[i]);
		}

		return values;
	}

	@Override
	public void setParameter(final RandomVariable[] parameter) {
		discountCurve.setParameter(parameter);
	}

	/*
	 * @TODO This operates on model internal time and not on curve time - which is inefficient. Performance improvement possible.
	 * @TODO Should use a cache
	 */
	@Override
	public double getPaymentOffset(final double fixingTime) {
		final LocalDate fixingDate		= getDateFromModelTime(fixingTime);
		final LocalDate paymentDate		= paymentBusinessdayCalendar.getAdjustedDate(fixingDate, paymentOffsetCode, paymentDateRollConvention);
		final double paymentTime = FloatingpointDate.getFloatingPointDateFromDate(getReferenceDate(), paymentDate);
		return paymentTime-fixingTime;
	}

	private LocalDate getDateFromModelTime(final double fixingTime) {
		return getReferenceDate().plusDays((int)Math.round(fixingTime*365.0));
	}

	/** Legacy passive scalar adapter to the RV implementation. */
	public ForwardCurveNelsonSiegelSvensson(final String name, final LocalDate referenceDate, final String paymentOffsetCode, final BusinessdayCalendar paymentBusinessdayCalendar, final BusinessdayCalendar.DateRollConvention paymentDateRollConvention, final DayCountConvention daycountConvention, final double[] parameter, final double timeScaling, final double periodOffset) { this(name, referenceDate, paymentOffsetCode, paymentBusinessdayCalendar, paymentDateRollConvention, daycountConvention, ScalarAdapter.toRandomVariableArray(parameter), timeScaling, periodOffset); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public ForwardCurveNelsonSiegelSvensson(final String name, final LocalDate referenceDate, final String paymentOffsetCode, final BusinessdayCalendar paymentBusinessdayCalendar, final BusinessdayCalendar.DateRollConvention paymentDateRollConvention, final DayCountConvention daycountConvention, final double[] parameter, final double timeScaling) { this(name, referenceDate, paymentOffsetCode, paymentBusinessdayCalendar, paymentDateRollConvention, daycountConvention, ScalarAdapter.toRandomVariableArray(parameter), timeScaling); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getForward(final AnalyticModel model, final double fixingTime) { return ScalarAdapter.toDouble(getForwardAsRandomVariable(model, fixingTime)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getForward(final AnalyticModel model, final double fixingTime, final double paymentOffset) { return ScalarAdapter.toDouble(getForwardAsRandomVariable(model, fixingTime, paymentOffset)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public ForwardCurveNelsonSiegelSvensson getCloneForParameter(final double[] value) throws CloneNotSupportedException  { return getCloneForParameter(ScalarAdapter.toRandomVariableArray(value)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(final AnalyticModel model, final double time) { return ScalarAdapter.toDouble(getValueAsRandomVariable(model, time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double[] getParameter() { return ScalarAdapter.toDoubleArray(getParameterAsRandomVariable()); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double[] getForwards(final AnalyticModel model, final double[] fixingTimes) { return ScalarAdapter.toDoubleArray(getForwardsAsRandomVariable(model, fixingTimes)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public void setParameter(final double[] parameter) { setParameter(ScalarAdapter.toRandomVariableArray(parameter)); }
}
