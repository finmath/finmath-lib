/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 29.05.2015
 */

package net.finmath.optimizer;

import net.finmath.optimizer.StochasticOptimizer.ObjectiveFunction;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * Factory for independent pathwise unconstrained least-squares fits. The configured
 * error tolerance bounds the improvement in each path's RMS residual; it is not a
 * bound on the final residual. Derivative evaluations use at most the configured
 * thread count, and internally owned threads are released at the end of a run.
 * Objectives must be thread safe when the thread count exceeds one.
 *
 * Finite bounds are unsupported and rejected explicitly. Use a parameter
 * transformation for an open constrained domain, or a constraint-capable optimizer
 * for actual active bounds. Earlier versions silently ignored bound arguments.
 *
 * @author Christian Fries
 * @version 1.0
 */
public class StochasticPathwiseOptimizerFactoryLevenbergMarquardt implements StochasticOptimizerFactory {

	private final int		maxIterations;
	private final double	errorTolerance;
	private final int		maxThreads;

	public StochasticPathwiseOptimizerFactoryLevenbergMarquardt(final int maxIterations, final double errorTolerance, final int maxThreads) {
		super();
		if(!Double.isFinite(errorTolerance) || errorTolerance < 0) {
			throw new IllegalArgumentException("The pathwise RMS-improvement tolerance must be finite and nonnegative.");
		}
		this.maxIterations = maxIterations;
		this.errorTolerance = errorTolerance;
		this.maxThreads = maxThreads;
	}

	public StochasticPathwiseOptimizerFactoryLevenbergMarquardt(final int maxIterations, final int maxThreads) {
		this(maxIterations, 0.0, maxThreads);
	}

	@Override
	public StochasticOptimizer getOptimizer(final ObjectiveFunction objectiveFunction, final RandomVariable[] initialParameters, final RandomVariable[] targetValues) {
		return getOptimizer(objectiveFunction, initialParameters, null, null, null, targetValues);
	}

	@Override
	public StochasticOptimizer getOptimizer(final ObjectiveFunction objectiveFunction, final RandomVariable[] initialParameters, final RandomVariable[] lowerBound, final RandomVariable[]  upperBound, final RandomVariable[] targetValues) {
		return getOptimizer(objectiveFunction, initialParameters, lowerBound, upperBound, null, targetValues);
	}

	@Override
	public StochasticOptimizer getOptimizer(final ObjectiveFunction objectiveFunction, final RandomVariable[] initialParameters, final RandomVariable[] lowerBound, final RandomVariable[]  upperBound, final RandomVariable[] parameterSteps, final RandomVariable[] targetValues) {
		validateUnbounded(lowerBound, initialParameters.length, Double.NEGATIVE_INFINITY);
		validateUnbounded(upperBound, initialParameters.length, Double.POSITIVE_INFINITY);
		return
				new StochasticPathwiseLevenbergMarquardt(initialParameters, targetValues, null /* weights */, parameterSteps, maxIterations, new Scalar(errorTolerance), maxThreads)
		{
			private static final long serialVersionUID = -7050719719557572792L;

			@Override
			public void setValues(final RandomVariable[] parameters, final RandomVariable[] values) throws SolverException {
				objectiveFunction.setValues(parameters, values);
			}
		};
	}

	private static void validateUnbounded(final RandomVariable[] bounds, final int dimension, final double infinity) {
		if(bounds == null) { return; }
		if(bounds.length != dimension) { throw new IllegalArgumentException("Bound dimension must match the parameter dimension."); }
		for(final RandomVariable bound : bounds) {
			if(bound != null && (bound.getMin() != infinity || bound.getMax() != infinity)) {
				throw new IllegalArgumentException("Pathwise Levenberg-Marquardt does not implement finite bounds. Use a parameter transformation or a constraint-capable optimizer.");
			}
		}
	}
}
