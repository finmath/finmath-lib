package net.finmath.marketdata.model.curves;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.locallinearregression.CurveEstimation;
import net.finmath.marketdata.model.volatility.caplet.CapTenorStructure;
import net.finmath.marketdata.model.volatility.caplet.smile.LinearSmileInterpolater;
import net.finmath.marketdata.model.volatility.caplet.tenorconversion.CorrelationProvider;
import net.finmath.marketdata.model.volatility.caplet.tenorconversion.TenorConverter;
import net.finmath.marketdata.products.ForwardRateAgreement;
import net.finmath.marketdata.products.SwapAnnuity;
import net.finmath.montecarlo.RandomVariableFromArrayFactory;
import net.finmath.montecarlo.RandomVariableFromFloatArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.FloatingpointDate;
import net.finmath.time.RegularSchedule;
import net.finmath.time.Schedule;
import net.finmath.time.TimeDiscretizationFromArray;

/** Internal passive identities must not force a selected FloatArray backend to DoubleArray. */
public class DerivedBackendPreservationTest {
	private static final LocalDate DATE = LocalDate.of(2026,1,31);

	@Test
	public void curveProductsAnnuitiesAndFrasRetainFloatValuesPerPath() {
		final RandomVariable rate = scenarios(.02,.03), forwardRate = scenarios(.04,.06);
		final DiscountCurve discount = flatDiscount("d",rate);
		final ForwardCurve forward = flatForward("f",forwardRate,.5);
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols(new RandomVariableFromArrayFactory(false)).addCurve("d",discount).addCurve("f",forward);
		final Curve product = new CurveFromProductOfCurves("p",DATE,discount,discount);
		final DiscountCurve direct = new DiscountCurveFromProductOfCurves("direct",DATE,discount,discount);
		final DiscountCurve named = new DiscountCurveFromProductOfCurves("named",DATE,"d","d");
		for(final RandomVariable value : new RandomVariable[] {product.getValueAsRandomVariable(model,1),direct.getDiscountFactorAsRandomVariable(model,1),named.getDiscountFactorAsRandomVariable(model,1)}) {
			assertFloat(value);
			for(int path=0; path<2; path++) { assertEquals(Math.exp(-2*rate.get(path)),value.get(path),2E-7); }
		}
		final RandomVariable linkedDiscount = new DiscountCurveFromForwardCurve(forward).getDiscountFactorAsRandomVariable(1);
		assertFloat(linkedDiscount);
		for(int path=0; path<2; path++) { assertEquals(Math.pow(1+.5*forwardRate.get(path),-2),linkedDiscount.get(path),2E-7); }
		final Schedule annuitySchedule = new RegularSchedule(new TimeDiscretizationFromArray(.5,2,.5));
		final RandomVariable annuity = new SwapAnnuity(annuitySchedule,"d").getValueAsRandomVariable(0,model);
		assertFloat(annuity);
		for(int path=0; path<2; path++) { assertEquals(.5*(Math.exp(-rate.get(path))+Math.exp(-1.5*rate.get(path))),annuity.get(path),2E-7); }
		final Schedule fraSchedule = new RegularSchedule(new TimeDiscretizationFromArray(.5,1,.5));
		final RandomVariable spread = scenarios(.01,.015);
		for(final boolean floating : new boolean[] {false,true}) {
			final RandomVariable fra = new ForwardRateAgreement(fraSchedule,spread,floating ? "f" : null,"d",true).getValueAsRandomVariable(0,model);
			assertFloat(fra);
			for(int path=0; path<2; path++) {
				final double f = floating ? forwardRate.get(path) : 0;
				assertEquals(.5*(f-spread.get(path))/(1+.5*f)*Math.exp(-.5*rate.get(path)),fra.get(path),2E-8);
			}
		}
	}

	@Test
	public void bothComponentOrdersPreserveSelectedFloatAadLeafIdentity() {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory(new RandomVariableFromArrayFactory(false));
		final RandomVariableDifferentiable rate = (RandomVariableDifferentiable)factory.createRandomVariable(0,new double[] {.02,.03});
		final DiscountCurve active = flatDiscount("active",rate), passive = flatDiscount("passive",scenarios(.01,.015));
		for(final boolean activeFirst : new boolean[] {false,true}) {
			final DiscountCurve first = activeFirst ? active : passive, second = activeFirst ? passive : active;
			for(final RandomVariable result : new RandomVariable[] {new CurveFromProductOfCurves("p",DATE,first,second).getValueAsRandomVariable(1),new DiscountCurveFromProductOfCurves("d",DATE,first,second).getDiscountFactorAsRandomVariable(1)}) {
				assertTrue(result instanceof RandomVariableDifferentiable);
				assertTrue(result.getValues() instanceof RandomVariableFromFloatArray);
				final RandomVariable derivative = ((RandomVariableDifferentiable)result).getGradient().get(rate.getID());
				assertNotNull(derivative,"Passive left operand must retain the selected Float-backed AAD input.");
				for(int path=0; path<2; path++) { assertEquals(-result.get(path),derivative.get(path),3E-7); }
			}
		}
	}

	@Test
	public void regressionAndSeasonalityRetainFloatBackend() {
		final double[] x = {0,.3,.7,1.2,1.8,2.5,3};
		final RandomVariable[] y = new RandomVariable[x.length];
		for(int i=0; i<x.length; i++) { y[i] = scenarios(2+3*x[i],5-.7*x[i]); }
		for(final CurveEstimation.Distribution kernel : CurveEstimation.Distribution.values()) {
			final RandomVariable value = new CurveEstimation(DATE,.7,x,y,new double[] {0,1,2,3},.4,kernel).getRegressionCurve().getValueAsRandomVariable(1.5);
			assertFloat(value);
			assertEquals(6.5,value.get(0),4E-5);
			assertEquals(3.95,value.get(1),4E-5);
		}
		final Map<LocalDate,RandomVariable> history = new HashMap<>();
		for(int i=0; i<=24; i++) { history.put(DATE.minusMonths(24-i),scenarios(100*Math.exp(.02*i/12),120*Math.exp(.03*i/12))); }
		final RandomVariable seasonal = new SeasonalCurve("season",DATE,history,1).getValueAsRandomVariable(.2);
		assertFloat(seasonal);
		assertEquals(1,seasonal.get(0),3E-6);
		assertEquals(1,seasonal.get(1),3E-6);
		final Map<LocalDate,RandomVariable> fixings = new HashMap<>(), rates = new HashMap<>();
		fixings.put(DATE,scenarios(100,120));
		rates.put(DATE.plusYears(1),scenarios(0,0));
		final Map<String,RandomVariable> adjustments = new HashMap<>();
		for(final String month : new String[] {"january","february","march","april","may","june","july","august","september","october","november","december"}) { adjustments.put(month,scenarios(0,0)); }
		adjustments.put("february",scenarios(.12,.06));
		final Curve index = CurveFactory.createIndexCurveWithSeasonality("CPI",DATE,fixings,adjustments,null,rates,null,null);
		final RandomVariable value = index.getValueAsRandomVariable(FloatingpointDate.getFloatingPointDateFromDate(DATE,DATE.plusMonths(1)));
		assertFloat(value);
		assertEquals(100*Math.exp(.01),value.get(0),4E-5);
		assertEquals(120*Math.exp(.005),value.get(1),4E-5);
	}

	@Test
	public void smileAndTenorVarianceAggregationRetainFloatBackend() throws Exception {
		final RandomVariable[][] quotes = {{scenarios(.2,.3),scenarios(.4,.5)}};
		final LinearSmileInterpolater smile = new LinearSmileInterpolater(quotes,new RandomVariable[] {scenarios(.01,.02),scenarios(.03,.04)});
		final RandomVariable smileValue = smile.calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(scenarios(.02,.03),0);
		assertFloat(smileValue);
		assertEquals(.3,smileValue.get(0),1E-7);
		assertEquals(.4,smileValue.get(1),1E-7);
		final ForwardCurve shortCurve = flatForward("Forward_EUR_3M",scenarios(.04,.05),.25), longCurve = flatForward("Forward_EUR_6M",scenarios(.04,.05),.5);
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols(new RandomVariableFromArrayFactory(false)).addCurve("EUR_OIS",flatDiscount("EUR_OIS",scenarios(.02,.03))).addCurve(shortCurve.getName(),shortCurve).addCurve(longCurve.getName(),longCurve);
		final RandomVariable rho = scenarios(.3,.6), volatility = scenarios(.2,.3);
		final CorrelationProvider correlation = CorrelationProvider.fromRandomVariable((tenor,first,second,snapshot,index) -> first == second ? new Scalar(1) : rho);
		final RandomVariable[][] input = {{volatility},{volatility},{volatility}};
		final RandomVariable converted = new TenorConverter(correlation,3,6,new double[] {.25,.5,.75},new RandomVariable[] {scenarios(.04,.05)},input,CapTenorStructure.EUR,model,"OIS","3M","6M").convertTenorAsRandomVariable()[0][0];
		assertFloat(converted);
		for(int path=0; path<2; path++) {
			final double f = shortCurve.getForwardAsRandomVariable(model,.5).get(path), weight = .5*(1+.5*f)/(1+.25*f);
			assertEquals(volatility.get(path)*weight*Math.sqrt(2*(1+rho.get(path))),converted.get(path),2E-7);
		}
	}

	private static DiscountCurve flatDiscount(final String name, final RandomVariable rate) {
		return new DiscountCurveNelsonSiegelSvensson(name,DATE,new RandomVariable[] {rate,new Scalar(0),new Scalar(0),new Scalar(0),new Scalar(1),new Scalar(1)},1);
	}
	private static ForwardCurve flatForward(final String name, final RandomVariable rate, final double tenor) {
		return ForwardCurveInterpolation.createForwardCurveFromForwards(name,new double[] {0,2},new RandomVariable[] {rate,rate},tenor);
	}
	private static RandomVariable scenarios(final double first, final double second) { return new RandomVariableFromFloatArray(0,new double[] {first,second}); }
	private static void assertFloat(final RandomVariable value) {
		assertTrue(value instanceof RandomVariableFromFloatArray,"Derived passive result must retain FloatArray; actual "+value.getClass().getSimpleName());
		assertTrue(!(value instanceof RandomVariableDifferentiable),"Passive derived valuation must not construct an AAD graph.");
	}
}
