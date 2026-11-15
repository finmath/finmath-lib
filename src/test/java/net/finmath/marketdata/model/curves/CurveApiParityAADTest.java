package net.finmath.marketdata.model.curves;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametric;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.time.FloatingpointDate;
import net.finmath.time.businessdaycalendar.BusinessdayCalendar.DateRollConvention;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarExcludingWeekends;
import net.finmath.time.daycount.DayCountConvention;
import net.finmath.time.daycount.DayCountConvention_30E_360;
import net.finmath.time.daycount.DayCountConvention_ACT_360;
import net.finmath.time.daycount.DayCountConvention_ACT_ACT_ISDA;

/** Public overload parity and independent calendar-daycount sensitivity checks. */
public class CurveApiParityAADTest {
	@Test
	public void actualCalendarDaycountPreservesProjectionRisk() {
		final LocalDate date = LocalDate.of(2024,1,1);
		final BusinessdayCalendarExcludingWeekends calendar = new BusinessdayCalendarExcludingWeekends();
		final RandomVariableDifferentiable rate = (RandomVariableDifferentiable)new RandomVariableDifferentiableAADFactory().createRandomVariable(0,new double[] {.02,.04});
		final DiscountCurve projection = new DiscountCurveNelsonSiegelSvensson("projection",date,new RandomVariable[] {rate,constant(0),constant(0),constant(0),constant(1),constant(1)},1);
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols().addCurve("projection",projection);
		for(final DayCountConvention daycount : new DayCountConvention[] {new DayCountConvention_ACT_360(),new DayCountConvention_30E_360(),new DayCountConvention_ACT_ACT_ISDA()}) {
			final ForwardCurveFromDiscountCurve forward = new ForwardCurveFromDiscountCurve("forward","projection","collateral",date,"6M",calendar,DateRollConvention.MODIFIED_FOLLOWING,daycount,2.0/365);
			assertEquals(DateRollConvention.MODIFIED_FOLLOWING,forward.getPaymentDateRollConvention());
			assertEquals("collateral",forward.getDiscountCurveName());
			for(final LocalDate fixingDate : new LocalDate[] {LocalDate.of(2024,2,29),LocalDate.of(2024,8,30),LocalDate.of(2025,1,31)}) {
				final double fixing = FloatingpointDate.getFloatingPointDateFromDate(date,fixingDate);
				for(final double offset : new double[] {.3,forward.getPaymentOffset(fixing+2.0/365)}) {
					final double accrual = daycount.getDaycountFraction(fixingDate,FloatingpointDate.getDateFromFloatingPointDate(date,fixing+offset));
					final RandomVariableDifferentiable value = (RandomVariableDifferentiable)forward.getForwardAsRandomVariable(model,fixing,offset);
					final RandomVariable derivative = value.getGradient().get(rate.getID());
					assertNotNull(derivative);
					for(int path=0; path<2; path++) {
						assertEquals(Math.expm1(rate.get(path)*offset)/accrual,value.get(path),2E-15);
						assertEquals(offset*Math.exp(rate.get(path)*offset)/accrual,derivative.get(path),2E-14);
						final net.finmath.marketdata.model.curves.DiscountCurve primitiveDiscount = new net.finmath.marketdata.model.curves.DiscountCurveNelsonSiegelSvensson("projection",date,new double[] {rate.get(path),0,0,0,1,1},1);
						final net.finmath.marketdata.model.AnalyticModel primitiveModel = new net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols().addCurve("projection",primitiveDiscount);
						final net.finmath.marketdata.model.curves.ForwardCurveFromDiscountCurve primitiveForward = new net.finmath.marketdata.model.curves.ForwardCurveFromDiscountCurve("forward","projection","collateral",date,"6M",calendar,DateRollConvention.MODIFIED_FOLLOWING,daycount,2.0/365);
						assertEquals(primitiveForward.getForward(primitiveModel,fixing,offset),value.get(path),2E-15);
					}
				}
				assertEquals(forward.getForwardAsRandomVariable(model,fixing,forward.getPaymentOffset(fixing+2.0/365)).get(0),forward.getForwardAsRandomVariable(model,fixing).get(0),0);
			}
		}
		assertThrows(IllegalArgumentException.class, () -> new ForwardCurveFromDiscountCurve("f","p","d",null,"6M",calendar,DateRollConvention.FOLLOWING,new DayCountConvention_ACT_360(),0));
	}

	@Test
	@SuppressWarnings("deprecation")
	public void noDateZeroRateFactoryRetainsFlagsAndRateUnits() {
		final RandomVariableDifferentiable rate = (RandomVariableDifferentiable)new RandomVariableDifferentiableAADFactory().createRandomVariable(.03);
		final DiscountCurveInterpolation curve = DiscountCurveInterpolation.createDiscountCurveFromZeroRates("zero",new double[] {1,2},new RandomVariable[] {rate,rate},new boolean[] {false,true},CurveInterpolation.InterpolationMethod.LINEAR,CurveInterpolation.ExtrapolationMethod.LINEAR,CurveInterpolation.InterpolationEntity.LOG_OF_VALUE);
		assertNull(curve.getReferenceDate());
		assertEquals(1,curve.getParameterAsRandomVariable().length);
		final RandomVariableDifferentiable value = (RandomVariableDifferentiable)curve.getDiscountFactorAsRandomVariable(1.5);
		assertEquals(Math.exp(-.045),value.doubleValue(),1E-14);
		assertNotNull(value.getGradient().get(rate.getID()));
		assertEquals(-1.5*Math.exp(-.045),value.getGradient().get(rate.getID()).doubleValue(),1E-14);
	}

	@Test
	public void parametricConvenienceConstructorsPreserveSelectedCoefficients() {
		final RandomVariableDifferentiable coefficient = (RandomVariableDifferentiable)new RandomVariableDifferentiableAADFactory().createRandomVariable(.2);
		final CapletVolatilitiesParametric withCurves = new CapletVolatilitiesParametric("v",null,null,null,coefficient,constant(0),constant(.3),constant(0),1.2);
		final CapletVolatilitiesParametric withoutCurves = new CapletVolatilitiesParametric("v",null,coefficient,constant(0),constant(.3),constant(0),1.2);
		final net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametric primitive = new net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametric("v",null,.2,0,.3,0,1.2);
		for(final CapletVolatilitiesParametric surface : new CapletVolatilitiesParametric[] {withCurves,withoutCurves}) {
			final RandomVariableDifferentiable value = (RandomVariableDifferentiable)surface.getValueAsRandomVariable(2,.03,QuotingConvention.VOLATILITYLOGNORMAL);
			assertEquals(primitive.getValue(2,.03,net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention.VOLATILITYLOGNORMAL),value.doubleValue(),1E-14);
			assertNotNull(value.getGradient().get(coefficient.getID()));
			assertEquals(value.doubleValue()/.2,value.getGradient().get(coefficient.getID()).doubleValue(),1E-14);
		}
	}

	private static RandomVariable constant(final double value) { return new RandomVariableFromDoubleArray(value); }
}
