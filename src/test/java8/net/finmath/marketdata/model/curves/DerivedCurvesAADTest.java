package net.finmath.marketdata.model.curves;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.time.FloatingpointDate;
import net.finmath.time.businessdaycalendar.BusinessdayCalendar.DateRollConvention;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarExcludingWeekends;
import net.finmath.time.daycount.DayCountConvention_ACT_360;

/** Canonical double/RV compatibility, independent analytic partials, finite differences and snapshot identity. */
public class DerivedCurvesAADTest {
	private static final LocalDate DATE = LocalDate.of(2026, 11, 13);
	private static final double[] PARAMETERS = { 0.03, -0.02, 0.01, 0.006, 1.4, 4.2 };

	@Test
	public void nssValuesAndAllParameterDerivatives() throws Exception {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariable[] active = new RandomVariable[6];
		for(int i=0; i<active.length; i++) {
			active[i] = factory.createRandomVariable(PARAMETERS[i]);
		}
		final DiscountCurveNelsonSiegelSvensson curve = new DiscountCurveNelsonSiegelSvensson("nss", DATE, active, 365.0/360);
		final net.finmath.marketdata.model.curves.DiscountCurveNelsonSiegelSvensson primitive = primitive(PARAMETERS);
		for(final double maturity : new double[] { 1E-9, 0.1, 0.7, 2, 5, 20, 50 }) {
			final RandomVariableDifferentiable value = (RandomVariableDifferentiable)curve.getDiscountFactorAsRandomVariable(maturity);
			assertEquals(primitive.getDiscountFactor(maturity), value.doubleValue(), 3E-14);
			final Map<Long, RandomVariable> gradient = value.getGradient();
			for(int i=0; i<6; i++) {
				final RandomVariable derivative = gradient.get(((RandomVariableDifferentiable)active[i]).getID());
				assertNotNull(derivative, "Missing NSS parameter " + i);
				for(final double step : new double[] { 1E-5, 1E-6, 1E-7 }) {
					final double[] up = PARAMETERS.clone();
					final double[] down = PARAMETERS.clone();
					up[i] += step;
					down[i] -= step;
					final double reference = (primitive(up).getDiscountFactor(maturity)-primitive(down).getDiscountFactor(maturity))/(2*step);
					assertEquals(reference, derivative.doubleValue(), 1E-6);
				}
			}
		}
		assertThrows(IllegalArgumentException.class, () -> curve.getCloneForParameter((RandomVariable[])null));
		assertEquals((PARAMETERS[0]+PARAMETERS[1])*365/360, curve.getZeroRateAsRandomVariable(0).doubleValue(), 1E-15);
		assertSame(active[0], curve.getParameterAsRandomVariable()[0]);
		curve.getParameterAsRandomVariable()[0] = new RandomVariableFromDoubleArray(10);
		assertSame(active[0], curve.getParameterAsRandomVariable()[0]);
		final RandomVariable fresh = factory.createRandomVariable(PARAMETERS[0]);
		final RandomVariable[] replacement = active.clone();
		replacement[0] = fresh;
		final RandomVariableDifferentiable cloned = (RandomVariableDifferentiable)curve.getCloneForParameter(replacement).getDiscountFactorAsRandomVariable(2);
		assertNotNull(cloned.getGradient().get(((RandomVariableDifferentiable)fresh).getID()));
		assertFalse(cloned.getGradient().containsKey(((RandomVariableDifferentiable)active[0]).getID()));
	}

	@Test
	public void nssForwardConventionsAndPathwiseParameters() {
		final BusinessdayCalendarExcludingWeekends calendar = new BusinessdayCalendarExcludingWeekends();
		final DayCountConvention_ACT_360 daycount = new DayCountConvention_ACT_360();
		final ForwardCurveNelsonSiegelSvensson forward = new ForwardCurveNelsonSiegelSvensson("forward", DATE, "6M", calendar,
				DateRollConvention.MODIFIED_FOLLOWING, daycount, passive(PARAMETERS), 1.0, 2.0/365);
		final net.finmath.marketdata.model.curves.ForwardCurveNelsonSiegelSvensson primitiveForward = new net.finmath.marketdata.model.curves.ForwardCurveNelsonSiegelSvensson("forward", DATE, "6M", calendar,
				DateRollConvention.MODIFIED_FOLLOWING, daycount, PARAMETERS, 1.0, 2.0/365);
		for(final double time : new double[] {0, 1.2, 7.3}) {
			assertEquals(primitiveForward.getForward(null, time), forward.getForwardAsRandomVariable(null, time).doubleValue(), 1E-14);
			assertEquals(primitiveForward.getForward(null, time, 0.3), forward.getForwardAsRandomVariable(null, time, 0.3).doubleValue(), 1E-14);
		}
		final RandomVariable[] scenarioParameters = passive(PARAMETERS);
		scenarioParameters[4] = new RandomVariableDifferentiableAADFactory().createRandomVariable(0, new double[] { 1.4, 0, -1 });
		final RandomVariableDifferentiable scenarioValue = (RandomVariableDifferentiable)new DiscountCurveNelsonSiegelSvensson("scenario", DATE, scenarioParameters, 365.0/360).getDiscountFactorAsRandomVariable(2);
		for(int path=0; path<3; path++) {
			final double[] parameters = PARAMETERS.clone();
			parameters[4] = scenarioParameters[4].get(path);
			assertEquals(primitive(parameters).getDiscountFactor(2), scenarioValue.get(path), 1E-14);
		}
		final RandomVariable gradient = scenarioValue.getGradient().get(((RandomVariableDifferentiable)scenarioParameters[4]).getID());
		assertNotNull(gradient);
		assertEquals(0, gradient.get(1), 0);
		assertEquals(0, gradient.get(2), 0);
	}

	@Test
	public void productsRenormalizationAndIndexRetainDependencies() throws Exception {
		final RandomVariableDifferentiable rate = (RandomVariableDifferentiable)new RandomVariableDifferentiableAADFactory().createRandomVariable(0.03);
		final RandomVariable[] parameters = passive(new double[] {0.03, 0, 0, 0, 1, 1});
		parameters[0] = rate;
		final DiscountCurveNelsonSiegelSvensson base = new DiscountCurveNelsonSiegelSvensson("base", DATE, parameters, 1);
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols().addCurve("base", base);
		final Curve[] curves = {base, base};
		final Curve product = new CurveFromProductOfCurves("product", DATE, curves);
		curves[0] = null; // Defensive input ownership.
		final DiscountCurve named = new DiscountCurveFromProductOfCurves("named", DATE, "base", "base");
		final DiscountCurve direct = new DiscountCurveFromProductOfCurves("direct", DATE, base, base);
		for(final RandomVariable value : new RandomVariable[] {product.getValueAsRandomVariable(model, 2), named.getDiscountFactorAsRandomVariable(model, 2), direct.getDiscountFactorAsRandomVariable(model, 2)}) {
			assertEquals(Math.exp(-0.12), value.doubleValue(), 1E-15);
			assertEquals(-4*Math.exp(-0.12), ((RandomVariableDifferentiable)value).getGradient().get(rate.getID()).doubleValue(), 1E-14);
		}
		final LocalDate spot = DATE.plusDays(7);
		final double spotOffset = FloatingpointDate.getFloatingPointDateFromDate(DATE, spot);
		final DiscountCurve normalized = new DiscountCurveRenormalized("normalized", DATE, spot, "base");
		final RandomVariableDifferentiable normalizedValue = (RandomVariableDifferentiable)normalized.getDiscountFactorAsRandomVariable(model, 2);
		assertEquals(Math.exp(-0.03*(2-spotOffset)), normalizedValue.doubleValue(), 1E-14);
		assertEquals(-(2-spotOffset)*normalizedValue.doubleValue(), normalizedValue.getGradient().get(rate.getID()).doubleValue(), 1E-14);
		assertEquals(1, normalized.getDiscountFactorAsRandomVariable(model, spotOffset).doubleValue(), 0);
		final RandomVariableDifferentiable index = (RandomVariableDifferentiable)new RandomVariableDifferentiableAADFactory().createRandomVariable(100);
		final IndexCurveFromDiscountCurve indexed = new IndexCurveFromDiscountCurve("index", index, base);
		final RandomVariableDifferentiable indexedValue = (RandomVariableDifferentiable)indexed.getValueAsRandomVariable(2);
		assertEquals(100*Math.exp(0.06), indexedValue.doubleValue(), 1E-12);
		assertEquals(Math.exp(0.06), indexedValue.getGradient().get(index.getID()).doubleValue(), 1E-14);
		assertEquals(2*indexedValue.doubleValue(), indexedValue.getGradient().get(rate.getID()).doubleValue(), 1E-12);
		assertEquals(100*Math.exp(0.08), indexed.getCloneForParameter(passive(new double[] {0.04, 0, 0, 0, 1, 1})).getValueAsRandomVariable(2).doubleValue(), 1E-12);
	}

	@Test
	public void fixingIntervalAndClonesPreserveKnownFixingDiscountRisk() throws Exception {
		final RandomVariableDifferentiable future = (RandomVariableDifferentiable)new RandomVariableDifferentiableAADFactory().createRandomVariable(0.04);
		final ForwardCurve base = ForwardCurveInterpolation.createForwardCurveFromForwards("forward", new double[] {-1, 1}, new RandomVariable[] {future, future}, 0.5);
		final ForwardCurve known = ForwardCurveInterpolation.createForwardCurveFromForwards("known", new double[] {-1, 1}, passive(new double[] {0.025, 0.025}), 0.5);
		final ForwardCurveWithFixings fixed = new ForwardCurveWithFixings(base, known, -1, 0);
		assertEquals(0.025, fixed.getForwardAsRandomVariable(null, -0.5).doubleValue(), 0);
		assertEquals(0.04, fixed.getForwardAsRandomVariable(null, -1).doubleValue(), 0);
		assertEquals(0.04, fixed.getForwardAsRandomVariable(null, 0).doubleValue(), 0);
		assertEquals(0.025, fixed.getValueAsRandomVariable(-0.5).doubleValue(), 0);
		final RandomVariableDifferentiable discount = (RandomVariableDifferentiable)new RandomVariableDifferentiableAADFactory().createRandomVariable(0.98);
		final RandomVariableDifferentiable pv = (RandomVariableDifferentiable)fixed.getForwardAsRandomVariable(null, -0.5).mult(discount).mult(0.5);
		assertEquals(0.0125, pv.getGradient().get(discount.getID()).doubleValue(), 0);
		assertFalse(pv.getGradient().containsKey(future.getID()));
		assertEquals(0.025, ((ForwardCurve)fixed.clone()).getForwardAsRandomVariable(null, -0.5).doubleValue(), 0);
		final Curve piecewise = new PiecewiseCurve(base, known, -1, 0);
		assertEquals(0.025, piecewise.getValueAsRandomVariable(-0.5).doubleValue(), 0);
		assertEquals(0.04, piecewise.getValueAsRandomVariable(0).doubleValue(), 0);
	}

	@Test
	public void seasonalEstimationValuesAndDerivatives() {
		final Map<LocalDate, RandomVariable> fixings = new HashMap<>();
		final Map<LocalDate, Double> primitiveFixings = new HashMap<>();
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		for(int i=0; i<25; i++) {
			final double value = 100*Math.exp(0.003*i+0.006*Math.sin(i*0.7));
			final LocalDate date = DATE.minusMonths(24-i);
			fixings.put(date, factory.createRandomVariable(value));
			primitiveFixings.put(date, value);
		}
		final SeasonalCurve curve = new SeasonalCurve("season", DATE, fixings, 2);
		final net.finmath.marketdata.model.curves.SeasonalCurve primitiveCurve = new net.finmath.marketdata.model.curves.SeasonalCurve("season", DATE, primitiveFixings, 2);
		for(final double time : new double[] {0, 0.2, 0.8, 1.5}) {
			final RandomVariableDifferentiable value = (RandomVariableDifferentiable)curve.getValueAsRandomVariable(time);
			assertEquals(primitiveCurve.getValue(time), value.doubleValue(), 1E-14);
			final LocalDate bumpedDate = DATE.minusMonths(5);
			final double original = primitiveFixings.get(bumpedDate);
			primitiveFixings.put(bumpedDate, original+1E-4);
			final double up = new net.finmath.marketdata.model.curves.SeasonalCurve("season", DATE, primitiveFixings, 2).getValue(time);
			primitiveFixings.put(bumpedDate, original-1E-4);
			final double down = new net.finmath.marketdata.model.curves.SeasonalCurve("season", DATE, primitiveFixings, 2).getValue(time);
			primitiveFixings.put(bumpedDate, original);
			final RandomVariable derivative = value.getGradient().get(((RandomVariableDifferentiable)fixings.get(bumpedDate)).getID());
			assertNotNull(derivative);
			assertEquals((up-down)/2E-4, derivative.doubleValue(), 1E-10);
		}
		assertThrows(IllegalArgumentException.class, () -> SeasonalCurve.computeSeasonalAdjustmentsAsRandomVariable(passive(new double[12]), 1, 1));
	}

	private static RandomVariable[] passive(final double[] values) {
		final RandomVariable[] result = new RandomVariable[values.length];
		for(int i=0; i<values.length; i++) {
			result[i] = new RandomVariableFromDoubleArray(values[i]);
		}
		return result;
	}

	private static net.finmath.marketdata.model.curves.DiscountCurveNelsonSiegelSvensson primitive(final double[] parameters) {
		return new net.finmath.marketdata.model.curves.DiscountCurveNelsonSiegelSvensson("nss", DATE, parameters, 365.0/360);
	}
}
