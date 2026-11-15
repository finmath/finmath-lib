package net.finmath.marketdata.model.volatility.caplet.tenorconversion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.Schedule;
import net.finmath.time.ScheduleGenerator;
import net.finmath.time.ScheduleGenerator.DaycountConvention;
import net.finmath.time.ScheduleGenerator.Frequency;
import net.finmath.time.ScheduleGenerator.ShortPeriodConvention;
import net.finmath.time.businessdaycalendar.BusinessdayCalendar.DateRollConvention;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarExcludingTARGETHolidays;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarExcludingWeekends;

/** End-to-end quote/curve dependencies through two cap bootstraps and correlation inference. */
public class CapletCorrelationIntegrationTest {
	private static final LocalDate DATE = LocalDate.of(2026, 11, 13);
	private static final RandomVariableDifferentiableAADFactory FACTORY = new RandomVariableDifferentiableAADFactory();

	@Test
	public void inferredCorrelationMatchesIndependentVarianceEquationAndRebootstrapBumps() throws CalculationException {
		final RandomVariableDifferentiable shortQuote = FACTORY.createRandomVariable(.2), longQuote = FACTORY.createRandomVariable(.16);
		final RandomVariableDifferentiable forward = FACTORY.createRandomVariable(.03);
		final RandomVariable result = provider(shortQuote,longQuote).get3MCorrelationAsRandomVariable(.5,.75,model(forward));
		final Schedule shortSchedule = schedule(Frequency.QUARTERLY), longSchedule = schedule(Frequency.SEMIANNUAL);
		final double longAccrual = longSchedule.getPeriodLength(0);
		final double[] weights = new double[2];
		for(int i=0; i<2; i++) {
			final double shortAccrual = shortSchedule.getPeriodLength(i);
			weights[i] = shortAccrual/longAccrual*(1+.035*longAccrual)/(1+.03*shortAccrual)*(.03+.02)/(.035+.02);
		}
		final double expected = (.16*.16-.2*.2*(weights[0]*weights[0]+weights[1]*weights[1]))/(2*weights[0]*weights[1]*.2*.2);
		assertTrue(expected > -1 && expected < 1);
		assertEquals(expected,result.doubleValue(),2E-9);
		assertEquals(-.16*.16/(weights[0]*weights[1]*Math.pow(.2,3)),derivative(result,shortQuote),2E-7);
		assertEquals(.16/(weights[0]*weights[1]*.2*.2),derivative(result,longQuote),2E-7);
		for(final double h : new double[] {1E-4,1E-5,1E-6}) {
			assertEquals(derivative(result,shortQuote),(value(.2+h,.16,.03)-value(.2-h,.16,.03))/(2*h),2E-5);
			assertEquals(derivative(result,longQuote),(value(.2,.16+h,.03)-value(.2,.16-h,.03))/(2*h),2E-5);
			assertEquals(derivative(result,forward),(value(.2,.16,.03+h)-value(.2,.16,.03-h))/(2*h),2E-3);
		}
	}

	@Test
	@SuppressWarnings("deprecation")
	public void equalValuedModelsAndQuotesNeverReuseOldDependencyGraphs() throws CalculationException {
		final RandomVariableDifferentiable oldQuote = FACTORY.createRandomVariable(.2), newQuote = FACTORY.createRandomVariable(.2);
		final RandomVariableDifferentiable oldForward = FACTORY.createRandomVariable(.03), newForward = FACTORY.createRandomVariable(.03), mutatedForward = FACTORY.createRandomVariable(.03);
		final CapVolMarketData shortData = data("3M",3,oldQuote);
		final CapVolMarketData longData = data("6M",6,new Scalar(.16));
		final CorrelationProviderTenorBasis provider = new CorrelationProviderTenorBasis(shortData,longData);
		final AnalyticModel oldModel = model(oldForward), newModel = model(newForward);
		final RandomVariable oldValue = provider.get3MCorrelationAsRandomVariable(.5,.75,oldModel);
		assertSame(oldValue,provider.get3MCorrelationAsRandomVariable(.5,.75,oldModel));
		shortData.setCapVolMatrixEntry(0,0,newQuote);
		final RandomVariable newValue = provider.get3MCorrelationAsRandomVariable(.5,.75,newModel);
		assertNotSame(oldValue,newValue);
		assertEquals(oldValue.doubleValue(),newValue.doubleValue(),1E-12);
		assertNotNull(gradient(newValue).get(newForward.getID()));
		assertNotNull(gradient(newValue).get(oldQuote.getID()),"Provider owns a stable input snapshot.");
		assertFalse(gradient(newValue).containsKey(oldForward.getID()));
		assertFalse(gradient(newValue).containsKey(newQuote.getID()));
		((AnalyticModelFromCurvesAndVols)newModel).setCurve(forward(mutatedForward));
		final RandomVariable mutatedValue = provider.get3MCorrelationAsRandomVariable(.5,.75,newModel);
		assertNotNull(gradient(mutatedValue).get(mutatedForward.getID()));
		assertFalse(gradient(mutatedValue).containsKey(newForward.getID()));
		final RandomVariable newQuoteValue = new CorrelationProviderTenorBasis(shortData,longData).get3MCorrelationAsRandomVariable(.5,.75,newModel);
		assertNotNull(gradient(newQuoteValue).get(newQuote.getID()));
		assertFalse(gradient(newQuoteValue).containsKey(oldQuote.getID()));
		assertNotNull(gradient(oldValue).get(oldForward.getID()),"A later cache replacement must not mutate an earlier result.");
	}

	private static double value(final double shortQuote, final double longQuote, final double forward) throws CalculationException {
		return provider(new Scalar(shortQuote),new Scalar(longQuote)).get3MCorrelationAsRandomVariable(.5,.75,model(new Scalar(forward))).doubleValue();
	}
	private static CorrelationProviderTenorBasis provider(final RandomVariable shortQuote, final RandomVariable longQuote) {
		return new CorrelationProviderTenorBasis(data("3M",3,shortQuote),data("6M",6,longQuote));
	}
	private static CapVolMarketData data(final String index, final int tenor, final RandomVariable quote) {
		return new CapVolMarketData(index,"OIS",CapTenorStructure.EUR,new int[] {12},new RandomVariable[] {new Scalar(.03)},new RandomVariable[][] {{quote}},new Scalar(.02),tenor);
	}
	private static AnalyticModel model(final RandomVariable shortForward) {
		return new AnalyticModelFromCurvesAndVols(DATE).addCurves(new DiscountCurveNelsonSiegelSvensson("EUR_OIS",DATE,new RandomVariable[] {new Scalar(.02),new Scalar(0),new Scalar(0),new Scalar(0),new Scalar(1),new Scalar(1)},1),
				forward(shortForward),ForwardCurveInterpolation.createForwardCurveFromForwards("Forward_EUR_6M",new double[] {0,3},new RandomVariable[] {new Scalar(.035),new Scalar(.035)},.5));
	}
	private static ForwardCurveInterpolation forward(final RandomVariable value) {
		return ForwardCurveInterpolation.createForwardCurveFromForwards("Forward_EUR_3M",new double[] {0,3},new RandomVariable[] {value,value},.25);
	}
	private static Schedule schedule(final Frequency frequency) {
		return ScheduleGenerator.createScheduleFromConventions(DATE,DATE.plusMonths(6),DATE.plusMonths(12),frequency,DaycountConvention.ACT_365,ShortPeriodConvention.FIRST,DateRollConvention.MODIFIED_FOLLOWING,
				new BusinessdayCalendarExcludingTARGETHolidays(new BusinessdayCalendarExcludingWeekends()),-2,0);
	}
	private static Map<Long,RandomVariable> gradient(final RandomVariable value) { return ((RandomVariableDifferentiable)value).getGradient(); }
	private static double derivative(final RandomVariable value, final RandomVariableDifferentiable input) {
		final RandomVariable derivative = gradient(value).get(input.getID());
		assertNotNull(derivative,"Selected economic derivative must not be absent.");
		return derivative.doubleValue();
	}
}
