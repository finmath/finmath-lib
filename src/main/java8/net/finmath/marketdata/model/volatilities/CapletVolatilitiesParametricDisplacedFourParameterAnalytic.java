package net.finmath.marketdata.model.volatilities;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.time.LocalDate;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * Integrated displaced four-parameter caplet volatility. Quotes are expressed in
 * undisplaced price/normal/lognormal coordinates. Displacement and all volatility
 * parameters preserve selected dependencies, even when displacement is excluded
 * from the calibratable parameter vector. Shifted and unshifted inverse domains
 * are checked by {@link OptionQuoteConversion}.
 */
public class CapletVolatilitiesParametricDisplacedFourParameterAnalytic extends AbstractVolatilitySurfaceParametric {
	private final CapletVolatilitiesParametric integratedVolatility;
	private final RandomVariable displacement;
	private final boolean isDisplacementCalibrateable;
	private final double timeScaling;

	/**
	 * Create the surface with selected RV parameters.
	 * @param name Surface name.
	 * @param referenceDate Time origin.
	 * @param forwardCurve Forward curve.
	 * @param discountCurve Discount curve.
	 * @param displacement Forward and strike shift.
	 * @param isDisplacementCalibrateable Include displacement first in getParameterAsRandomVariable.
	 * @param a Constant exponential coefficient.
	 * @param b Linear exponential coefficient.
	 * @param c Decay rate.
	 * @param d Constant volatility coefficient.
	 * @param timeScaling Positive integration-time scaling.
	 */
	public CapletVolatilitiesParametricDisplacedFourParameterAnalytic(final String name, final LocalDate referenceDate,
			final ForwardCurve forwardCurve, final DiscountCurve discountCurve,
			final RandomVariable displacement, final boolean isDisplacementCalibrateable,
			final RandomVariable a, final RandomVariable b, final RandomVariable c, final RandomVariable d, final double timeScaling) {
		super(name, referenceDate, forwardCurve, discountCurve, QuotingConvention.VOLATILITYLOGNORMAL, null);
		this.displacement = displacement;
		this.isDisplacementCalibrateable = isDisplacementCalibrateable;
		this.timeScaling = timeScaling;
		integratedVolatility = new CapletVolatilitiesParametric(name, referenceDate, null, null, a, b, c, d, timeScaling, QuotingConvention.VOLATILITYLOGNORMAL);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final double maturity, final double strike, final QuotingConvention convention) {
		return getValueAsRandomVariable(null, maturity, strike, convention);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double maturity, final double strike, final QuotingConvention convention) {
		return getValueAsRandomVariable(model, maturity, new Scalar(strike), convention);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double maturity, final RandomVariable strike, final QuotingConvention convention) {
		if(maturity <= 0) { return new Scalar(0); }
		if(getForwardCurve() == null || getDiscountCurve() == null) {
			throw new IllegalArgumentException("Displaced surface requires forward and discount curves.");
		}
		final RandomVariable volatility = integratedVolatility.getValueAsRandomVariable(maturity, 0, QuotingConvention.VOLATILITYLOGNORMAL);
		final double offset = getForwardCurve().getPaymentOffset(maturity);
		final RandomVariable forward = getForwardCurve().getForwardAsRandomVariable(model, maturity);
		final RandomVariable payoffUnit = getDiscountCurve().getDiscountFactorAsRandomVariable(model, maturity + offset).mult(offset);
		final RandomVariable price = OptionQuoteConversion.price(forward.add(displacement), volatility, maturity, strike.add(displacement), payoffUnit, true);
		return convertFromToAsRandomVariable(model, maturity, strike, price, QuotingConvention.PRICE, convention);
	}

	@Override
	public RandomVariable[] getParameterAsRandomVariable() {
		final RandomVariable[] volatility = integratedVolatility.getParameterAsRandomVariable();
		if(!isDisplacementCalibrateable) { return volatility; }
		return new RandomVariable[] {displacement, volatility[0], volatility[1], volatility[2], volatility[3]};
	}

	@Override
	public void setParameter(final RandomVariable[] parameter) {
		throw new UnsupportedOperationException("Immutable surface: use getCloneForParameter.");
	}

	@Override
	public CapletVolatilitiesParametricDisplacedFourParameterAnalytic getCloneForParameter(final RandomVariable[] parameter) {
		final int offset = isDisplacementCalibrateable ? 1 : 0;
		if(parameter.length != 4 + offset) { throw new IllegalArgumentException("Invalid parameter count."); }
		return new CapletVolatilitiesParametricDisplacedFourParameterAnalytic(getName(), getReferenceDate(), getForwardCurve(), getDiscountCurve(),
				isDisplacementCalibrateable ? parameter[0] : displacement, isDisplacementCalibrateable,
				parameter[offset], parameter[offset + 1], parameter[offset + 2], parameter[offset + 3], timeScaling);
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public CapletVolatilitiesParametricDisplacedFourParameterAnalytic(final String name, final LocalDate referenceDate,
			final ForwardCurve forwardCurve,
			final DiscountCurve discountCurve,
			final double displacement, final boolean isDisplacementCalibrateable,
			final double a, final double b, final double c, final double d, final double timeScaling) {
		this(name, referenceDate, forwardCurve, discountCurve, ScalarAdapter.toRandomVariable(displacement), isDisplacementCalibrateable, ScalarAdapter.toRandomVariable(a), ScalarAdapter.toRandomVariable(b), ScalarAdapter.toRandomVariable(c), ScalarAdapter.toRandomVariable(d), timeScaling);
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
