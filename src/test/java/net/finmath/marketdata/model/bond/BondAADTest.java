package net.finmath.marketdata.model.bond;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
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
import net.finmath.time.RegularSchedule;
import net.finmath.time.Schedule;
import net.finmath.time.TimeDiscretizationFromArray;

/** Bond value parity, independent recovery risk and explicit inverse derivative tests. */
public class BondAADTest {
	private static final Schedule SCHEDULE = new RegularSchedule(new TimeDiscretizationFromArray(0.0, 1.0));

	@Test
	public void fixedCouponCreditBondPartialsAndValueParity() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable c = factory.createRandomVariable(0.05), r = factory.createRandomVariable(0.4), d = factory.createRandomVariable(0.95), s = factory.createRandomVariable(0.9), b = factory.createRandomVariable(0.98);
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols(new Curve[] { curve("d", d), curve("s", s), curve("b", b) });
		final Bond bond = new Bond(SCHEDULE, "d", null, "s", "b", c, new Scalar(0), r);
		final RandomVariable value = bond.getValueAsRandomVariable(0.0, model);
		final double expected = 0.95*0.98*(1.05*0.9+0.4*0.1);
		assertEquals(expected, value.doubleValue(), 1E-14);
		derivative(value, c, 0.95*0.98*0.9);
		derivative(value, r, 0.95*0.98*0.1);
		derivative(value, s, 0.95*0.98*(1.05-0.4));
		derivative(value, d, 0.98*(1.05*0.9+0.4*0.1));
		derivative(value, b, 0.95*(1.05*0.9+0.4*0.1));
		final net.finmath.marketdata.model.AnalyticModel primitiveModel = new net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols(new net.finmath.marketdata.model.curves.Curve[] {
				primitiveCurve("d", 0.95), primitiveCurve("s", 0.9), primitiveCurve("b", 0.98) });
		assertEquals(new net.finmath.marketdata.model.bond.Bond(SCHEDULE, "d", "s", "b", 0.05, 0.4).getValue(0.0, primitiveModel), value.doubleValue(), 1E-14);
	}

	@Test
	public void recoveryAtZeroKeepsItsLocalDerivative() {
		final RandomVariableDifferentiable recovery = new RandomVariableDifferentiableAADFactory().createRandomVariable(0.0);
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols(new Curve[] { curve("d", new Scalar(0.95)), curve("s", new Scalar(0.9)) });
		final Bond bond = new Bond(SCHEDULE, "d", null, "s", null, new Scalar(0), new Scalar(0), recovery);
		derivative(bond.getValueAsRandomVariable(0.0, model), recovery, 0.095);
	}

	@Test
	public void spreadAndYieldImplicitDerivativesIncludePriceCouponAndReferenceCurve() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable price = factory.createRandomVariable(0.97), coupon = factory.createRandomVariable(0.05), discount = factory.createRandomVariable(0.95);
		final Bond bond = new Bond(SCHEDULE, "d", coupon);
		final Curve reference = curve("d", discount);
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols(new Curve[] { reference });
		final RandomVariable spread = bond.getSpreadAsRandomVariable(price, reference, model);
		assertEquals(Math.log(0.95*1.05/0.97), spread.doubleValue(), 1E-12);
		derivative(spread, price, -1/0.97);
		derivative(spread, coupon, 1/1.05);
		derivative(spread, discount, 1/0.95);
		final RandomVariable yield = bond.getYieldAsRandomVariable(price, model);
		assertEquals(Math.log(1.05/0.97), yield.doubleValue(), 1E-12);
		derivative(yield, price, -1/0.97);
		derivative(yield, coupon, 1/1.05);
		for(final double bump : new double[] { 1E-4, 1E-5, 1E-6 }) {
			final double fd = (bond.getYieldAsRandomVariable(0.97+bump, model).doubleValue()-bond.getYieldAsRandomVariable(0.97-bump, model).doubleValue())/(2*bump);
			assertEquals(-1/0.97, fd, 2E-8);
		}
	}

	@Test
	public void inverseDiagnosticsAndScenarioPricing() {
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols(new Curve[] { curve("d", new RandomVariableFromDoubleArray(0, new double[] { 0.95, 0.9 })) });
		final Bond bond = new Bond(SCHEDULE, "d", 0.05);
		assertEquals(1.05*0.95, bond.getValueAsRandomVariable(0, model).get(0), 1E-14);
		assertEquals(1.05*0.9, bond.getValueAsRandomVariable(0, model).get(1), 1E-14);
		assertThrows(IllegalArgumentException.class, () -> bond.getSpreadAsRandomVariable(1.0, model.getCurve("d"), model));
		assertThrows(IllegalArgumentException.class, () -> bond.getYieldAsRandomVariable(-1.0, model));
		assertThrows(IllegalArgumentException.class, () -> new Bond(SCHEDULE, "d", -1).getYieldAsRandomVariable(0, model));
	}

	@Test
	public void allBondCurveRepresentationsAndCloneDependencies() throws CloneNotSupportedException {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		for(final BondCurve.Type type : BondCurve.Type.values()) {
			final RandomVariableDifferentiable reference = factory.createRandomVariable(0.02), spread = factory.createRandomVariable(0.03);
			final BondCurve curve = new BondCurve("bond", LocalDate.of(2026, 1, 1), curve("reference", reference), curve("spread", spread), type);
			final boolean referenceIsRate = type == BondCurve.Type.ZERORATE_DISCOUNTFACTOR || type == BondCurve.Type.ZERORATE_ZERORATE;
			final boolean spreadIsRate = type == BondCurve.Type.DISCOUNTFACTOR_ZERORATE || type == BondCurve.Type.ZERORATE_ZERORATE;
			final double expected = (referenceIsRate ? Math.exp(-0.02) : 0.02)*(spreadIsRate ? Math.exp(-0.03) : 0.03);
			assertEquals(expected, curve.getValueAsRandomVariable(1.0).doubleValue(), 1E-14);
			derivative(curve.getValueAsRandomVariable(1.0), reference, referenceIsRate ? -expected : expected/0.02);
			derivative(curve.getValueAsRandomVariable(1.0), spread, spreadIsRate ? -expected : expected/0.03);
			assertEquals("bond", curve.getName());
			assertEquals(LocalDate.of(2026, 1, 1), curve.getReferenceDate());
			final RandomVariableDifferentiable replacement = factory.createRandomVariable(0.02);
			final BondCurve clone = curve.getCloneForParameter(new RandomVariable[] { replacement, spread });
			derivative(clone.getValueAsRandomVariable(1), replacement, referenceIsRate ? -expected : expected/0.02);
			assertFalse(((RandomVariableDifferentiable)clone.getValueAsRandomVariable(1)).getGradient().containsKey(reference.getID()));
		}
	}

	private static DiscountCurveInterpolation curve(final String name, final RandomVariable value) {
		return DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors(name, new double[] { 0.0, 1.0 }, new RandomVariable[] { new Scalar(1), value }, new boolean[] { false, true }, InterpolationMethod.LINEAR, ExtrapolationMethod.CONSTANT, InterpolationEntity.VALUE);
	}
	private static net.finmath.marketdata.model.curves.DiscountCurveInterpolation primitiveCurve(final String name, final double value) {
		return net.finmath.marketdata.model.curves.DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors(name, new double[] { 0.0, 1.0 }, new double[] { 1.0, value });
	}
	private static void derivative(final RandomVariable value, final RandomVariableDifferentiable input, final double expected) {
		final Map<Long, RandomVariable> gradient = ((RandomVariableDifferentiable)value).getGradient();
		assertNotNull(gradient.get(input.getID()));
		assertEquals(expected, gradient.get(input.getID()).doubleValue(), 2E-12);
	}
}
