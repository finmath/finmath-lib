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
	public RandomVariable getValueAsRandomVariable(final double time) {
		return getDiscountFactorAsRandomVariable(time);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double time) {
		return getDiscountFactorAsRandomVariable(model, time);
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
	public RandomVariable[] getParameterAsRandomVariable() {
		throw new UnsupportedOperationException("Method not supported.");
	}

	@Override
	public void setParameter(final RandomVariable[] parameter) {
		throw new UnsupportedOperationException("Method not supported.");
	}

	@Override
	public RandomVariable getDiscountFactorAsRandomVariable(final double maturity) {
		return getDiscountFactorAsRandomVariable(null, maturity);
	}

	@Override
	public RandomVariable getDiscountFactorAsRandomVariable(final AnalyticModel model, final double maturity) {
		return model.getDiscountCurve(baseCurveName).getDiscountFactorAsRandomVariable(model, maturity)
				.div(model.getDiscountCurve(baseCurveName).getDiscountFactorAsRandomVariable(model, spotOffset));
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
	public double getValue(final double time) { return ScalarAdapter.toDouble(getValueAsRandomVariable(time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(final AnalyticModel model, final double time) { return ScalarAdapter.toDouble(getValueAsRandomVariable(model, time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public Curve getCloneForParameter(final double[] value) throws CloneNotSupportedException  { return getCloneForParameter(ScalarAdapter.toRandomVariableArray(value)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double[] getParameter() { return ScalarAdapter.toDoubleArray(getParameterAsRandomVariable()); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public void setParameter(final double[] parameter) { setParameter(ScalarAdapter.toRandomVariableArray(parameter)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getDiscountFactor(final double maturity) { return ScalarAdapter.toDouble(getDiscountFactorAsRandomVariable(maturity)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getDiscountFactor(final AnalyticModel model, final double maturity) { return ScalarAdapter.toDouble(getDiscountFactorAsRandomVariable(model, maturity)); }
}
