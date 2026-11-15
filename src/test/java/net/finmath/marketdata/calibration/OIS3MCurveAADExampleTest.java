package net.finmath.marketdata.calibration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.finmath.marketdata.sensitivity.MarketDataInputs;

import net.finmath.marketdata.sensitivity.CalibrationSensitivity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Vector;

import org.junit.jupiter.api.Test;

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
import net.finmath.marketdata.products.CouponObservation;
import net.finmath.marketdata.products.ForwardRateAgreement;
import net.finmath.marketdata.products.Swap;
import net.finmath.marketdata.products.SwapLeg;
import net.finmath.montecarlo.RandomVariableFromArrayFactory;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.optimizer.SolverException;
import net.finmath.optimizer.StochasticPathwiseOptimizerFactoryLevenbergMarquardt;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.RegularSchedule;
import net.finmath.time.Schedule;
import net.finmath.time.TimeDiscretizationFromArray;

/**
 * Runnable 40-quote OIS/3M example: five short forward contracts and fifteen swaps
 * per curve. Quotes are synthetic decimal rates, not observed market data. All
 * schedules use exact year fractions and start at 0.25 years. OIS short contracts
 * use overnight-implied forwards in the FRA formula, whose PV equals a one-period
 * forward OIS. They are not EURIBOR FRAs used to calibrate an OIS discount curve.
 * The OIS floating leg telescopes to D(start)-D(end), with no payment lag, lookback
 * or lockout. The 3M floating leg is quarterly; both fixed legs pay annually.
 *
 * Calibration uses passive RVs. Fresh AAD equations at the fitted solution supply
 * the implicit quote operator; optimizer iterations are not differentiated.
 * Each of the 40 quotes is bumped in both directions at three step sizes, and
 * both curves are fully recalibrated for every check. The downstream 15.75Y,
 * 9.5Y and 3.5Y swaps have fixed-leg stubs and are off the calibration maturity grid.
 * This is a correctness
 * example, not a timing benchmark or a production market-convention template.
 * Package-private fixture definitions are shared with the corresponding JMH benchmark.
 */
public class OIS3MCurveAADExampleTest {

	static final int SHORT_COUNT = 5, SWAP_COUNT = 15, CURVE_SIZE = SHORT_COUNT+SWAP_COUNT, SIZE = 2*CURVE_SIZE;
	static final double START = 0.25, TENOR = 0.25, REPORT_NOTIONAL = 1_000_000;
	static final String DISCOUNT = "EUR-OIS", FORWARD = "EUR-3M", OVERNIGHT = "EUR-OIS-implied-forward";
	static final double[] QUOTES = {
			0.0200, 0.0202, 0.0205, 0.0208, 0.0210,
			0.0213, 0.0217, 0.0221, 0.0225, 0.0229, 0.0233, 0.0237, 0.0240,
			0.0243, 0.0246, 0.0249, 0.0252, 0.0254, 0.0256, 0.0258,
			0.0240, 0.0242, 0.0245, 0.0248, 0.0250,
			0.0253, 0.0257, 0.0261, 0.0265, 0.0269, 0.0273, 0.0277, 0.0280,
			0.0283, 0.0286, 0.0289, 0.0292, 0.0294, 0.0296, 0.0298
	};
	static final double[] DISCOUNT_TIMES = discountTimes(), FORWARD_TIMES = forwardTimes();
	static final double[] BUMPS = { 1E-4, 1E-5, 1E-6 };
	static final double[] TRADE_YEARS = { 15.75, 9.5, 3.5 }, COUPONS = { 0.032, 0.027, 0.025 }, WEIGHTS = { 1, -0.4, 0.25 };
	static final List<String> PARAMETER_IDS = parameterIds(), QUOTE_IDS = quoteIds();

	/** @param args Unused. @throws SolverException If a calibration fails. */
	public static void main(final String[] args) throws SolverException {
		runExample(true);
	}

	@Test
	public void fortyQuoteOisAndThreeMonthRiskMatchesFullRecalibration() throws SolverException {
		runExample(false);
	}

	static void runExample(final boolean print) throws SolverException {
		final double[] initial = new double[SIZE];
		for(int i=0; i<CURVE_SIZE; i++) { initial[i] = Math.exp(-0.02*DISCOUNT_TIMES[i+1]); initial[CURVE_SIZE+i] = 0.025; }
		final AnalyticModel fitted = calibrate(QUOTES, initial);
		final double[] solution = parameters(fitted);
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable[] p = new RandomVariableDifferentiable[SIZE], q = new RandomVariableDifferentiable[SIZE];
		for(int i=0; i<SIZE; i++) {
			p[i] = MarketDataInputs.active(factory, PARAMETER_IDS.get(i), i<CURVE_SIZE ? "discount-factor" : "decimal-rate", solution[i]).getValue();
			q[i] = MarketDataInputs.active(factory, QUOTE_IDS.get(i), "decimal-rate", QUOTES[i]).getValue();
		}
		final AnalyticModel active = model(p);
		final Vector<AnalyticProduct> instruments = instruments(q);
		final RandomVariable[] equations = new RandomVariable[SIZE];
		for(int i=0; i<SIZE; i++) { equations[i] = instruments.get(i).getValueAsRandomVariable(0, active); }
		final CalibrationSensitivity operator = CalibrationSensitivity.fromAAD(PARAMETER_IDS, QUOTE_IDS, p, q,
				equations, equationDependencies(), 2E-11, 1E8);
		assertEquals(CalibrationSensitivity.DerivativeMethod.AAD, operator.getDerivativeMethod());

		final AnalyticProduct[] trades = new AnalyticProduct[TRADE_YEARS.length];
		final double[][] tradeQuoteRisk = new double[trades.length][];
		RandomVariable aggregate = new Scalar(0);
		for(int i=0; i<trades.length; i++) {
			trades[i] = swap(TRADE_YEARS[i], new Scalar(COUPONS[i]), FORWARD);
			final RandomVariable value = trades[i].getValueAsRandomVariable(0, active);
			assertEquals(primitiveSwapValue(solution, TRADE_YEARS[i], COUPONS[i]), value.doubleValue(), 2E-13);
			tradeQuoteRisk[i] = operator.applyAdjoint(gradient(value, p, swapDependencies(TRADE_YEARS[i], false)));
			aggregate = aggregate.add(value.mult(WEIGHTS[i]));
		}
		final boolean[] allParameters = new boolean[SIZE];
		Arrays.fill(allParameters, true); // The 15.75Y trade interpolates into the final nodes of both curves.
		final double[] parameterRisk = gradient(aggregate, p, allParameters);
		final double[] quoteRisk = operator.applyAdjoint(parameterRisk);
		assertEquals(bookValue(trades, fitted), aggregate.doubleValue(), 2E-13);
		for(int j=0; j<SIZE; j++) {
			double sum = 0;
			for(int i=0; i<trades.length; i++) { sum += WEIGHTS[i]*tradeQuoteRisk[i][j]; }
			assertEquals(sum, quoteRisk[j], 2E-11, "Aggregate versus separately swept trade/hedge risk.");
		}

		// OIS quotes move the fitted projection curve through the 3M swap equations.
		final double[] oisDirection = new double[SIZE]; oisDirection[CURVE_SIZE-1] = 1;
		final double[] crossCurveMove = operator.apply(oisDirection);
		double crossCurveSize = 0;
		for(int j=CURVE_SIZE; j<SIZE; j++) { crossCurveSize += Math.abs(crossCurveMove[j]); }
		assertTrue(crossCurveSize > 1E-5, "OIS-to-projection calibration dependence must remain connected.");

		final double[] maximumErrors = new double[BUMPS.length];
		final double[][] quoteBumps = new double[BUMPS.length][SIZE];
		for(int k=0; k<BUMPS.length; k++) {
			final double h = BUMPS[k];
			for(int j=0; j<SIZE; j++) {
				final double[] up = QUOTES.clone(), down = QUOTES.clone(); up[j] += h; down[j] -= h;
				// Warm starts are passive; both complete 40-equation systems are solved again.
				quoteBumps[k][j] = (bookValue(trades, calibrate(up, solution))-bookValue(trades, calibrate(down, solution)))/(2*h);
				maximumErrors[k] = Math.max(maximumErrors[k], Math.abs(quoteBumps[k][j]-quoteRisk[j]));
				assertEquals(quoteRisk[j], quoteBumps[k][j], bumpTolerance(h), QUOTE_IDS.get(j)+" at bump "+h);
			}
		}
		final Random random = new Random(314159);
		final double[] direction = new double[SIZE];
		for(int j=0; j<SIZE; j++) { direction[j] = (2*random.nextDouble()-1)/Math.sqrt(SIZE); }
		final double directionalRisk = dot(quoteRisk, direction);
		assertEquals(directionalRisk, dot(parameterRisk, operator.apply(direction)), 2E-12, "Forward/adjoint duality.");
		for(final double h : BUMPS) {
			final double[] up = QUOTES.clone(), down = QUOTES.clone();
			for(int j=0; j<SIZE; j++) { up[j] += h*direction[j]; down[j] -= h*direction[j]; }
			assertEquals(directionalRisk, (bookValue(trades, calibrate(up, solution))-bookValue(trades, calibrate(down, solution)))/(2*h), bumpTolerance(h));
		}
		if(print) {
			System.out.println("Synthetic OIS + 3M: 20 parameters and 15 swaps + 5 short contracts per curve.");
			System.out.println("Start=0.25Y; swap tenors=2..16Y; annual fixed/OIS payments; quarterly 3M payments.");
			System.out.println("OIS short quotes are overnight-forward contracts, not EURIBOR FRAs. All rates are decimal.");
			System.out.println("Calibration equation norm="+operator.getResidualNorm()+"; condition="+operator.getConditionNumber());
			System.out.println("Book weights="+Arrays.toString(WEIGHTS)+"; tenors="+Arrays.toString(TRADE_YEARS));
			System.out.println("Scalar book PV (EUR, 1m base notionals)="+REPORT_NOTIONAL*bookValue(trades, fitted));
			System.out.println("AAD book PV (EUR, 1m base notionals)="+REPORT_NOTIONAL*aggregate.doubleValue());
			System.out.println("Parameter coordinates="+PARAMETER_IDS);
			System.out.println("Parameter risk per native unit, unit notional="+Arrays.toString(parameterRisk));
			System.out.println("quote,decimalRate,bookEURPerBp,centralBumpEURPerBp,trade15.75YEURPerBp,hedge9.5YEURPerBp,hedge3.5YEURPerBp");
			final double scale = REPORT_NOTIONAL*1E-4;
			for(int j=0; j<SIZE; j++) {
				System.out.printf(Locale.ROOT, "%s,%.6f,%.9f,%.9f,%.9f,%.9f,%.9f%n", QUOTE_IDS.get(j), QUOTES[j],
						scale*quoteRisk[j], scale*quoteBumps[1][j], scale*tradeQuoteRisk[0][j], scale*tradeQuoteRisk[1][j], scale*tradeQuoteRisk[2][j]);
			}
			final SwapLeg floating = new SwapLeg(schedule(START,TRADE_YEARS[0],TENOR), FORWARD, 0.0, DISCOUNT);
			final List<CouponObservation> observations = floating.getCouponObservations(0, active);
			System.out.println("Fine fixing observations for the 15.75Y floating leg="+observations.size());
			for(final CouponObservation observation : observations) {
				System.out.println(observation.getIdentifier()+"; rate partial="+observation.getRateSensitivity().doubleValue()
						+"; discount partial="+observation.getPaymentDiscountSensitivity().doubleValue());
			}
			System.out.println("Maximum quote-gradient errors at bumps "+Arrays.toString(BUMPS)+": "+Arrays.toString(maximumErrors));
			System.out.println("240 individual-quote recalibrations + 6 direction recalibrations passed; aggregate/per-trade and duality checks passed.");
		}
	}

	static AnalyticModel calibrate(final double[] quotes, final double[] initial) throws SolverException {
		final AnalyticModel model = model(constants(initial));
		final Vector<AnalyticProduct> products = instruments(constants(quotes));
		final Solver solver = Solver.withStochasticOptimizer(model, products, null, null, 0,
				new StochasticPathwiseOptimizerFactoryLevenbergMarquardt(200, 1E-14, 1));
		final AnalyticModel fitted = solver.getCalibratedModel(new LinkedHashSet<ParameterObject>(
				Arrays.asList(model.getCurve(DISCOUNT), model.getCurve(FORWARD))));
		assertTrue(solver.getAccuracy() < 1E-12, "Calibration RMS="+solver.getAccuracy());
		for(final AnalyticProduct product : products) { assertEquals(0, product.getValueAsRandomVariable(0,fitted).doubleValue(), 3E-12, "Calibration residual."); }
		return fitted;
	}

	static AnalyticModel model(final RandomVariable[] p) {
		final RandomVariable[] discountValues = new RandomVariable[CURVE_SIZE+1]; discountValues[0] = new Scalar(1);
		System.arraycopy(p,0,discountValues,1,CURVE_SIZE);
		final boolean[] flags = new boolean[CURVE_SIZE+1]; Arrays.fill(flags,true); flags[0] = false;
		final DiscountCurveInterpolation discount = DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors(DISCOUNT,
				DISCOUNT_TIMES,discountValues,flags,InterpolationMethod.LINEAR,ExtrapolationMethod.CONSTANT,InterpolationEntity.LOG_OF_VALUE);
		final ForwardCurveInterpolation forward = ForwardCurveInterpolation.createForwardCurveFromForwards(FORWARD,
				FORWARD_TIMES,Arrays.copyOfRange(p,CURVE_SIZE,SIZE),TENOR);
		final ForwardCurveFromDiscountCurve overnight = new ForwardCurveFromDiscountCurve(OVERNIGHT,DISCOUNT,null,null);
		return new AnalyticModelFromCurvesAndVols(new RandomVariableFromArrayFactory(),new Curve[] {discount,forward,overnight});
	}

	static Vector<AnalyticProduct> instruments(final RandomVariable[] quotes) {
		final Vector<AnalyticProduct> result = new Vector<>();
		for(int curve=0; curve<2; curve++) {
			final String projection = curve==0 ? OVERNIGHT : FORWARD;
			for(int i=0; i<SHORT_COUNT; i++) {
				result.add(new ForwardRateAgreement(schedule(START+i*TENOR,TENOR,TENOR),quotes[curve*CURVE_SIZE+i],projection,DISCOUNT));
			}
			for(int i=0; i<SWAP_COUNT; i++) { result.add(swap(i+2,quotes[curve*CURVE_SIZE+SHORT_COUNT+i],projection)); }
		}
		return result;
	}

	static Swap swap(final double years, final RandomVariable coupon, final String projection) {
		return new Swap(new SwapLeg(schedule(START,years,projection.equals(OVERNIGHT) ? 1 : TENOR),projection,0.0,DISCOUNT),
				new SwapLeg(schedule(START,years,1),null,coupon,DISCOUNT));
	}
	static Schedule schedule(final double start, final double years, final double step) {
		final int periods = (int)Math.ceil(years/step);
		final double[] times = new double[periods+1];
		for(int i=0; i<=periods; i++) { times[i] = start+Math.min(i*step,years); }
		return new RegularSchedule(new TimeDiscretizationFromArray(times));
	}

	static boolean[][] equationDependencies() {
		final boolean[][] mask = new boolean[SIZE][2*SIZE];
		for(int curve=0; curve<2; curve++) {
			for(int i=0; i<CURVE_SIZE; i++) {
				final int row = curve*CURVE_SIZE+i;
				if(i<SHORT_COUNT) {
					final double fixing = START+i*TENOR;
					addSupport(mask[row],DISCOUNT_TIMES,fixing,-1);
					if(curve==0) { addSupport(mask[row],DISCOUNT_TIMES,fixing+TENOR,-1); }
					else { addSupport(mask[row],FORWARD_TIMES,fixing,CURVE_SIZE); }
				} else {
					System.arraycopy(swapDependencies(i-SHORT_COUNT+2,curve==0),0,mask[row],0,SIZE);
				}
				mask[row][SIZE+row] = true;
			}
		}
		return mask;
	}
	static boolean[] swapDependencies(final double years, final boolean overnight) {
		final boolean[] mask = new boolean[SIZE];
		final double step = overnight ? 1 : TENOR;
		for(int i=0; i<(int)Math.round(years/step); i++) {
			final double fixing = START+i*step;
			addSupport(mask,DISCOUNT_TIMES,fixing+step,-1);
			if(overnight) { addSupport(mask,DISCOUNT_TIMES,fixing,-1); }
			else { addSupport(mask,FORWARD_TIMES,fixing,CURVE_SIZE); }
		}
		// Fixed-leg stub dates need not coincide with full floating periods in general.
		for(int i=1; i<=(int)Math.ceil(years); i++) { addSupport(mask,DISCOUNT_TIMES,START+Math.min(i,years),-1); }
		return mask;
	}
	static void addSupport(final boolean[] mask, final double[] times, final double time, final int offset) {
		int left = Arrays.binarySearch(times,time), right = left;
		if(left<0) { right = Math.min(-left-1,times.length-1); left = Math.max(0,-left-2); }
		if(left+offset>=0) { mask[left+offset] = true; }
		if(right+offset>=0) { mask[right+offset] = true; }
	}
	static double[] gradient(final RandomVariable value, final RandomVariableDifferentiable[] parameters, final boolean[] required) {
		final Map<Long,RandomVariable> gradient = ((RandomVariableDifferentiable)value).getGradient();
		final double[] result = new double[SIZE];
		for(int i=0; i<SIZE; i++) {
			final RandomVariable derivative = gradient.get(parameters[i].getID());
			if(required[i]) { assertNotNull(derivative,"Missing dependency "+PARAMETER_IDS.get(i)); }
			if(derivative!=null) { result[i] = derivative.doubleValue(); }
			if(!required[i]) { assertEquals(0,result[i],1E-13,"Declared structural zero."); }
		}
		return result;
	}
	static double bookValue(final AnalyticProduct[] trades, final AnalyticModel model) {
		double value = 0;
		for(int i=0; i<trades.length; i++) { value += WEIGHTS[i]*trades[i].getValueAsRandomVariable(0,model).doubleValue(); }
		return value;
	}
	static double[] parameters(final AnalyticModel model) {
		final double[] result = new double[SIZE];
		for(int i=0; i<CURVE_SIZE; i++) {
			result[i] = model.getCurve(DISCOUNT).getParameterAsRandomVariable()[i].doubleValue();
			result[CURVE_SIZE+i] = model.getCurve(FORWARD).getParameterAsRandomVariable()[i].doubleValue();
		}
		return result;
	}
	static RandomVariable[] constants(final double[] values) {
		final RandomVariable[] result = new RandomVariable[values.length];
		for(int i=0; i<values.length; i++) { result[i] = new Scalar(values[i]); }
		return result;
	}
	static double primitiveSwapValue(final double[] parameters, final double years, final double coupon) {
		final double[] logDiscount = new double[CURVE_SIZE+1];
		for(int i=0; i<CURVE_SIZE; i++) { logDiscount[i+1] = Math.log(parameters[i]); }
		final double[] forwards = Arrays.copyOfRange(parameters,CURVE_SIZE,SIZE);
		double value = 0;
		for(int i=0; i<(int)Math.round(years/TENOR); i++) {
			final double fixing = START+i*TENOR;
			value += TENOR*interpolate(FORWARD_TIMES,forwards,fixing)*Math.exp(interpolate(DISCOUNT_TIMES,logDiscount,fixing+TENOR));
		}
		for(int i=0; i<(int)Math.ceil(years); i++) {
			final double accrual = Math.min(1,years-i);
			value -= coupon*accrual*Math.exp(interpolate(DISCOUNT_TIMES,logDiscount,START+i+accrual));
		}
		return value;
	}
	static double interpolate(final double[] times, final double[] values, final double t) {
		final int found = Arrays.binarySearch(times,t);
		if(found>=0) { return values[found]; }
		final int right = -found-1;
		if(right==0) { return values[0]; }
		if(right==times.length) { return values[values.length-1]; }
		final double weight = (t-times[right-1])/(times[right]-times[right-1]);
		return values[right-1]*(1-weight)+values[right]*weight;
	}
	static double dot(final double[] a, final double[] b) {
		double result = 0; for(int i=0; i<a.length; i++) { result += a[i]*b[i]; } return result;
	}
	static double bumpTolerance(final double h) {
		// Central differences have O(h^2) truncation. The 1E-8 floor is in PV per
		// decimal rate at unit notional (1 micro-EUR/bp at the reported 1m notional),
		// allowing calibration/rounding noise at the smallest bump. The measured
		// three-step errors are printed rather than concealed by this bound.
		return 5*h*h+1E-8;
	}
	static double[] discountTimes() {
		final double[] times = new double[CURVE_SIZE+1];
		for(int i=0; i<CURVE_SIZE; i++) { times[i+1] = START+(i<SHORT_COUNT ? (i+1)*TENOR : i-SHORT_COUNT+2); }
		return times;
	}
	static double[] forwardTimes() {
		final double[] times = new double[CURVE_SIZE];
		for(int i=0; i<CURVE_SIZE; i++) { times[i] = START+(i<SHORT_COUNT ? i*TENOR : i-SHORT_COUNT+2-TENOR); }
		return times;
	}
	static List<String> parameterIds() {
		final List<String> labels = new ArrayList<>();
		for(int i=0; i<CURVE_SIZE; i++) { labels.add(DISCOUNT+"/DF/"+DISCOUNT_TIMES[i+1]+"Y/discount-factor"); }
		for(int i=0; i<CURVE_SIZE; i++) { labels.add(FORWARD+"/fixing/"+FORWARD_TIMES[i]+"Y/decimal-rate"); }
		return labels;
	}
	static List<String> quoteIds() {
		final List<String> labels = new ArrayList<>();
		for(int curve=0; curve<2; curve++) {
			for(int i=0; i<SHORT_COUNT; i++) { labels.add((curve==0 ? DISCOUNT+"/overnight-forward/" : FORWARD+"/FRA/")+(3+3*i)+"Mx"+(6+3*i)+"M/decimal-rate"); }
			for(int i=0; i<SWAP_COUNT; i++) { labels.add((curve==0 ? DISCOUNT : FORWARD)+"/swap/start3M/tenor"+(i+2)+"Y/decimal-rate"); }
		}
		return labels;
	}
}
