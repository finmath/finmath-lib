package net.finmath.marketdata.model.cds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Map;
import java.util.Collections;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.cds.CDS.DirtyCleanPrice;
import net.finmath.marketdata.model.cds.CDS.ValuationModel;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.CurveInterpolation.ExtrapolationMethod;
import net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationEntity;
import net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationMethod;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.Period;
import net.finmath.time.ScheduleFromPeriods;
import net.finmath.time.daycount.DayCountConvention_ACT_365;

/** Independent continuous-default integrals, discrete parity and CDS local derivatives. */
public class CDSAADTest {
	private static final LocalDate TRADE = LocalDate.of(2026, 1, 1);
	private static final LocalDate START = TRADE.plusDays(1);
	private static final LocalDate END = START.plusDays(365);
	private static final ScheduleFromPeriods SCHEDULE = new ScheduleFromPeriods(TRADE, new DayCountConvention_ACT_365(), new Period(START, END, START, END));
	private static final double START_TIME = 1.0/365, END_TIME = 366.0/365, ACCRUAL = 366.0/365;

	@Test
	public void discreteValueMatchesPrimitiveAndIndependentCashflows() {
		final double interest = 0.02, hazard = 0.03, recovery = 0.4, fee = 0.01;
		final CDS cds = cds(ValuationModel.DISCRETE, false, new Scalar(fee), new Scalar(0));
		final double value = cds.getValueAsRandomVariable(0, model(new Scalar(interest), new Scalar(hazard), new Scalar(recovery))).doubleValue();
		final double expected = -fee*ACCRUAL*Math.exp(-(interest+hazard)*END_TIME)+(1-recovery)*Math.exp(-interest*END_TIME)*(Math.exp(-hazard*START_TIME)-Math.exp(-hazard*END_TIME));
		assertEquals(expected, value, 1E-14);
		final net.finmath.marketdata.model.AnalyticModel primitiveModel = new net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols(new net.finmath.marketdata.model.curves.Curve[] {
				primitiveRateCurve("d", interest), primitiveRateCurve("s", hazard),
				net.finmath.marketdata.model.curves.DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("r", new double[] { 0, 2 }, new double[] { recovery, recovery }, net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationMethod.LINEAR, net.finmath.marketdata.model.curves.CurveInterpolation.ExtrapolationMethod.CONSTANT, net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationEntity.VALUE) });
		final net.finmath.marketdata.model.cds.CDS primitive = new net.finmath.marketdata.model.cds.CDS(SCHEDULE, "d", "s", "r", fee, TRADE, net.finmath.marketdata.model.cds.CDS.ValuationModel.DISCRETE, net.finmath.marketdata.model.cds.CDS.DirtyCleanPrice.DIRTY, false);
		assertEquals(primitive.getValue(0, primitiveModel), value, 1E-14);
	}

	@Test
	public void continuousModesMatchAnalyticIntegralAndFinerGridIsInvariant() {
		final double interest = 0.02, hazard = 0.03, recovery = 0.4, fee = 0.01, k = interest+hazard;
		final double startFactor = Math.exp(-k*START_TIME);
		final double protection = (1-recovery)*hazard*startFactor*(-Math.expm1(-k))/k;
		final double premium = fee*ACCRUAL*Math.exp(-k*END_TIME);
		final double accrued = fee*ACCRUAL*hazard*startFactor*(1-(1+k)*Math.exp(-k))/(k*k);
		final AnalyticModel model = model(new Scalar(interest), new Scalar(hazard), new Scalar(recovery));
		for(final ValuationModel mode : new ValuationModel[] { ValuationModel.JPM, ValuationModel.JPM_NOACCFEE }) {
			final double expected = protection-premium-(mode == ValuationModel.JPM ? accrued : 0);
			for(final boolean finer : new boolean[] { false, true }) {
				assertEquals(expected, cds(mode, finer, new Scalar(fee), new Scalar(0)).getValueAsRandomVariable(0, model).doubleValue(), 1E-13);
			}
		}
	}

	@Test
	public void activeInputsAndZeroCombinedRateLimitMatchCentralDifferences() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		for(final double interest : new double[] { 0.02, -0.03 }) {
			final RandomVariableDifferentiable hazard = factory.createRandomVariable(0.03), recovery = factory.createRandomVariable(0.4), fee = factory.createRandomVariable(0.01), upfront = factory.createRandomVariable(0.002);
			final CDS cds = cds(ValuationModel.JPM, true, fee, upfront);
			final RandomVariable value = cds.getValueAsRandomVariable(0, model(new Scalar(interest), hazard, recovery));
			assertTrue(Double.isFinite(value.doubleValue()));
			final Map<Long, RandomVariable> gradient = ((RandomVariableDifferentiable)value).getGradient();
			for(final RandomVariableDifferentiable input : new RandomVariableDifferentiable[] { hazard, recovery, fee, upfront }) { assertNotNull(gradient.get(input.getID())); }
			assertEquals(-1.0, gradient.get(upfront.getID()).doubleValue(), 1E-14);
			for(final double bump : new double[] { 1E-4, 1E-5, 1E-6 }) {
				final double up = cds.getValueAsRandomVariable(0, model(new Scalar(interest), new Scalar(0.03+bump), recovery)).doubleValue();
				final double down = cds.getValueAsRandomVariable(0, model(new Scalar(interest), new Scalar(0.03-bump), recovery)).doubleValue();
				assertEquals((up-down)/(2*bump), gradient.get(hazard.getID()).doubleValue(), 2E-8);
			}
			if(interest == -0.03) {
				assertEquals(0.6*0.03-0.01*ACCRUAL*(1+0.03/2)-0.002, value.doubleValue(), 1E-13);
			}
		}
	}

	@Test
	public void conventionalSpreadZerosEachActualValuationAndRetainsGradient() {
		final RandomVariableDifferentiable hazard = new RandomVariableDifferentiableAADFactory().createRandomVariable(0.03);
		final AnalyticModel model = model(new Scalar(0.02), hazard, new Scalar(0.4));
		for(final ValuationModel mode : ValuationModel.values()) {
			for(final DirtyCleanPrice convention : DirtyCleanPrice.values()) {
				final CDS cds = new CDS(SCHEDULE, "d", "s", "r", 0.01, TRADE, mode, convention, true);
				final RandomVariable spread = cds.getConventionalSpreadAsRandomVariable(0, model);
				final RandomVariable value = new CDS(SCHEDULE, "d", null, "s", "r", spread, new Scalar(0), new Scalar(0), TRADE, mode, convention, true).getValueAsRandomVariable(0, model);
				assertEquals(0, value.doubleValue(), 1E-13);
				final RandomVariable derivative = ((RandomVariableDifferentiable)value).getGradient().get(hazard.getID());
				assertNotNull(derivative);
				assertEquals(0, derivative.doubleValue(), 1E-12);
			}
		}
	}

	@Test
	public void scenariosAndRecoveryBoundary() {
		final CDS cds = cds(ValuationModel.JPM, true, new Scalar(0.01), new Scalar(0));
		final RandomVariable scenario = cds.getValueAsRandomVariable(0, model(new Scalar(0.02), new RandomVariableFromDoubleArray(0, new double[] { 0.03, 0.05 }), new Scalar(0.4)));
		assertEquals(cds.getValueAsRandomVariable(0, model(new Scalar(0.02), new Scalar(0.03), new Scalar(0.4))).doubleValue(), scenario.get(0), 1E-13);
		assertEquals(cds.getValueAsRandomVariable(0, model(new Scalar(0.02), new Scalar(0.05), new Scalar(0.4))).doubleValue(), scenario.get(1), 1E-13);
		final RandomVariableDifferentiable recovery = new RandomVariableDifferentiableAADFactory().createRandomVariable(1.0);
		final RandomVariable value = cds.getValueAsRandomVariable(0, model(new Scalar(0.02), new Scalar(0.03), recovery));
		final RandomVariable derivative = ((RandomVariableDifferentiable)value).getGradient().get(recovery.getID());
		assertNotNull(derivative);
		assertEquals(0, derivative.doubleValue(), 1E-14);
	}

	@Test
	public void recoveryPathwiseDerivativeDoesNotUseIndicatorSmoothing() {
		// A wide indicator smoothing window deliberately makes CHOOSE unsuitable for this local max derivative.
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory(
				Collections.<String, Object>singletonMap("diracDeltaApproximationWidthPerStdDev", 4.0));
		final RandomVariableDifferentiable recovery = factory.createRandomVariable(0.0, new double[] { 0.9999, 1.0001 });
		final RandomVariable value = cds(ValuationModel.JPM, false, new Scalar(0), new Scalar(0)).getValueAsRandomVariable(0,
				model(new Scalar(0.02), new Scalar(0.03), recovery));
		final RandomVariable derivative = ((RandomVariableDifferentiable)value).getGradient().get(recovery.getID());
		assertNotNull(derivative);
		final double defaultAnnuity = 0.03*Math.exp(-0.05*START_TIME)*(-Math.expm1(-0.05))/0.05;
		assertEquals(-defaultAnnuity, derivative.get(0), 1E-13);
		assertEquals(0.0, derivative.get(1), 1E-13);
	}

	private static CDS cds(final ValuationModel mode, final boolean finer, final RandomVariable fee, final RandomVariable upfront) {
		return new CDS(SCHEDULE, "d", null, "s", "r", fee, new Scalar(0), upfront, TRADE, mode, DirtyCleanPrice.DIRTY, finer);
	}
	private static AnalyticModel model(final RandomVariable interest, final RandomVariable hazard, final RandomVariable recovery) {
		return new AnalyticModelFromCurvesAndVols(new Curve[] { rateCurve("d", interest), rateCurve("s", hazard), DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("r", new double[] { 0, 2 }, new RandomVariable[] { recovery, recovery }, InterpolationMethod.LINEAR, ExtrapolationMethod.CONSTANT, InterpolationEntity.VALUE) });
	}
	private static DiscountCurveInterpolation rateCurve(final String name, final RandomVariable rate) {
		final double[] times = { 0, 0.4, 0.7, 1.1 };
		final RandomVariable[] values = { new Scalar(1), rate.mult(-0.4).exp(), rate.mult(-0.7).exp(), rate.mult(-1.1).exp() };
		return DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors(name, times, values, InterpolationMethod.LINEAR, ExtrapolationMethod.CONSTANT, InterpolationEntity.LOG_OF_VALUE_PER_TIME);
	}
	private static net.finmath.marketdata.model.curves.DiscountCurveInterpolation primitiveRateCurve(final String name, final double rate) {
		return net.finmath.marketdata.model.curves.DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors(name, new double[] { 0, 1.1 }, new double[] { 1, Math.exp(-1.1*rate) });
	}
}
