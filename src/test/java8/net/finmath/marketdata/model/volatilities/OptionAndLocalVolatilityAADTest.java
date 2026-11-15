package net.finmath.marketdata.model.volatilities;

import static org.junit.Assert.*;

import java.time.LocalDate;
import java.util.Map;

import org.junit.Test;
import org.apache.commons.math3.analysis.interpolation.SplineInterpolator;
import org.apache.commons.math3.analysis.polynomials.PolynomialSplineFunction;

import net.finmath.interpolation.RationalFunctionInterpolation.InterpolationMethod;
import net.finmath.interpolation.RationalFunctionInterpolation.ExtrapolationMethod;
import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata.model.curves.ForwardCurveInterpolation;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.time.SchedulePrototype;
import net.finmath.time.ScheduleGenerator.Frequency;
import net.finmath.time.ScheduleGenerator.DaycountConvention;
import net.finmath.time.ScheduleGenerator.ShortPeriodConvention;
import net.finmath.time.businessdaycalendar.BusinessdayCalendar.DateRollConvention;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarExcludingWeekends;

public class OptionAndLocalVolatilityAADTest {
	private static final RandomVariableDifferentiableAADFactory FACTORY = new RandomVariableDifferentiableAADFactory();
	private static final LocalDate DATE = LocalDate.of(2026, 1, 5);

	@Test
	public void testContainerQuoteConversionAndDefensiveOwnership() {
		final RandomVariable q = FACTORY.createRandomVariable(0.2);
		final double[] strikes = {90, 110};
		final RandomVariable[] values = {q, q.add(0.01)};
		final OptionSmileData smile = new OptionSmileData("equity", DATE, strikes, 2, values, QuotingConvention.VOLATILITYLOGNORMAL);
		strikes[0] = 999; values[0] = scalar(9);
		assertSame(q, smile.getOption(90).getValueAsRandomVariable());
		smile.getSmile().clear(); smile.getStrikes()[0] = 888;
		assertSame(q, smile.getOption(90).getValueAsRandomVariable());
		final OptionSurfaceData surface = new OptionSurfaceData(new OptionSmileData[] {smile}, discount(scalar(0.95)), equity(scalar(100)));
		final RandomVariable price = surface.getValueAsRandomVariable(2, 90, QuotingConvention.PRICE);
		assertEquals(net.finmath.functions.AnalyticFormulas.blackScholesGeneralizedOptionValue(100, 0.2, 2, 90, 0.95), price.doubleValue(), 1E-12);
		assertTrue(derivative(price, q) > 0);
		final RandomVariable normal = surface.getValueAsRandomVariable(2, 90, QuotingConvention.VOLATILITYNORMAL);
		assertTrue(normal.doubleValue() > 0);
		assertEquals(price.doubleValue(), OptionQuoteConversion.price(scalar(100), normal, 2, scalar(90), scalar(0.95), false).doubleValue(), 1E-10);
		surface.getSurface().clear();
		assertSame(q, surface.getValueAsRandomVariable(2, 90));
	}

	@Test
	public void testAllSurfaceModesAndSelectedQueryStrike() {
		for(final InterpolationMethod method : InterpolationMethod.values()) {
			for(final ExtrapolationMethod extrapolation : ExtrapolationMethod.values()) {
				final RandomVariable q = FACTORY.createRandomVariable(0.2);
				final OptionSurfaceDataInterpolated surface = affineSurface(q, scalar(100), scalar(0.95), method, extrapolation);
				final RandomVariable strike = FACTORY.createRandomVariable(95);
				final RandomVariable value = surface.getValueAsRandomVariable(null, 1.7, strike, QuotingConvention.VOLATILITYLOGNORMAL);
				assertEquals("uniform quote shift " + method, 1, derivative(value, q), 2E-12);
				if(method != InterpolationMethod.PIECEWISE_CONSTANT && method != InterpolationMethod.PIECEWISE_CONSTANT_LEFTPOINT && method != InterpolationMethod.PIECEWISE_CONSTANT_RIGHTPOINT) {
					assertEquals(0.209, value.doubleValue(), 2E-12);
					assertEquals(0.001, derivative(value, strike), 2E-12);
				}
				for(final double h : new double[] {1E-4, 1E-5, 1E-6}) {
					final double upper = affineSurface(scalar(0.2+h), scalar(100), scalar(0.95), method, extrapolation).getValueAsRandomVariable(1.7, 95, QuotingConvention.VOLATILITYLOGNORMAL).doubleValue();
					final double lower = affineSurface(scalar(0.2-h), scalar(100), scalar(0.95), method, extrapolation).getValueAsRandomVariable(1.7, 95, QuotingConvention.VOLATILITYLOGNORMAL).doubleValue();
					assertEquals((upper-lower)/(2*h), derivative(value,q), 1E-9);
				}
			}
		}
	}

	@Test
	public void testUnsortedFactoriesConventionClonesAndCurveGradients() {
		final RandomVariable quote = FACTORY.createRandomVariable(0.2), forward = FACTORY.createRandomVariable(100), df = FACTORY.createRandomVariable(0.95);
		final OptionData[] nodes = {new OptionData("equity", DATE, 110, 2, quote.add(0.01), QuotingConvention.VOLATILITYLOGNORMAL), new OptionData("equity", DATE, 90, 1, quote, QuotingConvention.VOLATILITYLOGNORMAL), new OptionData("equity", DATE, 110, 1, quote.add(0.01), QuotingConvention.VOLATILITYLOGNORMAL), new OptionData("equity", DATE, 90, 2, quote, QuotingConvention.VOLATILITYLOGNORMAL)};
		assertThrows(IllegalArgumentException.class, () -> new OptionSurfaceDataInterpolated(nodes, discount(df), equity(forward)));
		final OptionSurfaceDataInterpolated surface = OptionSurfaceDataInterpolated.ofUnsorted(nodes, discount(df), equity(forward));
		final OptionSurfaceDataInterpolated prices = surface.getCloneForQuotingConvention(QuotingConvention.PRICE);
		final RandomVariable price = prices.getValueAsRandomVariable(2, 90);
		assertTrue(derivative(price, quote) > 0); assertTrue(derivative(price, forward) > 0); assertTrue(derivative(price, df) > 0);
		final RandomVariable roundtrip = prices.getCloneForQuotingConvention(QuotingConvention.VOLATILITYLOGNORMAL).getValueAsRandomVariable(2, 90);
		assertEquals(quote.doubleValue(), roundtrip.doubleValue(), 1E-10);
		assertEquals(1, derivative(roundtrip, quote), 1E-9);
		assertEquals(0, derivative(roundtrip, forward), 1E-9);
		assertEquals(0, derivative(roundtrip, df), 1E-9);
		assertSame(quote, surface.getNodeValuesAsRandomVariable()[0]);
	}

	@Test
	public void testGatheralIndependentFormulaAndActiveAsset() {
		final RandomVariable level = FACTORY.createRandomVariable(0.15), asset = FACTORY.createRandomVariable(95);
		final OptionSurfaceDataInterpolated surface = linearSmileSurface(level);
		final DupireLocalVolatility local = new DupireLocalVolatility(surface, DupireLocalVolatility.LocalVolatilityFormula.GATHERAL_FROM_IMPLIED_VOLATILITIES, 1E-3, 1E-3, 0, DupireLocalVolatility.NegativeLocalVarianceHandling.THROW_EXCEPTION);
		final RandomVariable value = local.getValueAsRandomVariable(1.7, asset);
		assertEquals(gatheralReference(0.15,95,1.7), value.doubleValue(), 2E-10);
		for(final double h : new double[] {1E-3,1E-4,1E-5}) {
			assertEquals((gatheralReference(0.15+h,95,1.7)-gatheralReference(0.15-h,95,1.7))/(2*h), derivative(value,level), 1E-6);
			assertEquals((gatheralReference(0.15,95+h,1.7)-gatheralReference(0.15,95-h,1.7))/(2*h), derivative(value,asset), 1E-7);
		}
	}

	@Test
	public void testDupireScenariosAndDegenerateDiagnostics() {
		final RandomVariable sigma = FACTORY.createRandomVariable(0, new double[] {0.15,0.3});
		final OptionSmileData[] smiles = new OptionSmileData[2];
		for(int i=0;i<2;i++) { smiles[i] = new OptionSmileData("equity",DATE,new double[] {80,100,120},i+1,new RandomVariable[] {sigma,sigma,sigma},QuotingConvention.VOLATILITYLOGNORMAL); }
		final OptionSurfaceDataInterpolated surface = new OptionSurfaceDataInterpolated(smiles,discount(scalar(1)),equity(scalar(100)),InterpolationMethod.LINEAR,ExtrapolationMethod.CONSTANT,InterpolationMethod.LINEAR,ExtrapolationMethod.CONSTANT);
		final DupireLocalVolatility local = new DupireLocalVolatility(surface);
		final RandomVariable values = local.getValueAsRandomVariable(1.4,new RandomVariableFromDoubleArray(0,new double[] {90,110}));
		assertEquals(0.15,values.get(0),1E-12); assertEquals(0.3,values.get(1),1E-12);
		final RandomVariable sensitivity = ((RandomVariableDifferentiable)values).getGradient().get(((RandomVariableDifferentiable)sigma).getID());
		assertNotNull(sensitivity); assertEquals(1,sensitivity.get(0),1E-10); assertEquals(1,sensitivity.get(1),1E-10);
		final OptionSmileData constantPrice = new OptionSmileData("equity", DATE, new double[] {80,100,120}, 2, new RandomVariable[] {scalar(1),scalar(1),scalar(1)}, QuotingConvention.PRICE);
		final OptionSurfaceDataInterpolated linearPrices = new OptionSurfaceDataInterpolated(new OptionSmileData[] {constantPrice},discount(scalar(1)),equity(scalar(100)));
		final DupireLocalVolatility priceLocal = new DupireLocalVolatility(linearPrices, DupireLocalVolatility.LocalVolatilityFormula.DUPIRE_FROM_PRICES);
		assertThrows(ArithmeticException.class, () -> priceLocal.getValueAsRandomVariable(1.4,95));
		assertEquals(0,priceLocal.getValueAsRandomVariable(1.4,scalar(0)).doubleValue(),0);
	}

	@Test
	public void testPriceDupireIndependentSplineDerivativeAndVariancePolicies() {
		final RandomVariable quote = FACTORY.createRandomVariable(25);
		final DupireLocalVolatility local = new DupireLocalVolatility(priceSurface(quote, false), DupireLocalVolatility.LocalVolatilityFormula.DUPIRE_FROM_PRICES, 1E-3, 1E-3, 0, DupireLocalVolatility.NegativeLocalVarianceHandling.THROW_EXCEPTION);
		final RandomVariable value = local.getValueAsRandomVariable(1.4,95);
		assertEquals(priceDupireReference(25,95,1.4),value.doubleValue(),2E-10);
		for(final double h : new double[] {1E-3,1E-4,1E-5}) {
			assertEquals((priceDupireReference(25+h,95,1.4)-priceDupireReference(25-h,95,1.4))/(2*h),derivative(value,quote),1E-7);
		}
		final OptionSurfaceDataInterpolated decreasing = priceSurface(quote,true);
		final DupireLocalVolatility floored = new DupireLocalVolatility(decreasing,DupireLocalVolatility.LocalVolatilityFormula.DUPIRE_FROM_PRICES,1E-3,1E-3,0,DupireLocalVolatility.NegativeLocalVarianceHandling.FLOOR_AT_ZERO);
		final RandomVariable zero=floored.getValueAsRandomVariable(1.4,95);
		assertEquals(0,zero.doubleValue(),0);assertEquals(0,derivative(zero,quote),0);
		final DupireLocalVolatility absolute = new DupireLocalVolatility(decreasing,DupireLocalVolatility.LocalVolatilityFormula.DUPIRE_FROM_PRICES,1E-3,1E-3,0,DupireLocalVolatility.NegativeLocalVarianceHandling.ABSOLUTE_VALUE);
		assertTrue(absolute.getValueAsRandomVariable(1.4,95).doubleValue()>0);
		final DupireLocalVolatility failing = new DupireLocalVolatility(decreasing,DupireLocalVolatility.LocalVolatilityFormula.DUPIRE_FROM_PRICES,1E-3,1E-3,0,DupireLocalVolatility.NegativeLocalVarianceHandling.THROW_EXCEPTION);
		assertThrows(ArithmeticException.class,()->failing.getValueAsRandomVariable(1.4,95));
	}

	@Test
	public void testSwaptionLatticeConversionParityGradientsAndMetadata() {
		final RandomVariable quote = FACTORY.createRandomVariable(0.2), shift = FACTORY.createRandomVariable(0.02);
		final AnalyticModel model = rateModel(0.04);
		final SchedulePrototype floating = schedule(Frequency.SEMIANNUAL), fixed = schedule(Frequency.ANNUAL);
		final SwaptionDataLattice lattice = new SwaptionDataLattice(DATE, SwaptionDataLattice.QuotingConvention.PAYERVOLATILITYLOGNORMAL, shift,"f","d",floating,fixed,new int[] {24,36},new int[] {60,60},new int[] {50,0},new RandomVariable[] {quote,quote.add(.01)});
		final RandomVariable price = lattice.getValueAsRandomVariable(24,60,50,SwaptionDataLattice.QuotingConvention.PAYERPRICE,scalar(0),model);
		assertTrue(derivative(price,quote)>0); assertTrue(derivative(price,shift)>0);
		final net.finmath.marketdata.model.curves.DiscountCurve primitiveDiscount = net.finmath.marketdata.model.curves.DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("d",new double[] {0,1,2,10},new double[] {1,.95,.95,.95},net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationMethod.LINEAR,net.finmath.marketdata.model.curves.CurveInterpolation.ExtrapolationMethod.CONSTANT,net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationEntity.VALUE);
		final net.finmath.marketdata.model.curves.ForwardCurve primitiveForward = net.finmath.marketdata.model.curves.ForwardCurveInterpolation.createForwardCurveFromForwards("f",new double[] {0,10},new double[] {.04,.04},.5);
		final net.finmath.marketdata.model.AnalyticModel primitiveModel = new net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols(new net.finmath.marketdata.model.curves.Curve[] {primitiveDiscount,primitiveForward});
		final net.finmath.marketdata.model.volatilities.SwaptionDataLattice primitiveLattice = new net.finmath.marketdata.model.volatilities.SwaptionDataLattice(DATE,net.finmath.marketdata.model.volatilities.SwaptionDataLattice.QuotingConvention.PAYERVOLATILITYLOGNORMAL,.02,"f","d",floating,fixed,new int[] {24},new int[] {60},new int[] {50},new double[] {.2});
		assertEquals(primitiveLattice.getValue(24,60,50,net.finmath.marketdata.model.volatilities.SwaptionDataLattice.QuotingConvention.PAYERPRICE,0,primitiveModel),price.doubleValue(),1E-12);
		for(final double h : new double[] {1E-4,1E-5,1E-6}) {
			final SwaptionDataLattice up = new SwaptionDataLattice(DATE,SwaptionDataLattice.QuotingConvention.PAYERVOLATILITYLOGNORMAL,scalar(.02+h),"f","d",floating,fixed,new int[] {24},new int[] {60},new int[] {50},new RandomVariable[] {scalar(.2)});
			final SwaptionDataLattice down = new SwaptionDataLattice(DATE,SwaptionDataLattice.QuotingConvention.PAYERVOLATILITYLOGNORMAL,scalar(.02-h),"f","d",floating,fixed,new int[] {24},new int[] {60},new int[] {50},new RandomVariable[] {scalar(.2)});
			assertEquals((up.getValueAsRandomVariable(24,60,50,SwaptionDataLattice.QuotingConvention.PAYERPRICE,scalar(0),model).doubleValue()-down.getValueAsRandomVariable(24,60,50,SwaptionDataLattice.QuotingConvention.PAYERPRICE,scalar(0),model).doubleValue())/(2*h), derivative(price,shift), 2E-7);
		}
		final SwaptionDataLattice receiver = lattice.convertLattice(SwaptionDataLattice.QuotingConvention.RECEIVERPRICE,model);
		assertTrue(receiver.containsEntryFor(24,60,-50));
		final RandomVariable roundtrip = receiver.getValueAsRandomVariable(24,60,-50,SwaptionDataLattice.QuotingConvention.PAYERVOLATILITYLOGNORMAL,shift,model);
		assertEquals(.2,roundtrip.doubleValue(),1E-10); assertEquals(1,derivative(roundtrip,quote),1E-9);
		assertEquals(2,lattice.getMoneynessPerGridNode().size());
		final Map<Integer,int[][]> grid=lattice.getGridNodesPerMoneyness(); grid.get(50)[0][0]=999;
		assertEquals(24,lattice.getGridNodesPerMoneyness().get(50)[0][0]);
		assertEquals(2,lattice.append(lattice,model).size());
	}

	@Test
	public void testEqualValuedDisplacementsRespectActivityAndPassiveConventionIdentity() {
		final RandomVariable quote = FACTORY.createRandomVariable(.2);
		final SwaptionDataLattice passiveConvention = new SwaptionDataLattice(DATE,SwaptionDataLattice.QuotingConvention.PAYERVOLATILITYLOGNORMAL,
				scalar(.02),"f","d",null,null,new int[] {24},new int[] {60},new int[] {50},new RandomVariable[] {quote});
		final SwaptionDataLattice same = passiveConvention.convertLattice(SwaptionDataLattice.QuotingConvention.PAYERVOLATILITYLOGNORMAL,scalar(.02),null);
		assertSame(quote,same.getValueAsRandomVariable(24,60,50));
		assertSame(quote,passiveConvention.append(same,null).getValueAsRandomVariable(24,60,50));
		final RandomVariable sourceShift = FACTORY.createRandomVariable(.02), targetShift = FACTORY.createRandomVariable(.02);
		final AnalyticModel model = rateModel(.04);
		final SwaptionDataLattice selected = new SwaptionDataLattice(DATE,SwaptionDataLattice.QuotingConvention.PAYERVOLATILITYLOGNORMAL,
				sourceShift,"f","d",schedule(Frequency.SEMIANNUAL),schedule(Frequency.ANNUAL),new int[] {24},new int[] {60},new int[] {50},new RandomVariable[] {quote});
		final RandomVariable converted = selected.getValueAsRandomVariable(24,60,50,SwaptionDataLattice.QuotingConvention.PAYERVOLATILITYLOGNORMAL,targetShift,model);
		assertEquals(.2,converted.doubleValue(),1E-12);
		assertEquals(1,derivative(converted,quote),1E-10);
		assertTrue(derivative(converted,sourceShift)>0);
		assertEquals(-derivative(converted,sourceShift),derivative(converted,targetShift),1E-10);
		for(final double step : new double[] {1E-4,1E-5,1E-6}) {
			final double up = selected.getValueAsRandomVariable(24,60,50,SwaptionDataLattice.QuotingConvention.PAYERVOLATILITYLOGNORMAL,scalar(.02+step),model).doubleValue();
			final double down = selected.getValueAsRandomVariable(24,60,50,SwaptionDataLattice.QuotingConvention.PAYERVOLATILITYLOGNORMAL,scalar(.02-step),model).doubleValue();
			assertEquals((up-down)/(2*step),derivative(converted,targetShift),1E-5);
		}
		assertThrows(IllegalArgumentException.class,() -> passiveConvention.convertLattice(SwaptionDataLattice.QuotingConvention.PAYERVOLATILITYLOGNORMAL,targetShift,null));
	}

	@Test
	public void testAtmSwaptionMatrixPreservesSelectedQuote() {
		final RandomVariable q=FACTORY.createRandomVariable(.2);
		final AnalyticModel model=rateModel(.04);
		final RandomVariable[][] matrix={{q}};
		final SwaptionATMMarketDataFromArray data=new SwaptionATMMarketDataFromArray(model.getForwardCurve("f"),model.getDiscountCurve("d"),new double[] {2},new double[] {5},.5,matrix);
		matrix[0][0]=scalar(9);
		assertSame(q,data.getVolatilityAsRandomVariable(2,5));
		assertTrue(derivative(data.getValueAsRandomVariable(2,5,.5,.04),q)>0);
		assertThrows(IllegalArgumentException.class,()->data.getValueAsRandomVariable(2,5,.3,.04));
	}

	private static OptionSurfaceDataInterpolated priceSurface(final RandomVariable quote,final boolean decreasing) {
		final double[] strikes={60,80,100,120,140};final double[] base={81,49,25,9,1};final OptionSmileData[] smiles=new OptionSmileData[2];
		for(int t=0;t<2;t++) {final RandomVariable[] values=new RandomVariable[5];for(int k=0;k<5;k++) {values[k]=(k==2?quote:scalar(base[k])).mult(decreasing?1.1-.2*(t+1):.5+.2*(t+1));}smiles[t]=new OptionSmileData("equity",DATE,strikes,t+1,values,QuotingConvention.PRICE);}
		return new OptionSurfaceDataInterpolated(smiles,discount(scalar(1)),equity(scalar(100)),InterpolationMethod.CUBIC_SPLINE,ExtrapolationMethod.LINEAR,InterpolationMethod.LINEAR,ExtrapolationMethod.LINEAR);
	}
	private static double priceDupireReference(final double quote,final double k,final double t) {
		final PolynomialSplineFunction spline=new SplineInterpolator().interpolate(new double[] {60,80,100,120,140},new double[] {81,49,quote,9,1});
		return Math.sqrt(.4*spline.value(k)/(k*k*(.5+.2*t)*spline.polynomialSplineDerivative().polynomialSplineDerivative().value(k)));
	}

	private static OptionSurfaceDataInterpolated affineSurface(final RandomVariable q,final RandomVariable forward,final RandomVariable df,final InterpolationMethod method,final ExtrapolationMethod extrapolation) {
		final OptionSmileData[] smiles=new OptionSmileData[4];final double[] strikes={80,90,110,120};
		for(int t=0;t<4;t++) { final RandomVariable[] values=new RandomVariable[4];for(int k=0;k<4;k++) {values[k]=q.add(.001*(strikes[k]-100)+.02*t);}smiles[t]=new OptionSmileData("equity",DATE,strikes,t+1,values,QuotingConvention.VOLATILITYLOGNORMAL); }
		return new OptionSurfaceDataInterpolated(smiles,discount(df),equity(forward),method,extrapolation,method,extrapolation);
	}
	private static OptionSurfaceDataInterpolated linearSmileSurface(final RandomVariable level) {
		final OptionSmileData[] smiles=new OptionSmileData[2];final double[] strikes={80,100,120};
		for(int t=0;t<2;t++) { final RandomVariable[] values=new RandomVariable[3];for(int k=0;k<3;k++) {values[k]=level.add(.0002*strikes[k]);}smiles[t]=new OptionSmileData("equity",DATE,strikes,t+1,values,QuotingConvention.VOLATILITYLOGNORMAL); }
		return new OptionSurfaceDataInterpolated(smiles,discount(scalar(1)),equity(scalar(100)),InterpolationMethod.LINEAR,ExtrapolationMethod.LINEAR,InterpolationMethod.LINEAR,ExtrapolationMethod.CONSTANT);
	}
	private static double gatheralReference(final double a,final double k,final double t) { final double v=a+.0002*k,h1=(Math.log(100/k)+.5*v*v*t)/v,h2=h1-v*t;return v/Math.sqrt(1+2*h1*k*.0002+k*k*h1*h2*.0002*.0002); }
	private static DiscountCurve discount(final RandomVariable df) { return DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("d",new double[] {0,1,2,10},new RandomVariable[] {scalar(1),df,df,df},net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationMethod.LINEAR,net.finmath.marketdata.model.curves.CurveInterpolation.ExtrapolationMethod.CONSTANT,net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationEntity.VALUE); }
	private static DiscountCurve equity(final RandomVariable forward) { return DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("equity",new double[] {0,10},new RandomVariable[] {forward,forward},net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationMethod.LINEAR,net.finmath.marketdata.model.curves.CurveInterpolation.ExtrapolationMethod.CONSTANT,net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationEntity.VALUE); }
	private static AnalyticModel rateModel(final double rate) {return new AnalyticModelFromCurvesAndVols(new Curve[] {discount(scalar(.95)),ForwardCurveInterpolation.createForwardCurveFromForwards("f",new double[] {0,10},new RandomVariable[] {scalar(rate),scalar(rate)},.5)});}
	private static SchedulePrototype schedule(final Frequency frequency) {return new SchedulePrototype(frequency,DaycountConvention.ACT_365,ShortPeriodConvention.FIRST,DateRollConvention.FOLLOWING,new BusinessdayCalendarExcludingWeekends(),0,0,false);}
	private static RandomVariable scalar(final double x) {return new RandomVariableFromDoubleArray(x);}
	private static double derivative(final RandomVariable value,final RandomVariable input) {final RandomVariable d=((RandomVariableDifferentiable)value).getGradient().get(((RandomVariableDifferentiable)input).getID());assertNotNull("Missing selected input",d);return d.doubleValue();}
}
