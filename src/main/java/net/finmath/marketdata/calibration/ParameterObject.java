/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 26.11.2012
 */
package net.finmath.marketdata.calibration;

import net.finmath.marketdata.internal.ScalarAdapter;
import net.finmath.stochastic.RandomVariable;

/**
 * An objects having a dependence on a parameter (double[]).
 * The state of the objects is encoded in the parameter. It can be read or set.
 *
 * Note that the parameter may alter the state of multiple depending objects (e.g. referenced members).
 *
 * @author Christian Fries
 * @version 1.0
 */
public interface ParameterObject {

	/**
	 * Get the current parameter associated with the state of the objects.
	 *
	 * @return The parameter.
	 */
	double[] getParameter();

	/**
	 * Returns parameters with their dependency identities and scenario values.
	 * Legacy implementations inherit a passive scalar adapter; RV implementations
	 * override this method and retain {@link #getParameter()} as a scalar adapter.
	 * @return The parameter vector, or null for an unparameterized object.
	 */
	default RandomVariable[] getParameterAsRandomVariable() {
		return ScalarAdapter.toRandomVariableArray(getParameter());
	}

	/**
	 * Create a clone with a modified parameter.
	 *
	 * @param value The new parameter.
	 * @return A clone with an otherwise modified parameter.
	 * @throws CloneNotSupportedException Thrown, when the curve could not be cloned.
	 */
	ParameterObject getCloneForParameter(double[] value) throws CloneNotSupportedException;

	/**
	 * Creates a clone retaining supplied RV dependencies. Legacy implementations
	 * accept passive scalar values only; override to support AAD and scenarios.
	 * @param value The new parameters.
	 * @return A clone with modified parameters.
	 * @throws CloneNotSupportedException If cloning is unsupported.
	 */
	default ParameterObject getCloneForParameter(final RandomVariable[] value) throws CloneNotSupportedException {
		return getCloneForParameter(ScalarAdapter.toDoubleArray(value));
	}

	/**
	 * Set the current parameter and change the state of the objects.
	 *
	 * @param parameter The parameter associated with the new state of the objects.
	 */
	@Deprecated
	void setParameter(double[] parameter);

	/**
	 * Legacy mutable parameter replacement; prefer immutable clones.
	 * @param parameter New parameters.
	 */
	@Deprecated
	default void setParameter(final RandomVariable[] parameter) {
		setParameter(ScalarAdapter.toDoubleArray(parameter));
	}

}
