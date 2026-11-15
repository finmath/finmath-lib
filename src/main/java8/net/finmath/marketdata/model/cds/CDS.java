package net.finmath.marketdata.model.cds;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.CurveInterpolation;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.marketdata.products.AbstractAnalyticProduct;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.FloatingpointDate;
import net.finmath.time.Period;
import net.finmath.time.Schedule;
import net.finmath.time.ScheduleFromPeriods;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarExcludingWeekends;

/**
 * Protection-buyer CDS with active fees, upfront, discount, survival and recovery
 * inputs. DISCRETE pays protection at payment dates; JPM integrates protection and
 * accrued premium under piecewise constant forward interest/hazard rates;
 * JPM_NOACCFEE omits the accrued-default premium. Effective date is trade plus one
 * weekday (holidays are not supplied by this API). Final premium includes one day.
 *
 * Continuous integration starts at the effective/accrual/evaluation-date maximum.
 * Compared with the primitive baseline, the accrued premium integrates elapsed
 * accrual time and does not restart at each finer-grid knot; removable zero-rate
 * singularities use analytic series. Conventional spread zeros the selected
 * valuation model with no upfront, including its clean/dirty convention.
 * Recovery is floored through max(1-recovery,0), with derivative zero at recovery
 * equal to or greater than one. Date selection is passive and right-sided.
 */
public class CDS extends AbstractAnalyticProduct {
	/** Protection and default-accrual integration conventions. */
	public enum ValuationModel { DISCRETE, JPM, JPM_NOACCFEE }
	/** Whether the first scheduled premium includes already accrued interest. */
	public enum DirtyCleanPrice { CLEAN, DIRTY }
	private final Schedule schedule;
	private final String discountCurveName;
	private final String forwardCurveName;
	private final String survivalProbabilityCurveName;
	private final String recoveryRateCurveName;
	private final RandomVariable fixedFee;
	private final RandomVariable floatingFeeSpread;
	private final RandomVariable upfrontPayment;
	private final LocalDate tradeDate;
	private final ValuationModel valuationModel;
	private final DirtyCleanPrice dirtyCleanPrice;
	private final boolean useFinerDiscretization;

	/** Creates a CDS retaining all supplied RV dependencies. */
	public CDS(final Schedule schedule, final String discountCurveName, final String forwardCurveName, final String survivalProbabilityCurveName,
			final String recoveryRateCurveName, final RandomVariable fixedFee, final RandomVariable floatingFeeSpread, final RandomVariable upfrontPayment,
			final LocalDate tradeDate, final ValuationModel valuationModel, final DirtyCleanPrice dirtyCleanPrice, final boolean useFinerDiscretization) {
		if(schedule.getReferenceDate() == null || schedule.getDaycountconvention() == null) { throw new IllegalArgumentException("CDS requires a dated schedule and day-count convention."); }
		this.schedule = schedule;
		this.discountCurveName = discountCurveName;
		this.forwardCurveName = forwardCurveName;
		this.survivalProbabilityCurveName = survivalProbabilityCurveName;
		this.recoveryRateCurveName = recoveryRateCurveName;
		this.fixedFee = fixedFee;
		this.floatingFeeSpread = floatingFeeSpread;
		this.upfrontPayment = upfrontPayment;
		this.tradeDate = tradeDate;
		this.valuationModel = valuationModel;
		this.dirtyCleanPrice = dirtyCleanPrice;
		this.useFinerDiscretization = useFinerDiscretization;
	}
	/** Creates a fixed-fee CDS without upfront. */
	public CDS(final Schedule schedule, final String discountCurveName, final String survivalProbabilityCurveName, final String recoveryRateCurveName, final double fixedFee, final LocalDate tradeDate, final ValuationModel valuationModel, final DirtyCleanPrice dirtyCleanPrice, final boolean useFinerDiscretization) {
		this(schedule, discountCurveName, survivalProbabilityCurveName, recoveryRateCurveName, fixedFee, 0.0, tradeDate, valuationModel, dirtyCleanPrice, useFinerDiscretization);
	}
	/** Creates a fixed-fee CDS with upfront. */
	public CDS(final Schedule schedule, final String discountCurveName, final String survivalProbabilityCurveName, final String recoveryRateCurveName, final double fixedFee, final double upfrontPayment, final LocalDate tradeDate, final ValuationModel valuationModel, final DirtyCleanPrice dirtyCleanPrice, final boolean useFinerDiscretization) {
		this(schedule, discountCurveName, null, survivalProbabilityCurveName, recoveryRateCurveName, new Scalar(fixedFee), new Scalar(0), new Scalar(upfrontPayment), tradeDate, valuationModel, dirtyCleanPrice, useFinerDiscretization);
	}
	/** Creates a floating-fee CDS without upfront. */
	public CDS(final ScheduleFromPeriods schedule, final String discountCurveName, final String forwardCurveName, final String survivalProbabilityCurveName, final String recoveryRateCurveName, final double floatingFeeSpread, final LocalDate tradeDate, final ValuationModel valuationModel, final DirtyCleanPrice dirtyCleanPrice, final boolean useFinerDiscretization) {
		this(schedule, discountCurveName, forwardCurveName, survivalProbabilityCurveName, recoveryRateCurveName, floatingFeeSpread, 0.0, tradeDate, valuationModel, dirtyCleanPrice, useFinerDiscretization);
	}
	/** Creates a floating-fee CDS with upfront. */
	public CDS(final ScheduleFromPeriods schedule, final String discountCurveName, final String forwardCurveName, final String survivalProbabilityCurveName, final String recoveryRateCurveName, final double floatingFeeSpread, final double upfrontPayment, final LocalDate tradeDate, final ValuationModel valuationModel, final DirtyCleanPrice dirtyCleanPrice, final boolean useFinerDiscretization) {
		this(schedule, discountCurveName, forwardCurveName, survivalProbabilityCurveName, recoveryRateCurveName, new Scalar(0), new Scalar(floatingFeeSpread), new Scalar(upfrontPayment), tradeDate, valuationModel, dirtyCleanPrice, useFinerDiscretization);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final double evaluationTime, final AnalyticModel model) {
		final DiscountCurve discount = model.getDiscountCurve(discountCurveName);
		if(discount == null) { throw new IllegalArgumentException("Missing discount curve " + discountCurveName); }
		final Curve survival = requiredCurve(model, survivalProbabilityCurveName), recovery = requiredCurve(model, recoveryRateCurveName);
		final LocalDate effectiveDate = new BusinessdayCalendarExcludingWeekends().getRolledDate(tradeDate, 1);
		final double effectiveTime = FloatingpointDate.getFloatingPointDateFromDate(schedule.getReferenceDate(), effectiveDate);
		final double upfrontTime = FloatingpointDate.getFloatingPointDateFromDate(schedule.getReferenceDate(), tradeDate);
		RandomVariable value = upfrontTime >= evaluationTime ? upfrontPayment.mult(discount.getDiscountFactorAsRandomVariable(model, upfrontTime)).mult(survival.getValueAsRandomVariable(model, upfrontTime)).mult(-1) : new Scalar(0);
		for(int i=0; i<schedule.getNumberOfPeriods(); i++) {
			final double payment = schedule.getPayment(i);
			if(payment <= evaluationTime) { continue; }
			final double periodStart = schedule.getPeriodStart(i), periodEnd = schedule.getPeriodEnd(i);
			final double accrualStart = i == 0 && dirtyCleanPrice == DirtyCleanPrice.CLEAN ? effectiveTime : periodStart;
			double accrual = i == 0 && dirtyCleanPrice == DirtyCleanPrice.CLEAN ? schedule.getDaycountconvention().getDaycountFraction(effectiveDate, schedule.getPeriod(i).getPeriodEnd()) : schedule.getPeriodLength(i);
			if(i == schedule.getNumberOfPeriods()-1) {
				accrual += schedule.getDaycountconvention().getDaycountFraction(schedule.getPeriod(i).getPeriodEnd(), schedule.getPeriod(i).getPeriodEnd().plusDays(1));
			}
			final RandomVariable fee = feeRate(i, model), d = discount.getDiscountFactorAsRandomVariable(model, payment), s = survival.getValueAsRandomVariable(model, payment);
			final RandomVariable recoveryRate = recovery.getValueAsRandomVariable(model, payment);
			final RandomVariable loss = recoveryRate.cap(1.0).mult(-1).add(1);
			value = value.sub(fee.mult(accrual).mult(d).mult(s));
			if(valuationModel == ValuationModel.DISCRETE) {
				final double previous = i == 0 ? effectiveTime : schedule.getPayment(i-1);
				final RandomVariable previousSurvival = previous > evaluationTime ? survival.getValueAsRandomVariable(model, previous) : new Scalar(1);
				value = value.add(loss.mult(d).mult(previousSurvival.sub(s)));
			} else {
				final double start = Math.max(Math.max(periodStart, effectiveTime), evaluationTime);
				if(periodEnd <= start) { continue; }
				final List<Double> grid = integrationGrid(start, periodEnd, discount, survival);
				for(int j=0; j<grid.size()-1; j++) {
					final double left = grid.get(j), right = grid.get(j+1), length = right-left;
					final RandomVariable d0 = discount.getDiscountFactorAsRandomVariable(model, left), s0 = survival.getValueAsRandomVariable(model, left);
					final RandomVariable hazard = s0.log().sub(survival.getValueAsRandomVariable(model, right).log()).div(length);
					final RandomVariable interest = d0.log().sub(discount.getDiscountFactorAsRandomVariable(model, right).log()).div(length);
					final RandomVariable x = interest.add(hazard).mult(length);
					final RandomVariable integral0 = phi(x, false).mult(length);
					final RandomVariable defaultDensity = d0.mult(s0).mult(hazard);
					value = value.add(loss.mult(defaultDensity).mult(integral0));
					if(valuationModel == ValuationModel.JPM) {
						final RandomVariable elapsedIntegral = integral0.mult(left-accrualStart).add(phi(x, true).mult(length*length));
						final double accrualScale = accrual/(periodEnd-accrualStart);
						value = value.sub(fee.mult(accrualScale).mult(defaultDensity).mult(elapsedIntegral));
					}
				}
			}
		}
		return value.div(discount.getDiscountFactorAsRandomVariable(model, evaluationTime));
	}

	/**
	 * Returns the fixed fee that zeros this model's no-upfront value. Unlike the
	 * primitive baseline's discrete approximation, uses the selected JPM/clean/dirty
	 * convention consistently. Direct RV division preserves its implicit derivative.
	 */
	public RandomVariable getConventionalSpreadAsRandomVariable(final double evaluationTime, final AnalyticModel model) {
		final RandomVariable zero = new Scalar(0), one = new Scalar(1);
		final RandomVariable protection = new CDS(schedule, discountCurveName, null, survivalProbabilityCurveName, recoveryRateCurveName, zero, zero, zero, tradeDate, valuationModel, dirtyCleanPrice, useFinerDiscretization).getValueAsRandomVariable(evaluationTime, model);
		final RandomVariable unitFeeValue = new CDS(schedule, discountCurveName, null, survivalProbabilityCurveName, recoveryRateCurveName, one, zero, zero, tradeDate, valuationModel, dirtyCleanPrice, useFinerDiscretization).getValueAsRandomVariable(evaluationTime, model);
		final RandomVariable annuity = protection.sub(unitFeeValue);
		if(annuity.getMin() <= 0 || !Double.isFinite(annuity.getMin())) { throw new IllegalArgumentException("Degenerate CDS premium annuity."); }
		return protection.div(annuity);
	}
	/** @return Scheduled period fee, without clean-price or final-day adjustment. */
	public RandomVariable getFeePaymentAsRandomVariable(final int periodIndex, final AnalyticModel model) { return feeRate(periodIndex, model).mult(schedule.getPeriodLength(periodIndex)); }
	/** @return Accrued fee using the schedule's day-count convention. */
	public RandomVariable getAccruedFeeAsRandomVariable(final LocalDate date, final AnalyticModel model) {
		final int i = schedule.getPeriodIndex(date);
		final Period period = schedule.getPeriod(i);
		return feeRate(i, model).mult(schedule.getDaycountconvention().getDaycountFraction(period.getPeriodStart(), date));
	}
	/** @return Accrued fee at a schedule-coordinate time. */
	public RandomVariable getAccruedFeeAsRandomVariable(final double time, final AnalyticModelFromCurvesAndVols model) { return getAccruedFeeAsRandomVariable(FloatingpointDate.getDateFromFloatingPointDate(schedule.getReferenceDate(), time), model); }
	public Schedule getSchedule() { return schedule; }
	public String getDiscountCurveName() { return discountCurveName; }
	public String getForwardCurveName() { return forwardCurveName; }
	public String getSurvivalProbabilityCurveName() { return survivalProbabilityCurveName; }
	public String getRecoveryRateCurveName() { return recoveryRateCurveName; }
	public RandomVariable getFixedFeeAsRandomVariable() { return fixedFee; }
	public RandomVariable getFloatingFeeSpreadAsRandomVariable() { return floatingFeeSpread; }
	public RandomVariable getUpfrontPaymentAsRandomVariable() { return upfrontPayment; }
	public LocalDate getTradeDate() { return tradeDate; }
	public ValuationModel getValuationModel() { return valuationModel; }
	public DirtyCleanPrice getDirtyCleanPrice() { return dirtyCleanPrice; }
	public boolean isUseFinerDiscretization() { return useFinerDiscretization; }

	private RandomVariable feeRate(final int i, final AnalyticModel model) {
		if(forwardCurveName == null || forwardCurveName.isEmpty()) { return fixedFee; }
		final ForwardCurve forward = model.getForwardCurve(forwardCurveName);
		if(forward == null) { throw new IllegalArgumentException("Missing forward curve " + forwardCurveName); }
		return forward.getForwardAsRandomVariable(model, schedule.getFixing(i)).add(floatingFeeSpread);
	}
	private static Curve requiredCurve(final AnalyticModel model, final String name) {
		final Curve curve = model.getCurve(name);
		if(curve == null) { throw new IllegalArgumentException("Missing curve " + name); }
		return curve;
	}
	private List<Double> integrationGrid(final double start, final double end, final Curve discount, final Curve survival) {
		final TreeSet<Double> times = new TreeSet<>();
		times.add(start); times.add(end);
		if(useFinerDiscretization) {
			for(final Curve curve : new Curve[] { discount, survival }) {
				if(curve instanceof CurveInterpolation) {
					for(final double time : ((CurveInterpolation)curve).getTimes()) { if(time > start && time < end) { times.add(time); } }
				} else { throw new IllegalArgumentException("Finer CDS integration requires interpolation curves exposing knots."); }
			}
		}
		return new ArrayList<>(times);
	}
	private static RandomVariable phi(final RandomVariable x, final boolean firstMoment) {
		// Integral of exp(-x*u), or u*exp(-x*u), over [0,1]. Series avoids removable 0/0.
		final RandomVariable trigger = x.abs().sub(1E-3);
		final RandomVariable safeX = trigger.choose(x, new Scalar(1));
		final RandomVariable exponential = safeX.mult(-1).exp();
		final RandomVariable quotient = firstMoment ? exponential.mult(safeX.add(1)).mult(-1).add(1).div(safeX.squared()) : exponential.mult(-1).add(1).div(safeX);
		double factorial = 1;
		final double[] coefficients = new double[9];
		for(int n=0; n<coefficients.length; n++) {
			if(n > 0) { factorial *= n; }
			coefficients[n] = (n%2 == 0 ? 1.0 : -1.0)/(factorial*(n+(firstMoment ? 2 : 1)));
		}
		RandomVariable series = new Scalar(coefficients[8]);
		for(int n=7; n>=0; n--) { series = series.mult(x).add(coefficients[n]); }
		return trigger.choose(quotient, series);
	}
	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(double evaluationTime, AnalyticModel model) { return ScalarAdapter.toDouble(getValueAsRandomVariable(evaluationTime, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getConventionalSpread( double evaluationTime, AnalyticModel calibratedModelJPM ) { return ScalarAdapter.toDouble(getConventionalSpreadAsRandomVariable(evaluationTime, calibratedModelJPM)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getFeePayment(int periodIndex, AnalyticModel model) { return ScalarAdapter.toDouble(getFeePaymentAsRandomVariable(periodIndex, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getAccruedFee(LocalDate date, AnalyticModel model) { return ScalarAdapter.toDouble(getAccruedFeeAsRandomVariable(date, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getAccruedFee(double time, AnalyticModelFromCurvesAndVols model) { return ScalarAdapter.toDouble(getAccruedFeeAsRandomVariable(time, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getFixedFee() { return ScalarAdapter.toDouble(getFixedFeeAsRandomVariable()); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getFloatingFeeSpread() { return ScalarAdapter.toDouble(getFloatingFeeSpreadAsRandomVariable()); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getUpfrontPayment() { return ScalarAdapter.toDouble(getUpfrontPaymentAsRandomVariable()); }



	@Override
	public String toString() {
		return "CouponBond [ScheduleFromPeriods=" + schedule
				+ ", discountCurveName=" + discountCurveName
				+ ", forwardCurveName=" + forwardCurveName
				+ ", survivalProbabilityCurveName=" + survivalProbabilityCurveName
				+ ", recoveryRateCurve=" + recoveryRateCurveName
				+ ", fixedFee=" + fixedFee
				+ ", floatingFeeSpread=" + floatingFeeSpread
				+ ", upfrontPayment=" + upfrontPayment
				+ ", tradeDate=" + tradeDate
				+ ", pricingModel=" + valuationModel
				+ ", dirtyCleanPrice=" + dirtyCleanPrice
				+ ", useFinerDiscretization=" + useFinerDiscretization + "]";
	}

}
