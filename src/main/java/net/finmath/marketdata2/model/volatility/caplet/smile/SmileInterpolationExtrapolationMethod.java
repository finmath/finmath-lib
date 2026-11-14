package net.finmath.marketdata2.model.volatility.caplet.smile;

import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.stochastic.RandomVariable;

/** Smile interpolation retaining economic strike and quote dependencies. */
public interface SmileInterpolationExtrapolationMethod {
	/** @param strike Selected query strike. @param rowIndex Maturity row. @return Interpolated volatility. */
	RandomVariable calculateInterpolatedExtrapolatedSmileVolatility(RandomVariable strike, int rowIndex);

	/** @param strike Passive query strike. @param rowIndex Maturity row. @return Interpolated volatility. */
	default RandomVariable calculateInterpolatedExtrapolatedSmileVolatility(final double strike, final int rowIndex) {
		return calculateInterpolatedExtrapolatedSmileVolatility(new RandomVariableFromDoubleArray(strike), rowIndex);
	}
}
