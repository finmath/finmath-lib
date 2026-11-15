package net.finmath.marketdata.products;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Map;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.CurveInterpolation.ExtrapolationMethod;
import net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationEntity;
import net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationMethod;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata.model.curves.ForwardCurveInterpolation;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.Period;
import net.finmath.time.RegularSchedule;
import net.finmath.time.Schedule;
import net.finmath.time.ScheduleFromPeriods;
import net.finmath.time.TimeDiscretizationFromArray;
import net.finmath.time.daycount.DayCountConvention_ACT_360;

/** Independent coupon derivatives, swap value parity and portfolio reverse sweeps. */
public class SwapLegAADTest {
	private static final Schedule HALF_YEAR = new RegularSchedule(new TimeDiscretizationFromArray(0.0, 0.5));

	@Test
	public void couponPartialsAndDescriptorRetainAllInputs() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable forward = factory.createRandomVariable(0.04);
		final RandomVariableDifferentiable discount = factory.createRandomVariable(0.98);
		final RandomVariableDifferentiable spread = factory.createRandomVariable(0.01);
		final RandomVariableDifferentiable notional = factory.createRandomVariable(2.0);
		final AnalyticModel model = model(forward, discount);
		final SwapLeg leg = new SwapLeg(HALF_YEAR, "forward", new RandomVariable[] { notional }, new RandomVariable[] { spread }, "discount", false);
		final RandomVariable value = leg.getValueAsRandomVariable(0.0, model);
		assertEquals(2 * 0.5 * 0.98 * 0.05, value.doubleValue(), 1E-15);
		assertDerivative(value, forward, 2 * 0.5 * 0.98);
		assertDerivative(value, discount, 2 * 0.5 * 0.05);
		assertDerivative(value, spread, 2 * 0.5 * 0.98);
		assertDerivative(value, notional, 0.5 * 0.98 * 0.05);
		assertSame(spread, leg.getDescriptorAsRandomVariable().getSpreads()[0]);
		assertDerivative(leg.getDescriptorAsRandomVariable().toProduct().getValueAsRandomVariable(0.0, model), spread, 0.98);
		final RandomVariable[] retrieved = leg.getSpreadsAsRandomVariable();
		retrieved[0] = new Scalar(99.0);
		assertSame(spread, leg.getSpreadsAsRandomVariable()[0]);
	}

	@Test
	public void quoteCouponInZeroPvEquationHasSignedAnnuityDerivative() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable quote = factory.createRandomVariable(0.04);
		final AnalyticModel model = model(new Scalar(0.04), new Scalar(0.98));
		final Swap swap = new Swap(new SwapLeg(HALF_YEAR, "forward", 0.0, "discount"), new SwapLeg(HALF_YEAR, null, quote, "discount"));
		final RandomVariable value = swap.getValueAsRandomVariable(0.0, model);
		assertEquals(0.0, value.doubleValue(), 1E-15);
		assertDerivative(value, quote, -0.5 * 0.98);
	}

	@Test
	public void primitiveParityForPeriodAmountsAndNotionalExchanges() {
		final Schedule schedule = new RegularSchedule(new TimeDiscretizationFromArray(0.0, 0.3, 0.5, 1.0));
		final double[] notionals = { 2.0, 1.5, 1.0 };
		final double[] spreads = { 0.002, 0.003, 0.001 };
		final net.finmath.marketdata.model.curves.DiscountCurve discount = net.finmath.marketdata.model.curves.DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("discount", new double[] { 0.0, 0.5, 1.0 }, new double[] { 1.0, 0.98, 0.95 });
		final net.finmath.marketdata.model.curves.ForwardCurve forward = net.finmath.marketdata.model.curves.ForwardCurveInterpolation.createForwardCurveFromForwards("forward", new double[] { 0.0, 0.5 }, new double[] { 0.04, 0.05 }, 0.5);
		final net.finmath.marketdata.model.AnalyticModel primitiveModel = new net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols(new net.finmath.marketdata.model.curves.Curve[] { discount, forward });
		final AnalyticModel rvModel = new AnalyticModelFromCurvesAndVols(new Curve[] {
				DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("discount", new double[] { 0.0, 0.5, 1.0 }, new double[] { 1.0, 0.98, 0.95 }),
				ForwardCurveInterpolation.createForwardCurveFromForwards("forward", new double[] { 0.0, 0.5 }, new RandomVariable[] { new Scalar(0.04), new Scalar(0.05) }, 0.5) });
		for(final boolean exchange : new boolean[] { false, true }) {
			final net.finmath.marketdata.products.SwapLeg primitive = new net.finmath.marketdata.products.SwapLeg(schedule, "forward", notionals, spreads, "discount", exchange);
			final SwapLeg rv = new SwapLeg(schedule, "forward", notionals, spreads, "discount", exchange);
			for(final double evaluationTime : new double[] { 0.0, 0.3, 0.4, 1.0 }) {
				assertEquals(primitive.getValue(evaluationTime, primitiveModel), rv.getValueAsRandomVariable(evaluationTime, rvModel).doubleValue(), 1E-13);
			}
		}
	}

	@Test
	public void stubForwardRescalingHasIndependentDerivative() {
		final RandomVariableDifferentiable forward = new RandomVariableDifferentiableAADFactory().createRandomVariable(0.04);
		final ForwardCurveInterpolation curve = ForwardCurveInterpolation.createForwardCurveFromForwards("forward", new double[] { 0.0, 0.5 }, new RandomVariable[] { forward, forward }, 0.5);
		final RandomVariable stub = curve.getForwardAsRandomVariable(null, 0.0, 0.3);
		assertEquals((Math.pow(1.02, 0.6)-1.0)/0.3, stub.doubleValue(), 1E-14);
		assertDerivative(stub, forward, Math.pow(1.02, -0.4));
	}

	@Test
	public void couponObservationPartialsMapBackToParameters() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable rate = factory.createRandomVariable(0.04);
		// Shared parameter deliberately links the forward and payment discount factor.
		final AnalyticModel model = model(rate, rate.mult(-0.5).add(1.0));
		final SwapLeg leg = new SwapLeg(HALF_YEAR, "forward", 0.01, "discount");
		final CouponObservation observation = leg.getCouponObservations(0.0, model).get(0);
		assertEquals("forward", observation.getForwardCurveName());
		assertEquals(0.5, observation.getPaymentTime(), 0.0);
		assertEquals(0.49, observation.getRateSensitivity().doubleValue(), 1E-15);
		assertEquals(0.025, observation.getPaymentDiscountSensitivity().doubleValue(), 1E-15);
		final double chain = observation.getRateSensitivity().doubleValue() - 0.5 * observation.getPaymentDiscountSensitivity().doubleValue();
		assertDerivative(leg.getValueAsRandomVariable(0.0, model), rate, chain);
		assertEquals(leg.getValueAsRandomVariable(0.0, model).doubleValue(), observation.getValue().doubleValue(), 1E-15);
	}

	@Test
	public void scenarioValuesMatchIndependentScalarCoupons() {
		final AnalyticModel model = model(new RandomVariableFromDoubleArray(0.0, new double[] { 0.04, 0.06 }), new RandomVariableFromDoubleArray(0.0, new double[] { 0.98, 0.96 }));
		final RandomVariable value = new SwapLeg(HALF_YEAR, "forward", 0.01, "discount").getValueAsRandomVariable(0.0, model);
		assertEquals(0.5 * 0.98 * 0.05, value.get(0), 1E-15);
		assertEquals(0.5 * 0.96 * 0.07, value.get(1), 1E-15);
	}

	@Test
	public void portfolioGradientEqualsRepeatedTradeSweeps() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable forward = factory.createRandomVariable(0.04);
		final RandomVariableDifferentiable discount = factory.createRandomVariable(0.98);
		final AnalyticModel model = model(forward, discount);
		final AnalyticProduct[] trades = {
				new Swap(new SwapLeg(HALF_YEAR, "forward", 0.0, "discount"), new SwapLeg(HALF_YEAR, null, 0.03, "discount")),
				new Swap(new SwapLeg(HALF_YEAR, null, 0.06, "discount"), new SwapLeg(HALF_YEAR, "forward", 0.0, "discount"))
		};
		final double[] weights = { 2.0, 0.5 };
		final double[][] matrix = new double[2][2];
		final RandomVariableDifferentiable[] factors = { forward, discount };
		for(int trade=0; trade<2; trade++) {
			final Map<Long, RandomVariable> gradient = ((RandomVariableDifferentiable)trades[trade].getValueAsRandomVariable(0.0, model)).getGradient();
			for(int factor=0; factor<2; factor++) {
				assertNotNull(gradient.get(factors[factor].getID()));
				matrix[trade][factor] = gradient.get(factors[factor].getID()).doubleValue();
			}
		}
		assertEquals(0.49, matrix[0][0], 1E-14);
		assertEquals(0.005, matrix[0][1], 1E-14);
		assertEquals(-0.49, matrix[1][0], 1E-14);
		assertEquals(0.01, matrix[1][1], 1E-14);
		final RandomVariable aggregate = new Portfolio(Arrays.asList(trades), Arrays.asList(weights[0], weights[1])).getValueAsRandomVariable(0.0, model);
		for(int factor=0; factor<2; factor++) {
			assertDerivative(aggregate, factors[factor], weights[0]*matrix[0][factor] + weights[1]*matrix[1][factor]);
		}
	}

	@Test
	public void historicalFixingIsPassiveButDiscountRiskRemains() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable futureForward = factory.createRandomVariable(0.06);
		final RandomVariableDifferentiable discount = factory.createRandomVariable(0.98);
		final AnalyticModel model = model(futureForward, discount).addCurves(ForwardCurveInterpolation.createForwardCurveFromForwards("forward", new double[] { -0.5, 0.0 }, new RandomVariable[] { new Scalar(0.04), futureForward }, 1.0));
		final SwapLeg leg = new SwapLeg(new RegularSchedule(new TimeDiscretizationFromArray(-0.5, 0.5)), "forward", 0.0, "discount");
		final RandomVariable value = leg.getValueAsRandomVariable(0.0, model);
		assertEquals(0.04 * 0.98, value.doubleValue(), 1E-15);
		assertDerivative(value, discount, 0.04);
		assertFalse(((RandomVariableDifferentiable)value).getGradient().containsKey(futureForward.getID()));
	}

	@Test
	public void shiftedReferenceDateAndEffectiveCashflowCutoff() {
		final LocalDate reference = LocalDate.of(2026, 1, 1);
		final LocalDate start = reference.plusDays(30);
		final LocalDate end = reference.plusDays(120);
		final Schedule schedule = new ScheduleFromPeriods(start, new DayCountConvention_ACT_360(), new Period(start.minusDays(2), end, start, end));
		final DiscountCurveInterpolation curve = DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("discount", reference, new double[] { 0.0, 120.0/365.0 }, new RandomVariable[] { new Scalar(1.0), new Scalar(0.97) }, new boolean[] { false, true }, InterpolationMethod.LINEAR, ExtrapolationMethod.CONSTANT, InterpolationEntity.VALUE);
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols(new Curve[] { curve });
		final SwapLeg leg = new SwapLeg((LocalDateTime)null, schedule, null, new double[] { 2.0 }, new double[] { 0.05 }, "discount", false);
		assertEquals(2.0 * 0.25 * 0.05 * 0.97, leg.getValueAsRandomVariable(0.0, model).doubleValue(), 1E-15);
		final SwapLeg cutoff = new SwapLeg(end.atStartOfDay(), schedule, null, new double[] { 2.0 }, new double[] { 0.05 }, "discount", false);
		assertEquals(0.0, cutoff.getValueAsRandomVariable(0.0, model).doubleValue(), 0.0);
	}

	@Test
	public void emptyResetNameUsesStringValueAndPassiveValuationHasNoGraph() {
		final SwapLeg leg = new SwapLeg(HALF_YEAR, "forward", 0.0, "discount", new String(""), false);
		final RandomVariable value = leg.getValueAsRandomVariable(0.0, model(new Scalar(0.04), new Scalar(0.98)));
		assertEquals(0.5 * 0.04 * 0.98, value.doubleValue(), 1E-15);
		assertFalse(value instanceof RandomVariableDifferentiable);
	}

	private static AnalyticModel model(final RandomVariable forward, final RandomVariable discount) {
		return new AnalyticModelFromCurvesAndVols(new Curve[] {
				ForwardCurveInterpolation.createForwardCurveFromForwards("forward", new double[] { 0.0, 0.5 }, new RandomVariable[] { forward, forward }, 0.5),
				DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("discount", new double[] { 0.0, 0.5 }, new RandomVariable[] { new Scalar(1.0), discount }, new boolean[] { false, true }, InterpolationMethod.LINEAR, ExtrapolationMethod.CONSTANT, InterpolationEntity.VALUE) });
	}

	private static void assertDerivative(final RandomVariable value, final RandomVariableDifferentiable input, final double expected) {
		final RandomVariable derivative = ((RandomVariableDifferentiable)value).getGradient().get(input.getID());
		assertNotNull(derivative, "Required economic dependency is absent.");
		assertEquals(expected, derivative.doubleValue(), 1E-13);
	}
}
