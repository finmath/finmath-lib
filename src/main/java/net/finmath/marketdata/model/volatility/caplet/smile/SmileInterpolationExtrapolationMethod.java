package net.finmath.marketdata.model.volatility.caplet.smile;

import net.finmath.marketdata.internal.ScalarAdapter;
import net.finmath.stochastic.RandomVariable;

/**
 * Interface for a Smile inter and extrapolation.
 */
public interface SmileInterpolationExtrapolationMethod {

	double calculateInterpolatedExtrapolatedSmileVolatility(double strike, int rowIndex);


	/** RV compatibility rule for scalar implementations; built-in implementations override it. */
	default RandomVariable calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(double strike, int rowIndex) {
		return ScalarAdapter.toRandomVariable(calculateInterpolatedExtrapolatedSmileVolatility(strike, rowIndex));
	}

	/** Evaluate a selected strike. */
	default RandomVariable calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(final RandomVariable strike, final int rowIndex) {
		return calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(ScalarAdapter.toDouble(strike), rowIndex);
	}
}
