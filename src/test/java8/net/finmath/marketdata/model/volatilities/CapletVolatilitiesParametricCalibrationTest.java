/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 30.11.2013
 */
package net.finmath.marketdata.model.volatilities;

import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Vector;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

import net.finmath.exception.CalculationException;
import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.DiscountCurveNelsonSiegelSvensson;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.marketdata.model.curves.ForwardCurveNelsonSiegelSvensson;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.marketdata.products.AnalyticProduct;
import net.finmath.marketdata.products.Cap;
import net.finmath.optimizer.SolverException;
import net.finmath.time.ScheduleGenerator;
import net.finmath.time.ScheduleGenerator.DaycountConvention;
import net.finmath.time.ScheduleGenerator.Frequency;
import net.finmath.time.ScheduleGenerator.ShortPeriodConvention;
import net.finmath.time.businessdaycalendar.BusinessdayCalendar;
import net.finmath.time.businessdaycalendar.BusinessdayCalendar.DateRollConvention;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarExcludingTARGETHolidays;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarExcludingWeekends;
import net.finmath.time.daycount.DayCountConvention_ACT_360;

/**
 * This class makes some basic tests related to the setup, use and calibration of discount curves and forward curve.
 *
 * @author Christian Fries
 */
@RunWith(Parameterized.class)
public class CapletVolatilitiesParametricCalibrationTest {

	static final double errorTolerance = 1E-5;

	private final QuotingConvention calibrationTargetValueQuotingConvention;

	/**
	 * The parameters for this test, that is an error consisting of
	 * { numberOfPaths, setup }.
	 *
	 * @return Array of parameters.
	 */
	@Parameters(name="{0}")
	public static Collection<Object[]> generateData()
	{
		return Arrays.asList(new Object[][] {
			{ QuotingConvention.VOLATILITYLOGNORMAL },
			{ QuotingConvention.VOLATILITYNORMAL },
		});
	}


	public CapletVolatilitiesParametricCalibrationTest(final QuotingConvention calibrationTargetValueQuotingConvention) {
		super();
		this.calibrationTargetValueQuotingConvention = calibrationTargetValueQuotingConvention;

		System.out.println("Running calibration test using quoting convention " + calibrationTargetValueQuotingConvention.name() + " for calibration objective function.");
	}


	/**
	 * Run some test using discount curves and forward curves and the solver to create a calibrated model.
	 *
	 * @param args Arguments - not used.
	 * @throws SolverException Thrown if the solver cannot find a solution to the calibration problem.
	 * @throws CalculationException Thrown if the calibration product failed.
	 */
	public static void main(final String[] args) throws SolverException, CalculationException {

		final CapletVolatilitiesParametricCalibrationTest calibrationTest = new CapletVolatilitiesParametricCalibrationTest(QuotingConvention.VOLATILITYLOGNORMAL);

		calibrationTest.testVolatilityCalibration();
	}

	@Test
	public void testVolatilityCalibration() throws CalculationException, SolverException {

		/*
		 * CREATING AND USING A DISCOUNT CURVE
		 */

		// Create a discount curve
		final DiscountCurve		discountCurve					= new DiscountCurveNelsonSiegelSvensson(
				"EUR",
				LocalDate.of(2014, Month.JULY, 17),
				new double[]
						{
								0.02,
								-0.01,
								0.14,
								-0.1,
								4.0,
								3.0
						}
				, 365.0/365.0);

		final ForwardCurve	forwardCurve = new ForwardCurveNelsonSiegelSvensson("EUR FWD", LocalDate.of(2014, Month.JULY, 17),
				"3M", new BusinessdayCalendarExcludingTARGETHolidays(), BusinessdayCalendar.DateRollConvention.MODIFIED_FOLLOWING, new DayCountConvention_ACT_360(),
				discountCurve.getParameterAsDouble(), 365.0/365.0, 0.0);

		final String[] maturities		= { "1Y", "2Y", "3Y", "4Y", "5Y", "6Y", "7Y", "8Y", "9Y", "10Y", "12Y", "15Y", "20Y" };
		final Double[] volatilities	= { 0.72, 0.86, 0.75, 0.69, 0.67, 0.64, 0.58, 0.52, 0.47, 0.44, 0.40, 0.35, 0.32 };

		// A model is a collection of curves (curves and products find other curves by looking up their name in the model)
		final AnalyticModelFromCurvesAndVols model = new AnalyticModelFromCurvesAndVols(new Curve[] { discountCurve , forwardCurve });

		System.out.println("Given a discount curve:");
		System.out.println(discountCurve.toString());

		// We may ask the forward curve for a forward.
		final double fixingTime	= 1.0;
		final double forwardRate	= forwardCurve.getForwardAsDouble(model, fixingTime);
		System.out.println("Quaterly forward with fixing in " + fixingTime + " requested from forward curve is " + forwardRate);

		// Check if we have the right value
		final double periodLength		= (92.0+2.0)/365.0;					// 3M + 2D rolling
		final double daycountFraction	= periodLength * 365.0/360.0;		// ACT/360 instead of ACT/365
		final double forwardRateFromDiscountFactor = (discountCurve.getDiscountFactorAsDouble(model, fixingTime) / discountCurve.getDiscountFactorAsDouble(model, fixingTime + periodLength) - 1) / daycountFraction;
		System.out.println("Quaterly forward with fixing in " + fixingTime + " calculated from that discount curve is " + forwardRateFromDiscountFactor);

		Assert.assertTrue(Math.abs(forwardRate - forwardRateFromDiscountFactor) < errorTolerance);

		/*
		 * Create volatility surface
		 */
		final double a = 0.5, b = 1.00, c = 0.5, d = 0.20;

		final AbstractVolatilitySurfaceParametric capletVolatility = new CapletVolatilitiesParametric("Caplet", null, forwardCurve, discountCurve, a, b, c, d, 1.0);
		//		AbstractVolatilitySurfaceParametric capletVolatility = new CapletVolatilitiesParametricFourParameterPicewiseConstant("Caplet", null, a, b, c, d, new TimeDiscretizationFromArray(0.0, 100, 0.5));


		/*
		 * Convert given market products (which are in VOLATILITYLOGNORMAL) to the calibration (objective function) quoting conventions
		 */
		final Vector<AnalyticProduct>	marketProducts = new Vector<>();
		final ArrayList<Double>					marketTargetValues = new ArrayList<>();
		final LocalDate referenceDate = LocalDate.of(2014,  Month.JULY,  15);
		final DaycountConvention capDayCountConvention = DaycountConvention.ACT_360;
		final BusinessdayCalendar businessdayCalendar = new BusinessdayCalendarExcludingTARGETHolidays(new BusinessdayCalendarExcludingWeekends());
		for(int i=0; i<maturities.length; i++) {
			final LocalDate	tradeDate		= referenceDate;
			final LocalDate	maturityDate	= businessdayCalendar.getDateFromDateAndOffsetCode(referenceDate, maturities[i]);
			final double		volatility		= volatilities[i];
			final Cap cap = new Cap(
					ScheduleGenerator.createScheduleFromConventions(referenceDate, tradeDate, maturityDate, Frequency.SEMIANNUAL, capDayCountConvention, ShortPeriodConvention.FIRST, DateRollConvention.FOLLOWING, new BusinessdayCalendarExcludingWeekends(), 0, 0),
					forwardCurve.getName(),
					0.0,
					true,
					discountCurve.getName(),
					capletVolatility.getName(),
					calibrationTargetValueQuotingConvention);

			// Create flat lognormal surface under the same name, using market quoted lognormal volatility.
			final AbstractVolatilitySurfaceParametric flatSurface = new CapletVolatilitiesParametric(capletVolatility.getName(), null, forwardCurve, discountCurve, 0, 0, 0, volatility, 1.0);
			final AnalyticModel flatModel = model.clone().addVolatilitySurfaces(flatSurface);

			// Convert to calibrationTargetValueQuotingConvention
			final double valueMarket = cap.getValueAsDouble(0.0, flatModel);

			marketProducts.add(cap);
			marketTargetValues.add(new Double(valueMarket));
		}

		/*
		 * Calibrate a surface to given marketTargetValues using the calibrationTargetValueQuotingConvention
		 */
		final Vector<AnalyticProduct>	calibrationProducts = new Vector<>();
		final ArrayList<Double>					calibrationTargetValues = new ArrayList<>();
		for(int i=0; i<maturities.length; i++) {
			final LocalDate	tradeDate		= referenceDate;
			final LocalDate	maturityDate	= businessdayCalendar.getDateFromDateAndOffsetCode(referenceDate, maturities[i]);
			final double		volatility		= volatilities[i];
			final Cap cap = new Cap(
					ScheduleGenerator.createScheduleFromConventions(referenceDate, tradeDate, maturityDate, Frequency.SEMIANNUAL, capDayCountConvention, ShortPeriodConvention.FIRST, DateRollConvention.FOLLOWING, new BusinessdayCalendarExcludingWeekends(), 0, 0),
					forwardCurve.getName(),
					0.0,
					true,
					discountCurve.getName(),
					capletVolatility.getName(),
					calibrationTargetValueQuotingConvention);

			final AbstractVolatilitySurfaceParametric flatSurface = new CapletVolatilitiesParametric("Caplet", null, forwardCurve, discountCurve, 0, 0, 0, volatility, 1.0);
			final AnalyticModel flatModel = model.clone().addVolatilitySurfaces(flatSurface);
			final double valueTarget = cap.getValueAsDouble(0.0, flatModel);

			calibrationProducts.add(cap);
			calibrationTargetValues.add(new Double(valueTarget));
		}


		final AbstractVolatilitySurfaceParametric calibratedSurface = capletVolatility.getCloneCalibrated(model, calibrationProducts, calibrationTargetValues, Collections.singletonMap("accuracy", 1E-14));
		final double[] calibratedParameters = calibratedSurface.getParameterAsDouble();

		AnalyticModel modelCalibrated = model.clone();
		modelCalibrated = modelCalibrated.addVolatilitySurfaces(calibratedSurface);

		double rms = 0.0;
		for(int i=0; i<marketProducts.size(); i++) {
			final double volatilityTarget = marketTargetValues.get(i);
			System.out.print(volatilityTarget);

			final double value = marketProducts.get(i).getValueAsDouble(0.0, modelCalibrated);
			System.out.print("\t" + value);

			// The reference surface is lognormal even when the objective uses normal quotes.
			final AbstractVolatilitySurfaceParametric flatSurface = new CapletVolatilitiesParametric("Caplet", null, forwardCurve, discountCurve, 0, 0, 0, volatilities[i], 1.0);
			final AnalyticModel flatModel = model.clone().addVolatilitySurfaces(flatSurface);
			final double valueMarket = marketProducts.get(i).getValueAsDouble(0.0, flatModel);
			Assert.assertEquals("Reference surface must reproduce the original quote convention.", volatilityTarget, valueMarket, 1E-12);
			System.out.print("\t" + valueMarket);
			System.out.println("\t" + (value-valueMarket));
			rms += (value-valueMarket)*(value-valueMarket);
		}
		rms = Math.sqrt(rms/marketProducts.size());
		System.out.println("RMS (" + calibrationTargetValueQuotingConvention.name() + "):" + rms);

		System.out.println(Arrays.toString(calibratedParameters));
		System.out.println("__________________________________________________________________________________________\n");

		/*
		 * Check results - results may vary depending on the quoting convention used for calibration
		 */
		if(calibrationTargetValueQuotingConvention ==  QuotingConvention.VOLATILITYLOGNORMAL) {
			// Check parameters
			Assert.assertArrayEquals(new double[] { -1.04, 8.37 , 2.11, -0.01 }, calibratedParameters, 0.01 /* tolerance */ );
			// Check rms (not a very strict test)
			Assert.assertTrue(rms < 0.08);
		}
		else {
			// A rounded optimizer-dependent parameter vector is not an optimality test.
			// Validate the actual normal-quote objective after tightening the stopping tolerance.
			Assert.assertTrue(rms < 8.2E-4);
			for(final double step : new double[] {1E-4, 1E-5, 1E-6}) {
				double squaredNorm = 0;
				for(int parameter=0; parameter<calibratedParameters.length; parameter++) {
					final double[] up = calibratedParameters.clone(), down = calibratedParameters.clone();
					up[parameter] += step;
					down[parameter] -= step;
					final double derivative = (objective(model, up, calibrationProducts, calibrationTargetValues, forwardCurve, discountCurve)
							- objective(model, down, calibrationProducts, calibrationTargetValues, forwardCurve, discountCurve)) / (2*step);
					squaredNorm += derivative*derivative;
				}
				Assert.assertTrue("Normal-quote stationarity at step " + step, Math.sqrt(squaredNorm) < 1E-8);
			}
			final double calibratedObjective = objective(model, calibratedParameters, calibrationProducts, calibrationTargetValues, forwardCurve, discountCurve);
			final double legacyObjective = objective(model, new double[] {-1.08, 8.76, 2.19, -0.01}, calibrationProducts, calibrationTargetValues, forwardCurve, discountCurve);
			Assert.assertTrue("Fitted objective must be no worse than the former rounded reference.", calibratedObjective <= legacyObjective);
		}
	}

	private static double objective(final AnalyticModel model, final double[] parameters, final List<AnalyticProduct> products,
			final List<Double> targets, final ForwardCurve forward, final DiscountCurve discount) {
		final AnalyticModel candidate = model.addVolatilitySurfaces(new CapletVolatilitiesParametric("Caplet", null, forward, discount,
				parameters[0], parameters[1], parameters[2], parameters[3], 1.0));
		double value = 0;
		for(int product=0; product<products.size(); product++) {
			final double residual = products.get(product).getValueAsDouble(0, candidate)-targets.get(product);
			value += 0.5*residual*residual;
		}
		return value;
	}
}
