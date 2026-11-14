package net.finmath.marketdata2.interpolation;

import java.io.Serializable;

import net.finmath.marketdata2.interpolation.RationalFunctionInterpolation.ExtrapolationMethod;
import net.finmath.marketdata2.interpolation.RationalFunctionInterpolation.InterpolationMethod;
import net.finmath.stochastic.Scalar;
import net.finmath.stochastic.RandomVariable;

/** Internal interpolation kernel whose knot geometry remains RV-valued. */
final class RandomVariableGridInterpolation implements Serializable {
	private static final long serialVersionUID = 1L;
	private final RandomVariable[] points;
	private final RandomVariable[] values;
	private final RandomVariable[] step;
	private final RandomVariable[] slope;
	private final RandomVariable[][] coefficients;
	private final InterpolationMethod method;
	private final ExtrapolationMethod extrapolation;
	private final int numberOfPaths;
	private final RandomVariable zero = new Scalar(0);
	private final RandomVariable one = new Scalar(1);

	RandomVariableGridInterpolation(final RandomVariable[] points, final RandomVariable[] values, final InterpolationMethod method, final ExtrapolationMethod extrapolation) {
		if(points == null || values == null || points.length == 0 || points.length != values.length || method == null || extrapolation == null) {
			throw new IllegalArgumentException("RV interpolation requires compatible nonempty arrays and methods.");
		}
		this.points = points.clone();
		this.values = values.clone();
		this.method = method;
		this.extrapolation = extrapolation;
		step = new RandomVariable[points.length-1];
		slope = new RandomVariable[points.length-1];
		coefficients = new RandomVariable[points.length-1][];
		int paths = -1;
		for(int i=0; i<points.length; i++) {
			if(points[i] == null || values[i] == null || !Double.isFinite(points[i].getMin()) || !Double.isFinite(points[i].getMax())) {
				throw new IllegalArgumentException("RV knot coordinates must be finite and ordinates nonnull.");
			}
			for(final RandomVariable value : new RandomVariable[] {points[i],values[i]}) {
				if(!value.isDeterministic()) {
					if(paths >= 0 && paths != value.size()) { throw new IllegalArgumentException("Inconsistent RV grid scenario dimensions."); }
					paths = value.size();
				}
			}
			if(i>0) {
				// Explicit domain/control boundary; the original selected widths remain active.
				if(!(points[i].getValues().sub(points[i-1].getValues()).getMin() > 0)) {
					throw new IllegalArgumentException("RV knots must remain strictly increasing on every path; duplicate/crossing knots are not differentiable.");
				}
				step[i-1] = points[i].sub(points[i-1]);
				slope[i-1] = values[i].sub(values[i-1]).div(step[i-1]);
			}
		}
		numberOfPaths = paths;
		if(points.length == 1) { return; }
		switch(method) {
		case PIECEWISE_CONSTANT:
		case PIECEWISE_CONSTANT_LEFTPOINT:
		case PIECEWISE_CONSTANT_RIGHTPOINT:
			for(int i=0; i<coefficients.length; i++) { coefficients[i] = new RandomVariable[] {values[method == InterpolationMethod.PIECEWISE_CONSTANT_RIGHTPOINT ? i+1 : i]}; }
			break;
		case LINEAR:
			linear();
			break;
		case CUBIC_SPLINE:
			cubic();
			break;
		case AKIMA:
			akima(0);
			break;
		case AKIMA_CONTINUOUS:
			akima(1E-2);
			break;
		case HARMONIC_SPLINE:
		case HARMONIC_SPLINE_WITH_MONOTONIC_FILTERING:
			harmonic();
			break;
		default:
			throw new IllegalArgumentException("Unsupported interpolation mode " + method);
		}
	}

	RandomVariable getValue(final RandomVariable x) {
		if(x == null || (!x.isDeterministic() && numberOfPaths >= 0 && x.size() != numberOfPaths)) { throw new IllegalArgumentException("Inconsistent RV query scenario dimension."); }
		if(!Double.isFinite(x.getMin()) || !Double.isFinite(x.getMax())) { throw new IllegalArgumentException("RV interpolation query must be finite."); }
		if(points.length == 1) { return values[0]; }
		final RandomVariable comparison = x.getValues();
		final RandomVariable leftOutside = comparison.sub(points[0].getValues()).choose(zero,one);
		final RandomVariable rightOutside = comparison.sub(points[points.length-1].getValues()).mult(-1).choose(zero,one);
		RandomVariable result = zero;
		for(int i=0; i<coefficients.length; i++) {
			final RandomVariable lower = i == 0 && extrapolation == ExtrapolationMethod.DEFAULT ? one : comparison.sub(points[i].getValues()).choose(one,zero);
			final RandomVariable upper = i == coefficients.length-1 ? (extrapolation == ExtrapolationMethod.DEFAULT ? zero : rightOutside) : comparison.sub(points[i+1].getValues()).choose(one,zero);
			final RandomVariable offset = x.sub(points[i]);
			RandomVariable polynomial = coefficients[i][coefficients[i].length-1];
			for(int j=coefficients[i].length-2; j>=0; j--) { polynomial = polynomial.mult(offset).add(coefficients[i][j]); }
			result = result.add(polynomial.mult(lower.sub(upper)));
		}
		if(extrapolation != ExtrapolationMethod.DEFAULT) {
			RandomVariable left = values[0], right = values[values.length-1];
			if(extrapolation == ExtrapolationMethod.LINEAR) {
				left = left.add(slope[0].mult(x.sub(points[0])));
				right = right.add(slope[slope.length-1].mult(x.sub(points[points.length-1])));
			}
			result = result.add(left.mult(leftOutside)).add(right.mult(rightOutside));
		}
		if(method == InterpolationMethod.PIECEWISE_CONSTANT || method == InterpolationMethod.PIECEWISE_CONSTANT_LEFTPOINT || method == InterpolationMethod.PIECEWISE_CONSTANT_RIGHTPOINT) {
			for(int i=0; i<points.length; i++) {
				final RandomVariable exact = comparison.sub(points[i].getValues()).abs().mult(-1).choose(one,zero);
				result = result.mult(one.sub(exact)).add(values[i].mult(exact));
			}
		}
		return result;
	}

	private void linear() {
		for(int i=0; i<coefficients.length; i++) { coefficients[i] = new RandomVariable[] {values[i],slope[i]}; }
	}

	private void cubic() {
		final int n = points.length;
		final RandomVariable[] diagonal = new RandomVariable[n], second = new RandomVariable[n];
		diagonal[0] = one;
		second[0] = zero;
		for(int i=1; i<n-1; i++) {
			final RandomVariable multiplier = i == 1 ? zero : step[i-1].div(diagonal[i-1]);
			diagonal[i] = step[i-1].add(step[i]).mult(2).sub(multiplier.mult(step[i-1]));
			second[i] = slope[i].sub(slope[i-1]).mult(6).sub(second[i-1].mult(multiplier));
		}
		second[n-1] = zero;
		for(int i=n-2; i>0; i--) { second[i] = second[i].sub(second[i+1].mult(step[i])).div(diagonal[i]); }
		for(int i=0; i<n-1; i++) {
			coefficients[i] = new RandomVariable[] {values[i],slope[i].sub(second[i+1].add(second[i].mult(2)).mult(step[i]).div(6)),
					second[i].div(2),second[i+1].sub(second[i]).div(step[i].mult(6))};
		}
	}

	private void akima(final double minimumWeight) {
		final int n = points.length;
		if(n<4) { cubic(); return; }
		final RandomVariable[] weight = new RandomVariable[n-2], derivative = new RandomVariable[n];
		for(int i=0; i<weight.length; i++) { weight[i] = slope[i+1].sub(slope[i]).abs().add(minimumWeight); }
		derivative[0] = slope[0].mult(3).sub(slope[1]).mult(.5);
		derivative[n-1] = slope[n-2].mult(3).sub(slope[n-3]).mult(.5);
		for(int i=1; i<n-1; i++) {
			final RandomVariable left = weight[i == n-2 ? n-3 : i], right = weight[i == 1 ? 0 : i-2];
			final RandomVariable sum = left.add(right);
			final RandomVariable safeSum = positive(sum,sum,one);
			final RandomVariable weighted = left.mult(slope[i-1]).add(right.mult(slope[i])).div(safeSum);
			final RandomVariable fallback = slope[i-1].mult(step[i]).add(slope[i].mult(step[i-1])).div(step[i-1].add(step[i]));
			derivative[i] = positive(sum,weighted,fallback);
		}
		hermite(derivative);
	}

	private void harmonic() {
		final int n = points.length;
		if(n == 2) { linear(); return; }
		final RandomVariable[] derivative = new RandomVariable[n];
		derivative[0] = slope[0].mult(step[0].mult(2).add(step[1])).sub(slope[1].mult(step[0])).div(step[0].add(step[1]));
		derivative[n-1] = slope[n-2].mult(step[n-2].mult(2).add(step[n-3])).sub(slope[n-3].mult(step[n-2])).div(step[n-2].add(step[n-3]));
		if(method == InterpolationMethod.HARMONIC_SPLINE_WITH_MONOTONIC_FILTERING) {
			derivative[0] = endpoint(derivative[0],slope[0],slope[1]);
			derivative[n-1] = endpoint(derivative[n-1],slope[n-2],slope[n-3]);
		}
		for(int i=1; i<n-1; i++) {
			final RandomVariable product = slope[i-1].mult(slope[i]);
			final RandomVariable denominator = slope[i].mult(step[i-1].add(step[i].mult(2))).add(slope[i-1].mult(step[i-1].mult(2).add(step[i])));
			derivative[i] = positive(product,product.mult(step[i-1].add(step[i])).mult(3).div(positive(product,denominator,one)),zero);
		}
		hermite(derivative);
	}

	private RandomVariable endpoint(final RandomVariable derivative, final RandomVariable slope, final RandomVariable adjacent) {
		final RandomVariable limited = positive(derivative.abs().sub(slope.abs().mult(3)),slope.mult(3),derivative);
		return positive(derivative.mult(slope),positive(slope.mult(adjacent),derivative,limited),zero);
	}

	private void hermite(final RandomVariable[] derivative) {
		for(int i=0; i<coefficients.length; i++) {
			coefficients[i] = new RandomVariable[] {values[i],derivative[i],slope[i].mult(3).sub(derivative[i].mult(2)).sub(derivative[i+1]).div(step[i]),
					derivative[i].add(derivative[i+1]).sub(slope[i].mult(2)).div(step[i].squared())};
		}
	}

	private RandomVariable positive(final RandomVariable trigger, final RandomVariable positive, final RandomVariable nonpositive) {
		final RandomVariable mask = trigger.getValues().mult(-1).choose(zero,one);
		return positive.mult(mask).add(nonpositive.mult(one.sub(mask)));
	}
}
