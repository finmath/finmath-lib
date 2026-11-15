package net.finmath.marketdata.model.volatilities;

import net.finmath.marketdata.internal.ScalarAdapter;

import net.finmath.stochastic.RandomVariable;

/**
 * Constant local volatility, representing the classical Black-Scholes case.
 *
 * @author Alessandro Gnoatto
 */
public class ConstantLocalVolatility implements LocalVolatility {

	/**
	 * The volatility.
	 */
	private final RandomVariable volatility;

	/**
	 * Creates a constant local volatility.
	 *
	 * @param volatility The volatility.
	 */
	public ConstantLocalVolatility(final RandomVariable volatility) {
		if (volatility.getMin() < 0.0 || !Double.isFinite(volatility.getMax()) || volatility.isNaN().getMax() > 0) {
			throw new IllegalArgumentException("Volatility must be non-negative and finite.");
		}

		this.volatility = volatility;
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final double time, final double assetValue) {
		return volatility;
	}

	/**
	 * Returns the constant volatility.
	 *
	 * @return The volatility.
	 */
	public RandomVariable getVolatilityAsRandomVariable() {
		return volatility;
	}
	@Override
	public RandomVariable getValueAsRandomVariable(final double time, final RandomVariable assetValue) {
		return getValueAsRandomVariable(time, 0.0);
	}


	/** Compatibility adapter delegating to the random-variable implementation. */
	public ConstantLocalVolatility(final double volatility) {
		this(ScalarAdapter.toRandomVariable(volatility));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getValue(final double time, final double assetValue) {
		return ScalarAdapter.toDouble(getValueAsRandomVariable(time, assetValue));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getVolatility() {
		return ScalarAdapter.toDouble(getVolatilityAsRandomVariable());
	}
}
