package net.finmath.marketdata.model.volatilities;

import net.finmath.marketdata.internal.ScalarAdapter;

import net.finmath.stochastic.RandomVariable;

/**
 * Interface for a local volatility function of the form
 * {@code sigma = sigma(t, S)}.
 *
 * <p>
 * Implementations may represent local volatility obtained from Dupire,
 * Gatheral's implied-volatility formula, piecewise-constant Black-Scholes
 * volatility, deterministic local-volatility tables, or any other model.
 * </p>
 *
 * @author Alessandro Gnoatto
 */
@FunctionalInterface
public interface LocalVolatility {

	/**
	 * Returns local volatility at the given time and asset level.
	 * @param time The evaluation time.
	 * @param assetValue The asset level, which may have scenarios or AAD dependencies.
	 * @return The local volatility.
	 */
	RandomVariable getValue(double time, RandomVariable assetValue);

	/** Evaluate at a fixed asset level. */
	default RandomVariable getValue(final double time, final double assetValue) {
		return getValue(time, ScalarAdapter.toRandomVariable(assetValue));
	}

	/** Return a passive deterministic local volatility. */
	default double getValueAsDouble(final double time, final double assetValue) {
		return ScalarAdapter.toDouble(getValue(time, assetValue));
	}

	/** Alias for {@link #getValue(double, RandomVariable)}. */
	default RandomVariable getLocalVolatility(final double time, final RandomVariable assetValue) {
		return getValue(time, assetValue);
	}

	/** Alias for {@link #getValue(double, double)}. */
	default RandomVariable getLocalVolatility(final double time, final double assetValue) {
		return getValue(time, assetValue);
	}

	/** Alias for {@link #getValueAsDouble(double, double)}. */
	default double getLocalVolatilityAsDouble(final double time, final double assetValue) {
		return getValueAsDouble(time, assetValue);
	}
}
