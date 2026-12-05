package net.finmath.marketdata.products;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.CurveInterpolation.ExtrapolationMethod;
import net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationEntity;
import net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationMethod;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.modelling.DescribedProduct;
import net.finmath.modelling.descriptor.InterestRateSwapLegProductDescriptor;
import net.finmath.modelling.descriptor.InterestRateSwapProductDescriptor;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.RegularSchedule;
import net.finmath.time.Schedule;
import net.finmath.time.TimeDiscretizationFromArray;

/** Product dispatch, scalar adapters and descriptor contracts over the RV implementation. */
public class CanonicalProductCompatibilityTest {
	private static final Schedule SCHEDULE = new RegularSchedule(new TimeDiscretizationFromArray(0, .5));

	@Test
	public void scalarProductCallsDelegateWithoutDiscardingActiveOrScenarioValues() {
		final SwapLeg leg = new SwapLeg(SCHEDULE, null, .04, "d");
		final AnalyticModel passive = model(new Scalar(.98));
		assertEquals(.5*.04*.98, leg.getValueAsDouble(0, passive), 1E-15);
		assertEquals(leg.getValueAsDouble(0, passive), leg.getValue(0, passive).doubleValue(), 0);
		final RandomVariableDifferentiable leaf = new RandomVariableDifferentiableAADFactory().createRandomVariable(.98);
		final AnalyticModel active = model(leaf);
		final RandomVariable value = leg.getValue(0, active);
		assertNotNull(((RandomVariableDifferentiable)value).getGradient().get(leaf.getID()));
		assertEquals(.02, ((RandomVariableDifferentiable)value).getGradient().get(leaf.getID()).doubleValue(), 1E-15);
		assertThrows(IllegalArgumentException.class, () -> leg.getValueAsDouble(0, active));
		final AnalyticModel scenarios = model(new RandomVariableFromDoubleArray(0, new double[] {.98, .95}));
		assertEquals(.02*.95, leg.getValue(0, scenarios).get(1), 1E-15);
		assertThrows(IllegalArgumentException.class, () -> leg.getValueAsDouble(0, scenarios));
	}

	@Test
	public void primitiveAndRvSwapDescriptorsRetainTheirSeparateContracts() {
		final SwapLeg fixed = new SwapLeg(SCHEDULE, null, .04, "d");
		final DescribedProduct<InterestRateSwapLegProductDescriptor> oldLegApi = fixed;
		assertNotNull(oldLegApi.getDescriptor());
		final Swap passive = new Swap(fixed, new SwapLeg(SCHEDULE, null, .03, "d"));
		final DescribedProduct<InterestRateSwapProductDescriptor> oldSwapApi = passive;
		assertNotNull(oldSwapApi.getDescriptor());
		final RandomVariableDifferentiable quote = new RandomVariableDifferentiableAADFactory().createRandomVariable(.04);
		final SwapLeg active = new SwapLeg(SCHEDULE, null, quote, "d");
		assertThrows(IllegalArgumentException.class, active::getDescriptor);
		assertThrows(IllegalArgumentException.class, active::getSpreadAsDouble);
		assertSame(quote, active.getDescriptorAsRandomVariable().getSpreads()[0]);
		final Swap swap = new Swap(active, fixed);
		final SwapDescriptor descriptor = swap.getDescriptorAsRandomVariable();
		assertSame(quote, ((SwapLegDescriptor)descriptor.getLegReceiver()).getSpreads()[0]);
		final RandomVariable result = descriptor.toProduct().getValue(0, model(new Scalar(.98)));
		assertEquals(.49, ((RandomVariableDifferentiable)result).getGradient().get(quote.getID()).doubleValue(), 1E-15);
	}

	@Test
	public void customRvProductSupportsScalarAndGenericProductCalls() {
		final AnalyticProduct product = (time, model) -> model.getDiscountCurve("d").getDiscountFactor(model, .5).mult(2);
		assertEquals(1.96, product.getValueAsDouble(0, model(new Scalar(.98))), 0);
		final RandomVariableDifferentiable leaf = new RandomVariableDifferentiableAADFactory().createRandomVariable(.98);
		final net.finmath.modelling.Product genericProduct = product;
		final net.finmath.modelling.Model genericModel = model(leaf);
		final RandomVariableDifferentiable value = (RandomVariableDifferentiable)genericProduct.getValue(0, genericModel);
		assertEquals(2, value.getGradient().get(leaf.getID()).doubleValue(), 0);
		assertThrows(IllegalArgumentException.class, () -> product.getValueAsDouble(0, model(leaf)));
		assertThrows(IllegalArgumentException.class, () -> genericProduct.getValue(0, null));
	}

	@Test
	public void commonScalarSpreadStillAcceptsDistinctEqualPassiveEntries() {
		final Schedule twoPeriods = new RegularSchedule(new TimeDiscretizationFromArray(0, .5, 1));
		final SwapLeg leg = new SwapLeg(twoPeriods, null, null, new double[] {.04, .04}, "d", false);
		assertEquals(.04, leg.getSpreadAsDouble(), 0);
		final double[] extracted = leg.getSpreadsAsDouble();
		extracted[0] = 1;
		assertEquals(.04, leg.getSpreadsAsDouble()[0], 0);
	}

	private static AnalyticModel model(final RandomVariable discount) {
		// The fixed discount point can carry a selected dependency independently of calibration.
		return new AnalyticModelFromCurvesAndVols(new Curve[] {
				DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("d", new double[] {0, .5},
						new RandomVariable[] {new Scalar(1), discount}, new boolean[] {false, false},
						InterpolationMethod.LINEAR, ExtrapolationMethod.CONSTANT, InterpolationEntity.VALUE)});
	}
}
