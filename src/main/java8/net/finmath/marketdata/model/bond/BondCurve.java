package net.finmath.marketdata.model.bond;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.time.LocalDate;
import java.util.Arrays;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.curves.AbstractCurve;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.CurveBuilder;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.stochastic.RandomVariable;

/**
 * Product of reference and spread curves, each represented by discount factors or
 * zero rates. Embedded curve parameters are ordered reference first, spread second.
 * All transformations preserve dependencies and pass the model to both children.
 * Unlike the primitive baseline, name and reference date use the initialized base
 * fields instead of uninitialized shadow fields.
 */
public class BondCurve extends AbstractCurve implements DiscountCurve {
	private static final long serialVersionUID = -7832169179168188306L;
	/** Representation of reference and spread curves, respectively. */
	public enum Type {
		DISCOUNTFACTOR_DISCOUNTFACTOR, ZERORATE_DISCOUNTFACTOR,
		DISCOUNTFACTOR_ZERORATE, ZERORATE_ZERORATE
	}
	private final Curve referenceCurve;
	private final Curve spreadCurve;
	private final Type type;

	/** Creates a bond curve with dependency-preserving embedded component curves. */
	public BondCurve(final String name, final LocalDate referenceDate, final Curve referenceCurve, final Curve spreadCurve, final Type type) {
		super(name, referenceDate);
		this.referenceCurve = referenceCurve;
		this.spreadCurve = spreadCurve;
		this.type = type;
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double time) {
		RandomVariable reference = referenceCurve.getValueAsRandomVariable(model, time);
		RandomVariable spread = spreadCurve.getValueAsRandomVariable(model, time);
		if(type == Type.ZERORATE_DISCOUNTFACTOR || type == Type.ZERORATE_ZERORATE) { reference = reference.mult(-time).exp(); }
		if(type == Type.DISCOUNTFACTOR_ZERORATE || type == Type.ZERORATE_ZERORATE) { spread = spread.mult(-time).exp(); }
		return reference.mult(spread);
	}
	@Override
	public RandomVariable getDiscountFactorAsRandomVariable(final double time) { return getValueAsRandomVariable(time); }
	@Override
	public RandomVariable getDiscountFactorAsRandomVariable(final AnalyticModel model, final double time) { return getValueAsRandomVariable(model, time); }
	public RandomVariable getZeroRateAsRandomVariable(final double maturity) {
		return maturity == 0.0 ? getZeroRateAsRandomVariable(1E-14) : getValueAsRandomVariable(maturity).log().div(-maturity);
	}
	public Curve getReferenceCurve() { return referenceCurve; }
	public Curve getSpreadCurve() { return spreadCurve; }
	public String getType() { return type.toString(); }
	@Override
	public RandomVariable[] getParameterAsRandomVariable() {
		final RandomVariable[] reference = parameters(referenceCurve), spread = parameters(spreadCurve);
		final RandomVariable[] result = Arrays.copyOf(reference, reference.length+spread.length);
		System.arraycopy(spread, 0, result, reference.length, spread.length);
		return result;
	}
	@Override
	public BondCurve getCloneForParameter(final RandomVariable[] parameter) throws CloneNotSupportedException {
		final int referenceLength = parameters(referenceCurve).length, spreadLength = parameters(spreadCurve).length;
		if(parameter.length != referenceLength+spreadLength) { throw new IllegalArgumentException("Wrong bond-curve parameter dimension."); }
		return new BondCurve(getName(), getReferenceDate(), referenceLength == 0 ? referenceCurve : referenceCurve.getCloneForParameter(Arrays.copyOfRange(parameter, 0, referenceLength)),
				spreadLength == 0 ? spreadCurve : spreadCurve.getCloneForParameter(Arrays.copyOfRange(parameter, referenceLength, parameter.length)), type);
	}
	@Override
	public void setParameter(final RandomVariable[] parameter) { throw new UnsupportedOperationException("Use getCloneForParameter on immutable bond curves."); }
	@Override
	public CurveBuilder getCloneBuilder() { throw new UnsupportedOperationException("A derived bond curve has no interpolation-point builder; clone its component parameters."); }
	private static RandomVariable[] parameters(final Curve curve) {
		final RandomVariable[] parameters = curve.getParameterAsRandomVariable();
		return parameters == null ? new RandomVariable[0] : parameters;
	}
	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(final double time) { return ScalarAdapter.toDouble(getValueAsRandomVariable(time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(final AnalyticModel model, final double time) { return ScalarAdapter.toDouble(getValueAsRandomVariable(model, time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getDiscountFactor(final double time) { return ScalarAdapter.toDouble(getDiscountFactorAsRandomVariable(time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getDiscountFactor(final AnalyticModel model, final double time) { return ScalarAdapter.toDouble(getDiscountFactorAsRandomVariable(model, time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getZeroRate(final double maturity) { return ScalarAdapter.toDouble(getZeroRateAsRandomVariable(maturity)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double[] getParameter() { return ScalarAdapter.toDoubleArray(getParameterAsRandomVariable()); }

	@Override
	public BondCurve getCloneForParameter(final double[] parameter) throws CloneNotSupportedException {
		return getCloneForParameter(ScalarAdapter.toRandomVariableArray(parameter));
	}
	@Override
	public void setParameter(final double[] parameter) { setParameter(ScalarAdapter.toRandomVariableArray(parameter)); }

}
