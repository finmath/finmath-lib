package net.finmath.marketdata.internal;

import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * Conversion at the legacy double API boundary. The numerical implementation
 * uses random variables; deterministic passive callers may continue using doubles.
 * Active inputs and scenarios require the RV methods and explicit result reporting.
 */
public final class ScalarAdapter {

	private ScalarAdapter() { }

	/** @param value Passive scalar value. @return Its primitive value. */
	public static double toDouble(final RandomVariable value) {
		if(value instanceof RandomVariableDifferentiable || !value.isDeterministic()) {
			throw new IllegalArgumentException("The double API requires passive deterministic values; use the AsRandomVariable method for AAD or scenarios.");
		}
		return value.doubleValue();
	}

	/** @param values Passive scalar values, or null. @return Primitive values, or null. */
	public static double[] toDoubleArray(final RandomVariable[] values) {
		if(values == null) { return null; }
		final double[] result = new double[values.length];
		for(int i=0; i<values.length; i++) { result[i] = toDouble(values[i]); }
		return result;
	}

	/** @param values Passive scalar values, or null. @return Primitive values, or null. */
	public static double[][] toDoubleArray(final RandomVariable[][] values) {
		if(values == null) { return null; }
		final double[][] result = new double[values.length][];
		for(int i=0; i<values.length; i++) { result[i] = toDoubleArray(values[i]); }
		return result;
	}

	/** @param value Primitive value. @return A passive constant, without an AAD leaf. */
	public static RandomVariable toRandomVariable(final double value) {
		return new Scalar(value);
	}

	/**
	 * Converts a numeric container entry, retaining any existing RV identity.
	 * Used where Java generic erasure prevents separate scalar and RV map overloads.
	 * @param value A Number or RandomVariable.
	 * @return The supplied RV, or a passive numeric constant.
	 */
	public static RandomVariable toRandomVariable(final Object value) {
		if(value instanceof RandomVariable) { return (RandomVariable)value; }
		if(value instanceof Number) { return toRandomVariable(((Number)value).doubleValue()); }
		throw new IllegalArgumentException("Expected a Number or RandomVariable, got " + value);
	}

	/** @param values Primitive values, or null. @return Passive constants, or null. */
	public static RandomVariable[] toRandomVariableArray(final double[] values) {
		if(values == null) { return null; }
		final RandomVariable[] result = new RandomVariable[values.length];
		for(int i=0; i<values.length; i++) { result[i] = toRandomVariable(values[i]); }
		return result;
	}

	/** @param values Primitive values, or null. @return Passive constants, or null. */
	public static RandomVariable[][] toRandomVariableArray(final double[][] values) {
		if(values == null) { return null; }
		final RandomVariable[][] result = new RandomVariable[values.length][];
		for(int i=0; i<values.length; i++) { result[i] = toRandomVariableArray(values[i]); }
		return result;
	}
}
