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
import net.finmath.stochastic.Scalar;

/**
 * A curve derived from other curves by multiplying the values.
 *
 * <p>This derived curve has no independent parameter vector. Component RV
 * dependencies remain active. Object-based constructors retain those specific
 * immutable component snapshots; name-based constructors, where offered, resolve
 * components from the valuation model on each call.
 *
 * @author Christian Fries
 * @version 1.0
 */
public class CurveFromProductOfCurves extends AbstractCurve implements Serializable, Curve {

	private static final long serialVersionUID = 8850409340966149755L;

	private final Curve[] curves;

	/**
	 * Create a curve using one or more curves.
	 *
	 * @param name The name of this curve.
	 * @param referenceDate The reference date of this curve.
	 * @param curves Argument list or array of curves.
	 */
	public CurveFromProductOfCurves(final String name, final LocalDate referenceDate, final Curve... curves) {
		super(name, referenceDate);

		this.curves = curves.clone();
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double time) {
		RandomVariable value = new Scalar(1.0);

		for(final Curve curve : curves) {
			value = value.mult(curve.getValueAsRandomVariable(model, time));
		}

		return value;
	}


	@Override
	public RandomVariable[] getParameterAsRandomVariable() {
		return null;
	}

	@Override
	public void setParameter(final RandomVariable[] parameter) {
	}

	@Override
	public CurveBuilder getCloneBuilder() throws CloneNotSupportedException {
		throw new CloneNotSupportedException("Cloning is unsupported for this curve.");
	}

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(final AnalyticModel model, final double time) { return ScalarAdapter.toDouble(getValueAsRandomVariable(model, time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double[] getParameter() { return ScalarAdapter.toDoubleArray(getParameterAsRandomVariable()); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public void setParameter(final double[] parameter) { setParameter(ScalarAdapter.toRandomVariableArray(parameter)); }
}
