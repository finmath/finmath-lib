package net.finmath.marketdata.model.volatilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import net.finmath.functions.AnalyticFormulas;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.marketdata.model.curves.ForwardCurveInterpolation;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;

/** Native PRICE is an advertised convention, independent of the parametric shape's units. */
public class ParametricNativePriceAADTest {
	@Test
	public void nativePriceAndBothInversionsPreserveEveryCoefficient() {
		final double[] parameters = {.002,.0003,.3,.0004};
		final RandomVariable[] inputs = new RandomVariable[4];
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		for(int i=0; i<4; i++) { inputs[i] = factory.createRandomVariable(parameters[i]); }
		final ForwardCurve forward = ForwardCurveInterpolation.createForwardCurveFromForwards("f",new double[] {0,5},new RandomVariable[] {constant(.04),constant(.04)},.5);
		final DiscountCurve discount = DiscountCurveInterpolation.createDiscountCurveFromZeroRates("d",new double[] {1,5},new RandomVariable[] {constant(.02),constant(.02)});
		final CapletVolatilitiesParametric surface = new CapletVolatilitiesParametric("price",null,forward,discount,inputs[0],inputs[1],inputs[2],inputs[3],1.2,QuotingConvention.PRICE);
		final double payoff = .5*Math.exp(-.02*2.5);
		final double expectedPrice = quadraturePrice(parameters);
		for(final QuotingConvention convention : QuotingConvention.values()) {
			final RandomVariableDifferentiable value = (RandomVariableDifferentiable)surface.getValueAsRandomVariable(2,.04,convention);
			final double expected = convert(expectedPrice,payoff,convention);
			assertEquals(expected,value.doubleValue(),2E-12);
			for(int i=0; i<4; i++) {
				final RandomVariable derivative = value.getGradient().get(((RandomVariableDifferentiable)inputs[i]).getID());
				assertNotNull(derivative,"Native price quote conversion must retain every selected coefficient.");
				for(final double h : new double[] {1E-6,1E-7,1E-8}) {
					final double[] up = parameters.clone(), down = parameters.clone();
					up[i] += h;
					down[i] -= h;
					final double finiteDifference = (convert(quadraturePrice(up),payoff,convention)-convert(quadraturePrice(down),payoff,convention))/(2*h);
					assertEquals(finiteDifference,derivative.doubleValue(),2E-6,convention+" coefficient "+i);
				}
			}
		}
		final CapletVolatilitiesParametric invalid = new CapletVolatilitiesParametric("invalid",null,forward,discount,constant(1),constant(0),constant(.3),constant(0),1,QuotingConvention.PRICE);
		assertThrows(IllegalArgumentException.class, () -> invalid.getValueAsRandomVariable(2,.04,QuotingConvention.VOLATILITYLOGNORMAL));
		assertThrows(IllegalArgumentException.class, () -> surface.getValueAsRandomVariable(2,.001,QuotingConvention.VOLATILITYNORMAL));
	}

	private static double convert(final double price, final double payoff, final QuotingConvention convention) {
		if(convention == QuotingConvention.PRICE) { return price; }
		return convention == QuotingConvention.VOLATILITYLOGNORMAL
				? AnalyticFormulas.blackScholesOptionImpliedVolatility(.04,2,.04,payoff,price)
				: AnalyticFormulas.bachelierOptionImpliedVolatility(.04,2,.04,payoff,price);
	}

	// Independent Simpson integration of the defining squared instantaneous shape.
	private static double quadraturePrice(final double[] p) {
		final int intervals = 1024;
		final double dt = 2.4/intervals;
		double integral = 0;
		for(int i=0; i<=intervals; i++) {
			final double t = i*dt;
			final double instantaneous = (p[0]+p[1]*t)*Math.exp(-p[2]*t)+p[3];
			integral += instantaneous*instantaneous*(i == 0 || i == intervals ? 1 : i%2 == 0 ? 2 : 4);
		}
		return Math.sqrt(integral*dt/3/2);
	}
	private static RandomVariable constant(final double value) { return new RandomVariableFromDoubleArray(value); }
}
