/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 13.09.2014
 */

package net.finmath.marketdata.calibration;

import net.finmath.marketdata.internal.ScalarAdapter;
import net.finmath.stochastic.RandomVariable;

/**
 * Interface for parameter transformation. A parameter transformation can be used
 * to implement constrains.
 *
 * Example: The solver/optimizer assumes that its parameters are unbounded, i.e.
 * admissible values are searched in the range of {@link java.lang.Double#NEGATIVE_INFINITY} to {@link java.lang.Double#POSITIVE_INFINITY}.
 * If you like to constrain the first parameter to be &gt; 0, then you might use the parameter transformation where
 * getParameter is just Math:exp and getSolverParameter is Math:log.
 * Implement either the double pair (legacy passive transformations) or the RV
 * pair (including AAD/scenarios). The other pair supplies boundary adapters.
 *
 * @author Christian Fries
 * @version 1.0
 */
public interface ParameterTransformation {

	/**
	 * Return the original parameter for the given (unbounded) solver parameter.
	 *
	 * @param solverParameter The given solver parameter (unbounded).
	 * @return The (possibly bounded) parameter.
	 */
	default double[] getParameter(final double[] solverParameter) {
		return ScalarAdapter.toDoubleArray(getParameter(ScalarAdapter.toRandomVariableArray(solverParameter)));
	}

	/**
	 * Return the (unbounded) solver parameter for the given original parameter.
	 *
	 * @param parameter The parameter.
	 * @return The corresponding unbounded solver parameter.
	 */
	default double[] getSolverParameter(final double[] parameter) {
		return ScalarAdapter.toDoubleArray(getSolverParameter(ScalarAdapter.toRandomVariableArray(parameter)));
	}

	/**
	 * Transforms RV solver coordinates into model parameters. Override this method
	 * to preserve active dependencies or scenarios; the legacy fallback is passive.
	 * @param solverParameter Solver coordinates.
	 * @return Model parameters.
	 */
	default RandomVariable[] getParameter(final RandomVariable[] solverParameter) {
		return ScalarAdapter.toRandomVariableArray(getParameter(ScalarAdapter.toDoubleArray(solverParameter)));
	}

	/**
	 * Transforms RV model parameters into solver coordinates.
	 * @param parameter Model parameters.
	 * @return Solver coordinates.
	 */
	default RandomVariable[] getSolverParameter(final RandomVariable[] parameter) {
		return ScalarAdapter.toRandomVariableArray(getSolverParameter(ScalarAdapter.toDoubleArray(parameter)));
	}
}
