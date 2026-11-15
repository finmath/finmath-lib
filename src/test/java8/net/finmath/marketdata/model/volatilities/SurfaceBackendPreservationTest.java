package net.finmath.marketdata.model.volatilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import net.finmath.functions.AnalyticFormulas;
import net.finmath.interpolation.RationalFunctionInterpolation.ExtrapolationMethod;
import net.finmath.interpolation.RationalFunctionInterpolation.InterpolationMethod;
import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.CurveInterpolation;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.marketdata.model.curves.ForwardCurveInterpolation;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.marketdata.products.Cap;
import net.finmath.montecarlo.RandomVariableFromArrayFactory;
import net.finmath.montecarlo.RandomVariableFromFloatArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.RegularSchedule;
import net.finmath.time.TimeDiscretizationFromArray;

/** Passive public double queries and branch masks retain selected surface backends. */
public class SurfaceBackendPreservationTest {
	private static final LocalDate DATE = LocalDate.of(2026,1,31);

	@Test
	public void publicDoubleQueriesRetainFloatSurfaceAndCapletValues() {
		final RandomVariable quote = scenarios(.2,.3);
		for(final InterpolationMethod method : InterpolationMethod.values()) {
			for(final ExtrapolationMethod extrapolation : ExtrapolationMethod.values()) {
				final OptionSurfaceDataInterpolated surface = equitySurface(quote,method,extrapolation);
				for(final double strike : new double[] {70,95,130}) {
					assertFloat(surface.getInterpolatedValueAsRandomVariable(1.5,strike),.2,.3,2E-6);
					assertFloat(surface.getValueAsRandomVariable(1.5,strike,QuotingConvention.VOLATILITYLOGNORMAL),.2,.3,2E-6);
				}
			}
		}
		final ForwardCurve forward = forward();
		final DiscountCurve discount = constantCurve("d",scenarios(1,1));
		final CapletVolatilities smile = new CapletVolatilities("v",DATE,forward,new double[] {1,1,1},new double[] {.01,.03,.06},new RandomVariable[] {quote,quote,quote},QuotingConvention.VOLATILITYLOGNORMAL,discount);
		assertFloat(smile.getValueAsRandomVariable(1,.035,QuotingConvention.VOLATILITYLOGNORMAL),.2,.3,2E-7);
		final Scalar zero = new Scalar(0);
		final CapletVolatilitiesParametric parametric = new CapletVolatilitiesParametric("v",DATE,forward,discount,zero,zero,new Scalar(.3),quote,1);
		assertFloat(parametric.getValueAsRandomVariable(1,.035,QuotingConvention.VOLATILITYLOGNORMAL),.2,.3,2E-7);
		final CapletVolatilitiesParametricFourParameterPicewiseConstant piecewise = new CapletVolatilitiesParametricFourParameterPicewiseConstant("v",DATE,zero,zero,new Scalar(.3),quote,new TimeDiscretizationFromArray(0,8,.25));
		assertFloat(piecewise.getValueAsRandomVariable(1,.035,QuotingConvention.VOLATILITYLOGNORMAL),.2,.3,2E-7);
	}

	@Test
	public void dupirePublicDoubleAssetRetainsPassiveAndSelectedFloatBackend() {
		final RandomVariable quote = scenarios(.2,.3);
		final DupireLocalVolatility local = new DupireLocalVolatility(equitySurface(quote,InterpolationMethod.LINEAR,ExtrapolationMethod.LINEAR),DupireLocalVolatility.LocalVolatilityFormula.GATHERAL_FROM_IMPLIED_VOLATILITIES,.05,.05,0,DupireLocalVolatility.NegativeLocalVarianceHandling.THROW_EXCEPTION);
		assertFloat(local.getValueAsRandomVariable(1.5,100),.2,.3,2E-5);
		assertFloat(new ConstantLocalVolatility(quote).getValueAsRandomVariable(1.5,100),.2,.3,2E-8);
		assertFloat(new PiecewiseConstantVolatility(new TimeDiscretizationFromArray(0,1,1.0),new RandomVariable[] {quote,quote}).getValueAsRandomVariable(1.5,100),.2,.3,2E-8);
		final RandomVariableDifferentiable selected = (RandomVariableDifferentiable)new RandomVariableDifferentiableAADFactory(new RandomVariableFromArrayFactory(false)).createRandomVariable(0,new double[] {.2,.3});
		final DupireLocalVolatility selectedLocal = new DupireLocalVolatility(equitySurface(selected,InterpolationMethod.LINEAR,ExtrapolationMethod.LINEAR),DupireLocalVolatility.LocalVolatilityFormula.GATHERAL_FROM_IMPLIED_VOLATILITIES,.05,.05,0,DupireLocalVolatility.NegativeLocalVarianceHandling.THROW_EXCEPTION);
		final RandomVariableDifferentiable value = (RandomVariableDifferentiable)selectedLocal.getValueAsRandomVariable(1.5,100);
		assertTrue(value.getValues() instanceof RandomVariableFromFloatArray);
		final RandomVariable derivative = value.getGradient().get(selected.getID());
		assertNotNull(derivative,"Passive local-volatility mask must retain selected quote identity.");
		assertEquals(1,derivative.get(0),4E-5);
		assertEquals(1,derivative.get(1),4E-5);
	}

	@Test
	public void publicPriceConversionsCapsAndSwaptionsRetainFloatForwardBackend() {
		final RandomVariable quote = scenarios(.2,.3);
		final Scalar zero = new Scalar(0);
		final ForwardCurve forward = forward();
		final DiscountCurve discount = constantCurve("d",scenarios(1,1));
		final CapletVolatilitiesParametric parametric = new CapletVolatilitiesParametric("v",DATE,forward,discount,zero,zero,new Scalar(.3),quote,1);
		final RandomVariable caplet = parametric.getValueAsRandomVariable(1,.04,QuotingConvention.PRICE);
		final double first = AnalyticFormulas.blackScholesGeneralizedOptionValue(.04,.2,1,.04,.5), second = AnalyticFormulas.blackScholesGeneralizedOptionValue(.04,.3,1,.04,.5);
		assertFloat(caplet,first,second,2E-8);
		final CapletVolatilitiesParametricDisplacedFourParameterAnalytic displaced = new CapletVolatilitiesParametricDisplacedFourParameterAnalytic("s",DATE,forward,discount,new Scalar(.01),true,zero,zero,new Scalar(.3),quote,1);
		assertFloat(displaced.getValueAsRandomVariable(1,.04,QuotingConvention.PRICE),AnalyticFormulas.blackScholesGeneralizedOptionValue(.05,.2,1,.05,.5),AnalyticFormulas.blackScholesGeneralizedOptionValue(.05,.3,1,.05,.5),2E-8);
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols(new RandomVariableFromArrayFactory(false)).addCurve("d",discount).addCurve("f",forward).addVolatilitySurfaces(parametric);
		final Cap cap = new Cap(new RegularSchedule(new TimeDiscretizationFromArray(1,1,.5)),"f",.04,false,"d","v");
		assertFloat(cap.getValueAsPriceAsRandomVariable(0,model),first,second,2E-8);
		final SwaptionATMMarketDataFromArray swaptions = new SwaptionATMMarketDataFromArray(forward,discount,new double[] {1},new double[] {1},.5,new RandomVariable[][] {{quote}});
		assertFloat(swaptions.getValueAsRandomVariable(1,1,.5,.04),2*first,2*second,3E-8);
	}

	private static OptionSurfaceDataInterpolated equitySurface(final RandomVariable quote, final InterpolationMethod method, final ExtrapolationMethod extrapolation) {
		final OptionSmileData[] smiles = new OptionSmileData[2];
		for(int i=0; i<2; i++) { smiles[i] = new OptionSmileData("equity",DATE,new double[] {80,100,120},i+1,new RandomVariable[] {quote,quote,quote},QuotingConvention.VOLATILITYLOGNORMAL); }
		return new OptionSurfaceDataInterpolated(smiles,constantCurve("d",scenarios(1,1)),constantCurve("equity",scenarios(100,100)),method,extrapolation,method,extrapolation);
	}
	private static ForwardCurve forward() {
		final RandomVariable level = scenarios(.04,.04);
		return ForwardCurveInterpolation.createForwardCurveFromForwards("f",new double[] {0,5},new RandomVariable[] {level,level},.5);
	}
	private static DiscountCurve constantCurve(final String name, final RandomVariable value) {
		return DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors(name,new double[] {0,5},new RandomVariable[] {value,value},CurveInterpolation.InterpolationMethod.LINEAR,CurveInterpolation.ExtrapolationMethod.CONSTANT,CurveInterpolation.InterpolationEntity.VALUE);
	}
	private static RandomVariable scenarios(final double first, final double second) { return new RandomVariableFromFloatArray(0,new double[] {first,second}); }
	private static void assertFloat(final RandomVariable value, final double first, final double second, final double tolerance) {
		assertTrue(value instanceof RandomVariableFromFloatArray,"Expected FloatArray after passive public query; actual "+value.getClass().getSimpleName());
		assertTrue(!(value instanceof RandomVariableDifferentiable),"Passive valuation must not create an AAD graph.");
		assertEquals(first,value.get(0),tolerance);
		assertEquals(second,value.get(1),tolerance);
	}
}
