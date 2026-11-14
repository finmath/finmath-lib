/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 28.05.2004
 */
package net.finmath.marketdata2.interpolation;

import java.io.IOException;
import java.io.Serializable;
import java.util.Objects;

import net.finmath.stochastic.Scalar;
import net.finmath.stochastic.RandomVariable;

/**
 * This class provides methodologies to interpolate given sample points by
 * rational functions, that is, given interpolation points (x<sub>i</sub>,y<sub>i</sub>)
 * the class provides a continuous function y = f(x) where
 * <ul>
 * 	<li>
 * 		f(x<sub>i</sub>) = y<sub>i</sub> and
 * 	</li>
 * <li>
 *		for x<sub>i</sub> &lt; x &lt; x<sub>i+1</sub> the function is a fraction of two polynomes
 * f(x) = (sum a<sub>j</sub> x<sup>j</sup>) / (sum b<sub>k</sub> x<sup>k</sup>).
 * </li>
 * </ul>
 *
 * This setup comprises linear interpolation (for which the function is C<sup>0</sup>) and
 * cubic spline interpolation (for which the function is C<sup>1</sup>).
 *
 * <p>Double abscissae are passive. The RV-abscissa overload retains selected
 * coordinate and ordinate dependencies, including scenario-valued knot geometry. Cubic splines
 * have natural (zero second derivative) endpoints. Akima with fewer than four
 * points uses this natural spline; harmonic splines with two points are linear.
 * A single point defines a constant function. At knots the original ordinate is
 * returned. Branch and limiter derivatives hold the selected regime fixed,
 * selecting the nonpositive branch at equality; absolute-value derivatives use
 * the RV backend convention (the AAD backend selects +1 at zero). Harmonic
 * endpoints use the standard three-times-secant monotonicity bound.
 * Inputs are defensively copied; lazy coefficients belong to this instance.
 *
 * @author Christian Fries
 * @version 1.3
 */
public class RationalFunctionInterpolation implements Serializable {

	private static final long serialVersionUID = 1L;

	public enum InterpolationMethod {
		/** Constant interpolation. Synonym of PIECEWISE_CONSTANT_LEFTPOINT. **/
		PIECEWISE_CONSTANT,
		/** Constant interpolation. Right continuous, i.e. using the value of the left end point of the interval. **/
		PIECEWISE_CONSTANT_LEFTPOINT,
		/** Constant interpolation using the value of the right end point of the interval. **/
		PIECEWISE_CONSTANT_RIGHTPOINT,
		/** Linear interpolation. **/
		LINEAR,
		/** Cubic spline interpolation. **/
		CUBIC_SPLINE,
		/** Akima interpolation (C1 sub-spline interpolation). **/
		AKIMA,
		/** Akima interpolation (C1 sub-spline interpolation) with a smoothing in the weights. **/
		AKIMA_CONTINUOUS,
		/** Harmonic spline interpolation (C1 sub-spline interpolation). **/
		HARMONIC_SPLINE,
		/** Harmonic spline interpolation (C1 sub-spline interpolation) with a monotonic filtering at the boundary points. **/
		HARMONIC_SPLINE_WITH_MONOTONIC_FILTERING

	}

	public enum ExtrapolationMethod {
		/** Extrapolation using the interpolation function of the adjacent interval **/
		DEFAULT,
		/** Constant extrapolation. **/
		CONSTANT,
		/** Linear extrapolation. **/
		LINEAR
	}

	// The curve to interpolate
	private final RandomVariableGridInterpolation randomVariableGrid;
	private final double[]	points; // times (i.e. double[])
	private final RandomVariable[]	values;

	private InterpolationMethod	interpolationMethod = InterpolationMethod.LINEAR;
	private ExtrapolationMethod	extrapolationMethod = ExtrapolationMethod.DEFAULT;

	private static class RationalFunction implements Serializable {
		private static final long serialVersionUID = 1L;
		private final RandomVariable[] coefficientsNumerator;
		private final RandomVariable[] coefficientsDenominator;

		/**
		 * Create a rational interpolation function.
		 *
		 * @param coefficientsNumerator The coefficients of the polynomial of the numerator, in increasing order.
		 * @param coefficientsDenominator The coefficients of the polynomial of the denominator, in increasing order.
		 */
		RationalFunction(final RandomVariable[] coefficientsNumerator, final RandomVariable[]coefficientsDenominator) {
			super();
			this.coefficientsNumerator = coefficientsNumerator;
			this.coefficientsDenominator = coefficientsDenominator;
		}

		/**
		 * Create a polynomial interpolation function.
		 *
		 * @param coefficients The coefficients of the polynomial, in increasing order.
		 */
		RationalFunction(final RandomVariable[] coefficients) {
			super();
			coefficientsNumerator = coefficients;
			coefficientsDenominator = null;
		}

		/**
		 * Returns the value for a given arguments.
		 *
		 * @param x Given argument.
		 * @return Returns the value for the given argument.
		 */
		public RandomVariable getValue(final double x)
		{
			RandomVariable numerator = coefficientsNumerator[coefficientsNumerator.length-1];
			for(int i=coefficientsNumerator.length-2; i>=0; i--) {
				numerator = numerator.mult(x).add(coefficientsNumerator[i]);
			}
			if(coefficientsDenominator == null) {
				return numerator;
			}
			RandomVariable denominator = coefficientsDenominator[coefficientsDenominator.length-1];
			for(int i=coefficientsDenominator.length-2; i>=0; i--) {
				denominator = denominator.mult(x).add(coefficientsDenominator[i]);
			}
			return numerator.div(denominator);
		}
		private RandomVariable getValue(final RandomVariable x) {
			RandomVariable numerator = coefficientsNumerator[coefficientsNumerator.length-1];
			for(int i=coefficientsNumerator.length-2; i>=0; i--) {
				numerator = numerator.mult(x).add(coefficientsNumerator[i]);
			}
			if(coefficientsDenominator == null) {
				return numerator;
			}
			RandomVariable denominator = coefficientsDenominator[coefficientsDenominator.length-1];
			for(int i=coefficientsDenominator.length-2; i>=0; i--) {
				denominator = denominator.mult(x).add(coefficientsDenominator[i]);
			}
			return numerator.div(denominator);
		}

	}

	// The interpolated curve - a rational function for each interval (one less than number of points)
	private RationalFunction[]	interpolatingRationalFunctions;
	private transient Object		interpolatingRationalFunctionsLazyInitLock = new Object();

	/**
	 * Generate a rational function interpolation from a given set of points.
	 *
	 * @param points The array of the x<sub>i</sub> sample points of a function y=f(x).
	 * @param values The corresponding array of the y<sub>i</sub> sample values to the sample points x<sub>i</sub>.
	 */
	public RationalFunctionInterpolation(final double[] points, final RandomVariable[] values) {
		this(points, values, InterpolationMethod.LINEAR, ExtrapolationMethod.DEFAULT);
	}

	/**
	 * Generate a rational function interpolation from a given set of points using
	 * the specified interpolation and extrapolation method.
	 *
	 * @param points The array of the x<sub>i</sub> sample points of a function y=f(x).
	 * @param values The corresponding array of the y<sub>i</sub> sample values to the sample points x<sub>i</sub>.
	 * @param interpolationMethod The interpolation method to be used.
	 * @param extrapolationMethod The extrapolation method to be used.
	 */
	public RationalFunctionInterpolation(final double[] points, final RandomVariable[] values,  final InterpolationMethod interpolationMethod, final ExtrapolationMethod extrapolationMethod) {
		if(points.length == 0 || points.length != values.length) {
			throw new IllegalArgumentException("Interpolation requires equally sized nonempty point and value arrays.");
		}
		this.randomVariableGrid = null;
		this.points = points.clone();
		this.values = values.clone();
		for(int i=0; i<points.length; i++) {
			if(!Double.isFinite(points[i]) || (i>0 && points[i] <= points[i-1])) {
				throw new IllegalArgumentException("Interpolation points must be finite and strictly increasing.");
			}
			Objects.requireNonNull(values[i], "Interpolation value");
		}
		this.interpolationMethod = Objects.requireNonNull(interpolationMethod, "Interpolation method");
		this.extrapolationMethod = Objects.requireNonNull(extrapolationMethod, "Extrapolation method");
	}

	/**
	 * Constructs an interpolation with selected RV knot coordinates and ordinates.
	 * All coefficient geometry, including natural-spline triangular solves, remains
	 * RV-valued. Interval/limiter decisions hold their local regime fixed. Knots must
	 * remain finite and strictly increasing on every path; duplicates and crossings
	 * are explicitly rejected. Query-knot conventions match the active-query overload.
	 * This overload supports all interpolation/extrapolation modes, while the
	 * double-knot constructors retain their existing fast passive-geometry path.
	 * @param points Selected knot coordinates in fixed order.
	 * @param values Selected ordinates.
	 * @param interpolationMethod Interpolation mode.
	 * @param extrapolationMethod Extrapolation mode.
	 */
	public RationalFunctionInterpolation(final RandomVariable[] points, final RandomVariable[] values,
			final InterpolationMethod interpolationMethod, final ExtrapolationMethod extrapolationMethod) {
		this.randomVariableGrid = new RandomVariableGridInterpolation(points,values,interpolationMethod,extrapolationMethod);
		this.points = new double[0];
		this.values = values.clone();
		this.interpolationMethod = interpolationMethod;
		this.extrapolationMethod = extrapolationMethod;
	}

	/** @param points Selected knot coordinates. @param values Selected ordinates. */
	public RationalFunctionInterpolation(final RandomVariable[] points, final RandomVariable[] values) {
		this(points,values,InterpolationMethod.LINEAR,ExtrapolationMethod.DEFAULT);
	}


	/**
	 * Returns the interpolation method used.
	 *
	 * @return Returns the interpolationMethod.
	 */
	public InterpolationMethod getInterpolationMethod() {
		return interpolationMethod;
	}

	/**
	 * Get an interpolated value for a given argument x.
	 *
	 * @param x The abscissa at which the interpolation should be performed.
	 * @return The interpolated value (ordinate).
	 */
	public RandomVariable getValue(final double x) // x is time
	{
		if(randomVariableGrid != null) { return randomVariableGrid.getValue(new Scalar(x)); }
		if(Double.isNaN(x)) {
			throw new IllegalArgumentException("Interpolation argument must not be NaN.");
		}
		if(points.length == 1) {
			return values[0];
		}
		synchronized(interpolatingRationalFunctionsLazyInitLock) {
			if(interpolatingRationalFunctions == null) {
				doCreateRationalFunctions();
			}
		}

		// Get interpolating rational function for the given point x
		final int pointIndex = java.util.Arrays.binarySearch(points, x);
		if(pointIndex >= 0) {
			return values[pointIndex];
		}

		int intervalIndex = -pointIndex-2;

		// Check for extrapolation
		if(intervalIndex < 0) {
			// Extrapolation
			if(extrapolationMethod == ExtrapolationMethod.CONSTANT) {
				return values[0];
			} else if(extrapolationMethod == ExtrapolationMethod.LINEAR) {
				return values[0].add((values[1].sub(values[0])).div(points[1]-points[0]).mult(x-points[0]));
			} else {
				intervalIndex = 0;
			}
		}
		else if(intervalIndex > points.length-2) {
			// Extrapolation
			if(extrapolationMethod == ExtrapolationMethod.CONSTANT) {
				return values[points.length-1];
			} else if(extrapolationMethod == ExtrapolationMethod.LINEAR) {
				return values[points.length-1].add((values[points.length-2].sub(values[points.length-1])).div(points[points.length-2]-points[points.length-1]).mult(x-points[points.length-1]));
			} else {
				intervalIndex = points.length-2;
			}
		}

		final RationalFunction rationalFunction = interpolatingRationalFunctions[intervalIndex];

		// Calculate interpolating value
		return rationalFunction.getValue(x-points[intervalIndex]);
	}

	/**
	 * Evaluates an active or pathwise abscissa without extracting its economic value.
	 * Interval selection is a passive local-regime boundary; within the selected
	 * interval both abscissa and ordinate derivatives are retained. At smooth knots
	 * the right interval is selected, except at the final knot where the left is
	 * selected. Piecewise-constant modes return the exact knot ordinate and zero
	 * local abscissa derivative. Extrapolation conventions match the scalar overload.
	 * This overload evaluates interval polynomials pathwise and does not cache query graphs.
	 * @param x Active or passive query abscissa.
	 * @return Interpolated values with dependencies on x and the ordinates.
	 */
	public RandomVariable getValue(final RandomVariable x) {
		if(randomVariableGrid != null) { return randomVariableGrid.getValue(x); }
		if(points.length == 1) {
			return values[0];
		}
		synchronized(interpolatingRationalFunctionsLazyInitLock) {
			if(interpolatingRationalFunctions == null) {
				doCreateRationalFunctions();
			}
		}
		final RandomVariable one = new Scalar(1.0);
		final RandomVariable zero = new Scalar(0.0);
		// Only comparison masks are detached; x remains active in every polynomial.
		final RandomVariable comparison = x.getValues();
		final RandomVariable leftOutside = comparison.sub(points[0]).choose(zero, one);
		final RandomVariable rightOutside = comparison.sub(points[points.length-1]).mult(-1).choose(zero, one);
		RandomVariable result = zero;
		for(int i=0; i<points.length-1; i++) {
			final RandomVariable lower = i == 0 && extrapolationMethod == ExtrapolationMethod.DEFAULT ? one
					: comparison.sub(points[i]).choose(one, zero);
			final RandomVariable upper = i == points.length-2 ?
					(extrapolationMethod == ExtrapolationMethod.DEFAULT ? zero : rightOutside)
					: comparison.sub(points[i+1]).choose(one, zero);
			final RandomVariable mask = lower.sub(upper);
			result = result.add(interpolatingRationalFunctions[i].getValue(x.sub(points[i])).mult(mask));
		}
		if(extrapolationMethod != ExtrapolationMethod.DEFAULT) {
			RandomVariable left = values[0];
			RandomVariable right = values[points.length-1];
			if(extrapolationMethod == ExtrapolationMethod.LINEAR) {
				left = values[1].sub(values[0]).div(points[1]-points[0]).mult(x.sub(points[0])).add(left);
				right = values[points.length-1].sub(values[points.length-2]).div(points[points.length-1]-points[points.length-2])
						.mult(x.sub(points[points.length-1])).add(right);
			}
			result = result.add(left.mult(leftOutside)).add(right.mult(rightOutside));
		}
		if(interpolationMethod == InterpolationMethod.PIECEWISE_CONSTANT || interpolationMethod == InterpolationMethod.PIECEWISE_CONSTANT_LEFTPOINT
				|| interpolationMethod == InterpolationMethod.PIECEWISE_CONSTANT_RIGHTPOINT) {
			for(int i=0; i<points.length; i++) {
				final RandomVariable atKnot = comparison.sub(points[i]).abs().mult(-1).choose(one, zero);
				result = result.mult(atKnot.mult(-1).add(1)).add(values[i].mult(atKnot));
			}
		}
		return result;
	}

	private void readObject(final java.io.ObjectInputStream in) throws ClassNotFoundException, IOException {
		in.defaultReadObject();
		// initialization of transients
		interpolatingRationalFunctionsLazyInitLock = new Object();
	}

	private void doCreateRationalFunctions()
	{
		switch(interpolationMethod)
		{
		case PIECEWISE_CONSTANT:
		case PIECEWISE_CONSTANT_LEFTPOINT:
		case PIECEWISE_CONSTANT_RIGHTPOINT:
			doCreateRationalFunctionsForPiecewiseConstantInterpolation();
			break;
		case LINEAR:
			doCreateRationalFunctionsForLinearInterpolation();
			break;
		case CUBIC_SPLINE:
			doCreateRationalFunctionsForCubicSplineInterpolation();
			break;
		case AKIMA:
			doCreateRationalFunctionsForAkimaInterpolation(0.0);
			break;
		case AKIMA_CONTINUOUS:
			doCreateRationalFunctionsForAkimaInterpolation(1E-2);
			break;
		case HARMONIC_SPLINE:
		case HARMONIC_SPLINE_WITH_MONOTONIC_FILTERING:
			doCreateRationalFunctionsForHarmonicSplineInterpolation();
			break;
		default:
			throw new IllegalArgumentException("Unsupported interpolation method " + interpolationMethod);

		}
	}

	private void doCreateRationalFunctionsForPiecewiseConstantInterpolation()
	{
		/*
		 * Generate a rational function for each given interval
		 */
		interpolatingRationalFunctions = new RationalFunction[points.length-1];

		// create numerator polynomials (constant)
		for(int pointIndex = 0; pointIndex < points.length-1; pointIndex++ ) {
			RandomVariable[] numeratorPolynomCoeff;
			if (interpolationMethod == InterpolationMethod.PIECEWISE_CONSTANT_RIGHTPOINT) {
				numeratorPolynomCoeff = new RandomVariable[] {values[pointIndex+1]};
			} else {
				numeratorPolynomCoeff = new RandomVariable[] {values[pointIndex]};
			}
			interpolatingRationalFunctions[pointIndex] = new RationalFunction(numeratorPolynomCoeff);
		}
	}

	private void doCreateRationalFunctionsForLinearInterpolation()
	{
		/*
		 * Generate a rational function for each given interval
		 */
		interpolatingRationalFunctions = new RationalFunction[points.length-1];

		// create numerator polynomials (linear)
		for(int pointIndex = 0; pointIndex < points.length-1; pointIndex++ ) {
			final RandomVariable[] numeratorPolynomCoeff		= new RandomVariable[2];

			final double xl = points[pointIndex];
			final double xr = points[pointIndex+1];

			final RandomVariable fl = values[pointIndex];
			final RandomVariable fr = values[pointIndex+1];

			numeratorPolynomCoeff[1] = fr.sub(fl).div(xr-xl);
			numeratorPolynomCoeff[0] = fl;

			interpolatingRationalFunctions[pointIndex] = new RationalFunction(numeratorPolynomCoeff);
		}
	}

	private void doCreateRationalFunctionsForCubicSplineInterpolation() {
		final int n = points.length;
		final double[] diagonal = new double[n];
		final RandomVariable[] second = new RandomVariable[n];
		diagonal[0] = 1.0;
		second[0] = new Scalar(0.0);
		// Thomas elimination: the matrix depends only on passive abscissae.
		for(int i=1; i<n-1; i++) {
			final double left = points[i]-points[i-1];
			final double right = points[i+1]-points[i];
			final double multiplier = i == 1 ? 0.0 : left/diagonal[i-1];
			diagonal[i] = 2*(left+right) - multiplier*left;
			second[i] = values[i+1].sub(values[i]).div(right)
					.sub(values[i].sub(values[i-1]).div(left)).mult(6).sub(second[i-1].mult(multiplier));
		}
		second[n-1] = new Scalar(0.0);
		for(int i=n-2; i>0; i--) {
			second[i] = second[i].sub(second[i+1].mult(points[i+1]-points[i])).div(diagonal[i]);
		}
		interpolatingRationalFunctions = new RationalFunction[n-1];
		for(int i=0; i<n-1; i++) {
			final double step = points[i+1]-points[i];
			interpolatingRationalFunctions[i] = new RationalFunction(new RandomVariable[] {
					values[i], values[i+1].sub(values[i]).div(step).sub(second[i+1].add(second[i].mult(2)).mult(step/6)),
					second[i].div(2), second[i+1].sub(second[i]).div(6*step) });
		}
	}

	private void doCreateRationalFunctionsForAkimaInterpolation(final double minimumWeight) {
		final int n = points.length;
		if(n < 4) {
			// Defined small-sample convention, as in the primitive implementation.
			doCreateRationalFunctionsForCubicSplineInterpolation();
			return;
		}
		final double[] step = new double[n-1];
		final RandomVariable[] slope = new RandomVariable[n-1];
		final RandomVariable[] weight = new RandomVariable[n-2];
		for(int i=0; i<n-1; i++) {
			step[i] = points[i+1]-points[i];
			slope[i] = values[i+1].sub(values[i]).div(step[i]);
			if(i>0) {
				weight[i-1] = slope[i].sub(slope[i-1]).abs().add(minimumWeight);
			}
		}
		final RandomVariable[] derivative = new RandomVariable[n];
		derivative[0] = slope[0].mult(3).sub(slope[1]).mult(0.5);
		derivative[n-1] = slope[n-2].mult(3).sub(slope[n-3]).mult(0.5);
		for(int i=1; i<n-1; i++) {
			final RandomVariable leftWeight = weight[i == n-2 ? n-3 : i];
			final RandomVariable rightWeight = weight[i == 1 ? 0 : i-2];
			final RandomVariable sum = leftWeight.add(rightWeight);
			final RandomVariable safeSum = selectPositive(sum, sum, new Scalar(1.0));
			final RandomVariable weighted = leftWeight.mult(slope[i-1]).add(rightWeight.mult(slope[i])).div(safeSum);
			final RandomVariable fallback = slope[i-1].mult(step[i]).add(slope[i].mult(step[i-1])).div(step[i-1]+step[i]);
			derivative[i] = selectPositive(sum, weighted, fallback);
		}
		createHermiteFunctions(step, slope, derivative);
	}

	private void doCreateRationalFunctionsForHarmonicSplineInterpolation() {
		final int n = points.length;
		if(n == 2) {
			doCreateRationalFunctionsForLinearInterpolation();
			return;
		}
		final double[] step = new double[n-1];
		final RandomVariable[] slope = new RandomVariable[n-1];
		for(int i=0; i<n-1; i++) {
			step[i] = points[i+1]-points[i];
			slope[i] = values[i+1].sub(values[i]).div(step[i]);
		}
		final RandomVariable zero = new Scalar(0.0);
		final RandomVariable one = new Scalar(1.0);
		final RandomVariable[] derivative = new RandomVariable[n];
		derivative[0] = slope[0].mult(2*step[0]+step[1]).sub(slope[1].mult(step[0])).div(step[0]+step[1]);
		derivative[n-1] = slope[n-2].mult(2*step[n-2]+step[n-3]).sub(slope[n-3].mult(step[n-2])).div(step[n-2]+step[n-3]);
		if(interpolationMethod == InterpolationMethod.HARMONIC_SPLINE_WITH_MONOTONIC_FILTERING) {
			derivative[0] = filterEndpoint(derivative[0], slope[0], slope[1]);
			derivative[n-1] = filterEndpoint(derivative[n-1], slope[n-2], slope[n-3]);
		}
		for(int i=1; i<n-1; i++) {
			final RandomVariable product = slope[i-1].mult(slope[i]);
			final RandomVariable denominator = slope[i].mult(step[i-1]+2*step[i]).add(slope[i-1].mult(2*step[i-1]+step[i]));
			final RandomVariable safeDenominator = selectPositive(product, denominator, one);
			derivative[i] = selectPositive(product, product.mult(3*(step[i-1]+step[i])).div(safeDenominator), zero);
		}
		createHermiteFunctions(step, slope, derivative);
	}

	private static RandomVariable filterEndpoint(final RandomVariable derivative, final RandomVariable slope, final RandomVariable adjacentSlope) {
		final RandomVariable zero = new Scalar(0.0);
		final RandomVariable limited = selectPositive(derivative.abs().sub(slope.abs().mult(3)), slope.mult(3), derivative);
		final RandomVariable monotone = selectPositive(slope.mult(adjacentSlope), derivative, limited);
		return selectPositive(derivative.mult(slope), monotone, zero);
	}

	/*
	 * Explicit local-regime boundary: only the comparison is passive, not either
	 * economic branch. At equality select the nonpositive branch. This avoids the
	 * density/Dirac approximation of a stochastic AAD choose trigger. getValues()
	 * removes the trigger's AD wrapper while retaining its backend and paths.
	 */
	private static RandomVariable selectPositive(final RandomVariable trigger, final RandomVariable positive, final RandomVariable nonpositive) {
		final RandomVariable mask = trigger.getValues().mult(-1).choose(
				new Scalar(0.0), new Scalar(1.0));
		// Multiplication dispatches to an active branch even for stochastic masks.
		return positive.mult(mask).add(nonpositive.mult(mask.mult(-1).add(1)));
	}

	private void createHermiteFunctions(final double[] step, final RandomVariable[] slope, final RandomVariable[] derivative) {
		interpolatingRationalFunctions = new RationalFunction[step.length];
		for(int i=0; i<step.length; i++) {
			interpolatingRationalFunctions[i] = new RationalFunction(new RandomVariable[] {
					values[i], derivative[i], slope[i].mult(3).sub(derivative[i].mult(2)).sub(derivative[i+1]).div(step[i]),
					derivative[i].add(derivative[i+1]).sub(slope[i].mult(2)).div(step[i]*step[i]) });
		}
	}
}
