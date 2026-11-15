/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 20.05.2005
 */
package net.finmath.marketdata.model.curves;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Arrays;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * Implementation of a discount factor curve given by a Nelson-Siegel-Svensson (NSS) parameterization.
 * In the NSS parameterization the zero rate \( r(T) \) is given by
 *
 * \[ r(T) = \beta_0 + \beta_1 \frac{1-x_0}{T/\tau_0} + \beta_2 ( \frac{1-x_0}{T/\tau_0} - x_0) + \beta_3 ( \frac{1-x_1}{T/\tau_1} - x_1) \]
 *
 * where \( x_0 = \exp(-T/\tau_0) \) and \( x_1 = \exp(-T/\tau_1) \).
 *
 * The sub-family of curves with \( \beta_3 = 0 \) is called Nelson-Siegel parameterization.
 *
 * Note: This is a time-parameterized model. The finmath lib library uses an internal mapping from date to times \( t \).
 * This mapping does not necessarily need to correspond with the curves understanding for the parameter \( T \).
 * For that reason this class allows to re-scale the time parameter. Currently only a simple re-scaling factor is
 * supported.
 *
 * The parameter T used in the parameterization is given by <code>T = timeScaling * t</code>, where t is the maturity as an ACT/365
 * year fraction from the given reference date.
 *
 * <p>All six numeric parameters may be active RVs. Parameter arrays are copied
 * without replacing their dependency identities. For a nonpositive decay
 * parameter tau the corresponding loadings are zero, matching the primitive
 * convention; the local derivative holds that regime fixed, including at zero.
 * Near zero maturity a stable loading expansion is used, and getZeroRateAsRandomVariable(0)
 * returns the analytic limit rather than a small-time discount-factor quotient.
 *
 * @author Christian Fries
 * @version 1.0
 */
public class DiscountCurveNelsonSiegelSvensson extends AbstractCurve implements Serializable, DiscountCurve {

	private static final long serialVersionUID = 8024640795839972709L;
	private static final java.io.ObjectStreamField[] serialPersistentFields = {
			new java.io.ObjectStreamField("timeScaling",double.class),
			new java.io.ObjectStreamField("parameter",double[].class),
			new java.io.ObjectStreamField("randomVariableParameter",RandomVariable[].class)
	};

	private double	timeScaling;
	private RandomVariable[]	parameter;

	/**
	 * Create a discount curve using a Nelson-Siegel-Svensson parametrization.
	 *
	 * @param name The name of the curve (the curve can be referenced under this name, if added to an <code>AnalyticModelFromCuvesAndVols</code>.
	 * @param referenceDate The reference date of this curve, i.e. the date associated with t=0.
	 * @param parameter The Nelson-Siegel-Svensson parameters in the order \( ( \beta_0, \beta_1, \beta_2, \beta_3, \tau_0, \tau_1 ) \).
	 * @param timeScaling The time parameter argument rescaling. See {@link #getDiscountFactorAsRandomVariable(AnalyticModel, double)}.
	 */
	public DiscountCurveNelsonSiegelSvensson(final String name, final LocalDate referenceDate, final RandomVariable[] parameter, final double timeScaling) {
		super(name, referenceDate);
		this.timeScaling = timeScaling;

		if(parameter == null || parameter.length != 6) {
			throw new IllegalArgumentException("NSS requires six parameters.");
		}
		this.parameter = parameter.clone();
	}

	@Override
	public RandomVariable getDiscountFactorAsRandomVariable(final double maturity)
	{
		return getDiscountFactorAsRandomVariable(null, maturity);
	}

	/**
	 * Return the discount factor within a given model context for a given maturity.
	 * @param model The model used as a context (not required for this class).
	 * @param maturity The maturity in terms of ACT/365 daycount form this curve reference date. Note that this parameter might get rescaled to a different time parameter.
	 * @see net.finmath.marketdata.model.curves.DiscountCurve#getDiscountFactorAsRandomVariable(net.finmath.marketdata.model.AnalyticModel, double)
	 */
	@Override
	public RandomVariable getDiscountFactorAsRandomVariable(final AnalyticModel model, double maturity)
	{
		return zeroRate(maturity*timeScaling).mult(-maturity*timeScaling).exp();
	}

	private RandomVariable zeroRate(final double maturity) {
		final RandomVariable[] first = factors(parameter[4], maturity);
		final RandomVariable[] second = factors(parameter[5], maturity);
		return parameter[0].add(parameter[1].mult(first[1]))
				.add(parameter[2].mult(first[1].sub(first[0])))
				.add(parameter[3].mult(second[1].sub(second[0])));
	}

	/* Nonpositive decay parameters select the primitive API's zero-factor regime.
	 * The regime mask has zero derivative, including at the transition tau=0.
	 * Small positive maturity/tau uses a Taylor expansion to avoid cancellation.
	 */
	private static RandomVariable[] factors(final RandomVariable tau, final double maturity) {
		final RandomVariable one = new Scalar(1.0);
		final RandomVariable mask = tau.getValues().mult(-1).choose(new Scalar(0.0), one);
		final RandomVariable safeTau = tau.mult(mask).add(mask.mult(-1).add(1));
		final RandomVariable z = safeTau.invert().mult(maturity);
		final RandomVariable exponential = z.mult(-1).exp();
		RandomVariable loading = one;
		if(maturity > 0) {
			final RandomVariable small = z.getValues().sub(1E-4).choose(new Scalar(0.0), one);
			final RandomVariable polynomial = z.mult(-1.0/5040).add(1.0/720).mult(z).sub(1.0/120)
					.mult(z).add(1.0/24).mult(z).sub(1.0/6).mult(z).add(0.5).mult(z).mult(-1).add(1);
			loading = polynomial.mult(small).add(exponential.mult(-1).add(1).div(z).mult(small.mult(-1).add(1)));
		}
		return new RandomVariable[] { exponential.mult(mask), loading.mult(mask) };
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double time) {
		return getDiscountFactorAsRandomVariable(model, time);
	}

	/**
	 * Returns the zero rate for a given maturity, i.e., -ln(df(T)) / T where T is the given maturity and df(T) is
	 * the discount factor at time $T$.
	 *
	 * @param maturity The given maturity.
	 * @return The zero rate.
	 */
	public RandomVariable getZeroRateAsRandomVariable(final double maturity)
	{
		return zeroRate(maturity*timeScaling).mult(timeScaling);
	}

	/**
	 * Returns the zero rates for a given vector maturities.
	 *
	 * @param maturities The given maturities.
	 * @return The zero rates.
	 */
	public RandomVariable[] getZeroRatesAsRandomVariable(final double[] maturities)
	{
		final RandomVariable[] values = new RandomVariable[maturities.length];

		for(int i=0; i<maturities.length; i++) {
			values[i] = getZeroRateAsRandomVariable(maturities[i]);
		}

		return values;
	}

	@Override
	public CurveBuilder getCloneBuilder() {
		return new CurveBuilder() {
			@Override
			public Curve build() {
				return DiscountCurveNelsonSiegelSvensson.this;
			}

			@Override
			public CurveBuilder addPoint(final double time, final RandomVariable value, final boolean isParameter) {
				throw new UnsupportedOperationException("NSS curves do not support adding points.");
			}

			/** Legacy passive scalar adapter to the RV implementation. */
			public CurveBuilder addPoint(final double time, final double value, final boolean isParameter) { return addPoint(time, ScalarAdapter.toRandomVariable(value), isParameter); }
		};
	}

	@Override
	public RandomVariable[] getParameterAsRandomVariable() {
		return parameter.clone();
	}

	@Override
	@Deprecated
	public void setParameter(final RandomVariable[] parameter) {
		throw new UnsupportedOperationException();

	}

	public double getTimeScaling() {
		return timeScaling;
	}

	@Override
	public DiscountCurveNelsonSiegelSvensson clone() throws CloneNotSupportedException {
		return (DiscountCurveNelsonSiegelSvensson)super.clone();
	}

	@Override
	public DiscountCurveNelsonSiegelSvensson getCloneForParameter(final RandomVariable[] value) throws CloneNotSupportedException {
		return new DiscountCurveNelsonSiegelSvensson(getName(), getReferenceDate(), value, timeScaling);
	}

	@Override
	public String toString() {
		return "DiscountCurveNelsonSiegelSvensson [timeScaling=" + timeScaling
				+ ", parameter=" + Arrays.toString(parameter) + ", toString()="
				+ super.toString() + "]";
	}

	/** Legacy passive scalar adapter to the RV implementation. */
	public DiscountCurveNelsonSiegelSvensson(final String name, final LocalDate referenceDate, final double[] parameter, final double timeScaling) { this(name, referenceDate, ScalarAdapter.toRandomVariableArray(parameter), timeScaling); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getDiscountFactor(final double maturity) { return ScalarAdapter.toDouble(getDiscountFactorAsRandomVariable(maturity)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getDiscountFactor(final AnalyticModel model, double maturity) { return ScalarAdapter.toDouble(getDiscountFactorAsRandomVariable(model, maturity)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(final AnalyticModel model, final double time) { return ScalarAdapter.toDouble(getValueAsRandomVariable(model, time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getZeroRate(final double maturity) { return ScalarAdapter.toDouble(getZeroRateAsRandomVariable(maturity)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double[] getZeroRates(final double[] maturities) { return ScalarAdapter.toDoubleArray(getZeroRatesAsRandomVariable(maturities)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double[] getParameter() { return ScalarAdapter.toDoubleArray(getParameterAsRandomVariable()); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public void setParameter(final double[] parameter) { setParameter(ScalarAdapter.toRandomVariableArray(parameter)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public DiscountCurveNelsonSiegelSvensson getCloneForParameter(final double[] value) throws CloneNotSupportedException  { return getCloneForParameter(ScalarAdapter.toRandomVariableArray(value)); }

	private void writeObject(final java.io.ObjectOutputStream output) throws java.io.IOException {
		final java.io.ObjectOutputStream.PutField fields = output.putFields();
		fields.put("timeScaling",timeScaling);
		final double[] legacy = new double[parameter.length];
		for(int i=0;i<legacy.length;i++) { legacy[i] = parameter[i].isDeterministic() ? parameter[i].doubleValue() : Double.NaN; }
		fields.put("parameter",legacy);
		fields.put("randomVariableParameter",parameter);
		output.writeFields();
	}
	private void readObject(final java.io.ObjectInputStream input) throws java.io.IOException, ClassNotFoundException {
		final java.io.ObjectInputStream.GetField fields = input.readFields();
		timeScaling = fields.get("timeScaling",1.0);
		parameter = (RandomVariable[])fields.get("randomVariableParameter",null);
		if(parameter == null) { parameter = ScalarAdapter.toRandomVariableArray((double[])fields.get("parameter",null)); }
		if(parameter == null || parameter.length != 6) { throw new java.io.InvalidObjectException("NSS requires six parameters."); }
	}
}
