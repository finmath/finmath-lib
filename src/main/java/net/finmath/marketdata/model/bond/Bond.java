package net.finmath.marketdata.model.bond;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.time.LocalDate;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.marketdata.products.AbstractAnalyticProduct;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.FloatingpointDate;
import net.finmath.time.Period;
import net.finmath.time.Schedule;

/**
 * Fixed/floating coupon bond with optional survival, basis and recovery inputs.
 * Primitive constructor arguments are passive contractual data; RV arguments retain
 * selected dependencies. Recovery at zero retains its local derivative, rather than
 * branching on its numerical value. Payments at or before evaluation are excluded.
 * As in the primitive API, forward values are normalized by the discount curve only.
 *
 * Yield and spread inversions are deterministic explicit implicit-derivative
 * boundaries: the root is solved without recording iterations, then its first-order
 * dependence on price, coupons and reference-curve values is attached analytically.
 */
public class Bond extends AbstractAnalyticProduct {
	private final Schedule schedule;
	private final String discountCurveName;
	private final String forwardCurveName;
	private final String survivalProbabilityCurveName;
	private final String basisFactorCurveName;
	private final RandomVariable fixedCoupon;
	private final RandomVariable floatingSpread;
	private final RandomVariable recoveryRate;

	/** Creates a bond with selected active coupons, floating spread or recovery. */
	public Bond(final Schedule schedule, final String discountCurveName, final String forwardCurveName, final String survivalProbabilityCurveName,
			final String basisFactorCurveName, final RandomVariable fixedCoupon, final RandomVariable floatingSpread, final RandomVariable recoveryRate) {
		if(schedule.getNumberOfPeriods() == 0) { throw new IllegalArgumentException("A bond requires at least one period."); }
		this.schedule = schedule;
		this.discountCurveName = discountCurveName;
		this.forwardCurveName = forwardCurveName;
		this.survivalProbabilityCurveName = survivalProbabilityCurveName;
		this.basisFactorCurveName = basisFactorCurveName;
		this.fixedCoupon = fixedCoupon;
		this.floatingSpread = floatingSpread;
		this.recoveryRate = recoveryRate;
	}
	/** Creates a bond with passive contractual amounts. */
	public Bond(final Schedule schedule, final String discountCurveName, final String forwardCurveName, final String survivalProbabilityCurveName,
			final String basisFactorCurveName, final double fixedCoupon, final double floatingSpread, final double recoveryRate) {
		this(schedule, discountCurveName, forwardCurveName, survivalProbabilityCurveName, basisFactorCurveName, new Scalar(fixedCoupon), new Scalar(floatingSpread), new Scalar(recoveryRate));
	}
	/** Creates a fixed-coupon bond with recovery. */
	public Bond(final Schedule schedule, final String discountCurveName, final String survivalProbabilityCurveName, final String basisFactorCurveName, final double fixedCoupon, final double recoveryRate) {
		this(schedule, discountCurveName, null, survivalProbabilityCurveName, basisFactorCurveName, fixedCoupon, 0.0, recoveryRate);
	}
	/** Creates a fixed/floating bond without recovery. */
	public Bond(final Schedule schedule, final String discountCurveName, final String forwardCurveName, final String survivalProbabilityCurveName, final String basisFactorCurveName, final double fixedCoupon, final double floatingSpread) {
		this(schedule, discountCurveName, forwardCurveName, survivalProbabilityCurveName, basisFactorCurveName, fixedCoupon, floatingSpread, 0.0);
	}
	/** Creates a fixed-coupon bond without recovery. */
	public Bond(final Schedule schedule, final String discountCurveName, final String survivalProbabilityCurveName, final String basisFactorCurveName, final double fixedCoupon) {
		this(schedule, discountCurveName, null, survivalProbabilityCurveName, basisFactorCurveName, fixedCoupon, 0.0, 0.0);
	}
	/** Creates a bond with one discount curve and a passive fixed coupon. */
	public Bond(final Schedule schedule, final String discountCurveName, final double fixedCoupon) {
		this(schedule, discountCurveName, null, null, null, fixedCoupon, 0.0, 0.0);
	}
	/** Creates a bond with one discount curve and a possibly active fixed coupon. */
	public Bond(final Schedule schedule, final String discountCurveName, final RandomVariable fixedCoupon) {
		this(schedule, discountCurveName, null, null, null, fixedCoupon, new Scalar(0), new Scalar(0));
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final double evaluationTime, final AnalyticModel model) {
		final DiscountCurve discount = model.getDiscountCurve(discountCurveName);
		if(discount == null) { throw new IllegalArgumentException("Missing discount curve " + discountCurveName); }
		final Curve survival = optionalCurve(model, survivalProbabilityCurveName), basis = optionalCurve(model, basisFactorCurveName);
		RandomVariable value = new Scalar(0.0);
		for(int i=0; i<schedule.getNumberOfPeriods(); i++) {
			final double payment = schedule.getPayment(i);
			if(payment <= evaluationTime) { continue; }
			final RandomVariable d = discount.getDiscountFactorAsRandomVariable(model, payment);
			final RandomVariable s = survival == null ? new Scalar(1) : survival.getValueAsRandomVariable(model, payment);
			final RandomVariable b = basis == null ? new Scalar(1) : basis.getValueAsRandomVariable(model, payment);
			value = value.add(getCouponPaymentAsRandomVariable(i, model).mult(d).mult(s).mult(b));
			final double previousPayment = i == 0 ? 0.0 : schedule.getPayment(i-1);
			final RandomVariable previousSurvival = survival != null && previousPayment > evaluationTime ? survival.getValueAsRandomVariable(model, previousPayment) : new Scalar(1);
			value = value.add(recoveryRate.mult(d).mult(previousSurvival.sub(s)).mult(b));
			if(i == schedule.getNumberOfPeriods()-1) { value = value.add(d.mult(s).mult(b)); }
		}
		return value.div(discount.getDiscountFactorAsRandomVariable(model, evaluationTime));
	}

	/** @return Accrued-period coupon amount, preserving fixed or projected rate dependencies. */
	public RandomVariable getCouponPaymentAsRandomVariable(final int periodIndex, final AnalyticModel model) {
		final ForwardCurve forward = model.getForwardCurve(forwardCurveName);
		if(forward == null && forwardCurveName != null && !forwardCurveName.isEmpty()) { throw new IllegalArgumentException("Missing forward curve " + forwardCurveName); }
		final RandomVariable rate = forward == null ? fixedCoupon : forward.getForwardAsRandomVariable(model, schedule.getFixing(periodIndex)).add(floatingSpread);
		return rate.mult(schedule.getPeriodLength(periodIndex));
	}

	/** Values promised cashflows under a reference curve plus a continuously compounded spread. */
	public RandomVariable getValueWithGivenSpreadOverCurveAsRandomVariable(final double evaluationTime, final Curve referenceCurve, final RandomVariable spread, final AnalyticModel model) {
		RandomVariable value = new Scalar(0);
		for(int i=0; i<schedule.getNumberOfPeriods(); i++) {
			final double payment = schedule.getPayment(i);
			if(payment <= evaluationTime) { continue; }
			final RandomVariable cashflow = i == schedule.getNumberOfPeriods()-1 ? getCouponPaymentAsRandomVariable(i, model).add(1) : getCouponPaymentAsRandomVariable(i, model);
			value = value.add(cashflow.mult(spread.mult(-payment).exp()).mult(referenceCurve.getValueAsRandomVariable(model, payment)));
		}
		return value;
	}
	/** Values promised cashflows with a passive spread. */
	public RandomVariable getValueWithGivenSpreadOverCurveAsRandomVariable(final double evaluationTime, final Curve referenceCurve, final double spread, final AnalyticModel model) {
		return getValueWithGivenSpreadOverCurveAsRandomVariable(evaluationTime, referenceCurve, new Scalar(spread), model);
	}
	/** Values promised cashflows at a continuously compounded yield. */
	public RandomVariable getValueWithGivenYieldAsRandomVariable(final double evaluationTime, final RandomVariable rate, final AnalyticModel model) {
		return getValueWithGivenSpreadOverCurveAsRandomVariable(evaluationTime, unitCurve(), rate, model);
	}
	/** Values promised cashflows at a passive yield. */
	public RandomVariable getValueWithGivenYieldAsRandomVariable(final double evaluationTime, final double rate, final AnalyticModel model) {
		return getValueWithGivenYieldAsRandomVariable(evaluationTime, new Scalar(rate), model);
	}

	/**
	 * Returns a deterministic spread with implicit first derivatives. The selected
	 * root must be bracketed in [-2,2]; missing roots and slopes below 1e-12 in
	 * price per decimal-rate units fail explicitly. Scenario inversion is unsupported.
	 */
	public RandomVariable getSpreadAsRandomVariable(final RandomVariable bondPrice, final Curve referenceCurve, final AnalyticModel model) {
		final double target = scalar(bondPrice);
		final int count = schedule.getNumberOfPeriods();
		final RandomVariable[] discountedCashflows = new RandomVariable[count];
		final double[] values = new double[count];
		for(int i=0; i<count; i++) {
			final double payment = schedule.getPayment(i);
			final RandomVariable cashflow = i == count-1 ? getCouponPaymentAsRandomVariable(i, model).add(1) : getCouponPaymentAsRandomVariable(i, model);
			discountedCashflows[i] = payment > 0 ? cashflow.mult(referenceCurve.getValueAsRandomVariable(model, payment)) : new Scalar(0);
			// Explicit inverse boundary: passive root search, with the input graph retained separately.
			values[i] = scalar(discountedCashflows[i]);
		}
		double low = -2.0, high = 2.0;
		double lowResidual = priceAtSpread(values, low)-target;
		final double highResidual = priceAtSpread(values, high)-target;
		if(!Double.isFinite(lowResidual) || !Double.isFinite(highResidual) || lowResidual*highResidual > 0.0) {
			throw new IllegalArgumentException("Bond spread root is not finitely bracketed in [-2,2].");
		}
		for(int i=0; i<100 && high-low > 1E-14; i++) {
			final double mid = 0.5*(low+high);
			final double residual = priceAtSpread(values, mid)-target;
			if((residual >= 0) == (lowResidual >= 0)) { low = mid; lowResidual = residual; } else { high = mid; }
		}
		final double root = 0.5*(low+high);
		double derivative = 0;
		RandomVariable price = new Scalar(0);
		for(int i=0; i<count; i++) {
			final double payment = schedule.getPayment(i);
			if(payment <= 0) { continue; }
			final double discountFactor = Math.exp(-root*payment);
			derivative -= payment*values[i]*discountFactor;
			price = price.add(discountedCashflows[i].mult(discountFactor));
		}
		if(!Double.isFinite(derivative) || Math.abs(derivative) < 1E-12) { throw new IllegalArgumentException("Degenerate bond spread inversion: price derivative " + derivative); }
		final RandomVariable residual = price.sub(bondPrice);
		if(Math.abs(scalar(residual)) > 1E-11*Math.max(1, Math.abs(target))) { throw new IllegalArgumentException("Bond spread inversion failed to converge."); }
		// Explicit first-order implicit rule ds/dx = -(partial_x PV - partial_x price)/partial_s PV.
		return residual.div(-derivative).add(root);
	}

	private double priceAtSpread(final double[] cashflows, final double spread) {
		double price = 0;
		for(int i=0; i<cashflows.length; i++) {
			if(schedule.getPayment(i) > 0) { price += cashflows[i]*Math.exp(-spread*schedule.getPayment(i)); }
		}
		return price;
	}

	/** Returns a spread for a passive target price. */
	public RandomVariable getSpreadAsRandomVariable(final double bondPrice, final Curve referenceCurve, final AnalyticModel model) { return getSpreadAsRandomVariable(new Scalar(bondPrice), referenceCurve, model); }
	/** Returns a continuously compounded yield with implicit first derivatives. */
	public RandomVariable getYieldAsRandomVariable(final RandomVariable bondPrice, final AnalyticModel model) { return getSpreadAsRandomVariable(bondPrice, unitCurve(), model); }
	/** Returns a yield for a passive target price. */
	public RandomVariable getYieldAsRandomVariable(final double bondPrice, final AnalyticModel model) { return getYieldAsRandomVariable(new Scalar(bondPrice), model); }
	/** Returns accrued interest under the schedule's day-count convention. */
	public RandomVariable getAccruedInterestAsRandomVariable(final LocalDate date, final AnalyticModel model) {
		final int i = schedule.getPeriodIndex(date);
		final Period period = schedule.getPeriod(i);
		return getCouponPaymentAsRandomVariable(i, model).mult(schedule.getDaycountconvention().getDaycountFraction(period.getPeriodStart(), date)/schedule.getPeriodLength(i));
	}
	/** Returns accrued interest at a time in the schedule's reference-date coordinates. */
	public RandomVariable getAccruedInterestAsRandomVariable(final double time, final AnalyticModel model) { return getAccruedInterestAsRandomVariable(FloatingpointDate.getDateFromFloatingPointDate(schedule.getReferenceDate(), time), model); }
	public Schedule getSchedule() { return schedule; }
	public String getDiscountCurveName() { return discountCurveName; }
	public String getForwardCurveName() { return forwardCurveName; }
	public String getSurvivalProbabilityCurveName() { return survivalProbabilityCurveName; }
	public String getBasisFactorCurveName() { return basisFactorCurveName; }
	public RandomVariable getFixedCouponAsRandomVariable() { return fixedCoupon; }
	public RandomVariable getFloatingSpreadAsRandomVariable() { return floatingSpread; }
	public RandomVariable getRecoveryRateAsRandomVariable() { return recoveryRate; }

	private static Curve optionalCurve(final AnalyticModel model, final String name) {
		if(name == null || name.isEmpty()) { return null; }
		final Curve curve = model.getCurve(name);
		if(curve == null) { throw new IllegalArgumentException("Missing curve " + name); }
		return curve;
	}
	private static Curve unitCurve() { return DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("unit", new double[] { 0, 1 }, new double[] { 1, 1 }); }
	private static double scalar(final RandomVariable value) {
		if(!value.isDeterministic() || !Double.isFinite(value.doubleValue())) { throw new IllegalArgumentException("Bond inverse requires finite deterministic values."); }
		return value.doubleValue();
	}
	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(final double evaluationTime, final AnalyticModel model) { return ScalarAdapter.toDouble(getValueAsRandomVariable(evaluationTime, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getCouponPayment(final int periodIndex, final AnalyticModel model) { return ScalarAdapter.toDouble(getCouponPaymentAsRandomVariable(periodIndex, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValueWithGivenSpreadOverCurve(final double evaluationTime,final Curve referenceCurve, final double spread, final AnalyticModel model) { return ScalarAdapter.toDouble(getValueWithGivenSpreadOverCurveAsRandomVariable(evaluationTime, referenceCurve, spread, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValueWithGivenYield(final double evaluationTime, final double rate, final AnalyticModel model) { return ScalarAdapter.toDouble(getValueWithGivenYieldAsRandomVariable(evaluationTime, rate, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getSpread(final double bondPrice, final Curve referenceCurve, final AnalyticModel model) { return ScalarAdapter.toDouble(getSpreadAsRandomVariable(bondPrice, referenceCurve, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getYield(final double bondPrice, final AnalyticModel model) { return ScalarAdapter.toDouble(getYieldAsRandomVariable(bondPrice, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getAccruedInterest(final LocalDate date, final AnalyticModel model) { return ScalarAdapter.toDouble(getAccruedInterestAsRandomVariable(date, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getAccruedInterest(final double time, final AnalyticModel model) { return ScalarAdapter.toDouble(getAccruedInterestAsRandomVariable(time, model)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getFixedCoupon() { return ScalarAdapter.toDouble(getFixedCouponAsRandomVariable()); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getFloatingSpread() { return ScalarAdapter.toDouble(getFloatingSpreadAsRandomVariable()); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getRecoveryRate() { return ScalarAdapter.toDouble(getRecoveryRateAsRandomVariable()); }


	@Override
	public String toString() {
		return "CouponBond [ScheduleFromPeriods=" + schedule
				+ ", discountCurveName=" + discountCurveName
				+ ", forwardtCurveName=" + forwardCurveName
				+ ", survivalProbabilityCurveName=" + survivalProbabilityCurveName
				+ ", basisFactorCurveName=" + basisFactorCurveName
				+ ", fixedCoupon=" + fixedCoupon
				+ ", floatingSpread=" + floatingSpread
				+ ", recoveryRate=" + recoveryRate + "]";
	}

}
