/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 21.05.2014
 */

package net.finmath.marketdata.model.curves;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.time.LocalDate;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.stochastic.RandomVariable;

/**
 * A piecewise curve. The curve consists of a base curve and a second curve.
 * If the <code>time</code> parameter of the {@link #getValueAsRandomVariable(AnalyticModel, double)}
 * method falls inside a pre-defined open interval, it is delegated to the second curve,
 * otherwise it is delegated to the base curve.
 *
 * @author Christian Fries
 * @version 1.0
 */
public class PiecewiseCurve extends AbstractCurve implements Curve {

	private static final long serialVersionUID = 8846923173857477343L;

	private Curve	baseCurve;
	private final Curve	fixedPartCurve;

	private final double fixedPartStartTime;
	private final double fixedPartEndTime;


	/**
	 * A builder (following the builder pattern) for PiecewiseCurve objects.
	 * Allows to successively construct a curve object by adding points to its base points.
	 *
	 * @author Christian Fries
	 */
	public static class Builder extends CurveInterpolation.Builder implements CurveBuilder {

		private PiecewiseCurve			curve = null;

		/**
		 * Create a CurveBuilder from a given piecewiseCurve
		 *
		 * @param piecewiseCurve The piecewise curve from which to copy the fixed part upon build().
		 * @throws CloneNotSupportedException Thrown, when the base curve could not be cloned.
		 */
		public Builder(final PiecewiseCurve piecewiseCurve) throws CloneNotSupportedException {
			super((CurveInterpolation)(piecewiseCurve.baseCurve));
			curve = piecewiseCurve;
		}

		@Override
		public Curve build() throws CloneNotSupportedException {
			final PiecewiseCurve buildCurve;
			try {
				buildCurve = curve.clone();
			} catch(final CloneNotSupportedException exception) {
				throw new IllegalStateException("Base curve cannot be cloned.", exception);
			}
			buildCurve.baseCurve = super.build();
			curve = null;
			return buildCurve;
		}
	}

	public PiecewiseCurve(final Curve curve,
			final Curve fixedPartCurve, final double fixedPartStartTime,
			final double fixedPartEndTime) {
		super(curve.getName(), curve.getReferenceDate());
		baseCurve = curve;
		this.fixedPartCurve = fixedPartCurve;
		this.fixedPartStartTime = fixedPartStartTime;
		this.fixedPartEndTime = fixedPartEndTime;
	}

	@Override
	public RandomVariable[] getParameterAsRandomVariable() {
		return baseCurve.getParameterAsRandomVariable();
	}

	@Override
	public void setParameter(final RandomVariable[] parameter) {
		baseCurve.setParameter(parameter);
	}

	@Override
	public String getName() {
		return baseCurve.getName();
	}

	@Override
	public LocalDate getReferenceDate() {
		return baseCurve.getReferenceDate();
	}

	/**
	 * @return the baseCurve
	 */
	public Curve getBaseCurve() {
		return baseCurve;
	}

	/**
	 * @return the fixedPartCurve
	 */
	public Curve getFixedPartCurve() {
		return fixedPartCurve;
	}

	/**
	 * @return the fixedPartStartTime
	 */
	public double getFixedPartStartTime() {
		return fixedPartStartTime;
	}

	/**
	 * @return the fixedPartEndTime
	 */
	public double getFixedPartEndTime() {
		return fixedPartEndTime;
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final double time) {
		return getValueAsRandomVariable(null, time);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double time) {
		if(time >fixedPartStartTime && time < fixedPartEndTime) {
			return fixedPartCurve.getValueAsRandomVariable(model, time);
		}
		else {
			return baseCurve.getValueAsRandomVariable(model, time);
		}
	}

	@Override
	public Curve getCloneForParameter(final RandomVariable[] value) throws CloneNotSupportedException {
		final PiecewiseCurve newCurve = clone();
		newCurve.baseCurve = baseCurve.getCloneForParameter(value);

		return newCurve;
	}

	@Override
	public PiecewiseCurve clone() throws CloneNotSupportedException {
		return new PiecewiseCurve((Curve) baseCurve.clone(), fixedPartCurve, fixedPartStartTime, fixedPartEndTime);
	}

	@Override
	public Builder getCloneBuilder() throws CloneNotSupportedException {
		return new Builder(this);
	}

	@Override
	public String toString() {
		return "ForwardCurveWithFixings [getBaseCurve()=" + getBaseCurve()
		+ ", getFixedPartCurve()=" + getFixedPartCurve()
		+ ", getFixedPartStartTime()=" + getFixedPartStartTime()
		+ ", getFixedPartEndTime()=" + getFixedPartEndTime()
		+ ", toString()=" + super.toString() + "]";
	}

	/** Legacy passive scalar adapter to the RV implementation. */
	public double[] getParameter() { return ScalarAdapter.toDoubleArray(getParameterAsRandomVariable()); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public void setParameter(final double[] parameter) { setParameter(ScalarAdapter.toRandomVariableArray(parameter)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(final double time) { return ScalarAdapter.toDouble(getValueAsRandomVariable(time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(final AnalyticModel model, final double time) { return ScalarAdapter.toDouble(getValueAsRandomVariable(model, time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public Curve getCloneForParameter(final double[] value) throws CloneNotSupportedException  { return getCloneForParameter(ScalarAdapter.toRandomVariableArray(value)); }
}
