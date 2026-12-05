package net.finmath.marketdata.model.curves;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/** Adapter compatibility around one RV implementation; analytic references are explicit. */
public class CanonicalCurveAdapterTest {
	@Test
	public void primitiveConstructionAndBuilderSignaturesUsePassiveRvCore() throws Exception {
		final DiscountCurve discount = DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("d",new double[] {0,1},new double[] {1,.96});
		assertEquals(Math.sqrt(.96),discount.getDiscountFactorAsDouble(.5),1E-15);
		assertEquals(discount.getDiscountFactorAsDouble(.5),discount.getDiscountFactor(.5).doubleValue(),0);
		assertFalse(discount.getDiscountFactor(.5) instanceof RandomVariableDifferentiable);
		final CurveInterpolation.Builder builder = new CurveInterpolation.Builder("c",null)
				.setInterpolationMethod(CurveInterpolation.InterpolationMethod.LINEAR)
				.setInterpolationEntity(CurveInterpolation.InterpolationEntity.VALUE)
				.addPoint(1,2.0,true).addPoint(2,4.0,true)
				.setExtrapolationMethod(CurveInterpolation.ExtrapolationMethod.LINEAR);
		final Curve curve = builder.build();
		assertEquals(3,curve.getValueAsDouble(1.5),0);
		assertEquals(5,curve.getCloneForParameter(new double[] {4,6}).getValueAsDouble(1.5),0);
		assertEquals(CurveInterpolation.Builder.class,CurveInterpolation.Builder.class.getMethod("addPoint",double.class,double.class,boolean.class).getReturnType());
	}

	@Test
	public void selectedAndScenarioValuesRequireRvAccessWithoutScalarization() throws Exception {
		final RandomVariableDifferentiable input = new RandomVariableDifferentiableAADFactory().createRandomVariable(.96);
		final DiscountCurveInterpolation curve = DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("d",new double[] {0,1},new RandomVariable[] {new Scalar(1),input});
		final RandomVariableDifferentiable result = (RandomVariableDifferentiable)curve.getDiscountFactor(.5);
		final RandomVariable derivative = result.getGradient().get(input.getID());
		assertNotNull(derivative);
		assertEquals(.5/Math.sqrt(.96),derivative.doubleValue(),1E-15);
		assertThrows(IllegalArgumentException.class,() -> curve.getDiscountFactorAsDouble(.5));
		assertThrows(IllegalArgumentException.class,curve::getParameterAsDouble);
		assertNotNull(((RandomVariableDifferentiable)curve.getParameter()[0]).getGradient().get(input.getID()));
		final RandomVariableDifferentiable replacement = new RandomVariableDifferentiableAADFactory().createRandomVariable(.96);
		final RandomVariableDifferentiable cloned = (RandomVariableDifferentiable)curve.getCloneForParameter(new RandomVariable[] {replacement}).getParameter()[0];
		assertNotNull(cloned.getGradient().get(replacement.getID()));
		assertFalse(cloned.getGradient().containsKey(input.getID()));
		final ForwardCurve forward = ForwardCurveInterpolation.createForwardCurveFromForwards("f",new double[] {0,1},
				new RandomVariable[] {new RandomVariableFromDoubleArray(0,new double[] {.02,.03}),new RandomVariableFromDoubleArray(0,new double[] {.03,.04})},.5);
		assertThrows(IllegalArgumentException.class,() -> forward.getForwardAsDouble(null,.5));
		assertEquals(.025,forward.getForward(null,.5).get(0),1E-15);
		assertEquals(.035,forward.getForward(null,.5).get(1),1E-15);
	}

	@Test
	public void customRvCurvePreservesActiveParameterClones() throws Exception {
		final Curve curve = new LinearCurve(new Scalar(.03));
		assertEquals(.06, curve.getValueAsDouble(2), 0);
		final RandomVariableDifferentiable leaf = new RandomVariableDifferentiableAADFactory().createRandomVariable(.04);
		final Curve clone = curve.getCloneForParameter(new RandomVariable[] {leaf});
		assertSame(leaf, clone.getParameter()[0]);
		final RandomVariableDifferentiable value = (RandomVariableDifferentiable)clone.getValue(2);
		assertEquals(2, value.getGradient().get(leaf.getID()).doubleValue(), 0);
		assertThrows(IllegalArgumentException.class, () -> clone.getValueAsDouble(2));
	}

	@Test
	public void selectedNormalizationAndDuplicateKnotsFailInsteadOfDroppingDependencies() throws Exception {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable one = factory.createRandomVariable(1), original = factory.createRandomVariable(.96), replacement = factory.createRandomVariable(.96);
		final CurveInterpolation.Builder normalized = new CurveInterpolation.Builder("d",null)
				.setInterpolationEntity(CurveInterpolation.InterpolationEntity.LOG_OF_VALUE_PER_TIME);
		assertThrows(IllegalArgumentException.class,() -> normalized.addPoint(0,one,false));
		normalized.addPoint(0,new RandomVariableFromDoubleArray(0,new double[] {1,1}),false);
		assertThrows(IllegalArgumentException.class,() -> normalized.addPoint(0,new RandomVariableFromDoubleArray(0,new double[] {1,.99}),false));
		assertThrows(IllegalArgumentException.class,() -> normalized.addPoint(0,factory.createRandomVariable(0,new double[] {1,1}),false));
		final Curve scenarioCurve = new CurveInterpolation.Builder("scenario",null)
				.setInterpolationEntity(CurveInterpolation.InterpolationEntity.LOG_OF_VALUE_PER_TIME)
				.addPoint(0,new RandomVariableFromDoubleArray(0,new double[] {1,1}),false)
				.addPoint(1,new RandomVariableFromDoubleArray(0,new double[] {.96,.92}),true).build();
		assertEquals(1,scenarioCurve.getValue(0).get(0),0);
		assertEquals(1,scenarioCurve.getValue(0).get(1),0);
		assertEquals(Math.sqrt(.96),scenarioCurve.getValue(.5).get(0),1E-15);
		assertEquals(Math.sqrt(.92),scenarioCurve.getValue(.5).get(1),1E-15);
		normalized.addPoint(0,1.0,false).addPoint(1,.96,true);
		assertEquals(1,normalized.build().getValueAsDouble(0),0);
		final Curve curve = new CurveInterpolation.Builder("c",null)
				.setInterpolationEntity(CurveInterpolation.InterpolationEntity.VALUE).addPoint(1,original,true).build();
		assertSame(original,curve.getValue(1)); // Fill its cache.
		assertThrows(IllegalArgumentException.class,() -> curve.getCloneBuilder().addPoint(1,replacement,true));
		assertThrows(IllegalArgumentException.class,() -> curve.getCloneBuilder().addPoint(1,new RandomVariableFromDoubleArray(0,new double[] {.96,.96}),true));
		// Repeated passive guesses are intentionally ignored by legacy curve calibration setup.
		assertSame(original,curve.getCloneBuilder().addPoint(1,999.0,true).build().getValue(1));
		final RandomVariableDifferentiable cloned = (RandomVariableDifferentiable)curve.getCloneForParameter(new RandomVariable[] {replacement}).getValue(1);
		assertNotNull(cloned.getGradient().get(replacement.getID()));
		assertFalse(cloned.getGradient().containsKey(original.getID()));
	}

	@Test
	public void discountFactorForwardFactoryUsesAccrualRatiosWithCorrectPartials() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable first = factory.createRandomVariable(.98), second = factory.createRandomVariable(.955);
		final ForwardCurve initial = ForwardCurveInterpolation.createForwardCurveFromDiscountFactors("initial",new double[] {0,.5},new RandomVariable[] {new Scalar(1),first},.5);
		assertEquals((1/.98-1)/.5,initial.getForward(null,0).doubleValue(),1E-15);
		final ForwardCurve curve = ForwardCurveInterpolation.createForwardCurveFromDiscountFactors("f",new double[] {.5,1},new RandomVariable[] {first,second},.5);
		final RandomVariableDifferentiable gap = (RandomVariableDifferentiable)curve.getForward(null,0);
		final RandomVariableDifferentiable interval = (RandomVariableDifferentiable)curve.getForward(null,.5);
		assertEquals((1/.98-1)/.5,gap.doubleValue(),1E-15);
		assertEquals((.98/.955-1)/.5,interval.doubleValue(),1E-15);
		assertNotNull(gap.getGradient().get(first.getID()));
		assertNotNull(interval.getGradient().get(first.getID()));
		assertNotNull(interval.getGradient().get(second.getID()));
		assertEquals(-1/(.5*.98*.98),gap.getGradient().get(first.getID()).doubleValue(),1E-14);
		assertEquals(1/(.5*.955),interval.getGradient().get(first.getID()).doubleValue(),1E-14);
		assertEquals(-.98/(.5*.955*.955),interval.getGradient().get(second.getID()).doubleValue(),1E-14);
		for(final double step : new double[] {1E-4,1E-5,1E-6}) {
			final ForwardCurve up = ForwardCurveInterpolation.createForwardCurveFromDiscountFactors("f",new double[] {.5,1},new double[] {.98+step,.955},.5);
			final ForwardCurve down = ForwardCurveInterpolation.createForwardCurveFromDiscountFactors("f",new double[] {.5,1},new double[] {.98-step,.955},.5);
			assertEquals((up.getForwardAsDouble(null,0)-down.getForwardAsDouble(null,0))/(2*step),gap.getGradient().get(first.getID()).doubleValue(),3E-8);
			assertEquals((up.getForwardAsDouble(null,.5)-down.getForwardAsDouble(null,.5))/(2*step),interval.getGradient().get(first.getID()).doubleValue(),1E-9);
		}
	}

	private static final class LinearCurve extends AbstractCurve {
		private static final long serialVersionUID = 1L;
		private final RandomVariable rate;
		private LinearCurve(final RandomVariable rate) { super("linear",null); this.rate=rate; }
		@Override public RandomVariable getValue(final AnalyticModel model, final double time) { return rate.mult(time); }
		@Override public RandomVariable[] getParameter() { return new RandomVariable[] {rate}; }
		@Override public Curve getCloneForParameter(final RandomVariable[] parameters) { return new LinearCurve(parameters[0]); }
		@Override public void setParameter(final double[] parameters) { throw new UnsupportedOperationException(); }
		@Override public CurveBuilder getCloneBuilder() { throw new UnsupportedOperationException(); }
	}
}
