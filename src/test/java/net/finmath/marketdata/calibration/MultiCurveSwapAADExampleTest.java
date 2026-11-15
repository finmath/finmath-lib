package net.finmath.marketdata.calibration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.finmath.marketdata.sensitivity.MarketDataInputs;

import net.finmath.marketdata.sensitivity.CalibrationSensitivity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Vector;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.sensitivity.CalibrationSensitivity.DerivativeMethod;
import net.finmath.marketdata.sensitivity.MarketDataInputs.Input;
import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.CurveInterpolation.ExtrapolationMethod;
import net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationEntity;
import net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationMethod;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata.model.curves.ForwardCurveInterpolation;
import net.finmath.marketdata.products.AbstractAnalyticProduct;
import net.finmath.marketdata.products.AnalyticProduct;
import net.finmath.marketdata.products.CouponObservation;
import net.finmath.marketdata.products.Portfolio;
import net.finmath.marketdata.products.Swap;
import net.finmath.marketdata.products.SwapLeg;
import net.finmath.montecarlo.RandomVariableFactory;
import net.finmath.montecarlo.RandomVariableFromArrayFactory;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.optimizer.SolverException;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.RegularSchedule;
import net.finmath.time.Schedule;
import net.finmath.time.TimeDiscretizationFromArray;

/**
 * Runnable example and independent recalibration regression. Three discount-factor
 * quotes are nonzero calibration targets; two forward swaps calibrate a distinct
 * projection curve using quoted fixed coupons in actual zero-PV equations.
 * Optimizer iterations use passive values. A fresh graph at the converged solution
 * supplies exact equation derivatives and is mapped through CalibrationSensitivity.
 */
public class MultiCurveSwapAADExampleTest {
	private static final double[] QUOTES = { 0.99, 0.975, 0.96, 0.041, 0.047 };
	private static final List<String> PARAMETER_COORDINATES = Arrays.asList("EUR/discount/6M/discount-factor", "EUR/discount/1Y/discount-factor", "EUR/discount/18M/discount-factor", "EUR/projection/6Mx6M/decimal-rate", "EUR/projection/1Yx6M/decimal-rate");
	private static final List<String> QUOTE_COORDINATES = Arrays.asList("EUR/zero/6M/discount-factor", "EUR/zero/1Y/discount-factor", "EUR/zero/18M/discount-factor", "EUR/swap/6Mx6M/decimal-rate", "EUR/swap/1Yx6M/decimal-rate");

	/** @param args Unused. @throws SolverException If calibration fails. */
	public static void main(final String[] args) throws SolverException {
		runExample(true);
		runWeightedExample(true);
	}

	@Test
	public void calibratedSwapRiskMatchesFullRecalibration() throws SolverException {
		runExample(false);
	}

	@Test
	public void weightedRegularizedStationarityMatchesRecalibration() {
		runWeightedExample(false);
	}

	private static void runExample(final boolean print) throws SolverException {
		final AnalyticModel calibrated = calibrate(QUOTES);
		final RandomVariable[] calibratedDiscounts = calibrated.getCurve("discount").getParameterAsRandomVariable();
		final RandomVariable[] calibratedForwards = calibrated.getCurve("projection").getParameterAsRandomVariable();
		final double[] fitted = { calibratedDiscounts[0].doubleValue(), calibratedDiscounts[1].doubleValue(), calibratedDiscounts[2].doubleValue(), calibratedForwards[0].doubleValue(), calibratedForwards[1].doubleValue() };
		final RandomVariableDifferentiableAADFactory aadFactory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableFactory passiveFactory = MarketDataInputs.passiveFactory(aadFactory);
		final RandomVariableDifferentiable[] parameters = new RandomVariableDifferentiable[5];
		final RandomVariableDifferentiable[] quotes = new RandomVariableDifferentiable[5];
		for(int i=0; i<5; i++) {
			final Input parameter = MarketDataInputs.active(aadFactory, PARAMETER_COORDINATES.get(i), i<3 ? "discount-factor" : "decimal-rate", fitted[i]);
			parameters[i] = parameter.getValue();
			quotes[i] = MarketDataInputs.active(aadFactory, QUOTE_COORDINATES.get(i), i<3 ? "discount-factor" : "decimal-rate", QUOTES[i]).getValue();
		}
		final AnalyticModel activeModel = model(parameters, passiveFactory);
		assertFalse(activeModel.getRandomVariableForConstant(0.0) instanceof RandomVariableDifferentiable);
		assertFalse(activeModel.addCurves().getRandomVariableForConstant(1.0) instanceof RandomVariableDifferentiable);
		final RandomVariable[] equations = new RandomVariable[5];
		final boolean[][] dependencies = new boolean[5][10];
		for(int i=0; i<3; i++) {
			equations[i] = activeModel.getDiscountCurve("discount").getDiscountFactorAsRandomVariable(0.5*(i+1)).sub(quotes[i]);
			dependencies[i][i] = true;
			dependencies[i][5+i] = true;
		}
		for(int i=3; i<5; i++) {
			equations[i] = calibrationSwap(0.5*(i-2), quotes[i]).getValueAsRandomVariable(0.0, activeModel);
			dependencies[i][i] = true;
			dependencies[i][i-2] = true;
			dependencies[i][5+i] = true;
		}
		final CalibrationSensitivity operator = CalibrationSensitivity.fromAAD(PARAMETER_COORDINATES, QUOTE_COORDINATES, parameters, quotes, equations, dependencies, 1E-11, 1E8);
		assertEquals(DerivativeMethod.AAD, operator.getDerivativeMethod());
		final SwapLeg floating = new SwapLeg(schedule(0.5, 1.0, 1.5), "projection", 0.001, "discount");
		final Swap trade = new Swap(floating, new SwapLeg(schedule(0.5, 1.5), null, 0.043, "discount"));
		final Swap hedge = calibrationSwap(0.5, new Scalar(0.039));
		final List<AnalyticProduct> trades = Arrays.asList(trade, hedge);
		final Portfolio book = new Portfolio(trades, Arrays.asList(1.0, -0.4));
		final boolean[][] tradeDependencies = { { false, true, true, true, true }, { false, true, false, true, false } };
		final double[][] quoteMatrix = new double[2][];
		for(int i=0; i<trades.size(); i++) {
			final RandomVariable value = trades.get(i).getValueAsRandomVariable(0.0, activeModel);
			quoteMatrix[i] = operator.applyAdjoint(parameterGradient(value, parameters, tradeDependencies[i]));
			assertEquals(trades.get(i).getValueAsRandomVariable(0.0, calibrated).doubleValue(), value.doubleValue(), 1E-13);
		}
		final RandomVariable bookValue = book.getValueAsRandomVariable(0.0, activeModel);
		final double[] parameterRisk = parameterGradient(bookValue, parameters, tradeDependencies[0]);
		final double[] quoteRisk = operator.applyAdjoint(parameterRisk);
		for(int i=0; i<5; i++) {
			assertEquals(quoteMatrix[0][i]-0.4*quoteMatrix[1][i], quoteRisk[i], 1E-13);
			for(final double bump : new double[] { 1E-4, 1E-5, 1E-6 }) {
				final double[] up = QUOTES.clone(), down = QUOTES.clone();
				up[i] += bump;
				down[i] -= bump;
				final double finiteDifference = (book.getValueAsRandomVariable(0.0, calibrate(up)).doubleValue()-book.getValueAsRandomVariable(0.0, calibrate(down)).doubleValue())/(2*bump);
				assertEquals(quoteRisk[i], finiteDifference, 3E-8);
			}
		}
		final double[] direction = { 0.3, -0.2, 0.1, -0.4, 0.7 };
		final double adjointProduct = dot(quoteRisk, direction);
		assertEquals(adjointProduct, dot(parameterRisk, operator.apply(direction)), 1E-13);
		for(final double bump : new double[] { 1E-4, 1E-5, 1E-6 }) {
			final double[] up = QUOTES.clone(), down = QUOTES.clone();
			for(int i=0; i<5; i++) { up[i] += bump*direction[i]; down[i] -= bump*direction[i]; }
			assertEquals(adjointProduct, (book.getValueAsRandomVariable(0.0, calibrate(up)).doubleValue()-book.getValueAsRandomVariable(0.0, calibrate(down)).doubleValue())/(2*bump), 3E-8);
		}
		if(print) {
			System.out.println("Scalar book PV: " + book.getValueAsRandomVariable(0.0, calibrated).doubleValue());
			System.out.println("AAD book PV: " + bookValue.doubleValue());
			System.out.println("Calibration residual norm: " + operator.getResidualNorm() + "; condition: " + operator.getConditionNumber());
			System.out.println("Parameter coordinates: " + PARAMETER_COORDINATES);
			System.out.println("Parameter sensitivity: " + Arrays.toString(parameterRisk));
			System.out.println("Quote coordinates: " + QUOTE_COORDINATES);
			System.out.println("Quote sensitivity: " + Arrays.toString(quoteRisk));
			System.out.println("Rate quote sensitivities per bp: " + quoteRisk[3]*1E-4 + ", " + quoteRisk[4]*1E-4);
			System.out.println("Trade/hedge quote matrix (separate sweeps): " + Arrays.deepToString(quoteMatrix));
			for(final CouponObservation observation : floating.getCouponObservations(0.0, activeModel)) {
				System.out.println(observation.getIdentifier() + " rate partial=" + observation.getRateSensitivity().doubleValue() + " discount partial=" + observation.getPaymentDiscountSensitivity().doubleValue());
			}
			System.out.println("Full quote bump-and-recalibrate and random-direction checks passed for 1e-4, 1e-5 and 1e-6.");
		}
	}

	private static AnalyticModel calibrate(final double[] quotes) throws SolverException {
		final AnalyticModel initial = model(new RandomVariable[] { new Scalar(0.98), new Scalar(0.96), new Scalar(0.94), new Scalar(0.03), new Scalar(0.04) }, new RandomVariableFromArrayFactory());
		final Vector<AnalyticProduct> instruments = new Vector<>();
		final List<Double> targets = new ArrayList<>();
		for(int i=0; i<3; i++) {
			final double maturity = 0.5*(i+1);
			instruments.add(new AbstractAnalyticProduct() {
				@Override
				public RandomVariable getValueAsRandomVariable(final double evaluationTime, final AnalyticModel model) {
					return model.getDiscountCurve("discount").getDiscountFactorAsRandomVariable(maturity);
				}
			});
			targets.add(quotes[i]);
		}
		for(int i=3; i<5; i++) {
			instruments.add(calibrationSwap(0.5*(i-2), new Scalar(quotes[i])));
			targets.add(0.0);
		}
		final Solver solver = new Solver(initial, instruments, targets, 0.0, 1E-13);
		final AnalyticModel calibrated = solver.getCalibratedModel(new LinkedHashSet<ParameterObject>(Arrays.asList(initial.getCurve("discount"), initial.getCurve("projection"))));
		assertTrue(solver.getAccuracy() < 1E-12, "Calibration error must be below the bump sensitivity signal.");
		return calibrated;
	}

	private static AnalyticModel model(final RandomVariable[] parameters, final RandomVariableFactory factory) {
		final DiscountCurveInterpolation discount = DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("discount", new double[] { 0, 0.5, 1.0, 1.5 },
				new RandomVariable[] { factory.createRandomVariable(1.0), parameters[0], parameters[1], parameters[2] }, new boolean[] { false, true, true, true }, InterpolationMethod.LINEAR, ExtrapolationMethod.CONSTANT, InterpolationEntity.VALUE);
		final ForwardCurveInterpolation forward = ForwardCurveInterpolation.createForwardCurveFromForwards("projection", new double[] { 0.5, 1.0 }, new RandomVariable[] { parameters[3], parameters[4] }, 0.5);
		return new AnalyticModelFromCurvesAndVols(factory, new Curve[] { discount, forward });
	}

	private static Swap calibrationSwap(final double fixing, final RandomVariable quote) {
		final Schedule schedule = schedule(fixing, fixing+0.5);
		return new Swap(new SwapLeg(schedule, "projection", 0.0, "discount"), new SwapLeg(schedule, null, quote, "discount"));
	}
	private static Schedule schedule(final double... times) { return new RegularSchedule(new TimeDiscretizationFromArray(times)); }

	private static double[] parameterGradient(final RandomVariable value, final RandomVariableDifferentiable[] parameters, final boolean[] required) {
		final Map<Long, RandomVariable> gradient = ((RandomVariableDifferentiable)value).getGradient();
		final double[] result = new double[parameters.length];
		for(int i=0; i<parameters.length; i++) {
			final RandomVariable derivative = gradient.get(parameters[i].getID());
			if(required[i]) { assertNotNull(derivative, "Required parameter dependency " + i + " is missing."); }
			if(derivative != null) { result[i] = derivative.doubleValue(); }
			if(!required[i]) { assertEquals(0.0, result[i], 1E-14, "Declared structural zero has a nonzero derivative."); }
		}
		return result;
	}

	private static void runWeightedExample(final boolean print) {
		// Phi=.5*(p²-q)²+.5*(1+q²)*(p-2)²+.15*(p-q)²: quote-dependent weight/prior.
		final double q = 0.7, p = fitWeighted(q), weight = 1+q*q;
		final double optimality = 2*p*(p*p-q)+weight*(p-2)+0.3*(p-q);
		final CalibrationSensitivity operator = new CalibrationSensitivity(Arrays.asList("nonlinear/parameter/unit"), Arrays.asList("observation/quote/unit"),
				new double[][] { { 6*p*p-2*q+weight+0.3 } }, new double[][] { { -2*p+2*q*(p-2)-0.3 } }, new double[] { optimality }, 1E-12, 1E8, DerivativeMethod.ANALYTIC);
		final double risk = operator.applyAdjoint(new double[] { 2*p })[0];
		assertTrue(Math.abs(p*p-q) > 0.1);
		for(final double bump : new double[] { 1E-3, 1E-4, 1E-5 }) {
			final double up = fitWeighted(q+bump), down = fitWeighted(q-bump);
			assertEquals(risk, (up*up-down*down)/(2*bump), 2*bump*bump+1E-9);
		}
		if(print) {
			System.out.println("Weighted regularized solution=" + p + ", nonzero residual=" + (p*p-q) + ", stationarity=" + optimality);
			System.out.println("Exact analytic stationarity quote risk of p²=" + risk + "; recalibration checks passed.");
		}
	}
	private static double fitWeighted(final double q) {
		double p = 1.2;
		for(int i=0; i<30; i++) { p -= (2*p*(p*p-q)+(1+q*q)*(p-2)+0.3*(p-q))/(6*p*p-2*q+1+q*q+0.3); }
		return p;
	}
	private static double dot(final double[] a, final double[] b) {
		double sum = 0;
		for(int i=0; i<a.length; i++) { sum += a[i]*b[i]; }
		return sum;
	}
}
