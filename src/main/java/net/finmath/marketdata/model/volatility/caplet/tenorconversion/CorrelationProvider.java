package net.finmath.marketdata.model.volatility.caplet.tenorconversion;

import net.finmath.marketdata.internal.ScalarAdapter;
import net.finmath.stochastic.RandomVariable;

import net.finmath.exception.CalculationException;
import net.finmath.marketdata.model.AnalyticModel;

/**
 * Interface for a correlation provider for forward curves.
 */
public interface CorrelationProvider {
	double getCorrelation(int newTenor, double firstForwardFixingTimeVectorInYears, double secondForwardFixingTimeVectorInYears, AnalyticModel analyticModel, String indexForDiscount) throws CalculationException;

	/** RV compatibility rule for scalar implementations; built-in implementations override it. */
	default RandomVariable getCorrelationAsRandomVariable(int newTenor, double firstForwardFixingTimeVectorInYears, double secondForwardFixingTimeVectorInYears, AnalyticModel analyticModel, String indexForDiscount) throws CalculationException {
		return ScalarAdapter.toRandomVariable(getCorrelation(newTenor, firstForwardFixingTimeVectorInYears, secondForwardFixingTimeVectorInYears, analyticModel, indexForDiscount));
	}

	/** A selected correlation rule returning the original RV graph. */
	@FunctionalInterface
	interface RandomVariableCorrelation {
		/** Evaluate a selected forward correlation. */
		RandomVariable getCorrelation(int tenor, double first, double second, AnalyticModel model, String index) throws CalculationException;
	}

	/** Adapt an RV rule while preserving the scalar compatibility method. */
	static CorrelationProvider fromRandomVariable(final RandomVariableCorrelation correlation) {
		java.util.Objects.requireNonNull(correlation, "correlation");
		return new CorrelationProvider() {
			@Override
			public double getCorrelation(final int tenor, final double first, final double second, final AnalyticModel model, final String index) throws CalculationException {
				return ScalarAdapter.toDouble(getCorrelationAsRandomVariable(tenor, first, second, model, index));
			}
			@Override
			public RandomVariable getCorrelationAsRandomVariable(final int tenor, final double first, final double second, final AnalyticModel model, final String index) throws CalculationException {
				return correlation.getCorrelation(tenor, first, second, model, index);
			}
		};
	}
}
