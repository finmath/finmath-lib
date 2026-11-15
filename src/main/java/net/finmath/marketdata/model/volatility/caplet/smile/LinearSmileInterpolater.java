package net.finmath.marketdata.model.volatility.caplet.smile;

import net.finmath.marketdata.internal.ScalarAdapter;

import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * Linear smile with constant extrapolation and RV quote/strike nodes.
 * A zero right-hand volatility retains the primitive API's missing-quote sentinel:
 * the left quote is selected instead. Interval, sentinel and exact-knot decisions
 * are passive local-regime masks; the selected arithmetic retains dependencies.
 * At an exact knot the ordinate is selected, with zero local query-strike slope.
 * Constructor arrays are copied; this immutable object retains no query graphs.
 */
public class LinearSmileInterpolater implements SmileInterpolationExtrapolationMethod {
	private final RandomVariable[][] volatilityMatrix;
	private final RandomVariable[] strikeVector;

	/** @param volatilityMatrix Maturity-by-strike quotes. @param strikeVector Strictly increasing selected strike nodes. */
	public LinearSmileInterpolater(final RandomVariable[][] volatilityMatrix, final RandomVariable[] strikeVector) {
		if(strikeVector.length == 0) { throw new IllegalArgumentException("Smile requires at least one strike."); }
		this.strikeVector = strikeVector.clone();
		this.volatilityMatrix = new RandomVariable[volatilityMatrix.length][];
		for(int row=0; row<volatilityMatrix.length; row++) {
			if(volatilityMatrix[row].length != strikeVector.length) { throw new IllegalArgumentException("Smile dimensions differ."); }
			this.volatilityMatrix[row] = volatilityMatrix[row].clone();
		}
		for(int i=0; i<strikeVector.length; i++) {
			if(!Double.isFinite(strikeVector[i].getMin()) || !Double.isFinite(strikeVector[i].getMax())
					|| (i>0 && strikeVector[i].getValues().sub(strikeVector[i-1].getValues()).getMin() <= 0)) {
				throw new IllegalArgumentException("Smile strikes must be finite and strictly increasing on every path.");
			}
		}
	}

	/** @param volatilityMatrix Maturity-by-strike quotes. @param strikeVector Passive strike nodes. */
	public LinearSmileInterpolater(final RandomVariable[][] volatilityMatrix, final double[] strikeVector) {
		this(volatilityMatrix, variables(strikeVector));
	}

	@Override
	public RandomVariable calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(final RandomVariable strike, final int rowIndex) {
		if(strikeVector.length == 1) { return volatilityMatrix[rowIndex][0]; }
		final RandomVariable one = new Scalar(1), zero = new Scalar(0);
		final RandomVariable[] values = volatilityMatrix[rowIndex];
		final RandomVariable left = strike.getValues().sub(strikeVector[0].getValues()).choose(zero, one);
		final RandomVariable right = strike.getValues().sub(strikeVector[strikeVector.length-1].getValues()).choose(one, zero);
		RandomVariable result = values[0].mult(left).add(values[values.length-1].mult(right));
		for(int i=0; i<values.length-1; i++) {
			final RandomVariable lower = strike.getValues().sub(strikeVector[i].getValues()).choose(one, zero);
			final RandomVariable upper = strike.getValues().sub(strikeVector[i+1].getValues()).choose(one, zero);
			final RandomVariable mask = lower.sub(upper);
			final RandomVariable weight = strike.sub(strikeVector[i]).div(strikeVector[i+1].sub(strikeVector[i]));
			final RandomVariable interpolated = values[i].add(values[i+1].sub(values[i]).mult(weight));
			final RandomVariable sentinel = values[i+1].getValues().abs().mult(-1).choose(one, zero);
			result = result.add(values[i].mult(sentinel).add(interpolated.mult(one.sub(sentinel))).mult(mask));
		}
		for(int i=0; i<values.length; i++) {
			final RandomVariable exactKnot = strike.getValues().sub(strikeVector[i].getValues()).abs().mult(-1).choose(one, zero);
			result = result.mult(one.sub(exactKnot)).add(values[i].mult(exactKnot));
		}
		return result;
	}

	private static RandomVariable[] variables(final double[] values) {
		final RandomVariable[] result = new RandomVariable[values.length];
		for(int i=0; i<values.length; i++) { result[i] = new RandomVariableFromDoubleArray(values[i]); }
		return result;
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public LinearSmileInterpolater(final double[][] volatilityMatrix, final double[] strikeVector) {
		this(ScalarAdapter.toRandomVariableArray(volatilityMatrix), strikeVector);
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double calculateInterpolatedExtrapolatedSmileVolatility(final double strike, final int rowIndex) {
		return ScalarAdapter.toDouble(calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(ScalarAdapter.toRandomVariable(strike), rowIndex));
	}

	/** Passive query strike with selected RV quote and node dependencies. */
	@Override
	public RandomVariable calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(final double strike, final int rowIndex) {
		return calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(ScalarAdapter.toRandomVariable(strike), rowIndex);
	}
}
