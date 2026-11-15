package net.finmath.marketdata.model.volatilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;

import org.apache.commons.math3.analysis.interpolation.SplineInterpolator;
import org.junit.jupiter.api.Test;

import net.finmath.functions.AnalyticFormulas;
import net.finmath.functions.NormalDistribution;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.marketdata.model.curves.ForwardCurveInterpolation;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;

/** Stored caplet strike risk includes spline geometry and direct price conversion. */
public class CapletStoredStrikeAADTest {
	private static final double[] STRIKES = {.01,.03,.06};
	private static final double[] QUOTES = {.3,.25,.28};
	private static final ForwardCurve FORWARD = ForwardCurveInterpolation.createForwardCurveFromForwards("f",new double[] {0,5},passive(new double[] {.04,.04}),.5);
	private static final DiscountCurve DISCOUNT = DiscountCurveInterpolation.createDiscountCurveFromZeroRates("d",new double[] {1,5},passive(new double[] {.02,.02}));

	@Test
	public void movingNodePriceRiskMatchesIndependentSplineAndBlack() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariable[] nodes = new RandomVariable[3];
		for(int i=0; i<3; i++) { nodes[i] = factory.createRandomVariable(STRIKES[i]); }
		// Deliberately unsorted, to exercise snapshot-key sorting without replacing RV identities.
		final RandomVariable[] unsorted = {nodes[2],nodes[0],nodes[1]};
		final CapletVolatilities surface = new CapletVolatilities("v",null,FORWARD,new double[] {2,2,2},unsorted,passive(new double[] {.28,.3,.25}),QuotingConvention.VOLATILITYLOGNORMAL,DISCOUNT);
		final RandomVariableDifferentiable value = (RandomVariableDifferentiable)surface.getValueAsRandomVariable(null,2,new RandomVariableFromDoubleArray(.035),QuotingConvention.PRICE);
		assertEquals(reference(STRIKES,.035),value.doubleValue(),2E-14);
		for(int i=0; i<3; i++) {
			final RandomVariable derivative = value.getGradient().get(((RandomVariableDifferentiable)nodes[i]).getID());
			assertNotNull(derivative,"Selected stored caplet strike must contribute through spline geometry.");
			for(final double h : new double[] {1E-5,1E-6,1E-7}) {
				final double[] up = STRIKES.clone(), down = STRIKES.clone();
				up[i] += h;
				down[i] -= h;
				assertEquals((reference(up,.035)-reference(down,.035))/(2*h),derivative.doubleValue(),2E-8);
			}
		}
		final RandomVariableDifferentiable replacement = (RandomVariableDifferentiable)factory.createRandomVariable(.06);
		unsorted[0] = replacement;
		final RandomVariableDifferentiable unchanged = (RandomVariableDifferentiable)surface.getValueAsRandomVariable(null,2,new RandomVariableFromDoubleArray(.035),QuotingConvention.PRICE);
		assertFalse(unchanged.getGradient().containsKey(replacement.getID()));
		assertNotNull(unchanged.getGradient().get(((RandomVariableDifferentiable)nodes[2]).getID()));
		final CapletVolatilities fresh = new CapletVolatilities("v",null,FORWARD,new double[] {2,2,2},unsorted,passive(new double[] {.28,.3,.25}),QuotingConvention.VOLATILITYLOGNORMAL,DISCOUNT);
		assertNotNull(((RandomVariableDifferentiable)fresh.getValueAsRandomVariable(null,2,new RandomVariableFromDoubleArray(.035),QuotingConvention.PRICE)).getGradient().get(replacement.getID()));
	}

	@Test
	public void movingExactNodeKeepsDirectStrikeRiskAndRejectsScenarioKeys() {
		final RandomVariableDifferentiable node = (RandomVariableDifferentiable)new RandomVariableDifferentiableAADFactory().createRandomVariable(.03);
		final CapletVolatilities surface = new CapletVolatilities("v",null,FORWARD,new double[] {2,2,2},new RandomVariable[] {new RandomVariableFromDoubleArray(.01),node,new RandomVariableFromDoubleArray(.06)},passive(QUOTES),QuotingConvention.VOLATILITYLOGNORMAL,DISCOUNT);
		final RandomVariableDifferentiable raw = (RandomVariableDifferentiable)surface.getValueAsRandomVariable(null,2,node,QuotingConvention.VOLATILITYLOGNORMAL);
		assertEquals(.25,raw.doubleValue(),2E-15);
		assertNotNull(raw.getGradient().get(node.getID()));
		assertEquals(0,raw.getGradient().get(node.getID()).doubleValue(),2E-14);
		final RandomVariableDifferentiable price = (RandomVariableDifferentiable)surface.getValueAsRandomVariable(null,2,node,QuotingConvention.PRICE);
		final double d2 = Math.log(.04/.03)/(.25*Math.sqrt(2))-.5*.25*Math.sqrt(2);
		final Map<Long,RandomVariable> gradient = price.getGradient();
		assertNotNull(gradient.get(node.getID()));
		assertEquals(-.5*Math.exp(-.02*2.5)*NormalDistribution.cumulativeDistribution(d2),gradient.get(node.getID()).doubleValue(),2E-14);
		assertThrows(IllegalArgumentException.class, () -> new CapletVolatilities("v",null,FORWARD,new double[] {2,2},new RandomVariable[] {new RandomVariableFromDoubleArray(0,new double[] {.01,.02}),node},passive(new double[] {.2,.3}),QuotingConvention.VOLATILITYLOGNORMAL,DISCOUNT));
		assertThrows(IllegalArgumentException.class, () -> new CapletVolatilities("v",null,FORWARD,new double[] {2,2},new RandomVariable[] {node,node},passive(new double[] {.2,.3}),QuotingConvention.VOLATILITYLOGNORMAL,DISCOUNT));
	}

	private static double reference(final double[] nodes, final double strike) {
		final double sigma = Math.exp(new SplineInterpolator().interpolate(nodes,new double[] {Math.log(QUOTES[0]),Math.log(QUOTES[1]),Math.log(QUOTES[2])}).value(strike));
		return AnalyticFormulas.blackScholesGeneralizedOptionValue(.04,sigma,2,strike,.5*Math.exp(-.02*2.5));
	}
	private static RandomVariable[] passive(final double[] values) {
		final RandomVariable[] result = new RandomVariable[values.length];
		for(int i=0; i<values.length; i++) { result[i] = new RandomVariableFromDoubleArray(values[i]); }
		return result;
	}
}
