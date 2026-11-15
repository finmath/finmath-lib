package net.finmath.marketdata.model.curves;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.model.curves.locallinearregression.CurveEstimation;
import net.finmath.marketdata.model.curves.locallinearregression.Partition;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.time.FloatingpointDate;

/** Regression tests for curve construction and the differentiable linear estimator. */
public class RegressionAndFactoryAADTest {
	private static final LocalDate DATE = LocalDate.of(2026, 1, 31);

	@Test
	public void localRegressionAllKernelsAffineReproductionAndScenarioGradients() {
		final double[] x = { 0, 0.3, 0.7, 1.2, 1.8, 2.5, 3 };
		final double[] partition = { 0, 1, 2, 3 };
		final RandomVariable[] y = new RandomVariable[x.length];
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		for(int i=0; i<x.length; i++) {
			y[i] = factory.createRandomVariable(0, new double[] { 2+3*x[i], 5-0.7*x[i] });
		}
		for(final CurveEstimation.Distribution kernel : CurveEstimation.Distribution.values()) {
			final CurveEstimation estimation = new CurveEstimation(DATE, 0.7, x, y, partition, 0.4, kernel);
			final Curve curve = estimation.getRegressionCurve();
			assertSame(curve, estimation.getRegressionCurve());
			for(final double time : new double[] {0, 0.4, 1, 1.5, 2.7, 3}) {
				final RandomVariableDifferentiable value = (RandomVariableDifferentiable)curve.getValueAsRandomVariable(time);
				assertEquals(2+3*time, value.get(0), 1E-12);
				assertEquals(5-0.7*time, value.get(1), 1E-12);
				final Map<Long, RandomVariable> gradient = value.getGradient();
				double sum = 0;
				for(int i=0; i<y.length; i++) {
					final RandomVariable derivative = gradient.get(((RandomVariableDifferentiable)y[i]).getID());
					assertNotNull(derivative);
					assertEquals(derivative.get(0), derivative.get(1), 1E-14);
					sum += derivative.get(0);
					for(final double h : new double[] {1E-3, 1E-4, 1E-5}) {
						final RandomVariable[] up = new RandomVariable[y.length];
						final RandomVariable[] down = new RandomVariable[y.length];
						for(int j=0; j<y.length; j++) {
							up[j] = new RandomVariableFromDoubleArray(y[j].get(0)+(i == j ? h : 0));
							down[j] = new RandomVariableFromDoubleArray(y[j].get(0)-(i == j ? h : 0));
						}
						final double bump = (new CurveEstimation(DATE, 0.7, x, up, partition, 0.4, kernel).getRegressionCurve().getValueAsRandomVariable(time).doubleValue()
								-new CurveEstimation(DATE, 0.7, x, down, partition, 0.4, kernel).getRegressionCurve().getValueAsRandomVariable(time).doubleValue())/(2*h);
						assertEquals(bump, derivative.get(0), 1E-8);
					}
				}
				// Translation equivariance: adding one to all observations adds one to the curve.
				assertEquals(1, sum, 1E-13);
			}
		}
	}

	@Test
	public void regressionSingularSystemAndImmutablePartition() {
		final double[] points = { 1, 0, 2 };
		final Partition partition = new Partition(points, 0.25);
		assertEquals(1, points[0], 0);
		partition.getPoints()[0] = -10;
		partition.getReferencePoints()[0] = -10;
		assertEquals(0, partition.getPoint(0), 0);
		assertEquals(0.25, partition.getIntervalReferencePoint(0), 0);
		assertEquals(0, partition.getIntervalNumber(-1));
		assertEquals(1, partition.getIntervalNumber(0));
		assertEquals(3, partition.getIntervalNumber(2));
		final CurveEstimation singular = new CurveEstimation(DATE, 1, new double[] {0, 0},
				new RandomVariable[] {new RandomVariableFromDoubleArray(1), new RandomVariableFromDoubleArray(2)}, new double[] {0, 1}, 0.5);
		assertThrows(IllegalArgumentException.class, singular::getRegressionCurve);
	}

	@Test
	public void indexFactoryValuesAndQuoteSensitivity() {
		final Map<LocalDate, RandomVariable> fixings = new HashMap<>();
		final Map<LocalDate, Double> primitiveFixings = new HashMap<>();
		fixings.put(DATE, new RandomVariableFromDoubleArray(100));
		primitiveFixings.put(DATE, 100.0);
		final LocalDate maturity = DATE.plusYears(1);
		final RandomVariableDifferentiable quote = (RandomVariableDifferentiable)new RandomVariableDifferentiableAADFactory().createRandomVariable(0.02);
		final Map<LocalDate, RandomVariable> rates = new HashMap<>();
		final Map<LocalDate, Double> primitiveRates = new HashMap<>();
		rates.put(maturity, quote);
		primitiveRates.put(maturity, 0.02);
		final Curve curve = CurveFactory.createIndexCurveWithSeasonality("CPI", DATE, fixings, null, null, rates, null, null);
		final net.finmath.marketdata.model.curves.Curve primitive = net.finmath.marketdata.model.curves.CurveFactory.createIndexCurveWithSeasonality("CPI", DATE, primitiveFixings, null, null, primitiveRates, null, null);
		final double time = FloatingpointDate.getFloatingPointDateFromDate(DATE, maturity);
		final RandomVariableDifferentiable value = (RandomVariableDifferentiable)curve.getValueAsRandomVariable(time);
		assertEquals(primitive.getValue(time), value.doubleValue(), 1E-12);
		assertEquals(102, value.doubleValue(), 1E-12);
		assertEquals(100, value.getGradient().get(quote.getID()).doubleValue(), 1E-12);
	}

	@Test
	public void factorySeasonalAnnualRateUnits() {
		final Map<LocalDate, RandomVariable> fixings = new HashMap<>();
		fixings.put(DATE, new RandomVariableFromDoubleArray(100));
		final Map<LocalDate, RandomVariable> rates = new HashMap<>();
		rates.put(DATE.plusYears(1), new RandomVariableFromDoubleArray(0));
		final Map<String, RandomVariable> adjustments = new HashMap<>();
		for(final String month : new String[] {"january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december"}) {
			adjustments.put(month, new RandomVariableFromDoubleArray(0));
		}
		final RandomVariableDifferentiable february = (RandomVariableDifferentiable)new RandomVariableDifferentiableAADFactory().createRandomVariable(0.12);
		adjustments.put("february", february);
		final Curve curve = CurveFactory.createIndexCurveWithSeasonality("CPI", DATE, fixings, adjustments, null, rates, null, null);
		final double time = FloatingpointDate.getFloatingPointDateFromDate(DATE, DATE.plusMonths(1));
		final RandomVariableDifferentiable value = (RandomVariableDifferentiable)curve.getValueAsRandomVariable(time);
		assertEquals(100*Math.exp(0.12/12), value.doubleValue(), 1E-12);
		assertEquals(value.doubleValue()/12, value.getGradient().get(february.getID()).doubleValue(), 1E-12);
	}
}
