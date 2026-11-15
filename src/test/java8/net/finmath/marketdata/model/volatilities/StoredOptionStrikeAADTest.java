package net.finmath.marketdata.model.volatilities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import java.time.LocalDate;

import org.junit.Test;

import net.finmath.functions.AnalyticFormulas;
import net.finmath.functions.NormalDistribution;
import net.finmath.interpolation.RationalFunctionInterpolation.ExtrapolationMethod;
import net.finmath.interpolation.RationalFunctionInterpolation.InterpolationMethod;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/** Selected stored-strike inputs must survive containers, sorting, interpolation and quote conversion. */
public class StoredOptionStrikeAADTest {
	private static final RandomVariableDifferentiableAADFactory FACTORY = new RandomVariableDifferentiableAADFactory();
	private static final LocalDate DATE = LocalDate.of(2026,1,5);

	@Test
	public void storedStrikeConversionUsesEconomicInputNotLookupKey() {
		final RandomVariable strike=FACTORY.createRandomVariable(100), quote=FACTORY.createRandomVariable(0.2);
		final OptionData option=new OptionData("equity",DATE,strike,2,quote,QuotingConvention.VOLATILITYLOGNORMAL);
		assertEquals(100,option.getStrike(),0);
		assertSame(strike,option.getStrikeAsRandomVariable());
		final RandomVariable[] strikes={strike,new Scalar(110)};
		final OptionSmileData smile=new OptionSmileData("equity",DATE,strikes,2,new RandomVariable[] {quote,new Scalar(.22)},QuotingConvention.VOLATILITYLOGNORMAL);
		strikes[0]=new Scalar(999);
		assertSame(strike,smile.getStrikesAsRandomVariables()[0]);
		smile.getStrikesAsRandomVariables()[0]=new Scalar(888);
		final OptionSurfaceData surface=new OptionSurfaceData(new OptionSmileData[] {smile},constantCurve("discount",.95),constantCurve("forward",100));
		final RandomVariable price=surface.getValueAsRandomVariable(2,100,QuotingConvention.PRICE);
		assertEquals(AnalyticFormulas.blackScholesGeneralizedOptionValue(100,.2,2,100,.95),price.doubleValue(),1E-12);
		assertEquals(-.95*NormalDistribution.cumulativeDistribution(-.2*Math.sqrt(2)/2),derivative(price,strike),1E-12);
		for(final double h : new double[] {1E-3,1E-4,1E-5}) {
			final double fd=(AnalyticFormulas.blackScholesGeneralizedOptionValue(100,.2,2,100+h,.95)-AnalyticFormulas.blackScholesGeneralizedOptionValue(100,.2,2,100-h,.95))/(2*h);
			assertEquals(fd,derivative(price,strike),1E-9);
		}
		final OptionSurfaceData matrix=new OptionSurfaceData("equity",DATE,new RandomVariable[] {strike},new double[] {2},new RandomVariable[][] {{quote}},QuotingConvention.VOLATILITYLOGNORMAL,constantCurve("discount",.95),constantCurve("forward",100));
		assertEquals(derivative(price,strike),derivative(matrix.getValueAsRandomVariable(2,100,QuotingConvention.PRICE),strike),0);
		assertThrows(IllegalArgumentException.class,()->new OptionData("equity",DATE,new RandomVariableFromDoubleArray(0,new double[] {99,101}),2,quote,QuotingConvention.VOLATILITYLOGNORMAL));
	}

	@Test
	public void movingStoredNodeGeometryMatchesIndependentBumpsForEverySmoothMode() {
		for(final InterpolationMethod method : InterpolationMethod.values()) {
			if(method==InterpolationMethod.PIECEWISE_CONSTANT || method==InterpolationMethod.PIECEWISE_CONSTANT_LEFTPOINT || method==InterpolationMethod.PIECEWISE_CONSTANT_RIGHTPOINT) { continue; }
			for(final ExtrapolationMethod extrapolation : ExtrapolationMethod.values()) {
				final RandomVariable node=FACTORY.createRandomVariable(100);
				final OptionSurfaceDataInterpolated surface=surface(node,new Scalar(.2),method,extrapolation);
				final RandomVariable value=surface.getValueAsRandomVariable(2,105);
				assertSame(node,surface.getNodeStrikesAsRandomVariables()[2]);
				if(method==InterpolationMethod.LINEAR) { assertEquals(-.001,derivative(value,node),1E-14); }
				for(final double h : new double[] {1E-3,1E-4,1E-5}) {
					final double fd=(surface(new Scalar(100+h),new Scalar(.2),method,extrapolation).getValueAsRandomVariable(2,105).doubleValue()-surface(new Scalar(100-h),new Scalar(.2),method,extrapolation).getValueAsRandomVariable(2,105).doubleValue())/(2*h);
					assertEquals(method+"/"+extrapolation,fd,derivative(value,node),2E-9);
				}
			}
		}
	}

	@Test
	public void conversionClonesRetainStoredGeometryAndEqualValuedNewLeaves() {
		final RandomVariable strike=FACTORY.createRandomVariable(100), quote=FACTORY.createRandomVariable(.2);
		final OptionSurfaceDataInterpolated surface=surface(strike,quote,InterpolationMethod.CUBIC_SPLINE,ExtrapolationMethod.CONSTANT);
		final OptionSurfaceDataInterpolated prices=surface.getCloneForQuotingConvention(QuotingConvention.PRICE);
		assertSame(strike,prices.getNodeStrikesAsRandomVariables()[2]);
		final RandomVariable priceAtMovingNode=prices.getValueAsRandomVariable(null,2,strike,QuotingConvention.PRICE);
		assertEquals(-.95*NormalDistribution.cumulativeDistribution(-.2*Math.sqrt(2)/2),derivative(priceAtMovingNode,strike),1E-11);
		final RandomVariable roundTrip=prices.getCloneForQuotingConvention(QuotingConvention.VOLATILITYLOGNORMAL).getValueAsRandomVariable(null,2,strike,QuotingConvention.VOLATILITYLOGNORMAL);
		assertEquals(.2,roundTrip.doubleValue(),1E-11);
		assertEquals(1,derivative(roundTrip,quote),1E-9);
		assertEquals(0,derivative(roundTrip,strike),1E-9);
		final RandomVariable replacement=FACTORY.createRandomVariable(100);
		assertNotSame(strike,replacement);
		final OptionSurfaceDataInterpolated fresh=surface(replacement,quote,InterpolationMethod.CUBIC_SPLINE,ExtrapolationMethod.CONSTANT);
		assertSame(replacement,fresh.getNodeStrikesAsRandomVariables()[2]);
		assertEquals(derivative(surface.getValueAsRandomVariable(2,105),strike),derivative(fresh.getValueAsRandomVariable(2,105),replacement),1E-14);
	}

	private static OptionSurfaceDataInterpolated surface(final RandomVariable middleStrike, final RandomVariable middleQuote, final InterpolationMethod method, final ExtrapolationMethod extrapolation) {
		final double[] keys={125,90,110,80,100};
		final double[] quotes={.26,.23,.22,.27,.2};
		final OptionData[] nodes=new OptionData[keys.length];
		for(int i=0;i<keys.length;i++) {
			nodes[i]=new OptionData("equity",DATE,keys[i]==100?middleStrike:new Scalar(keys[i]),2,keys[i]==100?middleQuote:new Scalar(quotes[i]),QuotingConvention.VOLATILITYLOGNORMAL);
		}
		return OptionSurfaceDataInterpolated.ofUnsorted(nodes,constantCurve("discount",.95),constantCurve("forward",100),method,extrapolation,InterpolationMethod.LINEAR,ExtrapolationMethod.CONSTANT);
	}
	private static DiscountCurve constantCurve(final String name, final double value) {
		return DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors(name,new double[] {0,10},new RandomVariable[] {new Scalar(value),new Scalar(value)},net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationMethod.LINEAR,net.finmath.marketdata.model.curves.CurveInterpolation.ExtrapolationMethod.CONSTANT,net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationEntity.VALUE);
	}
	private static double derivative(final RandomVariable value, final RandomVariable input) {
		final RandomVariable derivative=((RandomVariableDifferentiable)value).getGradient().get(((RandomVariableDifferentiable)input).getID());
		assertNotNull("Missing selected stored-strike/quote dependency",derivative);
		return derivative.doubleValue();
	}
}
