package net.finmath.marketdata.model.volatility.caplet.smile;

import net.finmath.marketdata.internal.ScalarAdapter;
import net.finmath.stochastic.RandomVariable;

/**
 * Interface for a Smile inter and extrapolation.
 */
@FunctionalInterface
public interface SmileInterpolationExtrapolationMethod {

	/** Evaluate the smile at a strike which may carry scenarios or derivatives. */
	RandomVariable calculateInterpolatedExtrapolatedSmileVolatility(RandomVariable strike, int rowIndex);

	default RandomVariable calculateInterpolatedExtrapolatedSmileVolatility(double strike, int rowIndex) {
		return calculateInterpolatedExtrapolatedSmileVolatility(ScalarAdapter.toRandomVariable(strike), rowIndex);
	}

	default double calculateInterpolatedExtrapolatedSmileVolatilityAsDouble(double strike, int rowIndex) {
		return ScalarAdapter.toDouble(calculateInterpolatedExtrapolatedSmileVolatility(strike, rowIndex));
	}
}
