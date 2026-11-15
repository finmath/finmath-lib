package net.finmath.marketdata.calibration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Vector;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.CurveInterpolation.ExtrapolationMethod;
import net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationEntity;
import net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationMethod;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata.products.AbstractAnalyticProduct;
import net.finmath.marketdata.products.AnalyticProduct;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.optimizer.SolverException;
import net.finmath.optimizer.StochasticOptimizer;
import net.finmath.optimizer.StochasticOptimizerFactory;
import net.finmath.stochastic.RandomVariable;

/** Regression tests for model factory propagation and calibration residual semantics. */
public class ModelAndSolverRegressionTest {

	@Test
	public void factoryAndCurveDependenciesSurviveModelClones() throws CloneNotSupportedException {
		final RecordingFactory factory = new RecordingFactory();
		final RandomVariableDifferentiable parameter = factory.createRandomVariable(0.0, 0.95);
		final DiscountCurveInterpolation curve = curve(parameter);
		final AnalyticModelFromCurvesAndVols model = new AnalyticModelFromCurvesAndVols(factory, new Curve[] { curve });
		final AnalyticModel[] clones = {
				model.clone(), model.addCurve("discount", curve), model.addCurve(curve),
				model.addCurves(curve), model.addCurves(Collections.<Curve>singleton(curve)),
				model.getCloneForParameterAsRandomVariable(Collections.<ParameterObject, RandomVariable[]>emptyMap())
		};
		for(final AnalyticModel clone : clones) {
			final int previousCalls = factory.calls;
			assertTrue(clone.getRandomVariableForConstant(3.0) instanceof RandomVariableDifferentiable);
			assertEquals(previousCalls + 1, factory.calls, "Clone must use the same injected factory instance.");
			assertSame(curve, clone.getCurve("discount"));
			final RandomVariable value = clone.getDiscountCurve("discount").getDiscountFactorAsRandomVariable(1.0);
			assertDerivative(value, parameter.getID(), 1.0);
		}
		final RandomVariableDifferentiable replacement = factory.createRandomVariable(0.0, 0.93);
		final AnalyticModel replaced = model.getCloneForParameterAsRandomVariable(Collections.<ParameterObject, RandomVariable[]>singletonMap(curve, new RandomVariable[] { replacement }));
		final int previousCalls = factory.calls;
		replaced.getRandomVariableForConstant(2.0);
		assertEquals(previousCalls + 1, factory.calls);
		assertDerivative(replaced.getDiscountCurve("discount").getDiscountFactorAsRandomVariable(1.0), replacement.getID(), 1.0);
		assertEquals(0.95, model.getDiscountCurve("discount").getDiscountFactorAsRandomVariable(1.0).doubleValue(), 0.0);
	}

	@Test
	public void nonzeroTargetIsActuallyCalibrated() throws SolverException {
		final DiscountCurveInterpolation curve = curve(new RandomVariableFromDoubleArray(0.8));
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols(new Curve[] { curve });
		final Solver solver = new Solver(model, products(discountProduct(1.0)), Collections.singletonList(0.93), 0.0, 1E-12);
		final AnalyticModel calibrated = solver.getCalibratedModel(Collections.<ParameterObject>singleton(curve));
		assertEquals(0.93, calibrated.getDiscountCurve("discount").getDiscountFactorAsRandomVariable(1.0).doubleValue(), 1E-10);
		assertTrue(solver.getAccuracy() < 1E-10);
		assertEquals(0.8, model.getDiscountCurve("discount").getDiscountFactorAsRandomVariable(1.0).doubleValue(), 0.0);
	}

	@Test
	public void deterministicNonzeroResidualDoesNotHaveZeroAccuracy() throws SolverException {
		final DiscountCurveInterpolation curve = curve(new RandomVariableFromDoubleArray(0.01));
		final Solver solver = frozenSolver(curve, products(discountProduct(1.0)), null);
		solver.getCalibratedModel(Collections.<ParameterObject>singleton(curve));
		assertEquals(0.01, solver.getAccuracy(), 1E-15);
	}

	@Test
	public void accuracyAveragesSquaredResidualsAcrossInstrumentsAndPaths() throws SolverException {
		final DiscountCurveInterpolation curve = curve(new RandomVariableFromDoubleArray(0.0, new double[] { 0.91, 0.87 }));
		final Solver solver = frozenSolver(curve, products(discountProduct(1.0), discountProduct(2.0)), Arrays.asList(0.9, 1.8));
		solver.getCalibratedModel(Collections.<ParameterObject>singleton(curve));
		// Residuals are [0.01, -0.03] and [0.02, -0.06].
		assertEquals(Math.sqrt((0.0001 + 0.0009 + 0.0004 + 0.0036) / 4.0), solver.getAccuracy(), 1E-15);
	}

	@Test
	public void defaultCalibrationFitsEachPathIndependently() throws SolverException {
		final DiscountCurveInterpolation curve = curve(new RandomVariableFromDoubleArray(0.0, new double[] { 0.8, 0.7 }));
		final AnalyticProduct product = new AbstractAnalyticProduct() {
			@Override
			public RandomVariable getValueAsRandomVariable(final double evaluationTime, final AnalyticModel model) {
				return model.getDiscountCurve("discount").getDiscountFactorAsRandomVariable(1.0).sub(new RandomVariableFromDoubleArray(0.0, new double[] { 0.95, 0.9 }));
			}
		};
		final Solver solver = new Solver(new AnalyticModelFromCurvesAndVols(new Curve[] { curve }), products(product), 0.0, 1E-12);
		final RandomVariable fitted = solver.getCalibratedModel(Collections.<ParameterObject>singleton(curve)).getDiscountCurve("discount").getDiscountFactorAsRandomVariable(1.0);
		assertEquals(0.95, fitted.get(0), 1E-10);
		assertEquals(0.9, fitted.get(1), 1E-10);
		assertTrue(solver.getAccuracy() < 1E-10);
	}

	@Test
	public void targetsMustMatchProducts() {
		assertThrows(IllegalArgumentException.class, () -> new Solver(new AnalyticModelFromCurvesAndVols(), products(discountProduct(1.0)), Collections.emptyList(), 0.0, 1E-12));
	}

	@Test
	public void defaultSolverHonorsConfiguredImprovementTolerance() throws SolverException {
		final DiscountCurveInterpolation curve = curve(new RandomVariableFromDoubleArray(0.5));
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols(new Curve[] { curve });
		final AnalyticProduct square = new AbstractAnalyticProduct() {
			@Override
			public RandomVariable getValueAsRandomVariable(final double evaluationTime, final AnalyticModel context) {
				return context.getDiscountCurve("discount").getDiscountFactorAsRandomVariable(1.0).squared();
			}
		};
		final Solver coarse = new Solver(model, products(square), Collections.singletonList(0.81), 0, 0.1);
		final Solver precise = new Solver(model, products(square), Collections.singletonList(0.81), 0, 1E-12);
		coarse.getCalibratedModel(Collections.<ParameterObject>singleton(curve));
		precise.getCalibratedModel(Collections.<ParameterObject>singleton(curve));
		assertTrue(coarse.getIterations() < precise.getIterations());
		assertTrue(coarse.getAccuracy() > 1E-6);
		assertTrue(precise.getAccuracy() < 1E-10);
	}

	@Test
	public void positiveDomainTransformationCalibratesInLogCoordinates() throws SolverException {
		final DiscountCurveInterpolation curve = curve(new RandomVariableFromDoubleArray(0.5));
		final ParameterTransformation positiveDomain = new ParameterTransformation() {
			@Override
			public RandomVariable[] getParameter(final RandomVariable[] parameters) { return new RandomVariable[] { parameters[0].exp() }; }
			@Override
			public RandomVariable[] getSolverParameter(final RandomVariable[] parameters) { return new RandomVariable[] { parameters[0].log() }; }
		};
		final Solver solver = new Solver(new AnalyticModelFromCurvesAndVols(new Curve[] { curve }), products(discountProduct(1)), Collections.singletonList(.93), positiveDomain, 0, 1E-12);
		assertEquals(.93, solver.getCalibratedModel(Collections.<ParameterObject>singleton(curve)).getDiscountCurve("discount").getDiscountFactorAsRandomVariable(1).doubleValue(), 1E-10);
		assertTrue(solver.getAccuracy() < 1E-10);
	}

	@Test
	public void calibratedParametersDetachOptimizerTapeAfterTransformation() throws SolverException {
		final RandomVariableDifferentiable initial = new RandomVariableDifferentiableAADFactory().createRandomVariable(0.5);
		final DiscountCurveInterpolation curve = curve(initial);
		final ParameterTransformation positiveDomain = new ParameterTransformation() {
			@Override
			public RandomVariable[] getParameter(final RandomVariable[] parameter) { return new RandomVariable[] { parameter[0].exp() }; }
			@Override
			public RandomVariable[] getSolverParameter(final RandomVariable[] parameter) { return new RandomVariable[] { parameter[0].log() }; }
		};
		final Solver solver = new Solver(new AnalyticModelFromCurvesAndVols(new Curve[] {curve}), products(discountProduct(1)), Collections.singletonList(.93), positiveDomain, 0, 1E-12);
		final RandomVariable value = solver.getCalibratedModel(Collections.<ParameterObject>singleton(curve)).getDiscountCurve("discount").getDiscountFactorAsRandomVariable(1);
		assertEquals(.93,value.doubleValue(),1E-10);
		assertFalse(value instanceof RandomVariableDifferentiable,"Calibrated parameters must not retain an optimizer tape or initial-guess derivatives.");
		assertTrue(curve.getParameterAsRandomVariable()[0] instanceof RandomVariableDifferentiable,"The caller's original selected input must remain intact.");
	}

	@Test
	public void emptyCalibrationDomainsFailBeforeEnteringOptimizer() {
		final DiscountCurveInterpolation curve = curve(new RandomVariableFromDoubleArray(.8));
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols(new Curve[] {curve});
		assertThrows(IllegalArgumentException.class, () -> new Solver(model, products()).getCalibratedModel(Collections.<ParameterObject>singleton(curve)));
		assertThrows(IllegalArgumentException.class, () -> new Solver(model, products(discountProduct(1))).getCalibratedModel(Collections.<ParameterObject>emptySet()));
		for(final boolean nullResult : new boolean[] {false,true}) {
			final ParameterTransformation empty = new ParameterTransformation() {
				@Override
				public RandomVariable[] getParameter(final RandomVariable[] parameters) { return parameters; }
				@Override
				public RandomVariable[] getSolverParameter(final RandomVariable[] parameters) { return nullResult ? null : new RandomVariable[0]; }
			};
			assertThrows(IllegalArgumentException.class, () -> new Solver(model, products(discountProduct(1)), null, empty, 0, 1E-12).getCalibratedModel(Collections.<ParameterObject>singleton(curve)));
		}
	}

	@Test
	public void activeInitialGuessWithLegacyTransformationIsNumericalOnly() throws SolverException {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final DiscountCurveInterpolation curve = curve(factory.createRandomVariable(.8));
		final ParameterTransformation transformation = new ParameterTransformation() {
			@Override
			public double[] getParameter(final double[] parameters) { return new double[] { Math.exp(parameters[0]) }; }
			@Override
			public double[] getSolverParameter(final double[] parameters) { return new double[] { Math.log(parameters[0]) }; }
		};
		final Solver solver = new Solver(new AnalyticModelFromCurvesAndVols(new Curve[] { curve }),
				products(discountProduct(1)), Collections.singletonList(.93), transformation, 0, 1E-12);
		assertEquals(.93,solver.getCalibratedModel(Collections.<ParameterObject>singleton(curve)).getDiscountCurve("discount").getDiscountFactor(1),1E-10);
		assertTrue(curve.getParameterAsRandomVariable()[0] instanceof RandomVariableDifferentiable);
	}

	private static DiscountCurveInterpolation curve(final RandomVariable value) {
		return DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("discount", new double[] { 0.0, 1.0 },
				new RandomVariable[] { new RandomVariableFromDoubleArray(1.0), value }, new boolean[] { false, true },
				InterpolationMethod.LINEAR, ExtrapolationMethod.CONSTANT, InterpolationEntity.VALUE);
	}

	private static AnalyticProduct discountProduct(final double multiplier) {
		return new AbstractAnalyticProduct() {
			@Override
			public RandomVariable getValueAsRandomVariable(final double evaluationTime, final AnalyticModel model) {
				return model.getDiscountCurve("discount").getDiscountFactorAsRandomVariable(1.0).mult(multiplier);
			}
		};
	}

	private static Vector<AnalyticProduct> products(final AnalyticProduct... products) {
		return new Vector<>(Arrays.asList(products));
	}

	private static Solver frozenSolver(final DiscountCurveInterpolation curve, final Vector<AnalyticProduct> products, final List<Double> targets) {
		final StochasticOptimizerFactory factory = (objective, parameters, lower, upper, steps, optimizerTargets) -> new StochasticOptimizer() {
			@Override
			public RandomVariable[] getBestFitParameters() { return parameters; }
			@Override
			public double getRootMeanSquaredError() { return Double.NaN; }
			@Override
			public int getIterations() { return 0; }
			@Override
			public void run() throws SolverException {
				// Deliberately leave a residual. Solver must report its size independently.
				objective.setValues(parameters, new RandomVariable[products.size()]);
			}
		};
		return Solver.withStochasticOptimizer(new AnalyticModelFromCurvesAndVols(new Curve[] { curve }), products, targets, null, 0.0, factory);
	}

	private static void assertDerivative(final RandomVariable value, final Long inputId, final double expected) {
		assertTrue(value instanceof RandomVariableDifferentiable);
		final RandomVariable derivative = ((RandomVariableDifferentiable)value).getGradient().get(inputId);
		assertNotNull(derivative, "Required economic dependency must be present.");
		assertEquals(expected, derivative.doubleValue(), 1E-14);
	}

	private static final class RecordingFactory extends RandomVariableDifferentiableAADFactory {
		private static final long serialVersionUID = 1L;
		private int calls;

		@Override
		public RandomVariableDifferentiable createRandomVariable(final double time, final double value) {
			calls++;
			return super.createRandomVariable(time, value);
		}
	}
}
