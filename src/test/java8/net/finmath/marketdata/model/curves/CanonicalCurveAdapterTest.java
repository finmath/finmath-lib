package net.finmath.marketdata.model.curves;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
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
		assertEquals(Math.sqrt(.96),discount.getDiscountFactor(.5),1E-15);
		assertEquals(discount.getDiscountFactor(.5),discount.getDiscountFactorAsRandomVariable(.5).doubleValue(),0);
		assertFalse(discount.getDiscountFactorAsRandomVariable(.5) instanceof RandomVariableDifferentiable);
		final CurveInterpolation.Builder builder = new CurveInterpolation.Builder("c",null)
				.setInterpolationMethod(CurveInterpolation.InterpolationMethod.LINEAR)
				.setInterpolationEntity(CurveInterpolation.InterpolationEntity.VALUE)
				.addPoint(1,2.0,true).addPoint(2,4.0,true)
				.setExtrapolationMethod(CurveInterpolation.ExtrapolationMethod.LINEAR);
		final Curve curve = builder.build();
		assertEquals(3,curve.getValue(1.5),0);
		assertEquals(5,curve.getCloneForParameter(new double[] {4,6}).getValue(1.5),0);
		assertEquals(CurveInterpolation.Builder.class,CurveInterpolation.Builder.class.getMethod("addPoint",double.class,double.class,boolean.class).getReturnType());
	}

	@Test
	public void selectedAndScenarioValuesRequireRvAccessWithoutScalarization() throws Exception {
		final RandomVariableDifferentiable input = new RandomVariableDifferentiableAADFactory().createRandomVariable(.96);
		final DiscountCurveInterpolation curve = DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("d",new double[] {0,1},new RandomVariable[] {new Scalar(1),input});
		final RandomVariableDifferentiable result = (RandomVariableDifferentiable)curve.getDiscountFactorAsRandomVariable(.5);
		final RandomVariable derivative = result.getGradient().get(input.getID());
		assertNotNull(derivative);
		assertEquals(.5/Math.sqrt(.96),derivative.doubleValue(),1E-15);
		assertThrows(IllegalArgumentException.class,() -> curve.getDiscountFactor(.5));
		assertThrows(IllegalArgumentException.class,curve::getParameter);
		assertNotNull(((RandomVariableDifferentiable)curve.getParameterAsRandomVariable()[0]).getGradient().get(input.getID()));
		final RandomVariableDifferentiable replacement = new RandomVariableDifferentiableAADFactory().createRandomVariable(.96);
		final RandomVariableDifferentiable cloned = (RandomVariableDifferentiable)curve.getCloneForParameter(new RandomVariable[] {replacement}).getParameterAsRandomVariable()[0];
		assertNotNull(cloned.getGradient().get(replacement.getID()));
		assertFalse(cloned.getGradient().containsKey(input.getID()));
		final ForwardCurve forward = ForwardCurveInterpolation.createForwardCurveFromForwards("f",new double[] {0,1},
				new RandomVariable[] {new RandomVariableFromDoubleArray(0,new double[] {.02,.03}),new RandomVariableFromDoubleArray(0,new double[] {.03,.04})},.5);
		assertThrows(IllegalArgumentException.class,() -> forward.getForward(null,.5));
		assertEquals(.025,forward.getForwardAsRandomVariable(null,.5).get(0),1E-15);
		assertEquals(.035,forward.getForwardAsRandomVariable(null,.5).get(1),1E-15);
	}

	@Test
	public void existingPrimitiveSubclassHasExplicitPassiveFallback() throws Exception {
		final Curve legacy = new LegacyCurve(.03);
		assertEquals(.06,legacy.getValue(2),0);
		assertEquals(.06,legacy.getValueAsRandomVariable(2).doubleValue(),0);
		assertEquals(.08,legacy.getCloneForParameter(new RandomVariable[] {new Scalar(.04)}).getValueAsRandomVariable(2).doubleValue(),0);
		assertThrows(IllegalArgumentException.class,() -> legacy.getCloneForParameter(new RandomVariable[] {new RandomVariableDifferentiableAADFactory().createRandomVariable(.04)}));
		final RandomVariable active = new RandomVariableDifferentiableAADFactory().createRandomVariable(.96);
		final Curve activeNonParameter = new CurveInterpolation.Builder("active",null).addPoint(1,active,false).build();
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols().addCurve("active",activeNonParameter);
		assertThrows(IllegalArgumentException.class,() -> legacy.getValueAsRandomVariable(model,2));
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
		assertEquals(1,scenarioCurve.getValueAsRandomVariable(0).get(0),0);
		assertEquals(1,scenarioCurve.getValueAsRandomVariable(0).get(1),0);
		assertEquals(Math.sqrt(.96),scenarioCurve.getValueAsRandomVariable(.5).get(0),1E-15);
		assertEquals(Math.sqrt(.92),scenarioCurve.getValueAsRandomVariable(.5).get(1),1E-15);
		normalized.addPoint(0,1.0,false).addPoint(1,.96,true);
		assertEquals(1,normalized.build().getValue(0),0);
		final Curve curve = new CurveInterpolation.Builder("c",null)
				.setInterpolationEntity(CurveInterpolation.InterpolationEntity.VALUE).addPoint(1,original,true).build();
		assertSame(original,curve.getValueAsRandomVariable(1)); // Fill its cache.
		assertThrows(IllegalArgumentException.class,() -> curve.getCloneBuilder().addPoint(1,replacement,true));
		assertThrows(IllegalArgumentException.class,() -> curve.getCloneBuilder().addPoint(1,new RandomVariableFromDoubleArray(0,new double[] {.96,.96}),true));
		// Repeated passive guesses are intentionally ignored by legacy curve calibration setup.
		assertSame(original,curve.getCloneBuilder().addPoint(1,999.0,true).build().getValueAsRandomVariable(1));
		final RandomVariableDifferentiable cloned = (RandomVariableDifferentiable)curve.getCloneForParameter(new RandomVariable[] {replacement}).getValueAsRandomVariable(1);
		assertNotNull(cloned.getGradient().get(replacement.getID()));
		assertFalse(cloned.getGradient().containsKey(original.getID()));
	}

	@Test
	public void discountFactorForwardFactoryUsesAccrualRatiosWithCorrectPartials() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable first = factory.createRandomVariable(.98), second = factory.createRandomVariable(.955);
		final ForwardCurve initial = ForwardCurveInterpolation.createForwardCurveFromDiscountFactors("initial",new double[] {0,.5},new RandomVariable[] {new Scalar(1),first},.5);
		assertEquals((1/.98-1)/.5,initial.getForwardAsRandomVariable(null,0).doubleValue(),1E-15);
		final ForwardCurve curve = ForwardCurveInterpolation.createForwardCurveFromDiscountFactors("f",new double[] {.5,1},new RandomVariable[] {first,second},.5);
		final RandomVariableDifferentiable gap = (RandomVariableDifferentiable)curve.getForwardAsRandomVariable(null,0);
		final RandomVariableDifferentiable interval = (RandomVariableDifferentiable)curve.getForwardAsRandomVariable(null,.5);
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
			assertEquals((up.getForward(null,0)-down.getForward(null,0))/(2*step),gap.getGradient().get(first.getID()).doubleValue(),3E-8);
			assertEquals((up.getForward(null,.5)-down.getForward(null,.5))/(2*step),interval.getGradient().get(first.getID()).doubleValue(),1E-9);
		}
	}

	private static final class LegacyCurve extends AbstractCurve {
		private static final long serialVersionUID = 1L;
		private final double rate;
		private LegacyCurve(final double rate) { super("legacy",null); this.rate=rate; }
		@Override public double getValue(final AnalyticModel model, final double time) { return rate*time; }
		@Override public double[] getParameter() { return new double[] {rate}; }
		@Override public Curve getCloneForParameter(final double[] parameters) { return new LegacyCurve(parameters[0]); }
		@Override public void setParameter(final double[] parameters) { throw new UnsupportedOperationException(); }
		@Override public CurveBuilder getCloneBuilder() { throw new UnsupportedOperationException(); }
	}
}
