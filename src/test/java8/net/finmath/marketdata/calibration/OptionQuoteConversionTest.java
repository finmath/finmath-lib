package net.finmath.marketdata.calibration;

import static org.junit.Assert.*;

import org.junit.Test;

import net.finmath.functions.AnalyticFormulas;
import net.finmath.marketdata.model.volatilities.OptionQuoteConversion;
import net.finmath.marketdata.model.volatilities.PiecewiseConstantVolatility;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.RandomVariableFromFloatArray;
import net.finmath.montecarlo.RandomVariableFromArrayFactory;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.TimeDiscretizationFromArray;

public class OptionQuoteConversionTest {
	@Test
	public void scalarObservationsPreserveSelectedFloatQuoteBackend() {
		final RandomVariable volatility=new RandomVariableFromFloatArray(0,new double[] {.2,.3});
		final RandomVariable price=OptionQuoteConversion.price(new Scalar(100),volatility,2,new Scalar(95),new Scalar(.95),true);
		assertTrue(price instanceof RandomVariableFromFloatArray);
		for(int path=0;path<2;path++) {
			assertEquals(AnalyticFormulas.blackScholesGeneralizedOptionValue(100,volatility.get(path),2,95,.95),price.get(path),2E-6);
		}
		final RandomVariable inverse=OptionQuoteConversion.impliedVolatility(new Scalar(100),price,2,new Scalar(95),new Scalar(.95),true);
		assertTrue(inverse instanceof RandomVariableFromFloatArray);
		for(int path=0;path<2;path++) { assertEquals(volatility.get(path),inverse.get(path),1E-6); }
		final RandomVariableDifferentiableAADFactory factory=new RandomVariableDifferentiableAADFactory(new RandomVariableFromArrayFactory(false));
		final RandomVariableDifferentiable active=factory.createRandomVariable(0,new double[] {.2,.3});
		final RandomVariableDifferentiable connected=(RandomVariableDifferentiable)OptionQuoteConversion.price(new Scalar(100),active,2,new Scalar(95),new Scalar(.95),true);
		assertTrue(connected.getValues() instanceof RandomVariableFromFloatArray);
		assertNotNull(connected.getGradient().get(active.getID()));
		assertTrue(connected.getGradient().get(active.getID()).getMin()>0);
	}

	@Test
	public void pricesAndImplicitDerivativesAgainstIndependentBumps() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		for(final boolean black : new boolean[] {true,false}) {
			final double[] inputs = {.035,black ? .3 : .01,.03,.97};
			final RandomVariableDifferentiable[] active = new RandomVariableDifferentiable[4];
			for(int i=0;i<4;i++) { active[i]=factory.createRandomVariable(inputs[i]); }
			final RandomVariableDifferentiable price=(RandomVariableDifferentiable) OptionQuoteConversion.price(active[0],active[1],2,active[2],active[3],black);
			assertEquals(primitive(inputs,black,false),price.doubleValue(),1E-14);
			for(int i=0;i<4;i++) {
				assertNotNull(price.getGradient().get(active[i].getID()));
				for(final double h : new double[] {1E-5,1E-6,1E-7}) {
					final double[] up=inputs.clone(), down=inputs.clone(); up[i]+=h;down[i]-=h;
					assertEquals((primitive(up,black,false)-primitive(down,black,false))/(2*h),price.getGradient().get(active[i].getID()).doubleValue(),1E-6);
				}
			}
			inputs[1]=price.doubleValue(); active[1]=factory.createRandomVariable(inputs[1]);
			final RandomVariableDifferentiable sigma=(RandomVariableDifferentiable)OptionQuoteConversion.impliedVolatility(active[0],active[1],2,active[2],active[3],black);
			assertEquals(black ? .3 : .01,sigma.doubleValue(),1E-12);
			for(int i=0;i<4;i++) {
				assertNotNull(sigma.getGradient().get(active[i].getID()));
				for(final double h : new double[] {1E-6,1E-7,1E-8}) {
					final double[] up=inputs.clone(), down=inputs.clone(); up[i]+=h;down[i]-=h;
					assertEquals((primitive(up,black,true)-primitive(down,black,true))/(2*h),sigma.getGradient().get(active[i].getID()).doubleValue(),1E-5);
				}
			}
		}
	}

	@Test
	public void pathsRoundTripAndBoundaryConventions() {
		final RandomVariableDifferentiableAADFactory factory=new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable forward=factory.createRandomVariable(0,new double[] {.02,.04});
		final RandomVariableDifferentiable sigma=factory.createRandomVariable(.2);
		final RandomVariable strike=new RandomVariableFromDoubleArray(.03), unit=new RandomVariableFromDoubleArray(.95);
		final RandomVariable price=OptionQuoteConversion.price(forward,sigma,1,strike,unit,true);
		for(int i=0;i<2;i++) { assertEquals(AnalyticFormulas.blackScholesGeneralizedOptionValue(forward.get(i),.2,1,.03,.95),price.get(i),1E-14); }
		final RandomVariableDifferentiable recovered=(RandomVariableDifferentiable)OptionQuoteConversion.impliedVolatility(forward,price,1,strike,unit,true);
		for(int i=0;i<2;i++) {
			assertEquals(.2,recovered.get(i),1E-12);
			assertEquals(1,recovered.getGradient().get(sigma.getID()).get(i),1E-10);
			assertEquals(0,recovered.getGradient().get(forward.getID()).get(i),1E-10);
		}
		final RandomVariableDifferentiable f=factory.createRandomVariable(.03);
		final RandomVariableDifferentiable intrinsic=(RandomVariableDifferentiable)OptionQuoteConversion.price(f,new RandomVariableFromDoubleArray(0),1,strike,unit,true);
		assertEquals(.95/2,intrinsic.getGradient().get(f.getID()).doubleValue(),0);
		assertThrows(IllegalArgumentException.class,()->OptionQuoteConversion.impliedVolatility(f,new RandomVariableFromDoubleArray(0),1,strike,unit,true));
	}

	@Test
	public void localVolatilityKnotUsesRightIntervalAndPreservesLeaves() {
		final RandomVariableDifferentiableAADFactory factory=new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable a=factory.createRandomVariable(.2), b=factory.createRandomVariable(.3);
		final PiecewiseConstantVolatility volatility=new PiecewiseConstantVolatility(new TimeDiscretizationFromArray(0,1.0),new RandomVariable[] {a,b});
		assertSame(a,volatility.getValueAsRandomVariable(.999,0));
		assertSame(b,volatility.getValueAsRandomVariable(1,new RandomVariableFromDoubleArray(1)));
		assertSame(b,volatility.getCloneForModifiedTimeDiscretization(new TimeDiscretizationFromArray(0,2.0)).getValueAsRandomVariable(2,0));
	}

	@Test
	public void finiteExtremeInputsUseStableLogRatioOrExplicitFailure() {
		final RandomVariableDifferentiableAADFactory factory=new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable forward=factory.createRandomVariable(1E-200);
		final RandomVariableDifferentiable price=(RandomVariableDifferentiable)OptionQuoteConversion.price(forward,
				new RandomVariableFromDoubleArray(100),1,new RandomVariableFromDoubleArray(1E200),new RandomVariableFromDoubleArray(1),true);
		assertEquals(1E-200,price.doubleValue(),1E-214);
		assertEquals(1,price.getGradient().get(forward.getID()).doubleValue(),1E-14);
		assertThrows(IllegalArgumentException.class,()->OptionQuoteConversion.price(new RandomVariableFromDoubleArray(1E308),
				new RandomVariableFromDoubleArray(1),1,new RandomVariableFromDoubleArray(-1E308),new RandomVariableFromDoubleArray(1),false));
	}

	private static double primitive(final double[] x,final boolean black,final boolean inverse) {
		if(inverse) { return black ? AnalyticFormulas.blackScholesOptionImpliedVolatility(x[0],2,x[2],x[3],x[1]) : AnalyticFormulas.bachelierOptionImpliedVolatility(x[0],2,x[2],x[3],x[1]); }
		return black ? AnalyticFormulas.blackScholesGeneralizedOptionValue(x[0],x[1],2,x[2],x[3]) : AnalyticFormulas.bachelierOptionValue(x[0],x[1],2,x[2],x[3]);
	}
}
