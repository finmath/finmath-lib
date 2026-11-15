/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 22.05.2014
 */

package net.finmath.marketdata.model.curves;

import net.finmath.marketdata.internal.ScalarAdapter;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.stochastic.RandomVariable;

/**
 * Uses the fixed-part curve on an open fixing-time interval and the base curve
 * at its boundaries and outside. Historical fixing inputs should be supplied as
 * passive RVs for future market risk. Multiplying such an observation by an
 * active discount factor retains discount risk.
 *
 * @author Christian Fries
 *
 * @version 1.0
 */
public class ForwardCurveWithFixings extends PiecewiseCurve implements ForwardCurve {

	private static final long serialVersionUID = -6192098475095644443L;

	/**
	 * Create a piecewise forward curve.
	 *
	 * @param curveInterface Base curve, to be used by default.
	 * @param fixedPartCurve CurveFromInterpolationPoints to be used for the open time interval from fixedPartStartTime to fixedPartEndTime.
	 * @param fixedPartStartTime Start time of the interval where we use the fixedPartCurve.
	 * @param fixedPartEndTime End time of the interval where we use the fixedPartCurve.
	 */
	public ForwardCurveWithFixings(final ForwardCurve curveInterface, final ForwardCurve fixedPartCurve, final double fixedPartStartTime, final double fixedPartEndTime) {
		super(curveInterface, fixedPartCurve, fixedPartStartTime, fixedPartEndTime);
	}

	@Override
	public RandomVariable getForwardAsRandomVariable(final AnalyticModel model, final double fixingTime) {
		if(fixingTime > this.getFixedPartStartTime() && fixingTime < this.getFixedPartEndTime()) {
			return ((ForwardCurve)getFixedPartCurve()).getForwardAsRandomVariable(model, fixingTime);
		}
		else {
			return ((ForwardCurve)getBaseCurve()).getForwardAsRandomVariable(model, fixingTime);
		}
	}

	@Override
	public RandomVariable getForwardAsRandomVariable(final AnalyticModel model, final double fixingTime, final double paymentOffset) {
		if(fixingTime > this.getFixedPartStartTime() && fixingTime < this.getFixedPartEndTime()) {
			return ((ForwardCurve)getFixedPartCurve()).getForwardAsRandomVariable(model, fixingTime, paymentOffset);
		}
		else {
			return ((ForwardCurve)getBaseCurve()).getForwardAsRandomVariable(model, fixingTime, paymentOffset);
		}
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
	public String getDiscountCurveName() {
		return ((ForwardCurve)getBaseCurve()).getDiscountCurveName();
	}

	@Override
	public double getPaymentOffset(final double fixingTime) {
		return ((ForwardCurve)getBaseCurve()).getPaymentOffset(fixingTime);
	}

	@Override
	public Curve getCloneForParameter(final RandomVariable[] value) throws CloneNotSupportedException {
		return new ForwardCurveWithFixings((ForwardCurve)getBaseCurve().getCloneForParameter(value), (ForwardCurve)getFixedPartCurve(), getFixedPartStartTime(), getFixedPartEndTime());
	}

	@Override
	public ForwardCurveWithFixings clone() throws CloneNotSupportedException {
		return new ForwardCurveWithFixings((ForwardCurve)getBaseCurve().clone(), (ForwardCurve)getFixedPartCurve(), getFixedPartStartTime(), getFixedPartEndTime());
	}

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getForward(final AnalyticModel model, final double fixingTime) { return ScalarAdapter.toDouble(getForwardAsRandomVariable(model, fixingTime)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getForward(final AnalyticModel model, final double fixingTime, final double paymentOffset) { return ScalarAdapter.toDouble(getForwardAsRandomVariable(model, fixingTime, paymentOffset)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double[] getForwards(final AnalyticModel model, final double[] fixingTimes) { return ScalarAdapter.toDoubleArray(getForwardsAsRandomVariable(model, fixingTimes)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public Curve getCloneForParameter(final double[] value) throws CloneNotSupportedException  { return getCloneForParameter(ScalarAdapter.toRandomVariableArray(value)); }
}
