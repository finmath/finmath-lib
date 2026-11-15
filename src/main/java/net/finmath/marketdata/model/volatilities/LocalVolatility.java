package net.finmath.marketdata.model.volatilities;

import net.finmath.marketdata.internal.ScalarAdapter;

import net.finmath.stochastic.RandomVariable;

/**
 * Interface for a local volatility function of the form
 * {@code sigma = sigma(t, S)}.
 *
 * <p>
 * The interface is intentionally framework-neutral. Built-in implementations evaluate through {@link #getValueAsRandomVariable(double, RandomVariable)}.
 * The scalar method remains a compatibility boundary for finite-difference models.
 * Third-party scalar implementations retain their passive pathwise default;
 * selected asset derivatives require an explicit RV rule.
 * </p>
 *
 * <p>
 * Implementations may represent local volatility obtained from Dupire,
 * Gatheral's implied-volatility formula, piecewise-constant Black-Scholes
 * volatility, deterministic local-volatility tables, or any other model.
 * </p>
 *
 * @author Alessandro Gnoatto
 */
public interface LocalVolatility {

	/**
	 * Returns the local volatility {@code sigma(t, S)}.
	 *
	 * @param time The evaluation time.
	 * @param assetValue The asset value.
	 * @return The local volatility.
	 */
	double getValue(double time, double assetValue);

	/**
	 * Returns the local volatility {@code sigma(t, S)}.
	 *
	 * @param time The evaluation time.
	 * @param assetValue The asset value.
	 * @return The local volatility.
	 */
	default double getLocalVolatility(final double time, final double assetValue) {
		return getValue(time, assetValue);
	}

	/**
	 * Returns the local volatility path-wise for a random variable representing
	 * the asset value.
	 *
	 * @param time The evaluation time.
	 * @param assetValue The asset value random variable.
	 * @return The local volatility random variable.
	 */
	default RandomVariable getValue(final double time, final RandomVariable assetValue) {
		return getValueAsRandomVariable(time, assetValue);
	}

	/**
	 * Returns the local volatility path-wise for a random variable representing
	 * the asset value.
	 *
	 * @param time The evaluation time.
	 * @param assetValue The asset value random variable.
	 * @return The local volatility random variable.
	 */
	default RandomVariable getLocalVolatility(final double time, final RandomVariable assetValue) {
		return getValue(time, assetValue);
	}

	/** RV compatibility rule for scalar implementations; built-in implementations override it. */
	default RandomVariable getValueAsRandomVariable(double time, double assetValue) {
		return ScalarAdapter.toRandomVariable(getValue(time, assetValue));
	}

	/** Evaluate selected asset values without erasing derivative dependencies. */
	default RandomVariable getValueAsRandomVariable(final double time, final RandomVariable assetValue) {
		if(assetValue instanceof net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable) {
			throw new UnsupportedOperationException("Implement an RV rule for active asset values.");
		}
		return assetValue.apply(value -> getValue(time, value));
	}
	/** RV local volatility alias. */
	default RandomVariable getLocalVolatilityAsRandomVariable(final double time, final double assetValue) {
		return getValueAsRandomVariable(time, assetValue);
	}
	/** RV local volatility alias. */
	default RandomVariable getLocalVolatilityAsRandomVariable(final double time, final RandomVariable assetValue) {
		return getValueAsRandomVariable(time, assetValue);
	}
}
