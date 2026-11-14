package net.finmath.marketdata2.calibration;

import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.COUPONS;
import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.CURVE_SIZE;
import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.DISCOUNT;
import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.DISCOUNT_TIMES;
import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.FORWARD;
import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.FORWARD_TIMES;
import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.OVERNIGHT;
import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.SHORT_COUNT;
import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.SIZE;
import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.START;
import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.SWAP_COUNT;
import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.TENOR;
import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.TRADE_YEARS;
import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.WEIGHTS;
import static net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest.schedule;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Vector;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.CurveInterpolation.ExtrapolationMethod;
import net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationEntity;
import net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationMethod;
import net.finmath.marketdata.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata.model.curves.ForwardCurveFromDiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurveInterpolation;
import net.finmath.marketdata.products.AnalyticProduct;
import net.finmath.marketdata.products.ForwardRateAgreement;
import net.finmath.marketdata.products.Swap;
import net.finmath.marketdata.products.SwapLeg;
import net.finmath.optimizer.OptimizerFactoryLevenbergMarquardt;
import net.finmath.optimizer.SolverException;

/**
 * Primitive marketdata counterpart of the forty-quote benchmark fixture.
 * Uses the library's primitive models, products and calibration solver, retaining
 * the example's grids, schedules, fixed stubs and contractual orientation.
 * Full residual-vector and derivative checks belong to benchmark setup; timed
 * calibration only verifies the RMS diagnostic already computed by Solver.
 */
final class OIS3MPrimitiveBenchmarkSupport {
	private OIS3MPrimitiveBenchmarkSupport() { }

	static AnalyticModel primitiveModel(final double[] parameters) {
		final double[] discountValues = new double[CURVE_SIZE+1];
		discountValues[0] = 1;
		System.arraycopy(parameters,0,discountValues,1,CURVE_SIZE);
		final boolean[] flags = new boolean[CURVE_SIZE+1];
		Arrays.fill(flags,true);
		flags[0] = false;
		final DiscountCurveInterpolation discount = DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors(DISCOUNT,
				DISCOUNT_TIMES,discountValues,flags,InterpolationMethod.LINEAR,ExtrapolationMethod.CONSTANT,InterpolationEntity.LOG_OF_VALUE);
		final ForwardCurveInterpolation forward = ForwardCurveInterpolation.createForwardCurveFromForwards(FORWARD,
				FORWARD_TIMES,Arrays.copyOfRange(parameters,CURVE_SIZE,SIZE),TENOR);
		final ForwardCurveFromDiscountCurve overnight = new ForwardCurveFromDiscountCurve(OVERNIGHT,DISCOUNT,null,null);
		return new AnalyticModelFromCurvesAndVols(new Curve[] {discount,forward,overnight});
	}

	static Vector<AnalyticProduct> primitiveInstruments(final double[] quotes) {
		final Vector<AnalyticProduct> products = new Vector<>();
		for(int curve=0; curve<2; curve++) {
			final String projection = curve==0 ? OVERNIGHT : FORWARD;
			for(int i=0; i<SHORT_COUNT; i++) {
				products.add(new ForwardRateAgreement(schedule(START+i*TENOR,TENOR,TENOR),quotes[curve*CURVE_SIZE+i],projection,DISCOUNT));
			}
			for(int i=0; i<SWAP_COUNT; i++) {
				products.add(swap(i+2,quotes[curve*CURVE_SIZE+SHORT_COUNT+i],projection));
			}
		}
		return products;
	}

	static AnalyticProduct[] primitiveTrades() {
		final AnalyticProduct[] trades = new AnalyticProduct[TRADE_YEARS.length];
		for(int i=0; i<trades.length; i++) { trades[i] = swap(TRADE_YEARS[i],COUPONS[i],FORWARD); }
		return trades;
	}

	static AnalyticModel calibrate(final double[] quotes, final double[] initial) throws SolverException {
		return fit(quotes,initial).getModel();
	}

	static Fit fit(final double[] quotes, final double[] initial) throws SolverException {
		final AnalyticModel model = primitiveModel(initial);
		final net.finmath.marketdata.calibration.Solver solver = new net.finmath.marketdata.calibration.Solver(
				model,primitiveInstruments(quotes),null,null,0,new OptimizerFactoryLevenbergMarquardt(200,1E-14,1));
		final AnalyticModel fitted = solver.getCalibratedModel(new LinkedHashSet<net.finmath.marketdata.calibration.ParameterObject>(
				Arrays.asList(model.getCurve(DISCOUNT),model.getCurve(FORWARD))));
		final double accuracy = solver.getAccuracy();
		if(!(accuracy < 1E-12)) { throw new SolverException("Primitive OIS/3M calibration RMS="+accuracy); }
		return new Fit(fitted,solver.getIterations(),accuracy);
	}

	static double[] parameters(final AnalyticModel model) {
		final double[] result = new double[SIZE];
		System.arraycopy(model.getCurve(DISCOUNT).getParameter(),0,result,0,CURVE_SIZE);
		System.arraycopy(model.getCurve(FORWARD).getParameter(),0,result,CURVE_SIZE,CURVE_SIZE);
		return result;
	}

	static double bookValue(final AnalyticProduct[] trades, final AnalyticModel model) {
		double value = 0;
		for(int i=0; i<trades.length; i++) { value += WEIGHTS[i]*trades[i].getValue(0,model); }
		return value;
	}

	static double[] tradeValues(final AnalyticProduct[] trades, final AnalyticModel model) {
		final double[] values = new double[trades.length];
		for(int i=0; i<trades.length; i++) { values[i] = trades[i].getValue(0,model); }
		return values;
	}

	private static Swap swap(final double years, final double coupon, final String projection) {
		return new Swap(new SwapLeg(schedule(START,years,projection.equals(OVERNIGHT) ? 1 : TENOR),projection,0,DISCOUNT),
				new SwapLeg(schedule(START,years,1),null,coupon,DISCOUNT));
	}

	/** Immutable fit diagnostics; the returned model follows the library's snapshot contract. */
	static final class Fit {
		private final AnalyticModel model;
		private final int iterations;
		private final double accuracy;
		private Fit(final AnalyticModel model, final int iterations, final double accuracy) {
			this.model = model;
			this.iterations = iterations;
			this.accuracy = accuracy;
		}
		AnalyticModel getModel() { return model; }
		int getIterations() { return iterations; }
		double getAccuracy() { return accuracy; }
	}
}
