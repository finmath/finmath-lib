package net.finmath.marketdata.internal;

import net.finmath.optimizer.Optimizer;
import net.finmath.optimizer.OptimizerFactory;
import net.finmath.optimizer.SolverException;
import net.finmath.optimizer.StochasticOptimizer;
import net.finmath.optimizer.StochasticOptimizerFactory;
import net.finmath.stochastic.RandomVariable;

/** Legacy deterministic optimizer integration with the canonical RV residual. */
public final class ScalarOptimizerAdapter {

	private ScalarOptimizerAdapter() { }

	/**
	 * Adapts a deterministic optimizer. Detachment here is a declared numerical
	 * calibration boundary: quote risk is computed from the converged equations,
	 * not the optimizer tape. Scenarios are rejected, never averaged.
	 * @param factory Legacy optimizer factory.
	 * @return A factory calling the RV objective with passive parameters.
	 */
	public static StochasticOptimizerFactory of(final OptimizerFactory factory) {
		return (objective, initial, lower, upper, steps, targets) -> {
			final Optimizer optimizer = factory.getOptimizer((parameters, values) -> {
				final RandomVariable[] rvParameters = ScalarAdapter.toRandomVariableArray(parameters);
				final RandomVariable[] rvValues = new RandomVariable[values.length];
				objective.setValues(rvParameters, rvValues);
				final double[] objectiveValues = passiveDoubles(rvValues);
				System.arraycopy(objectiveValues, 0, values, 0, values.length);
				// The existing transformation contract may adjust solver coordinates.
				System.arraycopy(passiveDoubles(rvParameters), 0, parameters, 0, parameters.length);
			}, passiveDoubles(initial), passiveDoubles(lower), passiveDoubles(upper), passiveDoubles(steps), passiveDoubles(targets));
			return new StochasticOptimizer() {
				@Override
				public RandomVariable[] getBestFitParameters() {
					return ScalarAdapter.toRandomVariableArray(optimizer.getBestFitParameters());
				}
				@Override
				public double getRootMeanSquaredError() { return optimizer.getRootMeanSquaredError(); }
				@Override
				public int getIterations() { return optimizer.getIterations(); }
				@Override
				public void run() throws SolverException { optimizer.run(); }
			};
		};
	}

	private static double[] passiveDoubles(final RandomVariable[] values) {
		if(values == null) { return null; }
		final double[] result = new double[values.length];
		for(int i=0; i<values.length; i++) { result[i] = ScalarAdapter.toDouble(values[i].getValues()); }
		return result;
	}
}
