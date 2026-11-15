package net.finmath.marketdata.model.volatility.caplet.tenorconversion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.Test;

import net.finmath.exception.CalculationException;
import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.DiscountCurveNelsonSiegelSvensson;
import net.finmath.marketdata.model.curves.ForwardCurveInterpolation;
import net.finmath.marketdata.model.volatility.caplet.CapTenorStructure;
import net.finmath.marketdata.model.volatility.caplet.CapVolMarketData;
import net.finmath.marketdata.model.volatility.caplet.smile.LinearSmileInterpolater;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;

/** Independent derivative and domain tests for caplet metadata, smile and tenor conversion. */
public class CapletTenorAADTest {
	private static final LocalDate DATE = LocalDate.of(2026,11,13);
	private final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();

	@Test
	public void metadataSnapshotsRetainEconomicInputs() {
		final RandomVariable strike = factory.createRandomVariable(.02), vol = factory.createRandomVariable(.3), shift = factory.createRandomVariable(.01);
		final RandomVariable[][] matrix = {{vol}};
		final int[] expiries = {12};
		final CapVolMarketData data = new CapVolMarketData("3M","OIS",CapTenorStructure.EUR,expiries,new RandomVariable[] {strike},matrix,shift,3);
		matrix[0][0] = passive(.9);
		expiries[0] = 24;
		assertSame(vol,data.getCapVolDataAsRandomVariable(0,0));
		assertSame(strike,data.getStrikeAsRandomVariable(0));
		assertSame(shift,data.getShiftAsRandomVariable());
		assertEquals(12,data.getMaxExpiryInMonths());
		assertEquals(0,data.getColumnIndex(.02));
		assertSame(vol,data.getCapVolDataAsRandomVariable(12,.02));
		final CapVolMarketData snapshot = data.snapshot();
		data.setCapVolMatrixEntry(0,0,passive(.4));
		data.getVolMatrixAsRandomVariable()[0][0] = passive(.8);
		assertEquals(.4,data.getCapVolDataAsRandomVariable(0,0).doubleValue(),0);
		assertSame(vol,snapshot.getCapVolDataAsRandomVariable(0,0));
		assertEquals("3M",CapVolMarketData.getOffsetCodeFromIndex("EUR3M"));
	}

	@Test
	public void linearSmilePrimitiveParityAndActiveStrikeNodes() {
		final double[] strikes = {.01,.03,.05};
		final double[][] vols = {{.3,.2,.25},{.3,0,.25}};
		final RandomVariable[][] quotes = new RandomVariable[2][3];
		for(int row=0; row<2; row++) { for(int column=0; column<3; column++) { quotes[row][column] = factory.createRandomVariable(vols[row][column]); } }
		final LinearSmileInterpolater smile = new LinearSmileInterpolater(quotes,strikes);
		final net.finmath.marketdata.model.volatility.caplet.smile.LinearSmileInterpolater primitive = new net.finmath.marketdata.model.volatility.caplet.smile.LinearSmileInterpolater(vols,strikes);
		for(int row=0; row<2; row++) {
			for(final double strike : new double[] {0,.01,.02,.03,.04,.05,.06}) {
				assertEquals(primitive.calculateInterpolatedExtrapolatedSmileVolatility(strike,row),smile.calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(strike,row).doubleValue(),1E-15);
			}
		}
		final RandomVariableDifferentiable left = active(.01), right = active(.03), query = active(.02), v0 = active(.3), v1 = active(.2);
		final RandomVariableDifferentiable value = (RandomVariableDifferentiable)new LinearSmileInterpolater(new RandomVariable[][] {{v0,v1}},new RandomVariable[] {left,right})
				.calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(query,0);
		final Map<Long,RandomVariable> gradient = value.getGradient();
		assertEquals(.25,value.doubleValue(),1E-15);
		assertEquals(-5,gradient.get(query.getID()).doubleValue(),1E-13);
		assertEquals(2.5,gradient.get(left.getID()).doubleValue(),1E-13);
		assertEquals(2.5,gradient.get(right.getID()).doubleValue(),1E-13);
		assertEquals(.5,gradient.get(v0.getID()).doubleValue(),1E-15);
		assertEquals(.5,gradient.get(v1.getID()).doubleValue(),1E-15);
	}

	@Test
	public void pathwiseSmileSentinelAndExactKnotConvention() {
		final RandomVariableDifferentiable rightQuote = (RandomVariableDifferentiable)factory.createRandomVariable(0,new double[] {.2,0});
		final RandomVariableDifferentiable query = active(.02);
		final LinearSmileInterpolater smile = new LinearSmileInterpolater(new RandomVariable[][] {{passive(.3),rightQuote}},new double[] {.01,.03});
		final RandomVariableDifferentiable value = (RandomVariableDifferentiable)smile.calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(query,0);
		assertEquals(.25,value.get(0),1E-15);
		assertEquals(.3,value.get(1),1E-15);
		final Map<Long,RandomVariable> gradient = value.getGradient();
		assertEquals(.5,gradient.get(rightQuote.getID()).get(0),1E-15);
		assertEquals(0,gradient.get(rightQuote.getID()).get(1),0);
		assertEquals(0,gradient.get(query.getID()).get(1),0);
		final RandomVariableDifferentiable knot = active(.01);
		final RandomVariableDifferentiable atKnot = (RandomVariableDifferentiable)smile.calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(knot,0);
		assertEquals(0,atKnot.getGradient().get(knot.getID()).get(0),0);
	}

	@Test
	public void longTenorDistinctCurvesAndShortTenorRoundTrip() throws Exception {
		final RandomVariableDifferentiable oldForward = active(.02), newForward = active(.03), volatility = active(.2), rho = active(.6);
		final AnalyticModel model = model(oldForward,newForward);
		final CorrelationProvider provider = CorrelationProvider.fromRandomVariable((tenor,first,second,context,index) -> first == second ? passive(1) : rho);
		final double[] times = {.25,.5,.75,1,1.25,1.5,1.75};
		final RandomVariable[][] matrix = flat(volatility,times.length,3);
		final RandomVariable[][] result = new TenorConverter(provider,3,6,times,new double[] {.01,.03,.05},matrix,CapTenorStructure.EUR,model,"OIS","OLD","NEW").convertTenorAsRandomVariable();
		final double weight = .5*(1+.5*.03)/(1+.25*.02)*.02/.03;
		final double expected = .2*weight*Math.sqrt(2+2*.6);
		assertEquals(3,result.length);
		final RandomVariableDifferentiable value = (RandomVariableDifferentiable)result[0][1];
		assertEquals(expected,value.doubleValue(),1E-14);
		final Map<Long,RandomVariable> gradient = value.getGradient();
		assertEquals(weight*Math.sqrt(3.2),gradient.get(volatility.getID()).doubleValue(),1E-13);
		assertEquals(.2*weight/Math.sqrt(3.2),gradient.get(rho.getID()).doubleValue(),1E-13);
		assertEquals(expected*(.5/(1+.5*.03)-1/.03),gradient.get(newForward.getID()).doubleValue(),1E-12);
		assertEquals(expected*(1/.02-.25/(1+.25*.02)),gradient.get(oldForward.getID()).doubleValue(),1E-12);
		final RandomVariable[][] recovered = new TenorConverter(provider,6,3,new double[] {.5,1,1.5},new double[] {.01,.03,.05},result,
				CapTenorStructure.EUR,model,"OIS","NEW","OLD").convertTenorAsRandomVariable();
		assertEquals(7,recovered.length);
		for(final RandomVariable[] row : recovered) {
			for(final RandomVariable entry : row) {
				assertEquals(.2,entry.doubleValue(),1E-14);
				final Map<Long,RandomVariable> recoveredGradient = ((RandomVariableDifferentiable)entry).getGradient();
				assertEquals(1,recoveredGradient.get(volatility.getID()).doubleValue(),1E-13);
				assertEquals(0,recoveredGradient.get(rho.getID()).doubleValue(),1E-13);
			}
		}
	}

	@Test
	public void tenorConversionFiniteDifferencesAndDomains() throws Exception {
		final RandomVariableDifferentiable rho = active(.4);
		final RandomVariable[][] matrix = flat(passive(.2),7,2);
		final double[] times = {.25,.5,.75,1,1.25,1.5,1.75};
		final AnalyticModel model = model(passive(.02),passive(.03));
		final CorrelationProvider provider = CorrelationProvider.fromRandomVariable((tenor,first,second,context,index) -> first == second ? passive(1) : rho);
		final RandomVariableDifferentiable value = (RandomVariableDifferentiable)new TenorConverter(provider,3,6,times,new double[] {.01,.05},matrix,CapTenorStructure.EUR,model,"OIS","OLD","NEW").convertTenorAsRandomVariable()[0][0];
		for(final double h : new double[] {1E-3,1E-4,1E-5}) {
			final CorrelationProvider up = CorrelationProvider.fromRandomVariable((tenor,first,second,context,index) -> passive(first == second ? 1 : .4+h));
			final CorrelationProvider down = CorrelationProvider.fromRandomVariable((tenor,first,second,context,index) -> passive(first == second ? 1 : .4-h));
			final double plus = new TenorConverter(up,3,6,times,new double[] {.01,.05},matrix,CapTenorStructure.EUR,model,"OIS","OLD","NEW").convertTenorAsRandomVariable()[0][0].doubleValue();
			final double minus = new TenorConverter(down,3,6,times,new double[] {.01,.05},matrix,CapTenorStructure.EUR,model,"OIS","OLD","NEW").convertTenorAsRandomVariable()[0][0].doubleValue();
			assertEquals((plus-minus)/(2*h),value.getGradient().get(rho.getID()).doubleValue(),1E-8);
		}
		assertThrows(CalculationException.class,() -> new TenorConverter(provider,3,3,times,new double[] {.01,.05},matrix,CapTenorStructure.EUR,model,"OIS","OLD","NEW").convertTenorAsRandomVariable());
		final CorrelationProvider invalid = CorrelationProvider.fromRandomVariable((tenor,first,second,context,index) -> passive(1.1));
		assertThrows(CalculationException.class,() -> new TenorConverter(invalid,3,6,times,new double[] {.01,.05},matrix,CapTenorStructure.EUR,model,"OIS","OLD","NEW").convertTenorAsRandomVariable());
	}

	@Test
	public void closedFormCorrelationAndUnidentifiedPairDiagnostics() throws Exception {
		final RandomVariableDifferentiable longVol = active(.2*Math.sqrt(.75));
		final RandomVariableDifferentiable inferred = (RandomVariableDifferentiable)CorrelationProviderTenorBasis.inferCorrelation(passive(.5),passive(.5),passive(.2),passive(.2),longVol);
		assertEquals(.5,inferred.doubleValue(),1E-14);
		assertEquals(longVol.doubleValue()/(.25*.04),inferred.getGradient().get(longVol.getID()).doubleValue(),1E-12);
		assertThrows(CalculationException.class,() -> CorrelationProviderTenorBasis.inferCorrelation(passive(.5),passive(.5),passive(0),passive(.2),longVol));
		assertThrows(CalculationException.class,() -> CorrelationProviderTenorBasis.inferCorrelation(passive(.5),passive(.5),passive(.2),passive(.2),passive(.5)));
		final CapVolMarketData data3M = new CapVolMarketData("3M","OIS",CapTenorStructure.EUR,new int[] {12},new double[] {.02},flat(passive(.2),1,1),0,3);
		final CapVolMarketData data6M = new CapVolMarketData("6M","OIS",CapTenorStructure.EUR,new int[] {12},new double[] {.02},flat(passive(.2),1,1),0,6);
		final CorrelationProviderTenorBasis provider = new CorrelationProviderTenorBasis(data3M,data6M);
		assertThrows(CalculationException.class,() -> provider.get3MCorrelationAsRandomVariable(.25,.5,null));
		assertThrows(CalculationException.class,() -> provider.get6MCorrelationAsRandomVariable(.5,1,null));
		assertThrows(CalculationException.class,() -> provider.getCorrelationAsRandomVariable(1,.25,.5,null,"OIS"));
		assertEquals(1,provider.get3MCorrelationAsRandomVariable(.5,.5,null).doubleValue(),0);
	}

	@Test
	public void primitiveLongTenorValueParityWhereCurvesCoincide() throws Exception {
		final double[] times = {.25,.5,.75,1,1.25,1.5,1.75}, strikes = {.01,.03,.05};
		final double[][] volatilities = new double[times.length][strikes.length];
		for(int row=0; row<times.length; row++) { java.util.Arrays.fill(volatilities[row],.2); }
		final net.finmath.marketdata.model.AnalyticModel primitiveModel = new net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols().addCurves(
				new net.finmath.marketdata.model.curves.DiscountCurveNelsonSiegelSvensson("EUR_OIS",DATE,new double[] {.02,0,0,0,1,1},1),
				net.finmath.marketdata.model.curves.ForwardCurveInterpolation.createForwardCurveFromForwards("Forward_EUR_OLD",new double[] {0,5},new double[] {.02,.02},.25),
				net.finmath.marketdata.model.curves.ForwardCurveInterpolation.createForwardCurveFromForwards("Forward_EUR_NEW",new double[] {0,5},new double[] {.02,.02},.5));
		final net.finmath.marketdata.model.volatility.caplet.tenorconversion.CorrelationProvider primitiveCorrelation = (tenor,first,second,context,index) -> first == second ? 1 : .4;
		final double[][] primitive = new net.finmath.marketdata.model.volatility.caplet.tenorconversion.TenorConverter(primitiveCorrelation,3,6,times,strikes,volatilities,
				net.finmath.marketdata.model.volatility.caplet.CapTenorStructure.EUR,primitiveModel,"OIS","OLD","NEW").convertTenor();
		final CorrelationProvider correlation = CorrelationProvider.fromRandomVariable((tenor,first,second,context,index) -> passive(first == second ? 1 : .4));
		final RandomVariable[][] actual = new TenorConverter(correlation,3,6,times,strikes,flat(passive(.2),times.length,strikes.length),
				CapTenorStructure.EUR,model(passive(.02),passive(.02)),"OIS","OLD","NEW").convertTenorAsRandomVariable();
		for(int row=0; row<actual.length; row++) {
			for(int column=0; column<actual[row].length; column++) { assertEquals(primitive[row][column],actual[row][column].doubleValue(),1E-14); }
		}
	}

	@Test
	public void pathwiseTenorCorrelationsAndGradients() throws Exception {
		final RandomVariableDifferentiable rho = (RandomVariableDifferentiable)factory.createRandomVariable(0,new double[] {0,.6});
		final CorrelationProvider provider = CorrelationProvider.fromRandomVariable((tenor,first,second,context,index) -> first == second ? passive(1) : rho);
		final RandomVariableDifferentiable value = (RandomVariableDifferentiable)new TenorConverter(provider,3,6,new double[] {.25,.5,.75},new double[] {.01,.05},flat(passive(.2),3,2),
				CapTenorStructure.EUR,model(passive(.02),passive(.03)),"OIS","OLD","NEW").convertTenorAsRandomVariable()[0][0];
		final double weight = .5*(1+.5*.03)/(1+.25*.02)*.02/.03;
		for(int path=0; path<2; path++) {
			assertEquals(.2*weight*Math.sqrt(2+2*rho.get(path)),value.get(path),1E-14);
			assertEquals(.2*weight/Math.sqrt(2+2*rho.get(path)),value.getGradient().get(rho.getID()).get(path),1E-14);
		}
	}

	@Test
	public void shiftedLognormalDiffusionUnitsAndShiftGradients() throws Exception {
		final RandomVariableDifferentiable oldShift = active(.01), newShift = active(.02);
		final CorrelationProvider correlation = CorrelationProvider.fromRandomVariable((tenor,first,second,context,index) -> passive(first == second ? 1 : .6));
		final RandomVariableDifferentiable value = (RandomVariableDifferentiable)new TenorConverter(correlation,3,6,new double[] {.25,.5,.75},
				new RandomVariable[] {passive(.01),passive(.05)},flat(passive(.2),3,2),CapTenorStructure.EUR,model(passive(.02),passive(.03)),"OIS","OLD","NEW",oldShift,newShift).convertTenorAsRandomVariable()[0][0];
		final double expected = .2*.5*(1+.5*.03)/(1+.25*.02)*(.02+.01)/(.03+.02)*Math.sqrt(3.2);
		assertEquals(expected,value.doubleValue(),1E-14);
		assertEquals(expected/.03,value.getGradient().get(oldShift.getID()).doubleValue(),1E-12);
		assertEquals(-expected/.05,value.getGradient().get(newShift.getID()).doubleValue(),1E-12);
		// Independent diffusion chain rule for two perfectly correlated compounded forwards.
		final double forward = .02, shortTenor = .25, longTenor = .5;
		final double compound = (Math.pow(1+shortTenor*forward,2)-1)/longTenor;
		final CorrelationProvider perfect = CorrelationProvider.fromRandomVariable((tenor,first,second,context,index) -> passive(1));
		final double converted = new TenorConverter(perfect,3,6,new double[] {.25,.5,.75},new double[] {.01,.05},flat(passive(.2),3,2),
				CapTenorStructure.EUR,model(passive(forward),passive(compound)),"OIS","OLD","NEW").convertTenorAsRandomVariable()[0][0].doubleValue();
		final double derivativeOfCompoundedForward = 2*shortTenor*(1+shortTenor*forward)/longTenor;
		assertEquals(.2*forward/compound*derivativeOfCompoundedForward,converted,1E-13);
	}

	private AnalyticModel model(final RandomVariable oldForward, final RandomVariable newForward) {
		final DiscountCurveNelsonSiegelSvensson discount = new DiscountCurveNelsonSiegelSvensson("EUR_OIS",DATE,
				new RandomVariable[] {passive(.02),passive(0),passive(0),passive(0),passive(1),passive(1)},1);
		return new AnalyticModelFromCurvesAndVols(DATE).addCurves(discount,
				ForwardCurveInterpolation.createForwardCurveFromForwards("Forward_EUR_OLD",new double[] {0,5},new RandomVariable[] {oldForward,oldForward},.25),
				ForwardCurveInterpolation.createForwardCurveFromForwards("Forward_EUR_NEW",new double[] {0,5},new RandomVariable[] {newForward,newForward},.5));
	}

	private RandomVariableDifferentiable active(final double value) { return (RandomVariableDifferentiable)factory.createRandomVariable(value); }
	private static RandomVariable passive(final double value) { return new RandomVariableFromDoubleArray(value); }
	private static RandomVariable[][] flat(final RandomVariable value, final int rows, final int columns) {
		final RandomVariable[][] result = new RandomVariable[rows][columns];
		for(int row=0; row<rows; row++) { for(int column=0; column<columns; column++) { result[row][column] = value; } }
		return result;
	}
}
