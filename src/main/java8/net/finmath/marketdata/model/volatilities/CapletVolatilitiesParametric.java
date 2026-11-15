package net.finmath.marketdata.model.volatilities;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.time.LocalDate;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * Integrated four-parameter volatility ((a+b*t)*exp(-c*t)+d).
 * All four parameters retain their first-order and pathwise dependencies, including
 * c=0. The exponential integral uses a convergent Taylor evaluation near zero
 * instead of freezing c. Maturity and time scaling are passive conventions.
 * The integrated root-mean-square output is interpreted in the supplied native
 * quoting convention, including PRICE as supported by the primitive API. Price
 * conversion diagnoses values outside the option inversion domain.
 * At an identically zero integrated shape the norm has no unique classical
 * derivative; this implementation selects the zero subgradient on each such path.
 * Negative or nonfinite computed integrated variance is diagnosed explicitly.
 */
public class CapletVolatilitiesParametric extends AbstractVolatilitySurfaceParametric {
	private final RandomVariable a,b,c,d;
	private final double timeScaling;

	/**
	 * Create a surface with selected RV parameters.
	 * @param name Surface identity.
	 * @param referenceDate Time origin.
	 * @param forwardCurve Underlying forward curve for quote conversion.
	 * @param discountCurve Discount curve for quote conversion.
	 * @param a Constant exponential coefficient.
	 * @param b Linear exponential coefficient.
	 * @param c Decay rate.
	 * @param d Constant volatility coefficient.
	 * @param timeScaling Positive time scale.
	 * @param quotingConvention Native quote convention, including PRICE.
	 */
	public CapletVolatilitiesParametric(final String name, final LocalDate referenceDate,
			final ForwardCurve forwardCurve, final DiscountCurve discountCurve,
			final RandomVariable a, final RandomVariable b, final RandomVariable c, final RandomVariable d,
			final double timeScaling, final QuotingConvention quotingConvention) {
		super(name,referenceDate,forwardCurve,discountCurve,quotingConvention,null);
		if(!Double.isFinite(timeScaling) || timeScaling <= 0 || quotingConvention == null) {
			throw new IllegalArgumentException("Positive time scale and native quote convention required.");
		}
		this.a=a; this.b=b; this.c=c; this.d=d; this.timeScaling=timeScaling;
	}

	/**
	 * Create a lognormal surface with unit time scale and no conversion curves.
	 * @param name Surface identity.
	 * @param referenceDate Time origin.
	 * @param a Constant exponential coefficient.
	 * @param b Linear exponential coefficient.
	 * @param c Decay rate.
	 * @param d Constant volatility coefficient.
	 */
	public CapletVolatilitiesParametric(final String name, final LocalDate referenceDate,
			final RandomVariable a, final RandomVariable b, final RandomVariable c, final RandomVariable d) {
		this(name,referenceDate,null,null,a,b,c,d,1,QuotingConvention.VOLATILITYLOGNORMAL);
	}

	/**
	 * Creates a lognormal surface with explicit conversion curves and time scaling.
	 * @param name Surface name.
	 * @param referenceDate Time origin.
	 * @param forwardCurve Underlying forward curve.
	 * @param discountCurve Associated discount curve.
	 * @param a Constant exponential coefficient.
	 * @param b Linear exponential coefficient.
	 * @param c Decay rate.
	 * @param d Constant volatility coefficient.
	 * @param timeScaling Positive passive time scale.
	 */
	public CapletVolatilitiesParametric(final String name, final LocalDate referenceDate,
			final ForwardCurve forwardCurve, final DiscountCurve discountCurve,
			final RandomVariable a, final RandomVariable b, final RandomVariable c, final RandomVariable d, final double timeScaling) {
		this(name,referenceDate,forwardCurve,discountCurve,a,b,c,d,timeScaling,QuotingConvention.VOLATILITYLOGNORMAL);
	}

	/**
	 * Creates a lognormal surface without conversion curves and with explicit time scaling.
	 * @param name Surface name.
	 * @param referenceDate Time origin.
	 * @param a Constant exponential coefficient.
	 * @param b Linear exponential coefficient.
	 * @param c Decay rate.
	 * @param d Constant volatility coefficient.
	 * @param timeScaling Positive passive time scale.
	 */
	public CapletVolatilitiesParametric(final String name, final LocalDate referenceDate,
			final RandomVariable a, final RandomVariable b, final RandomVariable c, final RandomVariable d, final double timeScaling) {
		this(name,referenceDate,null,null,a,b,c,d,timeScaling,QuotingConvention.VOLATILITYLOGNORMAL);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final double maturity, final double strike, final QuotingConvention convention) {
		return getValueAsRandomVariable(null,maturity,strike,convention);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double maturity, final double strike, final QuotingConvention convention) {
		return getValueAsRandomVariable(model,maturity,new Scalar(strike),convention);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double maturity, final RandomVariable strike, final QuotingConvention convention) {
		if(maturity <= 0) { return new Scalar(0); }
		final double t=maturity*timeScaling;
		final RandomVariable variance=a.squared().mult(moment(c.mult(2),t,0))
				.add(a.mult(b).mult(2).mult(moment(c.mult(2),t,1)))
				.add(b.squared().mult(moment(c.mult(2),t,2)))
				.add(a.mult(d).mult(2).mult(moment(c,t,0)))
				.add(b.mult(d).mult(2).mult(moment(c,t,1))).add(d.squared().mult(t));
		return convertFromToAsRandomVariable(model,maturity,strike,sqrtIntegratedVariance(variance.div(maturity)),getQuotingConvention(),convention);
	}

	@Override
	public RandomVariable[] getParameterAsRandomVariable() { return new RandomVariable[] {a,b,c,d}; }
	@Override
	public void setParameter(final RandomVariable[] parameter) { throw new UnsupportedOperationException("Immutable surface: use getCloneForParameter."); }
	@Override
	public CapletVolatilitiesParametric getCloneForParameter(final RandomVariable[] parameter) {
		if(parameter.length != 4) { throw new IllegalArgumentException("Four parameters required."); }
		return new CapletVolatilitiesParametric(getName(),getReferenceDate(),getForwardCurve(),getDiscountCurve(),
				parameter[0],parameter[1],parameter[2],parameter[3],timeScaling,getQuotingConvention());
	}

	/** Zero subgradient of the integrated norm at zero; the positive branch is unchanged. */
	static RandomVariable sqrtIntegratedVariance(final RandomVariable variance) {
		final RandomVariable passive = variance.getValues();
		final double minimum = passive.getMin();
		if(!Double.isFinite(minimum) || !Double.isFinite(passive.getMax()) || minimum < 0) {
			throw new IllegalArgumentException("Integrated variance must be nonnegative and finite on every path.");
		}
		if(minimum > 0) { return variance.sqrt(); }
		final RandomVariable one = new Scalar(1);
		// Only regime selection is passive. Keep a safe, connected RV expression on
		// zero paths so sqrt never generates infinity subsequently multiplied by zero.
		final RandomVariable positive = passive.mult(-1).choose(new Scalar(0),one);
		return variance.mult(positive).add(one.sub(positive)).sqrt().mult(positive);
	}

	private static RandomVariable moment(final RandomVariable decay, final double t, final int order) {
		final RandomVariable x=decay.mult(t);
		// Passive numerical-regime selection only; both economic branches remain RV expressions.
		final RandomVariable small=x.getValues().abs().sub(0.1).choose(new Scalar(0),new Scalar(1));
		final RandomVariable safe=x.add(small);
		RandomVariable integral=safe.mult(-1).exp().mult(-1).add(1).div(safe);
		for(int k=1;k<=order;k++) { integral=integral.mult(k).sub(safe.mult(-1).exp()).div(safe); }
		RandomVariable term=new Scalar(1), series=term.div(order+1);
		// Avoid evaluating powers at large x on the inactive Taylor branch.
		final RandomVariable seriesX=x.mult(small);
		for(int j=1;j<=16;j++) { term=term.mult(seriesX).div(-j); series=series.add(term.div(j+order+1)); }
		return series.mult(small).add(integral.mult(small.mult(-1).add(1))).mult(Math.pow(t,order+1));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public CapletVolatilitiesParametric(
			final String name,
			final LocalDate referenceDate,
			final ForwardCurve forwardCurve,
			final DiscountCurve discountCurve,
			final double a, final double b, final double c, final double d, final double timeScaling, final QuotingConvention quotingConvention) {
		this(name, referenceDate, forwardCurve, discountCurve, ScalarAdapter.toRandomVariable(a), ScalarAdapter.toRandomVariable(b), ScalarAdapter.toRandomVariable(c), ScalarAdapter.toRandomVariable(d), timeScaling, quotingConvention);
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public CapletVolatilitiesParametric(final String name, final LocalDate referenceDate,
			final ForwardCurve forwardCurve,
			final DiscountCurve discountCurve,
			final double a, final double b, final double c, final double d, final double timeScaling) {
		this(name, referenceDate, forwardCurve, discountCurve, ScalarAdapter.toRandomVariable(a), ScalarAdapter.toRandomVariable(b), ScalarAdapter.toRandomVariable(c), ScalarAdapter.toRandomVariable(d), timeScaling);
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public CapletVolatilitiesParametric(final String name, final LocalDate referenceDate,
			final double a, final double b, final double c, final double d, final double timeScaling) {
		this(name, referenceDate, ScalarAdapter.toRandomVariable(a), ScalarAdapter.toRandomVariable(b), ScalarAdapter.toRandomVariable(c), ScalarAdapter.toRandomVariable(d), timeScaling);
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public CapletVolatilitiesParametric(final String name, final LocalDate referenceDate, final double a, final double b, final double c, final double d) {
		this(name, referenceDate, ScalarAdapter.toRandomVariable(a), ScalarAdapter.toRandomVariable(b), ScalarAdapter.toRandomVariable(c), ScalarAdapter.toRandomVariable(d));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getValue(final double maturity, final double strike, final QuotingConvention quotingConvention) {
		return ScalarAdapter.toDouble(getValueAsRandomVariable(maturity, strike, quotingConvention));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getValue(final AnalyticModel model, final double maturity, final double strike, final QuotingConvention quotingConvention) {
		return ScalarAdapter.toDouble(getValueAsRandomVariable(model, maturity, strike, quotingConvention));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double[] getParameter() {
		return ScalarAdapter.toDoubleArray(getParameterAsRandomVariable());
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public void setParameter(final double[] parameter) {
		setParameter(ScalarAdapter.toRandomVariableArray(parameter));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public AbstractVolatilitySurfaceParametric getCloneForParameter(final double[] value) throws CloneNotSupportedException {
		return getCloneForParameter(ScalarAdapter.toRandomVariableArray(value));
	}
}
