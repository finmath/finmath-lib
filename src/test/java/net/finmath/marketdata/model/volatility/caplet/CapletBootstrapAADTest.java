package net.finmath.marketdata.model.volatility.caplet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.Test;

import net.finmath.exception.CalculationException;
import net.finmath.functions.AnalyticFormulas;
import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.CurveInterpolation.ExtrapolationMethod;
import net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationEntity;
import net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationMethod;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata.model.curves.ForwardCurveInterpolation;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.RegularSchedule;
import net.finmath.time.TimeDiscretizationFromArray;

/** Coupled cap bootstrap round trips and implicit quote/curve/strike/shift derivatives. */
public class CapletBootstrapAADTest {
	private static final LocalDate REFERENCE = LocalDate.of(2026, 1, 2);
	private static final RandomVariableDifferentiableAADFactory AAD = new RandomVariableDifferentiableAADFactory();

	@Test
	public void surfaceSmileAndQuoteConversionKeepDependencies() {
		final RandomVariableDifferentiable volatility = AAD.createRandomVariable(0.2);
		final AnalyticModel model = model(new Scalar(0.03), 0.0, new Scalar(0.02));
		final CapletVolatilitySurface surface = new CapletVolatilitySurface("surface", REFERENCE,
				new RandomVariable[][] { { volatility, new Scalar(0.3) } }, new double[] { 0.5 }, new double[] { 0.02, 0.04 },
				model.getForwardCurve("Forward_EUR_6M"), QuotingConvention.VOLATILITYLOGNORMAL, model.getDiscountCurve("EUR_OIS"));
		final RandomVariable quote = surface.getValueAsRandomVariable(model, 0.5, 0.03, QuotingConvention.VOLATILITYLOGNORMAL);
		assertEquals(0.25, quote.doubleValue(), 1E-14);
		assertEquals(0.5, derivative(quote, volatility), 1E-14);
		final RandomVariable price = surface.getValueAsRandomVariable(model, 0.5, 0.03, QuotingConvention.PRICE);
		assertEquals(AnalyticFormulas.blackScholesGeneralizedOptionValue(0.03, 0.25, 0.5, 0.03, 0.5*Math.exp(-0.02)), price.doubleValue(), 1E-13);
		assertEquals(price.doubleValue(), surface.getValueAsRandomVariable(0.5, 0.03, QuotingConvention.PRICE).doubleValue(), 1E-14);
	}

	@Test
	public void shiftedCapAndInversePreserveShiftAndZeroVolatilityIntrinsic() {
		final RandomVariableDifferentiable shift = AAD.createRandomVariable(0.02), volatility = AAD.createRandomVariable(0.2);
		final AnalyticModel model = model(new Scalar(0.03), 0.0, new Scalar(0.02));
		final CapletVolatilitySurface surface = new CapletVolatilitySurface("surface", REFERENCE, volatility, new double[] { 0.5, 1 }, new double[] { 0.02, 0.04 }, model.getForwardCurve("Forward_EUR_6M"), QuotingConvention.VOLATILITYLOGNORMAL, model.getDiscountCurve("EUR_OIS"));
		final CapShiftedVol cap = new CapShiftedVol(new RegularSchedule(new TimeDiscretizationFromArray(0.5, 1.0)), "Forward_EUR_6M", 0.025, false, "EUR_OIS", "surface", shift);
		final RandomVariable price = cap.getValueAsPriceAsRandomVariable(0, model.addVolatilitySurfaces(surface));
		assertEquals(AnalyticFormulas.blackScholesGeneralizedOptionValue(0.05, 0.2, 0.5, 0.045, 0.5*Math.exp(-0.02)), price.doubleValue(), 1E-14);
		final RandomVariable implied = cap.getImpliedVolatilityAsRandomVariable(0, model.addVolatilitySurfaces(surface), QuotingConvention.VOLATILITYLOGNORMAL);
		assertEquals(0.2, implied.doubleValue(), 1E-10);
		assertEquals(1, derivative(implied, volatility), 1E-9);
		assertEquals(0, derivative(implied, shift), 1E-9);
		final CapletVolatilitySurface zero = new CapletVolatilitySurface("surface", REFERENCE, 0, new double[] { 0.5, 1 }, new double[] { 0.02, 0.04 }, model.getForwardCurve("Forward_EUR_6M"), QuotingConvention.VOLATILITYLOGNORMAL, model.getDiscountCurve("EUR_OIS"));
		assertEquals(0.005*0.5*Math.exp(-0.02), cap.getValueAsPriceAsRandomVariable(0, model.addVolatilitySurfaces(zero)).doubleValue(), 1E-14);
	}

	@Test
	public void coupledSmileBootstrapRepricesAllQuotesAndPreservesQuoteRisk() throws CalculationException {
		final RandomVariableDifferentiable first = AAD.createRandomVariable(0.21), second = AAD.createRandomVariable(0.23);
		final CapVolMarketData data = data(first, second, new Scalar(0.02), new Scalar(0.035));
		final CapletVolBootstrapping bootstrap = new CapletVolBootstrapping(data, model(new Scalar(0.03), 0.006, new Scalar(0.02)));
		final RandomVariable[][] fitted = bootstrap.getCapletVolMatrixAsRandomVariable();
		final RandomVariable[][] roundTrip = bootstrap.calculateCapVolsFromCapletVolsAsRandomVariable(fitted);
		for(int row=0; row<2; row++) { for(int column=0; column<3; column++) { assertEquals(data.getCapVolDataAsRandomVariable(row, column).doubleValue(), roundTrip[row][column].doubleValue(), 1E-9); } }
		assertEquals(1, derivative(roundTrip[0][1], first), 2E-8);
		assertEquals(1, derivative(roundTrip[1][1], second), 2E-8);
		assertEquals(0, derivative(roundTrip[1][1], first), 2E-8);
		final double expectedFirst = derivative(fitted[2][1], first), expectedSecond = derivative(fitted[2][1], second);
		for(final double bump : new double[] { 1E-4, 1E-5, 1E-6 }) {
			assertEquals(expectedFirst, (lastVol(0.21+bump,0.23,0.02,0.035,0.03)-lastVol(0.21-bump,0.23,0.02,0.035,0.03))/(2*bump), 2E-5);
			assertEquals(expectedSecond, (lastVol(0.21,0.23+bump,0.02,0.035,0.03)-lastVol(0.21,0.23-bump,0.02,0.035,0.03))/(2*bump), 2E-5);
		}
		assertEquals(0.21, data.getCapVolDataAsRandomVariable(0,1).doubleValue(), 0);
	}

	@Test
	public void bootstrapRetainsActiveShiftStrikeAndCurveInputs() throws CalculationException {
		final RandomVariableDifferentiable shift = AAD.createRandomVariable(0.02), strike = AAD.createRandomVariable(0.035), forward = AAD.createRandomVariable(0.03);
		final RandomVariable value = new CapletVolBootstrapping(data(new Scalar(0.21), new Scalar(0.23), shift, strike), model(forward,0.006,new Scalar(0.02))).getCapletVolMatrixAsRandomVariable()[2][1];
		final double shiftRisk = derivative(value,shift), strikeRisk = derivative(value,strike), forwardRisk = derivative(value,forward);
		for(final double bump : new double[] { 1E-4, 1E-5, 1E-6 }) {
			assertEquals(shiftRisk, (lastVol(.21,.23,.02+bump,.035,.03)-lastVol(.21,.23,.02-bump,.035,.03))/(2*bump), 2E-5);
			assertEquals(strikeRisk, (lastVol(.21,.23,.02,.035+bump,.03)-lastVol(.21,.23,.02,.035-bump,.03))/(2*bump), 2E-5);
			assertEquals(forwardRisk, (lastVol(.21,.23,.02,.035,.03+bump)-lastVol(.21,.23,.02,.035,.03-bump))/(2*bump), 2E-5);
		}
	}

	@Test
	public void scenarioBootstrapMatchesSeparateScalarCalibrations() throws CalculationException {
		final RandomVariable second = new RandomVariableFromDoubleArray(0, new double[] { 0.23, 0.25 });
		final RandomVariable value = new CapletVolBootstrapping(data(new Scalar(.21),second,new Scalar(.02),new Scalar(.035)),model(new Scalar(.03),.006,new Scalar(.02))).getCapletVolMatrixAsRandomVariable()[2][1];
		assertEquals(lastVol(.21,.23,.02,.035,.03),value.get(0),1E-9);
		assertEquals(lastVol(.21,.25,.02,.035,.03),value.get(1),1E-9);
	}

	@Test
	public void invalidCalibrationAndSnapshotMutationAreDiagnosed() throws CalculationException {
		final CapVolMarketData data = data(new Scalar(.21),new Scalar(.23),new Scalar(.02),new Scalar(.035));
		final CapletVolBootstrapping snapshot = new CapletVolBootstrapping(data,model(new Scalar(.03),.006,new Scalar(.02)));
		data.setCapVolMatrixEntry(0,1,new Scalar(0));
		assertEquals(.21,snapshot.calculateCapVolsFromCapletVolsAsRandomVariable(snapshot.getCapletVolMatrixAsRandomVariable())[0][1].doubleValue(),1E-9);
		assertThrows(IllegalArgumentException.class, () -> new CapletVolBootstrapping(data,model(new Scalar(.03),.006,new Scalar(.02))).getCapletVolMatrixAsRandomVariable());
	}

	@Test
	public void resultDiagnosticsAndSnapshotGraphOwnership() throws CalculationException {
		final RandomVariableDifferentiable oldQuote = AAD.createRandomVariable(.21), newQuote = AAD.createRandomVariable(.21);
		final CapVolMarketData data = data(oldQuote,new Scalar(.23),new Scalar(.02),new Scalar(.035));
		final AnalyticModel model = model(new Scalar(.03),.006,new Scalar(.02));
		final CapletVolBootstrapping.BootstrapResult oldResult = new CapletVolBootstrapping(data,model).getResult();
		assertEquals(2,oldResult.getDiagnostics().size());
		assertEquals(12,oldResult.getDiagnostics().get(0).getExpiryInMonths());
		assertEquals(24,oldResult.getDiagnostics().get(1).getExpiryInMonths());
		for(final CapletVolBootstrapping.BlockDiagnostics block : oldResult.getDiagnostics()) {
			assertTrue(block.isConverged()); assertTrue(block.isExactDerivative());
			assertEquals("ANALYTIC_IMPLICIT",block.getDerivativeMethod());
			assertTrue(block.getResidualNorms()[0]<1E-10);
			assertTrue(block.getConditionNumbers()[0]>=1 && block.getConditionNumbers()[0]<1E10);
			final double[] norms = block.getResidualNorms(); norms[0] = 99;
			assertTrue(block.getResidualNorms()[0]<1E-10);
		}
		data.setCapVolMatrixEntry(0,1,newQuote);
		final CapletVolBootstrapping.BootstrapResult newResult = new CapletVolBootstrapping(data,model).getResult();
		final RandomVariable oldValue = oldResult.getCapletVolatilities()[2][1], newValue = newResult.getCapletVolatilities()[2][1];
		assertEquals(oldValue.doubleValue(),newValue.doubleValue(),1E-12);
		assertNotNull(((RandomVariableDifferentiable)oldValue).getGradient().get(oldQuote.getID()));
		assertNotNull(((RandomVariableDifferentiable)newValue).getGradient().get(newQuote.getID()));
		assertFalse(((RandomVariableDifferentiable)newValue).getGradient().containsKey(oldQuote.getID()));
		final RandomVariable[][] copy = oldResult.getCapletVolatilities(); copy[2][1] = new Scalar(99);
		assertEquals(oldValue.doubleValue(),oldResult.getCapletVolatilities()[2][1].doubleValue(),0);
	}

	@Test
	public void tenorSwitchRetainsCorrelationAndOldQuoteDependence() throws CalculationException {
		final RandomVariableDifferentiable rho = AAD.createRandomVariable(.5), oldQuote = AAD.createRandomVariable(.2), shift = AAD.createRandomVariable(.02);
		final RandomVariable result = switchedFirstVol(rho,oldQuote,shift);
		final double shortForward = (Math.sqrt(1+.04*.5)-1)/.25;
		final double normalWeight = .5*(1+.04*.5)/(1+shortForward*.25);
		final double diffusionWeight = normalWeight*(shortForward+.02)/(.04+.02);
		assertEquals(.2*diffusionWeight*Math.sqrt(3),result.doubleValue(),2E-9);
		assertEquals(diffusionWeight*Math.sqrt(3),derivative(result,oldQuote),2E-8);
		assertEquals(.2*diffusionWeight/Math.sqrt(3),derivative(result,rho),2E-8);
		final double expectedShift = derivative(result,shift);
		for(final double bump : new double[] {1E-4,1E-5,1E-6}) {
			final double up = switchedFirstVol(new Scalar(.5),new Scalar(.2),new Scalar(.02+bump)).doubleValue();
			final double down = switchedFirstVol(new Scalar(.5),new Scalar(.2),new Scalar(.02-bump)).doubleValue();
			assertEquals(expectedShift,(up-down)/(2*bump),2E-7);
		}
	}

	@Test
	public void downwardTenorSwitchUsesDeclaredEqualShortVolatilitySelection() throws CalculationException {
		final RandomVariableDifferentiable rho = AAD.createRandomVariable(.5), oldQuote = AAD.createRandomVariable(.175);
		final RandomVariable result = downwardFirstVol(rho,oldQuote);
		final double weight = .5*(1+.035*.5)/(1+.03*.25)*(.03+.02)/(.035+.02);
		assertEquals(.175/(weight*Math.sqrt(3)),result.doubleValue(),2E-9);
		assertEquals(1/(weight*Math.sqrt(3)),derivative(result,oldQuote),2E-8);
		assertEquals(-.175/(weight*Math.pow(3,1.5)),derivative(result,rho),2E-8);
		for(final double h : new double[] {1E-4,1E-5,1E-6}) {
			assertEquals(derivative(result,oldQuote),(downwardFirstVol(new Scalar(.5),new Scalar(.175+h)).doubleValue()-downwardFirstVol(new Scalar(.5),new Scalar(.175-h)).doubleValue())/(2*h),2E-7);
			assertEquals(derivative(result,rho),(downwardFirstVol(new Scalar(.5+h),new Scalar(.175)).doubleValue()-downwardFirstVol(new Scalar(.5-h),new Scalar(.175)).doubleValue())/(2*h),2E-7);
		}
	}

	private static RandomVariable downwardFirstVol(final RandomVariable correlation, final RandomVariable quote) throws CalculationException {
		final AnalyticModel model = model(new Scalar(.035),0,new Scalar(.02)).addCurves(ForwardCurveInterpolation.createForwardCurveFromForwards(
				"Forward_EUR_3M",new double[] {0,.25,.5,1,2},new RandomVariable[] {new Scalar(.03),new Scalar(.03),new Scalar(.03),new Scalar(.03),new Scalar(.03)},.25));
		final CapVolMarketData data = new CapVolMarketData("3M","OIS","6M",CapTenorStructure.EUR,new int[] {12,24},new RandomVariable[] {new Scalar(.03)},
				new RandomVariable[][] {{quote},{new Scalar(.23)}},new Scalar(.02),3,12,6);
		final RandomVariable[][] result = new CapletVolBootstrapping(net.finmath.marketdata.model.volatility.caplet.tenorconversion.CorrelationProvider.fromRandomVariable((tenor,first,second,context,index) -> first == second ? new Scalar(1) : correlation),data,model).getCapletVolMatrixAsRandomVariable();
		for(int i=1; i<3; i++) { assertEquals(result[0][0].doubleValue(),result[i][0].doubleValue(),1E-12); }
		assertEquals(quote.doubleValue(),data.getCapVolDataAsRandomVariable(0,0).doubleValue(),0);
		return result[0][0];
	}

	private static RandomVariable switchedFirstVol(final RandomVariable correlation, final RandomVariable quote, final RandomVariable shift) throws CalculationException {
		final double shortForward = (Math.sqrt(1+.04*.5)-1)/.25;
		final AnalyticModel model = model(new Scalar(.04),0,new Scalar(.02)).addCurves(ForwardCurveInterpolation.createForwardCurveFromForwards(
				"Forward_EUR_3M",new double[] {0,.25,.5,1,2},new RandomVariable[] {new Scalar(shortForward),new Scalar(shortForward),new Scalar(shortForward),new Scalar(shortForward),new Scalar(shortForward)},.25));
		final CapVolMarketData data = new CapVolMarketData("6M","OIS","3M",CapTenorStructure.EUR,new int[] {12,24},new RandomVariable[] {new Scalar(.04)},
				new RandomVariable[][] {{quote},{new Scalar(.23)}},shift,6,12,3);
		final CapletVolBootstrapping bootstrap = new CapletVolBootstrapping(net.finmath.marketdata.model.volatility.caplet.tenorconversion.CorrelationProvider.fromRandomVariable((tenor,first,second,context,index) -> first == second ? new Scalar(1) : correlation),data,model);
		final RandomVariable result = bootstrap.getCapletVolMatrixAsRandomVariable()[0][0];
		assertEquals(quote.doubleValue(),data.getCapVolDataAsRandomVariable(0,0).doubleValue(),0,"Tenor conversion must not overwrite caller quote units.");
		return result;
	}

	private static double lastVol(final double first, final double second, final double shift, final double strike, final double forward) throws CalculationException {
		return new CapletVolBootstrapping(data(new Scalar(first),new Scalar(second),new Scalar(shift),new Scalar(strike)),model(new Scalar(forward),.006,new Scalar(.02))).getCapletVolMatrixAsRandomVariable()[2][1].doubleValue();
	}
	private static CapVolMarketData data(final RandomVariable first, final RandomVariable second, final RandomVariable shift, final RandomVariable strike) {
		return new CapVolMarketData("6M","OIS",CapTenorStructure.EUR,new int[] {12,24},new RandomVariable[] { new Scalar(.02),strike,new Scalar(.05) },new RandomVariable[][] { {new Scalar(.20),first,new Scalar(.22)}, {new Scalar(.22),second,new Scalar(.24)} },shift,6);
	}
	private static AnalyticModel model(final RandomVariable forward, final double slope, final RandomVariable discountRate) {
		final double[] times = {0,.5,1,2,3};
		final RandomVariable[] forwards = new RandomVariable[times.length], discounts = new RandomVariable[times.length];
		for(int i=0; i<times.length; i++) { forwards[i] = forward.add(slope*times[i]); discounts[i] = discountRate.mult(-times[i]).exp(); }
		final DiscountCurveInterpolation discount = DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("EUR_OIS",REFERENCE,times,discounts,new boolean[] {false,true,true,true,true},InterpolationMethod.LINEAR,ExtrapolationMethod.CONSTANT,InterpolationEntity.LOG_OF_VALUE_PER_TIME);
		return new AnalyticModelFromCurvesAndVols(new Curve[] { discount,ForwardCurveInterpolation.createForwardCurveFromForwards("Forward_EUR_6M",times,forwards,.5) });
	}
	private static double derivative(final RandomVariable value, final RandomVariableDifferentiable input) {
		final Map<Long,RandomVariable> gradient = ((RandomVariableDifferentiable)value).getGradient();
		assertNotNull(gradient.get(input.getID()),"Required economic dependency is absent.");
		return gradient.get(input.getID()).doubleValue();
	}
}
