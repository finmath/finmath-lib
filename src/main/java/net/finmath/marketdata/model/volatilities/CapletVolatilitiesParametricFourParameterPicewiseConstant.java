/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 30.08.2014
 */

package net.finmath.marketdata.model.volatilities;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.time.LocalDate;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.time.TimeDiscretization;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * A parametric caplet volatility surface created form the
 * picewise constant (numerical integration) of the four parameter model
 * for the instantaneous forward rate volatility given by
 * \( \sigma(t) = (a + b t) \exp(- c t) + d \).
 *
 * In other words, the Black volatility for maturity T is given by
 * \[ \sqrt{ \frac{1}{t_{n}} \sum_{i=0}^{n-1} ((a + b t_{i}) \exp(- c t_{i}) + d)^2 (t_{i+1}-t_{i}) } \],
 * where \( t_{i} \) is given time discretization.
 * The zero integrated shape uses the zero subgradient convention per path;
 * negative or nonfinite computed variance is diagnosed explicitly.
 *
 * @author Christian Fries
 * @version 1.0
 */
public class CapletVolatilitiesParametricFourParameterPicewiseConstant extends AbstractVolatilitySurfaceParametric {

	private final RandomVariable a,b,c,d;
	private final TimeDiscretization timeDiscretization;

	/**
	 * Create a model with parameters a,b,c,d.
	 *
	 * @param name The name of this volatility surface.
	 * @param referenceDate The reference date for this volatility surface, i.e., the date which defined t=0.
	 * @param a The parameter a
	 * @param b The parameter b
	 * @param c The parameter c
	 * @param d The parameter d
	 * @param timeDiscretization The timeDiscretizationFromArray used in numerical integration.
	 */
	public CapletVolatilitiesParametricFourParameterPicewiseConstant(final String name, final LocalDate referenceDate, final RandomVariable a, final RandomVariable b, final RandomVariable c, final RandomVariable d, final TimeDiscretization timeDiscretization) {
		super(name, referenceDate, null, null, QuotingConvention.VOLATILITYLOGNORMAL, null);
		this.a = a;
		this.b = b;
		this.c = c;
		this.d = d;
		this.timeDiscretization = timeDiscretization;
	}

	/* (non-Javadoc)
	 * @see net.finmath.marketdata.model.volatilities.VolatilitySurfaceInterface#getValueAsRandomVariable(double, double, net.finmath.marketdata.model.volatilities.VolatilitySurfaceInterface.QuotingConvention)
	 */
	@Override
	public RandomVariable getValueAsRandomVariable(final double maturity, final double strike, final QuotingConvention quotingConvention) {
		return getValueAsRandomVariable(null, maturity, strike, quotingConvention);
	}

	/* (non-Javadoc)
	 * @see net.finmath.marketdata.model.volatilities.VolatilitySurfaceInterface#getValueAsRandomVariable(net.finmath.marketdata.model.AnalyticModelInterface, double, double, net.finmath.marketdata.model.volatilities.VolatilitySurfaceInterface.QuotingConvention)
	 */
	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double maturity, final double strike, final QuotingConvention quotingConvention) {
		return getValueAsRandomVariable(model, maturity, new Scalar(strike), quotingConvention);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double maturity, final RandomVariable strike, final QuotingConvention quotingConvention) {
		if(maturity <= 0) {
			return new Scalar(0);
		}

		/*
		 * Integral of the square of the instantaneous volatility function
		 * ((a + b * T) * Math.exp(- c * T) + d);
		 */
		RandomVariable integratedVariance = new Scalar(0);
		for(int timeIndex = 0; timeIndex < timeDiscretization.getNumberOfTimeSteps(); timeIndex++) {
			final double time = timeDiscretization.getTime(timeIndex);
			if(time > maturity) {
				break;
			}

			final double timeStep = timeDiscretization.getTimeStep(timeIndex);
			final RandomVariable instantaneousVolatility = a.add(b.mult(maturity-time)).mult(c.mult(-(maturity-time)).exp()).add(d);

			integratedVariance = integratedVariance.add(instantaneousVolatility.squared().mult(Math.min(maturity-time, timeStep)));
		}

		final RandomVariable value = CapletVolatilitiesParametric.sqrtIntegratedVariance(integratedVariance.div(maturity));
		return convertFromToAsRandomVariable(model, maturity, strike, value, this.getQuotingConvention(), quotingConvention);
	}

	@Override
	public RandomVariable[] getParameterAsRandomVariable() {
		final RandomVariable[] parameter = new RandomVariable[4];
		parameter[0] = a;
		parameter[1] = b;
		parameter[2] = c;
		parameter[3] = d;

		return parameter;
	}

	@Override
	public void setParameter(final RandomVariable[] parameter) {
		throw new UnsupportedOperationException("This class is immutable.");
	}

	@Override
	public AbstractVolatilitySurfaceParametric getCloneForParameter(final RandomVariable[] value) throws CloneNotSupportedException {
		if(value.length != 4) { throw new IllegalArgumentException("Four parameters required."); }
		return new CapletVolatilitiesParametricFourParameterPicewiseConstant(getName(), getReferenceDate(), value[0], value[1], value[2], value[3], timeDiscretization);
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public CapletVolatilitiesParametricFourParameterPicewiseConstant(final String name, final LocalDate referenceDate, final double a, final double b, final double c, final double d, final TimeDiscretization timeDiscretization) {
		this(name, referenceDate, ScalarAdapter.toRandomVariable(a), ScalarAdapter.toRandomVariable(b), ScalarAdapter.toRandomVariable(c), ScalarAdapter.toRandomVariable(d), timeDiscretization);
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
