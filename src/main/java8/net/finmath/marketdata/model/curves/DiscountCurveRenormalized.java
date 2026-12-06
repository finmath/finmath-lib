/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 25.08.2017
 */
package net.finmath.marketdata.model.curves;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.io.IOException;
import java.io.Serializable;
import java.time.LocalDate;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.stochastic.RandomVariable;
import net.finmath.time.FloatingpointDate;

/**
 * A discount curve \( t \mapsto df(t) \) with property \( df(t_{0}) = 1 \) for a given
 * \( t_{0} \) derived from a base discount curve by a constant skaling.
 *
 * @author Christian Fries
 * @version 1.0
 */
public class DiscountCurveRenormalized implements DiscountCurve, Serializable {

	private static final long serialVersionUID = -7603795467908495733L;

	private final String name;
	private final LocalDate referenceDate;
	private final LocalDate spotDate;
	private final String baseCurveName;

	private transient double spotOffset;

	public DiscountCurveRenormalized(final String name, final LocalDate referenceDate, final LocalDate spotDate, final String baseCurveName) {
		super();
		this.name = name;
		this.referenceDate = referenceDate;
		this.spotDate = spotDate;
		this.baseCurveName = baseCurveName;
		spotOffset = FloatingpointDate.getFloatingPointDateFromDate(referenceDate, spotDate);
	}

	@Override
	public String getName() {
		return name;
	}

	@Override
	public LocalDate getReferenceDate() {
		return referenceDate;
	}

	@Override
	public RandomVariable getValue(final double time) {
		return getDiscountFactor(time);
	}

	@Override
	public RandomVariable getValue(final AnalyticModel model, final double time) {
		return getDiscountFactor(model, time);
	}

	@Override
	public CurveBuilder getCloneBuilder() {
		throw new UnsupportedOperationException("Method not supported.");
	}

	@Override
	public Curve getCloneForParameter(final RandomVariable[] value) throws CloneNotSupportedException {
		throw new UnsupportedOperationException("Method not supported.");
	}

	@Override
	public RandomVariable[] getParameter() {
		throw new UnsupportedOperationException("Method not supported.");
	}

	@Override
	public void setParameter(final RandomVariable[] parameter) {
		throw new UnsupportedOperationException("Method not supported.");
	}

	@Override
	public RandomVariable getDiscountFactor(final double maturity) {
		return getDiscountFactor(null, maturity);
	}

	@Override
	public RandomVariable getDiscountFactor(final AnalyticModel model, final double maturity) {
		return model.getDiscountCurve(baseCurveName).getDiscountFactor(model, maturity)
				.div(model.getDiscountCurve(baseCurveName).getDiscountFactor(model, spotOffset));
	}

	@Override
	public DiscountCurveRenormalized clone() {
		return new DiscountCurveRenormalized(getName(), getReferenceDate(), spotDate, baseCurveName);
	}

	private void readObject(final java.io.ObjectInputStream in) throws ClassNotFoundException, IOException {
		in.defaultReadObject();
		// initialization of transients
		spotOffset = FloatingpointDate.getFloatingPointDateFromDate(referenceDate, spotDate);
	}

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValueAsDouble(final double time) { return ScalarAdapter.toDouble(getValue(time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValueAsDouble(final AnalyticModel model, final double time) { return ScalarAdapter.toDouble(getValue(model, time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public Curve getCloneForParameter(final double[] value) throws CloneNotSupportedException  { return getCloneForParameter(ScalarAdapter.toRandomVariableArray(value)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double[] getParameterAsDouble() { return ScalarAdapter.toDoubleArray(getParameter()); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public void setParameter(final double[] parameter) { setParameter(ScalarAdapter.toRandomVariableArray(parameter)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getDiscountFactorAsDouble(final double maturity) { return ScalarAdapter.toDouble(getDiscountFactor(maturity)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getDiscountFactorAsDouble(final AnalyticModel model, final double maturity) { return ScalarAdapter.toDouble(getDiscountFactor(model, maturity)); }
}
