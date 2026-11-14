package net.finmath.marketdata2.benchmark;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Vector;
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

import net.finmath.functions.AnalyticFormulas;
import net.finmath.marketdata2.calibration.CalibrationSensitivity;
import net.finmath.marketdata2.calibration.ParameterObject;
import net.finmath.marketdata2.calibration.Solver;
import net.finmath.marketdata2.model.AnalyticModel;
import net.finmath.marketdata2.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata2.model.curves.Curve;
import net.finmath.marketdata2.model.curves.CurveInterpolation.ExtrapolationMethod;
import net.finmath.marketdata2.model.curves.CurveInterpolation.InterpolationEntity;
import net.finmath.marketdata2.model.curves.CurveInterpolation.InterpolationMethod;
import net.finmath.marketdata2.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata2.model.volatilities.CapletVolatilitiesParametric;
import net.finmath.marketdata2.model.volatilities.OptionQuoteConversion;
import net.finmath.marketdata2.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.marketdata2.products.AbstractAnalyticProduct;
import net.finmath.marketdata2.products.AnalyticProduct;
import net.finmath.montecarlo.RandomVariableFromArrayFactory;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.optimizer.SolverException;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * Small exact curve calibration and non-swap surface workloads. Trial setup checks
 * independent analytic quote risk, primitive value parity and three central steps.
 * Each thread owns its snapshots; measured operations return consumed results.
 */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations=3,time=1)
@Measurement(iterations=5,time=1)
@Fork(value=3,jvmArgsAppend={"-Xms512m","-Xmx512m"})
public class CalibrationAndSurfaceJmhBenchmark {

	private static final double[] TIMES = { 0.5, 1.0, 2.0 };
	private static final double[] QUOTES = { 0.02, 0.025, 0.03 };
	private static final double[] CASHFLOWS = { 0.02, 0.03, 1.04 };
	private static final double[] VOL_PARAMETERS = { 0.2, 0.03, 0.4, 0.1 };
	private static final List<String> PARAMETERS = Arrays.asList("EUR/DF/6M/discount-factor", "EUR/DF/1Y/discount-factor", "EUR/DF/2Y/discount-factor");
	private static final List<String> QUOTE_IDS = Arrays.asList("EUR/deposit/6M/decimal-rate", "EUR/deposit/1Y/decimal-rate", "EUR/deposit/2Y/decimal-rate");
	private final RandomVariableDifferentiableAADFactory aad = new RandomVariableDifferentiableAADFactory();
	private double[] calibratedParameters;
	private RandomVariableDifferentiable[] activeParameters;
	private AnalyticModel activeModel;
	private CalibrationSensitivity sensitivity;
	private RandomVariableDifferentiable[] activeVolParameters;
	private CapletVolatilitiesParametric ordinarySurface, activeSurface;
	private net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametric primitiveSurface;

	/** Validate the economic workload outside all measurement intervals. */
	@Setup(Level.Trial)
	public void setup() throws SolverException {
		final AnalyticModel calibrated = calibrateRV(QUOTES);
		calibratedParameters = Arrays.stream(calibrated.getCurve("discount").getParameter()).mapToDouble(RandomVariable::doubleValue).toArray();
		for(int i=0;i<3;i++) { close(1/(1+QUOTES[i]*TIMES[i]), calibratedParameters[i], 1E-12, "calibrated discount"); }
		activeParameters = leaves(calibratedParameters);
		activeModel = model(activeParameters);
		sensitivity = prepareFactorization();
		final double[] risk = existingSnapshotQuoteRisk();
		for(int i=0;i<3;i++) { close(-CASHFLOWS[i]*TIMES[i]/Math.pow(1+QUOTES[i]*TIMES[i],2), risk[i], 1E-12, "analytic quote risk"); }
		close(value(calibrated).doubleValue(), primitiveValue(calibratePrimitive(QUOTES)), 1E-12, "calibrated primitive PV");
		for(final double step : new double[] {1E-4,1E-5,1E-6}) {
			final double[] bumped = quoteBumps(step);
			for(int i=0;i<3;i++) { close(risk[i], bumped[i], 1E-7, "full recalibration risk"); }
		}
		activeVolParameters = leaves(VOL_PARAMETERS);
		activeSurface = surface(activeVolParameters);
		ordinarySurface = surface(constants(VOL_PARAMETERS));
		primitiveSurface = primitiveSurface(VOL_PARAMETERS);
		close(primitiveSurfacePrice(), ordinarySurfacePrice(), 1E-13, "surface primitive PV");
		close(primitiveSurfacePrice(), surfaceGraph().doubleValue(), 1E-13, "surface active PV");
		final double[] volRisk = surfaceFullGradient();
		for(final double step : new double[] {1E-4,1E-5,1E-6}) {
			final double[] bumped = surfaceBumps(step);
			for(int i=0;i<4;i++) { close(volRisk[i], bumped[i], 1E-8, "surface parameter risk"); }
		}
	}

	/** Actual primitive optimizer execution and construction of a calibrated model. */
	@Benchmark public net.finmath.marketdata.model.AnalyticModel primitiveCalibration() throws SolverException { return calibratePrimitive(QUOTES); }
	/** Actual passive RV optimizer execution, with no AAD graph. */
	@Benchmark public AnalyticModel ordinaryRVCalibration() throws SolverException { return calibrateRV(QUOTES); }
	/** Fresh equation graph, selected gradients, diagnostics and reusable factorization. */
	@Benchmark public CalibrationSensitivity prepareFactorization() {
		final RandomVariableDifferentiable[] p = leaves(calibratedParameters), q = leaves(QUOTES);
		final RandomVariable[] equations = new RandomVariable[3];
		final boolean[][] mask = new boolean[3][6];
		for(int i=0;i<3;i++) { equations[i]=p[i].mult(q[i].mult(TIMES[i]).add(1)).sub(1); mask[i][i]=true; mask[i][3+i]=true; }
		return CalibrationSensitivity.fromAAD(PARAMETERS,QUOTE_IDS,p,q,equations,mask,1E-11,1E8);
	}
	/** Fresh bond PV graph and parameter sweep plus implicit mapping at the snapshot. */
	@Benchmark public double[] existingSnapshotQuoteRisk() { return sensitivity.applyAdjoint(gradient(value(activeModel),activeParameters)); }
	/** Complete central quote gradient: six primitive calibrations and revaluations. */
	@Benchmark public double[] primitiveQuoteBumpRecalibrate() throws SolverException { return quoteBumps(1E-5); }
	/** Independent sparse exact risk for this deposit-calibrated fixed-cashflow fixture. */
	@Benchmark public double[] analyticQuoteRisk() {
		final double[] risk = new double[3];
		for(int i=0;i<3;i++) { risk[i]=-CASHFLOWS[i]*TIMES[i]/Math.pow(1+QUOTES[i]*TIMES[i],2); }
		return risk;
	}
	/** Primitive integrated-volatility caplet price at an existing surface. */
	@Benchmark public double primitiveSurfacePrice() { return primitivePrice(primitiveSurface); }
	/** Passive RV integrated-volatility caplet price at an existing surface. */
	@Benchmark public double ordinarySurfacePrice() { return price(ordinarySurface).doubleValue(); }
	/** AAD integrated-volatility plus option-price graph construction. */
	@Benchmark public RandomVariable surfaceGraph() { return price(activeSurface); }
	/** Complete price graph plus all four selected surface-parameter derivatives. */
	@Benchmark public double[] surfaceFullGradient() { return gradient(surfaceGraph(),activeVolParameters); }
	/** Complete primitive four-parameter central gradient, eight price evaluations. */
	@Benchmark public double[] primitiveSurfaceParameterBumps() { return surfaceBumps(1E-5); }

	private static AnalyticModel calibrateRV(final double[] quotes) throws SolverException {
		final AnalyticModel initial = model(constants(new double[] {0.98,0.95,0.91}));
		final Vector<AnalyticProduct> products = new Vector<>();
		for(int i=0;i<3;i++) {
			final double t=TIMES[i], q=quotes[i];
			products.add(new AbstractAnalyticProduct() {
				@Override public RandomVariable getValue(final double evaluationTime, final AnalyticModel model) {
					return model.getDiscountCurve("discount").getDiscountFactor(model,t).mult(1+q*t).sub(1);
				}
			});
		}
		final Solver solver=new Solver(initial,products,Arrays.asList(0.0,0.0,0.0),0.0,1E-13);
		return solver.getCalibratedModel(new LinkedHashSet<ParameterObject>(Arrays.asList(initial.getCurve("discount"))));
	}
	private static net.finmath.marketdata.model.AnalyticModel calibratePrimitive(final double[] quotes) throws SolverException {
		final net.finmath.marketdata.model.curves.DiscountCurveInterpolation curve=net.finmath.marketdata.model.curves.DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors(
				"discount",new double[] {0,0.5,1,2},new double[] {1,0.98,0.95,0.91},new boolean[] {false,true,true,true},
				net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationMethod.LINEAR,
				net.finmath.marketdata.model.curves.CurveInterpolation.ExtrapolationMethod.CONSTANT,
				net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationEntity.VALUE);
		final net.finmath.marketdata.model.AnalyticModel initial=new net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols(new net.finmath.marketdata.model.curves.Curve[] {curve});
		final Vector<net.finmath.marketdata.products.AnalyticProduct> products=new Vector<>();
		for(int i=0;i<3;i++) {
			final double t=TIMES[i], q=quotes[i];
			products.add(new net.finmath.marketdata.products.AbstractAnalyticProduct() {
				@Override public double getValue(final double evaluationTime, final net.finmath.marketdata.model.AnalyticModel model) {
					return model.getDiscountCurve("discount").getDiscountFactor(model,t)*(1+q*t)-1;
				}
			});
		}
		final net.finmath.marketdata.calibration.Solver solver=new net.finmath.marketdata.calibration.Solver(initial,products,Arrays.asList(0.0,0.0,0.0),0.0,1E-13);
		return solver.getCalibratedModel(new LinkedHashSet<net.finmath.marketdata.calibration.ParameterObject>(Arrays.asList(curve)));
	}
	private static AnalyticModel model(final RandomVariable[] p) {
		final DiscountCurveInterpolation curve=DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("discount",new double[] {0,0.5,1,2},
				new RandomVariable[] {new Scalar(1),p[0],p[1],p[2]},new boolean[] {false,true,true,true},InterpolationMethod.LINEAR,ExtrapolationMethod.CONSTANT,InterpolationEntity.VALUE);
		return new AnalyticModelFromCurvesAndVols(new RandomVariableFromArrayFactory(),new Curve[] {curve});
	}
	private static RandomVariable value(final AnalyticModel model) {
		RandomVariable result=new Scalar(0);
		for(int i=0;i<3;i++) { result=result.add(model.getDiscountCurve("discount").getDiscountFactor(model,TIMES[i]).mult(CASHFLOWS[i])); }
		return result;
	}
	private static double primitiveValue(final net.finmath.marketdata.model.AnalyticModel model) {
		double result=0;
		for(int i=0;i<3;i++) { result+=model.getDiscountCurve("discount").getDiscountFactor(model,TIMES[i])*CASHFLOWS[i]; }
		return result;
	}
	private static double[] quoteBumps(final double step) throws SolverException {
		final double[] result=new double[3];
		for(int i=0;i<3;i++) {
			final double[] up=QUOTES.clone(),down=QUOTES.clone(); up[i]+=step; down[i]-=step;
			result[i]=(primitiveValue(calibratePrimitive(up))-primitiveValue(calibratePrimitive(down)))/(2*step);
		}
		return result;
	}
	private RandomVariableDifferentiable[] leaves(final double[] values) {
		final RandomVariableDifferentiable[] result=new RandomVariableDifferentiable[values.length];
		for(int i=0;i<values.length;i++) { result[i]=(RandomVariableDifferentiable)aad.createRandomVariable(values[i]); }
		return result;
	}
	private static RandomVariable[] constants(final double[] values) {
		final RandomVariable[] result=new RandomVariable[values.length];
		for(int i=0;i<values.length;i++) { result[i]=new Scalar(values[i]); }
		return result;
	}
	private static double[] gradient(final RandomVariable value, final RandomVariableDifferentiable[] parameters) {
		final Map<Long,RandomVariable> gradient=((RandomVariableDifferentiable)value).getGradient();
		final double[] result=new double[parameters.length];
		for(int i=0;i<parameters.length;i++) {
			final RandomVariable derivative=gradient.get(parameters[i].getID());
			if(derivative==null) { throw new IllegalStateException("Missing required benchmark gradient "+i); }
			result[i]=derivative.doubleValue();
		}
		return result;
	}
	private static CapletVolatilitiesParametric surface(final RandomVariable[] p) { return new CapletVolatilitiesParametric("vol",null,p[0],p[1],p[2],p[3]); }
	private static net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametric primitiveSurface(final double[] p) {
		return new net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametric("vol",null,p[0],p[1],p[2],p[3]);
	}
	private static RandomVariable price(final CapletVolatilitiesParametric surface) {
		return OptionQuoteConversion.price(new Scalar(0.04),surface.getValue(2,0.035,QuotingConvention.VOLATILITYLOGNORMAL),2,new Scalar(0.035),new Scalar(0.5*Math.exp(-0.02*2.5)),true);
	}
	private static double primitivePrice(final net.finmath.marketdata.model.volatilities.CapletVolatilitiesParametric surface) {
		return AnalyticFormulas.blackScholesGeneralizedOptionValue(0.04,surface.getValue(2,0.035,net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention.VOLATILITYLOGNORMAL),2,0.035,0.5*Math.exp(-0.02*2.5));
	}
	private static double[] surfaceBumps(final double step) {
		final double[] result=new double[4];
		for(int i=0;i<4;i++) {
			final double[] up=VOL_PARAMETERS.clone(),down=VOL_PARAMETERS.clone(); up[i]+=step; down[i]-=step;
			result[i]=(primitivePrice(primitiveSurface(up))-primitivePrice(primitiveSurface(down)))/(2*step);
		}
		return result;
	}
	private static void close(final double expected, final double actual, final double tolerance, final String name) {
		if(!Double.isFinite(actual) || Math.abs(expected-actual)>tolerance) { throw new IllegalStateException(name+": expected "+expected+", actual "+actual); }
	}
}
