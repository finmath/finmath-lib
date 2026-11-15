package net.finmath.marketdata.calibration;

import static org.junit.Assert.*;

import org.junit.Test;

import net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametric;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;

public class ParametricVolatilityAADTest {
	@Test
	public void integratedVarianceAndAllDerivativesIncludingZeroDecay() {
		final RandomVariableDifferentiableAADFactory factory=new RandomVariableDifferentiableAADFactory();
		for(final double c : new double[] {0,1E-6,.02,.5}) {
			final double[] p={.15,.04,c,.05};
			final RandomVariableDifferentiable[] active=new RandomVariableDifferentiable[4];
			for(int i=0;i<4;i++) { active[i]=factory.createRandomVariable(p[i]); }
			final CapletVolatilitiesParametric surface=new CapletVolatilitiesParametric("vol",null,active[0],active[1],active[2],active[3]);
			final RandomVariableDifferentiable value=(RandomVariableDifferentiable)surface.getValueAsRandomVariable(3,.02,QuotingConvention.VOLATILITYLOGNORMAL);
			assertEquals(integrate(p),value.doubleValue(),1E-11);
			for(int i=0;i<4;i++) {
				assertNotNull(value.getGradient().get(active[i].getID()));
				for(final double h : new double[] {1E-4,1E-5,1E-6}) {
					final double[] up=p.clone(),down=p.clone();up[i]+=h;down[i]-=h;
					assertEquals((integrate(up)-integrate(down))/(2*h),value.getGradient().get(active[i].getID()).doubleValue(),1E-7);
				}
			}
			final RandomVariableDifferentiable replacement=factory.createRandomVariable(.15);
			final RandomVariable[] modified=surface.getParameterAsRandomVariable();modified[0]=replacement;
			final RandomVariableDifferentiable cloned=(RandomVariableDifferentiable)surface.getCloneForParameter(modified).getValueAsRandomVariable(3,.02,QuotingConvention.VOLATILITYLOGNORMAL);
			assertNotNull(cloned.getGradient().get(replacement.getID()));
			assertFalse(cloned.getGradient().containsKey(active[0].getID()));
		}
	}

	@Test
	public void decayRegimesAreIndependentPerPath() {
		final RandomVariableDifferentiableAADFactory factory=new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable decay=factory.createRandomVariable(0,new double[] {0,.5});
		final RandomVariable value=new CapletVolatilitiesParametric("vol",null,factory.createRandomVariable(.15),factory.createRandomVariable(.04),decay,factory.createRandomVariable(.05)).getValueAsRandomVariable(3,.02,QuotingConvention.VOLATILITYLOGNORMAL);
		assertEquals(integrate(new double[] {.15,.04,0,.05}),value.get(0),1E-11);
		assertEquals(integrate(new double[] {.15,.04,.5,.05}),value.get(1),1E-11);
	}

	private static double integrate(final double[] p) {
		// Independent composite Simpson integration of the squared instantaneous function.
		final int n=2000;final double h=3.0/n;double sum=0;
		for(int i=0;i<=n;i++) { final double t=i*h,v=(p[0]+p[1]*t)*Math.exp(-p[2]*t)+p[3];sum+=(i==0||i==n ? 1 : i%2==0 ? 2 : 4)*v*v; }
		return Math.sqrt(sum*h/9);
	}
}
