package net.finmath.marketdata.model.volatility.caplet.tenorconversion;

import net.finmath.marketdata.internal.ScalarAdapter;
import net.finmath.stochastic.RandomVariable;

import net.finmath.exception.CalculationException;
import net.finmath.marketdata.model.AnalyticModel;

/**
 * Interface for a correlation provider for forward curves.
 */
@FunctionalInterface
public interface CorrelationProvider {
	RandomVariable getCorrelation(int newTenor, double firstForwardFixingTimeVectorInYears, double secondForwardFixingTimeVectorInYears, AnalyticModel analyticModel, String indexForDiscount) throws CalculationException;

	/** Convenience method for passive deterministic values. */
	default double getCorrelationAsDouble(int newTenor, double firstForwardFixingTimeVectorInYears, double secondForwardFixingTimeVectorInYears, AnalyticModel analyticModel, String indexForDiscount) throws CalculationException {
		return ScalarAdapter.toDouble(getCorrelation(newTenor, firstForwardFixingTimeVectorInYears, secondForwardFixingTimeVectorInYears, analyticModel, indexForDiscount));
	}

	/** A selected correlation rule returning the original RV graph. */
	@FunctionalInterface
	interface RandomVariableCorrelation {
		/** Evaluate a selected forward correlation. */
		RandomVariable getCorrelation(int tenor, double first, double second, AnalyticModel model, String index) throws CalculationException;
	}

	/** Adapt an RV rule while preserving the scalar compatibility method. */
	static CorrelationProvider fromRandomVariable(final RandomVariableCorrelation correlation) {
		return correlation::getCorrelation;
	}
}
