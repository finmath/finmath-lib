package net.finmath.marketdata.model.volatilities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.util.Map;

import org.junit.Test;
import org.apache.commons.math3.analysis.interpolation.SplineInterpolator;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata.model.curves.ForwardCurveInterpolation;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.marketdata.products.Cap;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.time.RegularSchedule;
import net.finmath.time.Schedule;
import net.finmath.time.TimeDiscretizationFromArray;

public class CapAndSmileAADTest {
	private static final double[] TIMES = {0, 2, 5};
	private static final double[] INPUT = {0.03, 0.04, 0.05, 0.95, 0.86, 0.2, 0.03, 0.3, 0.04, 0.035};
	private static final Schedule SCHEDULE = new RegularSchedule(new TimeDiscretizationFromArray(1, 8, 0.5));
	private static final RandomVariableDifferentiableAADFactory FACTORY = new RandomVariableDifferentiableAADFactory();

	@Test
	public void testPiecewiseIntegratedValueDerivativesAndScenarios() throws CloneNotSupportedException {
		final double[] p = {0.2, 0.03, 0.3, 0.04};
		final RandomVariable[] active = active(p);
		final TimeDiscretizationFromArray grid = new TimeDiscretizationFromArray(0, 20, 0.25);
		final CapletVolatilitiesParametricFourParameterPicewiseConstant surface = new CapletVolatilitiesParametricFourParameterPicewiseConstant("v", null, active[0], active[1], active[2], active[3], grid);
		final RandomVariable value = surface.getValueAsRandomVariable(3.3, 0.03, QuotingConvention.VOLATILITYLOGNORMAL);
		assertEquals(new net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametricFourParameterPicewiseConstant("v", null, p[0], p[1], p[2], p[3], grid).getValue(3.3, 0.03, primitive(QuotingConvention.VOLATILITYLOGNORMAL)), value.doubleValue(), 1E-13);
		for(int input = 0; input < 4; input++) {
			for(final double h : new double[] {1E-4, 1E-5, 1E-6}) {
				final double[] up = p.clone(), down = p.clone(); up[input] += h; down[input] -= h;
				final double high = surface.getCloneForParameter(passive(up)).getValueAsRandomVariable(3.3, 0.03, QuotingConvention.VOLATILITYLOGNORMAL).doubleValue();
				final double low = surface.getCloneForParameter(passive(down)).getValueAsRandomVariable(3.3, 0.03, QuotingConvention.VOLATILITYLOGNORMAL).doubleValue();
				assertEquals((high - low) / (2 * h), derivative(value, active[input]), 2E-7);
			}
		}
		final RandomVariable scenario = new RandomVariableFromDoubleArray(0, new double[] {0.0, 0.3});
		final RandomVariable result = new CapletVolatilitiesParametricFourParameterPicewiseConstant("v", null, active[0], active[1], scenario, active[3], grid).getValueAsRandomVariable(3.3, 0.03, QuotingConvention.VOLATILITYLOGNORMAL);
		for(int path = 0; path < 2; path++) {
			assertEquals(new net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametricFourParameterPicewiseConstant("v", null, p[0], p[1], scenario.get(path), p[3], grid).getValue(3.3, 0.03, primitive(QuotingConvention.VOLATILITYLOGNORMAL)), result.get(path), 1E-13);
		}
	}

	@Test
	public void testNonunitTimeScalingParityAndCloneIdentity() {
		final RandomVariable[] parameters = active(new double[] {0.2, 0.03, 0.3, 0.04});
		for(final double scaling : new double[] {0.3, 2.0}) {
			final CapletVolatilitiesParametric surface = new CapletVolatilitiesParametric("v", null, null, null, parameters[0], parameters[1], parameters[2], parameters[3], scaling, QuotingConvention.VOLATILITYLOGNORMAL);
			final double reference = new net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametric("v", null, 0.2, 0.03, 0.3, 0.04, scaling).getValue(3, 0.03, primitive(QuotingConvention.VOLATILITYLOGNORMAL));
			assertEquals(reference, surface.getValueAsRandomVariable(3, 0.03, QuotingConvention.VOLATILITYLOGNORMAL).doubleValue(), 1E-12);
			final RandomVariable[] replacement = active(new double[] {0.2, 0.03, 0.3, 0.04});
			final RandomVariable cloned = surface.getCloneForParameter(replacement).getValueAsRandomVariable(3, 0.03, QuotingConvention.VOLATILITYLOGNORMAL);
			assertNotNull(((RandomVariableDifferentiable)cloned).getGradient().get(((RandomVariableDifferentiable)replacement[0]).getID()));
			assertTrue(!((RandomVariableDifferentiable)cloned).getGradient().containsKey(((RandomVariableDifferentiable)parameters[0]).getID()));
		}
	}

	@Test
	public void testDisplacedSurfaceAllParametersAndStrike() {
		final Fixture fixture = new Fixture(INPUT, true);
		final RandomVariable shift = FACTORY.createRandomVariable(0.02);
		final CapletVolatilitiesParametricDisplacedFourParameterAnalytic surface = displaced(fixture, shift, 1.7);
		final RandomVariable price = surface.getValueAsRandomVariable(fixture.model, 3, fixture.inputs[9], QuotingConvention.PRICE);
		final net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametricDisplacedFourParameterAnalytic reference = new net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametricDisplacedFourParameterAnalytic("v", null, fixture.primitiveModel.getForwardCurve("f"), fixture.primitiveModel.getDiscountCurve("d"), 0.02, true, INPUT[5], INPUT[6], INPUT[7], INPUT[8], 1.7);
		assertEquals(reference.getValue(fixture.primitiveModel, 3, INPUT[9], primitive(QuotingConvention.PRICE)), price.doubleValue(), 1E-12);
		for(final double h : new double[] {1E-4, 1E-5, 1E-6}) {
			final double high = displaced(fixture, scalar(0.02 + h), 1.7).getValueAsRandomVariable(fixture.model, 3, fixture.inputs[9], QuotingConvention.PRICE).doubleValue();
			final double low = displaced(fixture, scalar(0.02 - h), 1.7).getValueAsRandomVariable(fixture.model, 3, fixture.inputs[9], QuotingConvention.PRICE).doubleValue();
			assertEquals((high - low) / (2 * h), derivative(price, shift), 2E-7);
			for(int input = 5; input < INPUT.length; input++) {
				final double[] up = INPUT.clone(), down = INPUT.clone(); up[input] += h; down[input] -= h;
				final Fixture upper = new Fixture(up, false), lower = new Fixture(down, false);
				final double highValue = displaced(upper, scalar(0.02), 1.7).getValueAsRandomVariable(upper.model, 3, upper.inputs[9], QuotingConvention.PRICE).doubleValue();
				final double lowValue = displaced(lower, scalar(0.02), 1.7).getValueAsRandomVariable(lower.model, 3, lower.inputs[9], QuotingConvention.PRICE).doubleValue();
				assertEquals((highValue - lowValue) / (2 * h), derivative(price, fixture.inputs[input]), 2E-7);
			}
		}
		assertEquals(5, surface.getParameterAsRandomVariable().length);
	}

	@Test
	public void testIsoMoneynessSmileValueAndForwardStrikeQuoteDerivatives() {
		final double[] maturities = {2, 2, 2, 4, 4, 4};
		final double[] strikes = {0.01, 0.03, 0.06, 0.01, 0.03, 0.06};
		final double[] quotes = {0.3, 0.25, 0.28, 0.35, 0.27, 0.31};
		final RandomVariable[] activeQuotes = active(quotes);
		final Fixture fixture = new Fixture(INPUT, true);
		final CapletVolatilities surface = new CapletVolatilities("smile", null, fixture.model.getForwardCurve("f"), maturities, strikes, activeQuotes, QuotingConvention.VOLATILITYLOGNORMAL, fixture.model.getDiscountCurve("d"));
		final net.finmath.marketdata.model.volatilities.CapletVolatilities reference = new net.finmath.marketdata.model.volatilities.CapletVolatilities("smile", null, fixture.primitiveModel.getForwardCurve("f"), maturities, strikes, quotes, primitive(QuotingConvention.VOLATILITYLOGNORMAL), fixture.primitiveModel.getDiscountCurve("d"));
		// Primitive cubic assembly changes natural endpoint equations. Preserve exact
		// knot parity, and use an independent natural spline at interior strikes.
		assertEquals(reference.getValue(fixture.primitiveModel, 2, 0.03, primitive(QuotingConvention.VOLATILITYLOGNORMAL)), surface.getValueAsRandomVariable(fixture.model, 2, 0.03, QuotingConvention.VOLATILITYLOGNORMAL).doubleValue(), 1E-13);
		for(final double maturity : new double[] {2, 3, 5}) {
			final double selected = maturity <= 2 ? 2 : 4;
			final int offset = selected == 2 ? 0 : 3;
			final double shiftedStrike = INPUT[9] + fixture.primitiveModel.getForwardCurve("f").getValue(fixture.primitiveModel, selected) - fixture.primitiveModel.getForwardCurve("f").getValue(fixture.primitiveModel, maturity);
			final double expected = Math.exp(new SplineInterpolator().interpolate(new double[] {0.01, 0.03, 0.06}, new double[] {Math.log(quotes[offset]), Math.log(quotes[offset + 1]), Math.log(quotes[offset + 2])}).value(shiftedStrike));
			assertEquals(expected, surface.getValueAsRandomVariable(fixture.model, maturity, fixture.inputs[9], QuotingConvention.VOLATILITYLOGNORMAL).doubleValue(), 1E-12);
		}
		final RandomVariable value = surface.getValueAsRandomVariable(fixture.model, 3, fixture.inputs[9], QuotingConvention.VOLATILITYLOGNORMAL);
		for(final double h : new double[] {1E-4, 1E-5, 1E-6}) {
			for(final int input : new int[] {1, 2, 9}) {
				final double[] up = INPUT.clone(), down = INPUT.clone(); up[input] += h; down[input] -= h;
				final Fixture upper = new Fixture(up, false), lower = new Fixture(down, false);
				final double high = new CapletVolatilities("s", null, upper.model.getForwardCurve("f"), maturities, strikes, passive(quotes), QuotingConvention.VOLATILITYLOGNORMAL, upper.model.getDiscountCurve("d")).getValueAsRandomVariable(upper.model, 3, upper.inputs[9], QuotingConvention.VOLATILITYLOGNORMAL).doubleValue();
				final double low = new CapletVolatilities("s", null, lower.model.getForwardCurve("f"), maturities, strikes, passive(quotes), QuotingConvention.VOLATILITYLOGNORMAL, lower.model.getDiscountCurve("d")).getValueAsRandomVariable(lower.model, 3, lower.inputs[9], QuotingConvention.VOLATILITYLOGNORMAL).doubleValue();
				assertEquals((high - low) / (2 * h), derivative(value, fixture.inputs[input]), 2E-5);
			}
			final double[] up = quotes.clone(), down = quotes.clone(); up[4] += h; down[4] -= h;
			final double high = new CapletVolatilities("s", null, fixture.model.getForwardCurve("f"), maturities, strikes, passive(up), QuotingConvention.VOLATILITYLOGNORMAL, fixture.model.getDiscountCurve("d")).getValueAsRandomVariable(fixture.model, 3, INPUT[9], QuotingConvention.VOLATILITYLOGNORMAL).doubleValue();
			final double low = new CapletVolatilities("s", null, fixture.model.getForwardCurve("f"), maturities, strikes, passive(down), QuotingConvention.VOLATILITYLOGNORMAL, fixture.model.getDiscountCurve("d")).getValueAsRandomVariable(fixture.model, 3, INPUT[9], QuotingConvention.VOLATILITYLOGNORMAL).doubleValue();
			assertEquals((high - low) / (2 * h), derivative(value, activeQuotes[4]), 2E-7);
		}
	}

	@Test
	public void testCapPriceMoneynessAndImpliedVolatilityGradients() {
		for(final boolean moneyness : new boolean[] {false, true}) {
			final double[] inputs = INPUT.clone(); if(moneyness) { inputs[9] = -0.002; }
			final Fixture fixture = new Fixture(inputs, true);
			final Cap cap = fixture.cap(moneyness);
			final net.finmath.marketdata.products.Cap reference = new net.finmath.marketdata.products.Cap(SCHEDULE, "f", inputs[9], moneyness, "d", "v");
			assertEquals(reference.getValueAsPrice(0, fixture.primitiveModel), cap.getValueAsPriceAsRandomVariable(0, fixture.model).doubleValue(), 2E-12);
			final RandomVariable price = cap.getValueAsPriceAsRandomVariable(0, fixture.model);
			final RandomVariable implied = cap.getImpliedVolatilityAsRandomVariable(0, fixture.model, QuotingConvention.VOLATILITYLOGNORMAL);
			assertEquals(reference.getImpliedVolatility(0, fixture.primitiveModel, primitive(QuotingConvention.VOLATILITYLOGNORMAL)), implied.doubleValue(), 2E-8);
			for(final double h : new double[] {1E-4, 1E-5, 1E-6}) {
				for(int input = 1; input < inputs.length; input++) {
					final double[] up = inputs.clone(), down = inputs.clone(); up[input] += h; down[input] -= h;
					final Fixture upper = new Fixture(up, false), lower = new Fixture(down, false);
					final double highPrice = upper.cap(moneyness).getValueAsPriceAsRandomVariable(0, upper.model).doubleValue();
					final double lowPrice = lower.cap(moneyness).getValueAsPriceAsRandomVariable(0, lower.model).doubleValue();
					assertEquals("price input " + input, (highPrice - lowPrice) / (2 * h), derivative(price, fixture.inputs[input]), 3E-5);
					final double highVol = upper.cap(moneyness).getImpliedVolatilityAsRandomVariable(0, upper.model, QuotingConvention.VOLATILITYLOGNORMAL).doubleValue();
					final double lowVol = lower.cap(moneyness).getImpliedVolatilityAsRandomVariable(0, lower.model, QuotingConvention.VOLATILITYLOGNORMAL).doubleValue();
					assertEquals("implied input " + input, (highVol - lowVol) / (2 * h), derivative(implied, fixture.inputs[input]), 3E-5);
				}
			}
		}
	}

	@Test
	public void testCapPathwiseInverseAndExpiredDiagnostic() {
		final Fixture fixture = new Fixture(INPUT, true);
		for(final QuotingConvention convention : new QuotingConvention[] {QuotingConvention.VOLATILITYLOGNORMAL, QuotingConvention.VOLATILITYNORMAL}) {
			final double[] levels = convention == QuotingConvention.VOLATILITYLOGNORMAL ? new double[] {0.15, 0.35} : new double[] {0.005, 0.015};
			final RandomVariable sigma = new RandomVariableFromDoubleArray(0, levels);
			final CapletVolatilitiesParametric surface = new CapletVolatilitiesParametric("v", null, fixture.model.getForwardCurve("f"), fixture.model.getDiscountCurve("d"), sigma, scalar(0), scalar(0), scalar(0), 1, convention);
			final AnalyticModel model = fixture.model.addVolatilitySurfaces(surface);
			final RandomVariable implied = fixture.cap(false).getImpliedVolatilityAsRandomVariable(0, model, convention);
			assertEquals(levels[0], implied.get(0), 1E-12);
			assertEquals(levels[1], implied.get(1), 1E-12);
			assertEquals(0, fixture.cap(false).getValueAsPriceAsRandomVariable(10, model).doubleValue(), 0);
			assertThrows(IllegalArgumentException.class, () -> fixture.cap(false).getImpliedVolatilityAsRandomVariable(10, model, convention));
		}
	}

	private static CapletVolatilitiesParametricDisplacedFourParameterAnalytic displaced(final Fixture fixture, final RandomVariable displacement, final double scale) {
		return new CapletVolatilitiesParametricDisplacedFourParameterAnalytic("v", null, fixture.model.getForwardCurve("f"), fixture.model.getDiscountCurve("d"), displacement, true, fixture.inputs[5], fixture.inputs[6], fixture.inputs[7], fixture.inputs[8], scale);
	}

	private static double derivative(final RandomVariable value, final RandomVariable input) {
		final Map<Long, RandomVariable> gradient = ((RandomVariableDifferentiable)value).getGradient();
		final RandomVariable derivative = gradient.get(((RandomVariableDifferentiable)input).getID());
		assertNotNull("Required selected derivative is absent", derivative);
		return derivative.doubleValue();
	}

	private static RandomVariable scalar(final double value) { return new RandomVariableFromDoubleArray(value); }
	private static RandomVariable[] passive(final double[] values) { final RandomVariable[] result = new RandomVariable[values.length]; for(int i = 0; i < values.length; i++) { result[i] = scalar(values[i]); } return result; }
	private static RandomVariable[] active(final double[] values) { final RandomVariable[] result = new RandomVariable[values.length]; for(int i = 0; i < values.length; i++) { result[i] = FACTORY.createRandomVariable(values[i]); } return result; }
	private static net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention primitive(final QuotingConvention value) { return net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention.valueOf(value.name()); }

	private static final class Fixture {
		private final RandomVariable[] inputs;
		private final AnalyticModel model;
		private final net.finmath.marketdata.model.AnalyticModel primitiveModel;
		private Fixture(final double[] values, final boolean aad) {
			inputs = aad ? active(values) : passive(values);
			final ForwardCurveInterpolation forward = ForwardCurveInterpolation.createForwardCurveFromForwards("f", TIMES, new RandomVariable[] {inputs[0], inputs[1], inputs[2]}, 0.5);
			final DiscountCurveInterpolation discount = DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("d", TIMES, new RandomVariable[] {scalar(1), inputs[3], inputs[4]});
			model = new AnalyticModelFromCurvesAndVols(new Curve[] {forward, discount}).addVolatilitySurfaces(new CapletVolatilitiesParametric("v", null, forward, discount, inputs[5], inputs[6], inputs[7], inputs[8], 1, QuotingConvention.VOLATILITYLOGNORMAL));
			final net.finmath.marketdata.model.curves.ForwardCurve primitiveForward = net.finmath.marketdata.model.curves.ForwardCurveInterpolation.createForwardCurveFromForwards("f", TIMES, new double[] {values[0], values[1], values[2]}, 0.5);
			final net.finmath.marketdata.model.curves.DiscountCurve primitiveDiscount = net.finmath.marketdata.model.curves.DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("d", TIMES, new double[] {1, values[3], values[4]});
			primitiveModel = new net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols(new net.finmath.marketdata.model.curves.Curve[] {primitiveForward, primitiveDiscount}).addVolatilitySurfaces(new net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametric("v", null, primitiveForward, primitiveDiscount, values[5], values[6], values[7], values[8], 1, primitive(QuotingConvention.VOLATILITYLOGNORMAL)));
		}
		private Cap cap(final boolean moneyness) { return new Cap(SCHEDULE, "f", inputs[9], moneyness, "d", "v", QuotingConvention.PRICE); }
	}
}
