package net.finmath.marketdata.model.volatilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.RandomVariableFromFloatArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.time.TimeDiscretizationFromArray;

/** The integrated norm is nonsmooth at zero; its selected local subgradient is zero. */
public class ParametricZeroVolatilityAADTest {
	@Test
	public void deterministicZeroShapeHasFiniteZeroSubgradient() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		for(final double decay : new double[] {0,.3}) {
			final RandomVariable[] parameters = {factory.createRandomVariable(0),factory.createRandomVariable(0),factory.createRandomVariable(decay),factory.createRandomVariable(0)};
			for(final AbstractVolatilitySurface surface : surfaces(parameters)) {
				final RandomVariableDifferentiable value = (RandomVariableDifferentiable)surface.getValueAsRandomVariable(2,.03,QuotingConvention.VOLATILITYLOGNORMAL);
				assertEquals(0,value.doubleValue(),0);
				final Map<Long,RandomVariable> gradient = value.getGradient();
				for(final RandomVariable parameter : parameters) {
					final RandomVariable derivative = gradient.get(((RandomVariableDifferentiable)parameter).getID());
					assertNotNull(derivative,"Selected parameter must remain connected on the zero-shape branch.");
					assertEquals(0,derivative.doubleValue(),0,"Documented zero subgradient must be finite.");
				}
			}
		}
	}

	@Test
	public void zeroAndPositiveScenarioPathsHaveIndependentDerivativeConventions() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariable[] parameters = {factory.createRandomVariable(0,new double[] {0,.2}),factory.createRandomVariable(0,new double[] {0,0}),factory.createRandomVariable(0,new double[] {.3,0}),factory.createRandomVariable(0,new double[] {0,0})};
		final AbstractVolatilitySurface[] surfaces = surfaces(parameters);
		for(int implementation=0; implementation<surfaces.length; implementation++) {
			final RandomVariableDifferentiable value = (RandomVariableDifferentiable)surfaces[implementation].getValueAsRandomVariable(2,.03,QuotingConvention.VOLATILITYLOGNORMAL);
			assertEquals(0,value.get(0),0);
			assertEquals(.2,value.get(1),2E-15);
			// Continuous mean remaining time is T/2=1. Discrete evaluation uses
			// T,T-dt,...,dt: mean remaining time=(2+.25)/2=1.125.
			final double meanTime = implementation == 0 ? 1 : 1.125;
			final double[] positivePartials = {1,meanTime,-.2*meanTime,1};
			for(int i=0; i<4; i++) {
				final RandomVariable derivative = value.getGradient().get(((RandomVariableDifferentiable)parameters[i]).getID());
				assertNotNull(derivative,"Selected scenario coefficient derivative absent.");
				assertEquals(0,derivative.get(0),0);
				assertEquals(positivePartials[i],derivative.get(1),3E-14);
			}
		}
	}

	@Test
	public void varianceDomainAndPassiveBackendAreExplicit() {
		for(final double invalid : new double[] {-1E-16,Double.NaN,Double.POSITIVE_INFINITY}) {
			assertThrows(IllegalArgumentException.class, () -> CapletVolatilitiesParametric.sqrtIntegratedVariance(new RandomVariableFromDoubleArray(invalid)));
			assertThrows(IllegalArgumentException.class, () -> CapletVolatilitiesParametric.sqrtIntegratedVariance(new RandomVariableFromDoubleArray(0,new double[] {0,invalid})));
		}
		final RandomVariable floatResult = CapletVolatilitiesParametric.sqrtIntegratedVariance(new RandomVariableFromFloatArray(0,new double[] {0,.04}));
		assertTrue(floatResult instanceof RandomVariableFromFloatArray);
		assertTrue(!(floatResult instanceof RandomVariableDifferentiable));
		assertEquals(0,floatResult.get(0),0);
		assertEquals(.2,floatResult.get(1),2E-8);

	}

	private static AbstractVolatilitySurface[] surfaces(final RandomVariable[] p) {
		return new AbstractVolatilitySurface[] {
				new CapletVolatilitiesParametric("analytic",null,p[0],p[1],p[2],p[3]),
				new CapletVolatilitiesParametricFourParameterPicewiseConstant("discrete",null,p[0],p[1],p[2],p[3],new TimeDiscretizationFromArray(0,8,.25))
		};
	}
}
