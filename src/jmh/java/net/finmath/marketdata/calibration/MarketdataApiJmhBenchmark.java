package net.finmath.marketdata.calibration;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametric;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.marketdata.products.AnalyticProduct;
import net.finmath.optimizer.SolverException;
import net.finmath.optimizer.StochasticPathwiseOptimizerFactoryLevenbergMarquardt;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * Three-way API comparison on identical OIS/3M curves and schedules.
 * Run doubleApi methods with either the frozen baseline or current main classes;
 * run randomVariableApi methods only with current classes. Trial setup uses only
 * the unchanged double API, so the same compiled harness serves both revisions.
 * The old revision is a separate JVM classpath, never an adapter labelled primitive.
 */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations=3,time=1)
@Measurement(iterations=5,time=1)
@Fork(value=3,jvmArgsAppend={"-Xms512m","-Xmx512m"})
public class MarketdataApiJmhBenchmark {

	/** Number of repetitions of the three-trade book (145 coupons per copy). */
	@Param({"1", "32"})
	public int bookCopies;
	private AnalyticModel model;
	private AnalyticProduct[] trades;
	private CapletVolatilitiesParametric surface;
	private double[] initial;

	/** @throws SolverException If the common forty-quote calibration fails. */
	@Setup(Level.Trial)
	public void setup() throws SolverException {
		initial = new double[OIS3MCurveAADExampleTest.SIZE];
		for(int i=0; i<OIS3MCurveAADExampleTest.CURVE_SIZE; i++) {
			initial[i] = Math.exp(-.02*OIS3MCurveAADExampleTest.DISCOUNT_TIMES[i+1]);
			initial[OIS3MCurveAADExampleTest.CURVE_SIZE+i] = .025;
		}
		model = OIS3MDoubleApiBenchmarkSupport.calibrate(OIS3MCurveAADExampleTest.QUOTES,initial);
		trades = OIS3MDoubleApiBenchmarkSupport.trades();
		surface = new CapletVolatilitiesParametric("caplet",null,model.getForwardCurve(OIS3MCurveAADExampleTest.FORWARD),
				model.getDiscountCurve(OIS3MCurveAADExampleTest.DISCOUNT),.2,.1,.3,.05,.25);
		final double[] fitted = OIS3MDoubleApiBenchmarkSupport.parameters(model);
		for(int i=0; i<trades.length; i++) {
			final double independent = OIS3MCurveAADExampleTest.primitiveSwapValue(fitted,
					OIS3MCurveAADExampleTest.TRADE_YEARS[i],OIS3MCurveAADExampleTest.COUPONS[i]);
			if(Math.abs(trades[i].getValue(0,model)-independent)>2E-12) {
				throw new IllegalStateException("Double API differs from independent scalar cashflow reference.");
			}
		}
	}

	/** @return Parametric caplet surface price via the double API. */
	@Benchmark
	public double doubleApiCapletPrice() { return surface.getValue(model,5,.025,QuotingConvention.PRICE); }

	/** @return Parametric caplet surface price with ordinary RV arithmetic. */
	@Benchmark
	public RandomVariable randomVariableApiCapletPrice() { return surface.getValueAsRandomVariable(model,5,.025,QuotingConvention.PRICE); }

	/** @return One swap PV, using the unchanged double API. */
	@Benchmark
	public double doubleApiSingleSwapPV() { return trades[0].getValue(0,model); }

	/** @return One swap RV, with no AAD factory or leaves. */
	@Benchmark
	public RandomVariable randomVariableApiSingleSwapPV() { return trades[0].getValueAsRandomVariable(0,model); }

	/** @return Aggregate scalar PV. */
	@Benchmark
	public double doubleApiBookPV() {
		double value = 0;
		for(int copy=0; copy<bookCopies; copy++) {
			for(int i=0; i<trades.length; i++) { value += OIS3MCurveAADExampleTest.WEIGHTS[i]*trades[i].getValue(0,model); }
		}
		return value;
	}

	/** @return Aggregate RV PV, using the same passive model and products. */
	@Benchmark
	public RandomVariable randomVariableApiBookPV() {
		RandomVariable value = new Scalar(0);
		for(int copy=0; copy<bookCopies; copy++) {
			for(int i=0; i<trades.length; i++) { value = value.add(trades[i].getValueAsRandomVariable(0,model).mult(OIS3MCurveAADExampleTest.WEIGHTS[i])); }
		}
		return value;
	}

	/** @return A freshly calibrated model. @throws SolverException On calibration failure. */
	@Benchmark
	public AnalyticModel doubleApiCalibration() throws SolverException {
		return OIS3MDoubleApiBenchmarkSupport.calibrate(OIS3MCurveAADExampleTest.QUOTES,initial);
	}

	/** @return A freshly pathwise-calibrated model. @throws SolverException On calibration failure. */
	@Benchmark
	public AnalyticModel randomVariableApiCalibration() throws SolverException {
		final AnalyticModel start = OIS3MDoubleApiBenchmarkSupport.model(initial);
		final Solver solver = Solver.withStochasticOptimizer(start,OIS3MDoubleApiBenchmarkSupport.instruments(OIS3MCurveAADExampleTest.QUOTES),
				null,null,0,new StochasticPathwiseOptimizerFactoryLevenbergMarquardt(200,1E-14,1));
		return solver.getCalibratedModel(new LinkedHashSet<ParameterObject>(Arrays.asList(
				start.getCurve(OIS3MCurveAADExampleTest.DISCOUNT),start.getCurve(OIS3MCurveAADExampleTest.FORWARD))));
	}
}
