package net.finmath.marketdata.interpolation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.time.LocalDate;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.apache.commons.math3.analysis.interpolation.SplineInterpolator;
import org.apache.commons.math3.analysis.polynomials.PolynomialSplineFunction;
import org.junit.jupiter.api.Test;

import net.finmath.marketdata.interpolation.RationalFunctionInterpolation.ExtrapolationMethod;
import net.finmath.marketdata.interpolation.RationalFunctionInterpolation.InterpolationMethod;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.CurveInterpolation;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;

/** Independent value, gradient and snapshot-identity regression checks. */
public class RationalFunctionInterpolationAADTest {
	private static final double[] X = { 0.0, 0.6, 1.7, 2.4, 3.6, 5.0 };
	private static final double[] Y = { 1.0, 1.4, 2.5, 3.4, 5.2, 6.6 };

	@Test
	public void allModesValuesAndSmoothDerivatives() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		for(final InterpolationMethod method : InterpolationMethod.values()) {
			for(final ExtrapolationMethod extrapolation : ExtrapolationMethod.values()) {
				final RandomVariable[] active = new RandomVariable[X.length];
				for(int i=0; i<active.length; i++) {
					active[i] = factory.createRandomVariable(Y[i]);
				}
				final RationalFunctionInterpolation interpolation = new RationalFunctionInterpolation(X, active, method, extrapolation);
				for(final double x : new double[] { -0.2, 0.0, 0.2, 0.6, 1.2, 2.1, 2.8, 4.1, 5.0, 5.3 }) {
					final RandomVariableDifferentiable value = (RandomVariableDifferentiable)interpolation.getValue(x);
					assertEquals(reference(X, Y, method, extrapolation, x), value.doubleValue(), 3E-12, method + " " + extrapolation);
					final Map<Long, RandomVariable> gradient = value.getGradient();
					for(int i=0; i<Y.length; i++) {
						for(final double h : new double[] { 1E-4, 1E-5, 1E-6 }) {
							final double[] up = Y.clone();
							final double[] down = Y.clone();
							up[i] += h;
							down[i] -= h;
							final double expected = (reference(X, up, method, extrapolation, x)-reference(X, down, method, extrapolation, x))/(2*h);
							final RandomVariable derivative = gradient.get(((RandomVariableDifferentiable)active[i]).getID());
							if(expected != 0.0) {
								assertNotNull(derivative, "Required derivative absent: " + method + " at " + x + ", parameter " + i);
							}
							if(derivative != null) {
								assertEquals(expected, derivative.doubleValue(), 3E-6, method + " at " + x + ", parameter " + i);
							}
						}
					}
				}
			}
		}
	}

	@Test
	public void allCurveEntitiesPreserveParameters() throws Exception {
		final double[] times = { 0.5, 1.0, 2.0, 3.0, 5.0, 7.0 };
		final double[] discounts = { 0.99, 0.973, 0.935, 0.88, 0.79, 0.71 };
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		for(final CurveInterpolation.InterpolationEntity entity : CurveInterpolation.InterpolationEntity.values()) {
			for(final InterpolationMethod method : InterpolationMethod.values()) {
				final CurveInterpolation.Builder builder = new CurveInterpolation.Builder("entity", null);
				builder.setInterpolationEntity(entity);
				builder.setInterpolationMethod(CurveInterpolation.InterpolationMethod.valueOf(method.name()));
				builder.setExtrapolationMethod(CurveInterpolation.ExtrapolationMethod.LINEAR);
				final RandomVariableDifferentiable[] inputs = new RandomVariableDifferentiable[times.length];
				for(int i=0; i<times.length; i++) {
					inputs[i] = (RandomVariableDifferentiable)factory.createRandomVariable(discounts[i]);
					builder.addPoint(times[i], inputs[i], true);
				}
				final Curve curve = builder.build();
				for(final double time : new double[] {0.2, 0.75, 1.5, 2.5, 4, 6, 8}) {
					final RandomVariableDifferentiable value = (RandomVariableDifferentiable)curve.getValueAsRandomVariable(time);
					final Map<Long, RandomVariable> gradient = value.getGradient();
					// AAD derivatives are independently checked via recalculated passive clones.
					for(int i=0; i<times.length; i++) {
						final double[] up = discounts.clone();
						final double[] down = discounts.clone();
						up[i] += 1E-6;
						down[i] -= 1E-6;
						final double expected = (curve.getCloneForParameter(passive(up)).getValueAsRandomVariable(time).doubleValue()
								-curve.getCloneForParameter(passive(down)).getValueAsRandomVariable(time).doubleValue())/2E-6;
						final RandomVariable derivative = gradient.get(inputs[i].getID());
						if(expected != 0.0) {
							assertNotNull(derivative, "Missing curve parameter derivative for " + entity + " " + method);
							assertEquals(expected, derivative.doubleValue(), 3E-6, entity + " " + method);
						}
					}
				}
			}
		}
	}

	@Test
	public void stochasticValuesAndDerivativesRetainBranches() {
		final double[][] paths = { Y, { 1.0, 1.7, 1.3, 2.0, 2.0, 1.5 }, { 2, 2, 2, 2, 2, 2 } };
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		for(final InterpolationMethod method : InterpolationMethod.values()) {
			final RandomVariable[] inputs = new RandomVariable[X.length];
			for(int i=0; i<X.length; i++) {
				inputs[i] = factory.createRandomVariable(0, new double[] { paths[0][i], paths[1][i], paths[2][i] });
			}
			final RandomVariableDifferentiable value = (RandomVariableDifferentiable)new RationalFunctionInterpolation(X, inputs, method, ExtrapolationMethod.DEFAULT).getValue(2.1);
			final Map<Long, RandomVariable> gradient = value.getGradient();
			for(int path=0; path<paths.length; path++) {
				final double expected = scalar(X, paths[path], method, 2.1);
				assertEquals(expected, value.get(path), 2E-12, method.toString());
			}
			// Smooth first scenario, independently bumped while other paths are unchanged.
			for(int i=0; i<X.length; i++) {
				final double[] up = Y.clone();
				final double[] down = Y.clone();
				up[i] += 1E-6;
				down[i] -= 1E-6;
				final double expected = (scalar(X, up, method, 2.1)-scalar(X, down, method, 2.1))/2E-6;
				final RandomVariable derivative = gradient.get(((RandomVariableDifferentiable)inputs[i]).getID());
				if(expected != 0.0) {
					assertNotNull(derivative, "Required stochastic derivative absent for " + method);
					assertEquals(expected, derivative.get(0), 1E-7);
				}
				if(derivative != null) {
					for(int path=0; path<paths.length; path++) {
						assertFalse(Double.isNaN(derivative.get(path)), "Degenerate branch produced NaN adjoint");
					}
				}
			}
		}
	}

	@Test
	public void naturalSplineBoundaryCorrectionHasIndependentReference() {
		// Natural spline through (0,0), (1,1), (2,0) is 1.5*x - 0.5*x^3 on [0,1].
		final double[] x = { 0, 1, 2 };
		final double[] y = { 0, 1, 0 };
		assertEquals(0.6875, scalar(x, y, InterpolationMethod.CUBIC_SPLINE, 0.5), 1E-15);
		assertEquals(0.6875, scalar(x, y, InterpolationMethod.CUBIC_SPLINE, 1.5), 1E-15);
		// Primitive boundary matrix fails the natural boundary condition (left endpoint curvature is 4).
		final net.finmath.interpolation.RationalFunctionInterpolation primitive = new net.finmath.interpolation.RationalFunctionInterpolation(x, y,
				net.finmath.interpolation.RationalFunctionInterpolation.InterpolationMethod.CUBIC_SPLINE,
				net.finmath.interpolation.RationalFunctionInterpolation.ExtrapolationMethod.DEFAULT);
		assertEquals(0.5, primitive.getValue(0.5), 1E-14);
	}

	@Test
	public void monotonicEndpointLimiterCorrectionAndBoundaryConvention() {
		final double[] x = { 0, 1, 2 };
		// Endpoint raw derivative 1.6 must NOT be enlarged to 3 (primitive inequality is reversed).
		assertEquals(0.7, scalar(x, new double[] {0, 1, 0.8}, InterpolationMethod.HARMONIC_SPLINE_WITH_MONOTONIC_FILTERING, 0.5), 1E-14);
		// Endpoint raw derivative 6.5 must be capped at 3.
		assertEquals(0.875, scalar(x, new double[] {0, 1, -9}, InterpolationMethod.HARMONIC_SPLINE_WITH_MONOTONIC_FILTERING, 0.5), 1E-14);
		// Zero interior secant product selects zero derivative, with no derivative of regime selection.
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariable p = factory.createRandomVariable(1.0);
		final RandomVariable[] values = { new RandomVariableFromDoubleArray(0), p, new RandomVariableFromDoubleArray(1) };
		final RandomVariableDifferentiable value = (RandomVariableDifferentiable)new RationalFunctionInterpolation(x, values,
				InterpolationMethod.HARMONIC_SPLINE, ExtrapolationMethod.DEFAULT).getValue(0.5);
		assertEquals(0.6875, value.doubleValue(), 1E-14);
		assertEquals(0.75, value.getGradient().get(((RandomVariableDifferentiable)p).getID()).doubleValue(), 1E-14);
	}

	@Test
	public void arraysAndCurveClonesHaveSnapshotLocalIdentity() throws Exception {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable oldLeaf = (RandomVariableDifferentiable)factory.createRandomVariable(1);
		final RandomVariableDifferentiable newLeaf = (RandomVariableDifferentiable)factory.createRandomVariable(1);
		final double[] points = { 0, 1 };
		final RandomVariable[] values = { oldLeaf, new RandomVariableFromDoubleArray(2) };
		final RationalFunctionInterpolation interpolation = new RationalFunctionInterpolation(points, values);
		points[0] = -10;
		values[0] = newLeaf;
		assertSame(oldLeaf, interpolation.getValue(0));
		final CurveInterpolation.Builder builder = new CurveInterpolation.Builder("curve", null);
		builder.setInterpolationEntity(CurveInterpolation.InterpolationEntity.VALUE);
		builder.addPoint(1, oldLeaf, true);
		builder.addPoint(2, new RandomVariableFromDoubleArray(2), false);
		final Curve curve = builder.build();
		assertSame(oldLeaf, ((CurveInterpolation)curve).getPoints().get(0).getValueAsRandomVariable());
		assertEquals(true, ((CurveInterpolation)curve).getPoints().get(0).isParameter());
		assertThrows(UnsupportedOperationException.class, () -> ((CurveInterpolation)curve).getPoints().clear());
		final double[] knotTimes = ((CurveInterpolation)curve).getTimes();
		assertEquals(1, knotTimes[0], 0);
		assertEquals(2, knotTimes[1], 0);
		knotTimes[0] = -10;
		assertEquals(1, ((CurveInterpolation)curve).getTimes()[0], 0);
		curve.getValueAsRandomVariable(1.5); // Populate original cache before replacing equal-valued leaves.
		assertThrows(IllegalArgumentException.class, () -> curve.getCloneForParameter((RandomVariable[])null));
		final Curve clone = curve.getCloneForParameter(new RandomVariable[] { newLeaf });
		assertNotSame(curve, clone);
		final ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			final Callable<Map<Long, RandomVariable>> originalTask = () -> ((RandomVariableDifferentiable)curve.getValueAsRandomVariable(1.5)).getGradient();
			final Callable<Map<Long, RandomVariable>> cloneTask = () -> ((RandomVariableDifferentiable)clone.getValueAsRandomVariable(1.5)).getGradient();
			for(int i=0; i<20; i++) {
				final Future<Map<Long, RandomVariable>> originalFuture = executor.submit(originalTask);
				final Future<Map<Long, RandomVariable>> cloneFuture = executor.submit(cloneTask);
				assertEquals(0.5, originalFuture.get().get(oldLeaf.getID()).doubleValue(), 0);
				assertEquals(0.5, cloneFuture.get().get(newLeaf.getID()).doubleValue(), 0);
				assertFalse(cloneFuture.get().containsKey(oldLeaf.getID()));
				assertFalse(originalFuture.get().containsKey(newLeaf.getID()));
			}
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	public void activeAbscissaeAndPathwiseIntervalSelection() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final double[] query = {-0.2, 0.2, 1.2, 2.1, 4.1, 5.3};
		for(final InterpolationMethod method : InterpolationMethod.values()) {
			for(final ExtrapolationMethod extrapolation : ExtrapolationMethod.values()) {
				final RandomVariable[] ordinates = passive(Y);
				ordinates[2] = factory.createRandomVariable(Y[2]);
				final RationalFunctionInterpolation interpolation = new RationalFunctionInterpolation(X, ordinates, method, extrapolation);
				final RandomVariableDifferentiable argument = (RandomVariableDifferentiable)factory.createRandomVariable(0, query);
				final RandomVariable value = interpolation.getValue(argument);
				final Map<Long, RandomVariable> gradient = ((RandomVariableDifferentiable)value).getGradient();
				for(int path=0; path<query.length; path++) {
					assertEquals(interpolation.getValue(query[path]).doubleValue(), value.get(path), 1E-13);
					final double h = 1E-6;
					final double expected = (interpolation.getValue(query[path]+h).doubleValue()-interpolation.getValue(query[path]-h).doubleValue())/(2*h);
					if(expected != 0.0) {
						assertNotNull(gradient.get(argument.getID()), "Missing active abscissa derivative for " + method);
					}
					if(gradient.get(argument.getID()) != null) {
						assertEquals(expected, gradient.get(argument.getID()).get(path), 1E-8);
					}
				}
				assertNotNull(gradient.get(((RandomVariableDifferentiable)ordinates[2]).getID()), "Ordinate dependency lost in active abscissa overload");
			}
		}
		// Right derivative at an interior knot, left derivative at the final knot.
		final RationalFunctionInterpolation linear = new RationalFunctionInterpolation(new double[] {0, 1, 2}, passive(new double[] {0, 1, 3}), InterpolationMethod.LINEAR, ExtrapolationMethod.CONSTANT);
		for(final double knot : new double[] {1, 2}) {
			final RandomVariableDifferentiable x = (RandomVariableDifferentiable)factory.createRandomVariable(knot);
			final RandomVariableDifferentiable value = (RandomVariableDifferentiable)linear.getValue(x);
			assertEquals(2, value.getGradient().get(x.getID()).doubleValue(), 0);
		}
		for(final InterpolationMethod method : new InterpolationMethod[] {InterpolationMethod.PIECEWISE_CONSTANT_LEFTPOINT, InterpolationMethod.PIECEWISE_CONSTANT_RIGHTPOINT}) {
			final RationalFunctionInterpolation constant = new RationalFunctionInterpolation(X, passive(Y), method, ExtrapolationMethod.DEFAULT);
			for(int i=0; i<X.length; i++) {
				assertEquals(Y[i], constant.getValue(factory.createRandomVariable(X[i])).doubleValue(), 0);
			}
		}
	}

	@Test
	public void invalidGridsAndSmallSamples() {
		assertThrows(IllegalArgumentException.class, () -> new RationalFunctionInterpolation(new double[] {0, 0}, passive(new double[] {1, 2})));
		assertThrows(IllegalArgumentException.class, () -> new RationalFunctionInterpolation(new double[0], new RandomVariable[0]));
		for(final InterpolationMethod method : InterpolationMethod.values()) {
			assertEquals(3, scalar(new double[] {1}, new double[] {3}, method, 5), 0);
			if(method != InterpolationMethod.PIECEWISE_CONSTANT && method != InterpolationMethod.PIECEWISE_CONSTANT_LEFTPOINT && method != InterpolationMethod.PIECEWISE_CONSTANT_RIGHTPOINT) {
				assertEquals(1.5, scalar(new double[] {1, 2}, new double[] {1, 2}, method, 1.5), 1E-15);
			}
		}
	}

	@Test
	public void scalarCurveSerializationPreservesMetadataAndRebuildsCaches() throws Exception {
		final LocalDate date = LocalDate.of(2026,11,13);
		final CurveInterpolation.Builder builder = new CurveInterpolation.Builder("serialized",date);
		builder.setInterpolationEntity(CurveInterpolation.InterpolationEntity.VALUE);
		builder.addPoint(1,new RandomVariableFromDoubleArray(1),true);
		builder.addPoint(2,new RandomVariableFromDoubleArray(2),true);
		final Curve curve = builder.build();
		assertEquals(1.5,curve.getValueAsRandomVariable(1.5).doubleValue(),0);
		final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try(ObjectOutputStream output = new ObjectOutputStream(bytes)) { output.writeObject(curve); }
		final Curve restored;
		try(ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) { restored = (Curve)input.readObject(); }
		assertEquals("serialized",restored.getName());
		assertEquals(date,restored.getReferenceDate());
		assertEquals(2,restored.getParameterAsRandomVariable().length);
		assertEquals(1.5,restored.getValueAsRandomVariable(1.5).doubleValue(),0);
		assertEquals(1.25,restored.getValueAsRandomVariable(1.25).doubleValue(),0);
	}

	private static RandomVariable[] passive(final double[] y) {
		final RandomVariable[] values = new RandomVariable[y.length];
		for(int i=0; i<y.length; i++) {
			values[i] = new RandomVariableFromDoubleArray(y[i]);
		}
		return values;
	}

	private static double scalar(final double[] x, final double[] y, final InterpolationMethod method, final double argument) {
		return new RationalFunctionInterpolation(x, passive(y), method, ExtrapolationMethod.DEFAULT).getValue(argument).doubleValue();
	}

	private static double reference(final double[] x, final double[] y, final InterpolationMethod method, final ExtrapolationMethod extrapolation, final double argument) {
		if(method != InterpolationMethod.CUBIC_SPLINE) {
			return new net.finmath.interpolation.RationalFunctionInterpolation(x, y,
					net.finmath.interpolation.RationalFunctionInterpolation.InterpolationMethod.valueOf(method.name()),
					net.finmath.interpolation.RationalFunctionInterpolation.ExtrapolationMethod.valueOf(extrapolation.name())).getValue(argument);
		}
		if(argument < x[0] || argument > x[x.length-1]) {
			final int edge = argument < x[0] ? 0 : x.length-1;
			if(extrapolation == ExtrapolationMethod.CONSTANT) {
				return y[edge];
			}
			if(extrapolation == ExtrapolationMethod.LINEAR) {
				final int neighbor = edge == 0 ? 1 : edge-1;
				return y[edge]+(y[neighbor]-y[edge])/(x[neighbor]-x[edge])*(argument-x[edge]);
			}
		}
		final PolynomialSplineFunction spline = new SplineInterpolator().interpolate(x, y);
		int interval = 0;
		while(interval<x.length-2 && argument>x[interval+1]) {
			interval++;
		}
		return spline.getPolynomials()[interval].value(argument-x[interval]);
	}
}
