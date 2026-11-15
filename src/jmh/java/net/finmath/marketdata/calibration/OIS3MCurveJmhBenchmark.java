package net.finmath.marketdata.calibration;

import static net.finmath.marketdata.calibration.OIS3MCurveAADExampleTest.BUMPS;
import static net.finmath.marketdata.calibration.OIS3MCurveAADExampleTest.COUPONS;
import static net.finmath.marketdata.calibration.OIS3MCurveAADExampleTest.CURVE_SIZE;
import static net.finmath.marketdata.calibration.OIS3MCurveAADExampleTest.DISCOUNT;
import static net.finmath.marketdata.calibration.OIS3MCurveAADExampleTest.DISCOUNT_TIMES;
import static net.finmath.marketdata.calibration.OIS3MCurveAADExampleTest.FORWARD;
import static net.finmath.marketdata.calibration.OIS3MCurveAADExampleTest.PARAMETER_IDS;
import static net.finmath.marketdata.calibration.OIS3MCurveAADExampleTest.QUOTES;
import static net.finmath.marketdata.calibration.OIS3MCurveAADExampleTest.QUOTE_IDS;
import static net.finmath.marketdata.calibration.OIS3MCurveAADExampleTest.SIZE;
import static net.finmath.marketdata.calibration.OIS3MCurveAADExampleTest.TRADE_YEARS;
import static net.finmath.marketdata.calibration.OIS3MCurveAADExampleTest.WEIGHTS;

import net.finmath.marketdata.sensitivity.CalibrationSensitivity;

import net.finmath.marketdata.sensitivity.MarketDataInputs;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.products.AnalyticProduct;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.optimizer.SolverException;
import net.finmath.optimizer.StochasticPathwiseOptimizerFactoryLevenbergMarquardt;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * The exact 40-quote OIS/3M example, measured without assertion or console-output
 * work in timed operations. Both solvers use 200 iterations, 1E-14 improvement
 * tolerance and one derivative worker. Initial calibration uses a fixed flat guess;
 * quote-bump calibrations warm-start from the passive fitted base parameters.
 * Every trial independently validates all 40 double API quote bumps at three steps.
 * Setup, calibration/preparation and reused-snapshot risk have separate boundaries.
 */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations=3,time=1)
@Measurement(iterations=5,time=1)
@Fork(value=3,jvmArgsAppend={"-Xms512m","-Xmx512m"})
public class OIS3MCurveJmhBenchmark {

	private final AnalyticProduct[] trades = new AnalyticProduct[TRADE_YEARS.length];
	private final boolean[] allParameters = new boolean[SIZE];
	private final boolean[][] tradeDependencies = new boolean[TRADE_YEARS.length][];
	private final double[] initial = initialParameters();
	private double[] fitted, doubleApiFitted, preparedParameterRisk;
	private AnalyticModel ordinaryModel;
	private net.finmath.marketdata.model.AnalyticModel doubleApiModel;
	private net.finmath.marketdata.products.AnalyticProduct[] doubleApiTrades;
	private Snapshot snapshot;
	private RandomVariable prebuiltValue;
	private double[] maximumBumpErrors;
	private int rvIterations, doubleApiIterations;
	private double rvAccuracy, doubleApiAccuracy;

	/** Validate values, calibration equations, all quotes and aggregate/matrix agreement. */
	@Setup(Level.Trial)
	public void setup() throws SolverException {
		Arrays.fill(allParameters,true);
		for(int i=0; i<trades.length; i++) {
			trades[i] = OIS3MCurveAADExampleTest.swap(TRADE_YEARS[i],new Scalar(COUPONS[i]),FORWARD);
			tradeDependencies[i] = OIS3MCurveAADExampleTest.swapDependencies(TRADE_YEARS[i],false);
		}
		doubleApiTrades = OIS3MDoubleApiBenchmarkSupport.trades();
		final Fit rvFit = fitRV(QUOTES,initial);
		ordinaryModel = rvFit.model; rvIterations = rvFit.iterations; rvAccuracy = rvFit.accuracy;
		final OIS3MDoubleApiBenchmarkSupport.Fit doubleApiFit = OIS3MDoubleApiBenchmarkSupport.fit(QUOTES,initial);
		doubleApiModel = doubleApiFit.getModel(); doubleApiIterations = doubleApiFit.getIterations(); doubleApiAccuracy = doubleApiFit.getAccuracy();
		fitted = OIS3MCurveAADExampleTest.parameters(ordinaryModel);
		doubleApiFitted = OIS3MDoubleApiBenchmarkSupport.parameters(doubleApiModel);
		for(int i=0; i<SIZE; i++) { close(fitted[i],doubleApiFitted[i],2E-11,"double/RV fitted parameters"); }
		for(final AnalyticProduct product : OIS3MCurveAADExampleTest.instruments(OIS3MCurveAADExampleTest.constants(QUOTES))) {
			close(0,product.getValueAsRandomVariable(0,ordinaryModel).doubleValue(),3E-12,"RV calibration residual");
		}
		for(final net.finmath.marketdata.products.AnalyticProduct product : OIS3MDoubleApiBenchmarkSupport.instruments(QUOTES)) {
			close(0,product.getValue(0,doubleApiModel),3E-12,"double API calibration residual");
		}
		snapshot = prepareSnapshot(fitted);
		prebuiltValue = value(snapshot.model);
		preparedParameterRisk = gradient(prebuiltValue,snapshot.parameters,allParameters);
		close(doubleApiPV(),ordinaryRVPV(),2E-12,"double/RV PV");
		close(doubleApiPV(),prebuiltValue.doubleValue(),2E-12,"double/AAD PV");
		final double[][] tradeRisk = existingSnapshotAllTradeQuoteRisk();
		final double[] aggregateRisk = existingSnapshotQuoteRisk();
		for(int i=0; i<trades.length; i++) {
			close(OIS3MCurveAADExampleTest.primitiveSwapValue(fitted,TRADE_YEARS[i],COUPONS[i]),
					trades[i].getValueAsRandomVariable(0,snapshot.model).doubleValue(),2E-12,"independent scalar cashflow value");
		}
		for(int j=0; j<SIZE; j++) {
			double sum = 0;
			for(int i=0; i<trades.length; i++) { sum += WEIGHTS[i]*tradeRisk[i][j]; }
			close(sum,aggregateRisk[j],2E-11,"aggregate versus full trade matrix");
		}
		maximumBumpErrors = new double[BUMPS.length];
		for(int k=0; k<BUMPS.length; k++) {
			final double h = BUMPS[k];
			final double[][] bumped = doubleApiQuoteMatrix(h);
			for(int j=0; j<SIZE; j++) {
				double aggregateBump = 0;
				for(int i=0; i<trades.length; i++) {
					close(tradeRisk[i][j],bumped[i][j],OIS3MCurveAADExampleTest.bumpTolerance(h),"double API recalibrated trade quote "+j);
					aggregateBump += WEIGHTS[i]*bumped[i][j];
				}
				maximumBumpErrors[k] = Math.max(maximumBumpErrors[k],Math.abs(aggregateBump-aggregateRisk[j]));
				close(aggregateRisk[j],aggregateBump,OIS3MCurveAADExampleTest.bumpTolerance(h),"double API recalibrated book quote "+j);
			}
		}
		final double[] parameterBumps = doubleApiParameterBumps();
		for(int j=0; j<SIZE; j++) { close(preparedParameterRisk[j],parameterBumps[j],1E-8,"double API parameter bump "+j); }
		close(doubleApiPV(),OIS3MSwapAnalyticRisk.value(fitted),2E-12,"independent analytic PV");
		final double[] analytic = OIS3MSwapAnalyticRisk.parameterGradient(fitted);
		for(int j=0; j<SIZE; j++) { close(preparedParameterRisk[j],analytic[j],2E-11,"independent analytic parameter "+j); }
		final double[] coldRisk = calibrateAndQuoteRisk();
		for(int j=0; j<SIZE; j++) { close(aggregateRisk[j],coldRisk[j],2E-11,"full initial-request risk"); }
	}

	/** Double API PV of the weighted three-trade book at existing curves. */
	@Benchmark public double doubleApiPV() { return OIS3MDoubleApiBenchmarkSupport.bookValue(doubleApiTrades,doubleApiModel); }
	/** Ordinary deterministic RV PV of the same book at existing curves. */
	@Benchmark public double ordinaryRVPV() { return value(ordinaryModel).doubleValue(); }
	/** Fresh aggregate valuation graph on existing selected leaves/curve caches, without a sweep. */
	@Benchmark public RandomVariable aadGraph() { return value(snapshot.model); }
	/** Parameter reverse sweep on an already constructed aggregate graph, without PV work. */
	@Benchmark public double[] aadReverse() { return gradient(prebuiltValue,snapshot.parameters,allParameters); }
	/** Fresh aggregate PV graph plus one parameter reverse sweep, without quote mapping. */
	@Benchmark public double[] existingSnapshotParameterRisk() { return gradient(value(snapshot.model),snapshot.parameters,allParameters); }
	/** Cached implicit mapping of an already supplied parameter adjoint, without graph/sweep work. */
	@Benchmark public double[] implicitMappingOnly() { return snapshot.operator.applyAdjoint(preparedParameterRisk); }
	/** Fresh aggregate PV graph, parameter reverse sweep and complete 40-quote mapping. */
	@Benchmark public double[] existingSnapshotQuoteRisk() { return quoteRisk(snapshot); }
	/** Fresh graph and separate reverse sweep for each trade, returning its unweighted 3-by-40 quote matrix. */
	@Benchmark public double[][] existingSnapshotAllTradeQuoteRisk() {
		final double[][] result = new double[trades.length][];
		for(int i=0; i<trades.length; i++) {
			result[i] = snapshot.operator.applyAdjoint(gradient(trades[i].getValueAsRandomVariable(0,snapshot.model),snapshot.parameters,tradeDependencies[i]));
		}
		return result;
	}
	/** Independent sparse vanilla-swap parameter partials; fixture-specific. */
	@Benchmark public double[] analyticParameterRisk() { return OIS3MSwapAnalyticRisk.parameterGradient(fitted); }
	/** Analytic swap partials plus the same cached AAD-prepared implicit mapping. */
	@Benchmark public double[] analyticQuoteRisk() { return snapshot.operator.applyAdjoint(OIS3MSwapAnalyticRisk.parameterGradient(fitted)); }

	/** Full passive RV calibration from the fixed flat guess; includes constructing initial curves/products. */
	@Benchmark public AnalyticModel ordinaryRVCalibration() throws SolverException { return fitRV(QUOTES,initial).model; }
	/** Full double API calibration from the identical fixed flat guess and optimizer settings. */
	@Benchmark public net.finmath.marketdata.model.AnalyticModel doubleApiCalibration() throws SolverException {
		return OIS3MDoubleApiBenchmarkSupport.calibrate(QUOTES,initial);
	}
	/** New leaves/model/equations, 40 AAD equation sweeps, diagnostics and factorizations at a known solution. */
	@Benchmark public CalibrationSensitivity prepareFactorization() { return prepareSnapshot(fitted).operator; }
	/** Complete new snapshot preparation and aggregate quote risk at known calibrated parameter values. */
	@Benchmark public double[] freshSnapshotQuoteRisk() { return quoteRisk(prepareSnapshot(fitted)); }
	/** One complete initial request: passive RV calibration, new AAD snapshot/factorization, PV and quote gradient. */
	@Benchmark public double[] calibrateAndQuoteRisk() throws SolverException {
		return quoteRisk(prepareSnapshot(OIS3MCurveAADExampleTest.parameters(fitRV(QUOTES,initial).model)));
	}
	/** Full 40-quote central gradient: 80 double API recalibrations, each followed by book valuation. */
	@Benchmark public double[] doubleApiQuoteBumpRecalibrate() throws SolverException {
		final double h = 1E-5;
		final double[] result = new double[SIZE];
		for(int j=0; j<SIZE; j++) {
			final double[] up = QUOTES.clone(), down = QUOTES.clone(); up[j] += h; down[j] -= h;
			result[j] = (OIS3MDoubleApiBenchmarkSupport.bookValue(doubleApiTrades,OIS3MDoubleApiBenchmarkSupport.calibrate(up,doubleApiFitted))
					-OIS3MDoubleApiBenchmarkSupport.bookValue(doubleApiTrades,OIS3MDoubleApiBenchmarkSupport.calibrate(down,doubleApiFitted)))/(2*h);
		}
		return result;
	}
	/** Full 3-by-40 central quote matrix, sharing the same 80 double API calibrations across all three trades. */
	@Benchmark public double[][] doubleApiAllTradeQuoteBumpRecalibrate() throws SolverException { return doubleApiQuoteMatrix(1E-5); }
	/** Full 40-parameter central gradient: 80 new double API models/book PVs, with no calibration. */
	@Benchmark public double[] doubleApiParameterBumps() {
		final double h = 1E-5;
		final double[] result = new double[SIZE];
		for(int j=0; j<SIZE; j++) {
			final double[] up = doubleApiFitted.clone(), down = doubleApiFitted.clone(); up[j] += h; down[j] -= h;
			result[j] = (OIS3MDoubleApiBenchmarkSupport.bookValue(doubleApiTrades,OIS3MDoubleApiBenchmarkSupport.model(up))
					-OIS3MDoubleApiBenchmarkSupport.bookValue(doubleApiTrades,OIS3MDoubleApiBenchmarkSupport.model(down)))/(2*h);
		}
		return result;
	}

	private double[][] doubleApiQuoteMatrix(final double h) throws SolverException {
		final double[][] result = new double[trades.length][SIZE];
		for(int j=0; j<SIZE; j++) {
			final double[] up = QUOTES.clone(), down = QUOTES.clone(); up[j] += h; down[j] -= h;
			final double[] high = OIS3MDoubleApiBenchmarkSupport.tradeValues(doubleApiTrades,OIS3MDoubleApiBenchmarkSupport.calibrate(up,doubleApiFitted));
			final double[] low = OIS3MDoubleApiBenchmarkSupport.tradeValues(doubleApiTrades,OIS3MDoubleApiBenchmarkSupport.calibrate(down,doubleApiFitted));
			for(int i=0; i<trades.length; i++) { result[i][j] = (high[i]-low[i])/(2*h); }
		}
		return result;
	}
	private RandomVariable value(final AnalyticModel model) {
		RandomVariable result = new Scalar(0);
		for(int i=0; i<trades.length; i++) { result = result.add(trades[i].getValueAsRandomVariable(0,model).mult(WEIGHTS[i])); }
		return result;
	}
	private double[] quoteRisk(final Snapshot state) { return state.operator.applyAdjoint(gradient(value(state.model),state.parameters,allParameters)); }
	private static Snapshot prepareSnapshot(final double[] fitted) {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariableDifferentiable[] parameters = new RandomVariableDifferentiable[SIZE], quotes = new RandomVariableDifferentiable[SIZE];
		for(int i=0; i<SIZE; i++) {
			parameters[i] = MarketDataInputs.active(factory,PARAMETER_IDS.get(i),i<CURVE_SIZE ? "discount-factor" : "decimal-rate",fitted[i]).getValue();
			quotes[i] = MarketDataInputs.active(factory,QUOTE_IDS.get(i),"decimal-rate",QUOTES[i]).getValue();
		}
		final AnalyticModel model = OIS3MCurveAADExampleTest.model(parameters);
		final java.util.List<AnalyticProduct> products = OIS3MCurveAADExampleTest.instruments(quotes);
		final RandomVariable[] equations = new RandomVariable[SIZE];
		for(int i=0; i<SIZE; i++) { equations[i] = products.get(i).getValueAsRandomVariable(0,model); }
		return new Snapshot(parameters,model,CalibrationSensitivity.fromAAD(PARAMETER_IDS,QUOTE_IDS,parameters,quotes,equations,
				OIS3MCurveAADExampleTest.equationDependencies(),2E-11,1E8));
	}
	private static Fit fitRV(final double[] quotes, final double[] initial) throws SolverException {
		final AnalyticModel model = OIS3MCurveAADExampleTest.model(OIS3MCurveAADExampleTest.constants(initial));
		final Solver solver = Solver.withStochasticOptimizer(model,OIS3MCurveAADExampleTest.instruments(OIS3MCurveAADExampleTest.constants(quotes)),null,null,0,
				new StochasticPathwiseOptimizerFactoryLevenbergMarquardt(200,1E-14,1));
		final AnalyticModel fitted = solver.getCalibratedModel(new LinkedHashSet<ParameterObject>(Arrays.asList(model.getCurve(DISCOUNT),model.getCurve(FORWARD))));
		if(!Double.isFinite(solver.getAccuracy()) || solver.getAccuracy()>1E-12) { throw new IllegalStateException("RV calibration residual "+solver.getAccuracy()); }
		return new Fit(fitted,solver.getIterations(),solver.getAccuracy());
	}
	private static double[] gradient(final RandomVariable value, final RandomVariableDifferentiable[] parameters, final boolean[] required) {
		final Map<Long,RandomVariable> gradient = ((RandomVariableDifferentiable)value).getGradient();
		final double[] result = new double[SIZE];
		for(int i=0; i<SIZE; i++) {
			final RandomVariable derivative = gradient.get(parameters[i].getID());
			if(derivative==null && required[i]) { throw new IllegalStateException("Missing selected parameter derivative "+PARAMETER_IDS.get(i)); }
			if(derivative!=null) { result[i] = derivative.doubleValue(); }
			if(!required[i] && Math.abs(result[i])>1E-13) { throw new IllegalStateException("Nonzero derivative at declared structural zero."); }
		}
		return result;
	}
	private static double[] initialParameters() {
		final double[] initial = new double[SIZE];
		for(int i=0; i<CURVE_SIZE; i++) { initial[i] = Math.exp(-0.02*DISCOUNT_TIMES[i+1]); initial[CURVE_SIZE+i] = 0.025; }
		return initial;
	}
	private static void close(final double expected, final double actual, final double tolerance, final String description) {
		if(!Double.isFinite(actual) || Math.abs(expected-actual)>tolerance) {
			throw new IllegalStateException(description+": expected "+expected+", actual "+actual+", tolerance "+tolerance);
		}
	}
	private static final class Snapshot {
		private final RandomVariableDifferentiable[] parameters;
		private final AnalyticModel model;
		private final CalibrationSensitivity operator;
		private Snapshot(final RandomVariableDifferentiable[] parameters, final AnalyticModel model, final CalibrationSensitivity operator) {
			this.parameters = parameters; this.model = model; this.operator = operator;
		}
	}
	private static final class Fit {
		private final AnalyticModel model;
		private final int iterations;
		private final double accuracy;
		private Fit(final AnalyticModel model, final int iterations, final double accuracy) {
			this.model = model; this.iterations = iterations; this.accuracy = accuracy;
		}
	}

	/**
	 * Run trial validation outside JMH and print the fixture diagnostics, without timing claims.
	 * @param args Unused.
	 * @throws SolverException If a calibration fails.
	 */
	public static void main(final String[] args) throws SolverException {
		final OIS3MCurveJmhBenchmark benchmark = new OIS3MCurveJmhBenchmark();
		benchmark.setup();
		System.out.println("Quotes=40; fitted parameters=40; downstream trades=3; initial optimizer workers=1");
		System.out.println("Double/RV PV="+benchmark.doubleApiPV()+" / "+benchmark.ordinaryRVPV());
		System.out.println("Double/RV cold calibration iterations="+benchmark.doubleApiIterations+" / "+benchmark.rvIterations);
		System.out.println("Double/RV calibration RMS="+benchmark.doubleApiAccuracy+" / "+benchmark.rvAccuracy);
		System.out.println("AAD equation norm="+benchmark.snapshot.operator.getResidualNorm()+"; condition="+benchmark.snapshot.operator.getConditionNumber());
		System.out.println("Maximum aggregate quote errors at "+Arrays.toString(BUMPS)+"="+Arrays.toString(benchmark.maximumBumpErrors));
		System.out.println("Double/RV/independent values, 3-by-40 quote bumps at three steps, aggregate/matrix consistency and full initial-request risk passed.");
	}
}
