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
 * A discount curve derived from other discount curves by multiplying the discount factors.
 *
 * <p>This derived curve has no independent parameter vector. Component RV
 * dependencies remain active. Object-based constructors retain those specific
 * immutable component snapshots; name-based constructors, where offered, resolve
 * components from the valuation model on each call.
 *
 * @author Christian Fries
 * @version 1.1
 */
public class DiscountCurveFromProductOfCurves extends AbstractCurve implements Serializable, DiscountCurve {

	private static final long serialVersionUID = 6643801855646089707L;

	private final String[] curveNames;
	private final DiscountCurve[] curves;

	/**
	 * Create a discount curve using one or more curves.
	 *
	 * The product curve is generated dynamically by looking up the given curveNames in the model passed
	 * to the method {@link #getDiscountFactorAsRandomVariable(AnalyticModel, double)}.
	 *
	 * @param name The name of this curve.
	 * @param referenceDate The reference date of this curve.
	 * @param curveNames Argument list or array of curve names.
	 */
	public DiscountCurveFromProductOfCurves(final String name, final LocalDate referenceDate, final String... curveNames) {
		super(name, referenceDate);

		this.curveNames = curveNames.clone();
		this.curves = null;
	}

	/**
	 * Create a discount curve using one or more given curves.
	 *
	 * @param name The name of this curve.
	 * @param referenceDate The reference date of this curve.
	 * @param curves Argument list or array of curves.
	 */
	public DiscountCurveFromProductOfCurves(final String name, final LocalDate referenceDate, final DiscountCurve... curves) {
		super(name, referenceDate);

		this.curveNames = null;
		this.curves = curves.clone();
	}

	@Override
	public RandomVariable getDiscountFactorAsRandomVariable(final double maturity) {
		return getDiscountFactorAsRandomVariable(null, maturity);
	}

	@Override
	public RandomVariable getDiscountFactorAsRandomVariable(final AnalyticModel model, final double maturity) {
		RandomVariable discountFactor = new Scalar(1.0);

		if(curveNames != null) {
			if(model == null) {
				throw new IllegalArgumentException("This object requires that a reference to an AnalyticModel is passed to a call this method.");
			}

			for(final String curveName : curveNames) {
				discountFactor = discountFactor.mult(model.getDiscountCurve(curveName).getDiscountFactorAsRandomVariable(model, maturity));
			}
		}
		else {
			for(final DiscountCurve curve : curves) {
				discountFactor = discountFactor.mult(curve.getDiscountFactorAsRandomVariable(model, maturity));
			}
		}

		return discountFactor;
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double time) {
		return getDiscountFactorAsRandomVariable(model, time);
	}


	@Override
	public RandomVariable[] getParameterAsRandomVariable() {
		return null;
	}

	@Override
	public void setParameter(final RandomVariable[] parameter) {
	}

	@Override
	public CurveBuilder getCloneBuilder() {
		throw new UnsupportedOperationException("Product curves have no point builder; modify their component curves.");
	}

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getDiscountFactor(final double maturity) { return ScalarAdapter.toDouble(getDiscountFactorAsRandomVariable(maturity)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getDiscountFactor(final AnalyticModel model, final double maturity) { return ScalarAdapter.toDouble(getDiscountFactorAsRandomVariable(model, maturity)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(final AnalyticModel model, final double time) { return ScalarAdapter.toDouble(getValueAsRandomVariable(model, time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double[] getParameter() { return ScalarAdapter.toDoubleArray(getParameterAsRandomVariable()); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public void setParameter(final double[] parameter) { setParameter(ScalarAdapter.toRandomVariableArray(parameter)); }
}
