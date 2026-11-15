package net.finmath.marketdata.calibration;

import static org.junit.Assert.*;
import java.util.Collections;
import org.junit.Test;
import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata.model.curves.ForwardCurveInterpolation;
import net.finmath.marketdata.products.*;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.RegularSchedule;
import net.finmath.time.Schedule;
import net.finmath.time.TimeDiscretizationFromArray;

public class ActiveContractInputsTest {
	@Test
	public void depositQuoteDependencyAndMaturity() {
		final RandomVariableDifferentiable q=new RandomVariableDifferentiableAADFactory().createRandomVariable(.04);
		final Schedule schedule=new RegularSchedule(new TimeDiscretizationFromArray(0,1.0));
		final Deposit deposit=new Deposit(schedule,q,"d");
		final RandomVariableDifferentiable value=(RandomVariableDifferentiable)deposit.getValueAsRandomVariable(0,model());
		assertEquals(.95,value.getGradient().get(q.getID()).doubleValue(),1E-14);
		assertEquals(.95*1.04-1,value.doubleValue(),1E-14);
		assertEquals(0,deposit.getValueAsRandomVariable(1.1,model()).doubleValue(),0);
		assertSame(q,deposit.getRateAsRandomVariable());
	}
	@Test
	public void fraForwardAndCashflowContractInputs() {
		final RandomVariableDifferentiable q=new RandomVariableDifferentiableAADFactory().createRandomVariable(.04);
		final Schedule schedule=new RegularSchedule(new TimeDiscretizationFromArray(.5,1.0));
		final RandomVariable fra=new ForwardRateAgreement(schedule,q,"f","d").getValueAsRandomVariable(0,model());
		assertEquals(-.5*Math.sqrt(.95)/(1+.03*.5),((RandomVariableDifferentiable)fra).getGradient().get(q.getID()).doubleValue(),1E-14);
		final RandomVariable forward=new Forward(.5,.5,"f",q,"d").getValueAsRandomVariable(0,model());
		assertEquals(.95,((RandomVariableDifferentiable)forward).getGradient().get(q.getID()).doubleValue(),1E-14);
		final RandomVariable marketFra=new MarketForwardRateAgreement(.5,.5,"f",q,"d").getValueAsRandomVariable(0,model());
		assertEquals((.03-.04)/(1+.03*.5)*Math.sqrt(.95),marketFra.doubleValue(),1E-14);
		assertEquals(-Math.sqrt(.95)/(1+.03*.5),((RandomVariableDifferentiable)marketFra).getGradient().get(q.getID()).doubleValue(),1E-14);
		final RandomVariable cash=new Cashflow("EUR",q,1,true,"d").getValueAsRandomVariable(0,model());
		assertEquals(-.95,((RandomVariableDifferentiable)cash).getGradient().get(q.getID()).doubleValue(),1E-14);
	}
	@Test
	public void performanceAndPortfolioComposition() {
		final RandomVariableDifferentiableAADFactory factory=new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable numerator=factory.createRandomVariable(3), denominator=factory.createRandomVariable(2);
		final Cashflow first=new Cashflow("EUR",numerator,1,false,"d"), second=new Cashflow("EUR",denominator,1,false,"d");
		final RandomVariableDifferentiable ratio=(RandomVariableDifferentiable)new Performance(first,second).getValueAsRandomVariable(0,model());
		assertEquals(1.5,ratio.doubleValue(),1E-14);
		assertEquals(.5,ratio.getGradient().get(numerator.getID()).doubleValue(),1E-14);
		assertEquals(-.75,ratio.getGradient().get(denominator.getID()).doubleValue(),1E-14);
		final Portfolio portfolio=new Portfolio(new Portfolio(first,2),Collections.singletonList(second),Collections.singletonList(-3.0));
		final RandomVariableDifferentiable value=(RandomVariableDifferentiable)portfolio.getValueAsRandomVariable(0,model());
		assertEquals(0,value.doubleValue(),1E-14);
		assertEquals(1.9,value.getGradient().get(numerator.getID()).doubleValue(),1E-14);
		assertEquals(-2.85,value.getGradient().get(denominator.getID()).doubleValue(),1E-14);
		assertThrows(UnsupportedOperationException.class,()->portfolio.getProducts().clear());
	}
	@Test
	public void swapDescriptorPreservesCouponIdentity() {
		final RandomVariableDifferentiable q=new RandomVariableDifferentiableAADFactory().createRandomVariable(.04);
		final Schedule schedule=new RegularSchedule(new TimeDiscretizationFromArray(0,1.0));
		final Swap swap=new Swap(schedule,null,q,"d",schedule,"f",new Scalar(0),"d",true);
		final SwapDescriptor descriptor=swap.getDescriptorAsRandomVariable();
		assertSame(q,((SwapLegDescriptor)descriptor.getLegReceiver()).getSpreads()[0]);
		final RandomVariableDifferentiable value=(RandomVariableDifferentiable)descriptor.toProduct().getValueAsRandomVariable(0,model());
		assertEquals(.95,value.getGradient().get(q.getID()).doubleValue(),1E-14);
		assertEquals(swap.getValueAsRandomVariable(0,model()).doubleValue(),value.doubleValue(),0);
		assertEquals(new Swap(schedule,.04,"d",schedule,"f","d").getValueAsRandomVariable(0,model()).doubleValue(),value.doubleValue(),0);
	}
	@Test
	public void specificationQuoteAndSymbolShift() throws Exception {
		final Schedule schedule=new RegularSchedule(new TimeDiscretizationFromArray(0,1.0));
		final CalibratedCurves.CalibrationSpec spec=new CalibratedCurves.CalibrationSpec("DEP1Y","deposit",schedule,null,.04,"d",null,null,0,"d","d",1);
		final AnalyticModelFromCurvesAndVols model=new AnalyticModelFromCurvesAndVols(new Curve[] {
				DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("d",new double[] {0},new double[] {1})});
		final CalibratedCurves curves=new CalibratedCurves(new CalibratedCurves.CalibrationSpec[] {spec},model,1E-12);
		assertEquals("DEP1Y",spec.getSymbol());
		assertEquals(1/1.04,curves.getModel().getDiscountCurve("d").getDiscountFactorAsRandomVariable(1).doubleValue(),1E-10);
		assertEquals(1/1.041,curves.getCloneShifted(Collections.singletonMap("DEP1Y",.001)).getModel().getDiscountCurve("d").getDiscountFactorAsRandomVariable(1).doubleValue(),1E-10);
		assertEquals(1/1.041,curves.getCloneShifted("DEP1Y",.001).getModel().getDiscountCurve("d").getDiscountFactorAsRandomVariable(1).doubleValue(),1E-10);
		assertEquals(1/1.041,curves.getCloneShiftedForRegExp("DEP.*",.001).getModel().getDiscountCurve("d").getDiscountFactorAsRandomVariable(1).doubleValue(),1E-10);
		assertEquals(1/1.04,curves.getCloneShiftedForRegExp("SWAP.*",.001).getModel().getDiscountCurve("d").getDiscountFactorAsRandomVariable(1).doubleValue(),1E-10);
		final RandomVariableDifferentiable q=new RandomVariableDifferentiableAADFactory().createRandomVariable(.04);
		final CalibratedCurves.CalibrationSpec active=new CalibratedCurves.CalibrationSpec("DEP1Y","deposit",schedule,null,q,"d",null,null,new Scalar(0),"d","d",1);
		final CalibratedCurves activeCalibration=new CalibratedCurves(new CalibratedCurves.CalibrationSpec[] {active},model,1E-12);
		assertFalse(activeCalibration.getModel().getDiscountCurve("d").getDiscountFactorAsRandomVariable(1) instanceof RandomVariableDifferentiable);
		assertSame(q,activeCalibration.getCalibrationSpecifications().get(0).getReceiverQuote());
		assertSame(activeCalibration.getModel().getCurve("d"),activeCalibration.getCalibratedParameterObjects().iterator().next());
		final RandomVariableDifferentiable residual=(RandomVariableDifferentiable)curves.getCalibrationProductForSpec(active).getValueAsRandomVariable(0,curves.getModel());
		assertEquals(1/1.04,residual.getGradient().get(q.getID()).doubleValue(),1E-10);
	}
	private static AnalyticModel model() {
		return new AnalyticModelFromCurvesAndVols(new Curve[] {
				DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("d",new double[] {0,1},new double[] {1,.95}),
				ForwardCurveInterpolation.createForwardCurveFromForwards("f",new double[] {0,1},new RandomVariable[] {new Scalar(.03),new Scalar(.03)},.5)});
	}
}
