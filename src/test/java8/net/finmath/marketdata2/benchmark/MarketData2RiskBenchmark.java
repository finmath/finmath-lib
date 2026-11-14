package net.finmath.marketdata2.benchmark;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.DoubleSupplier;

import net.finmath.marketdata2.model.AnalyticModel;
import net.finmath.marketdata2.model.AnalyticModelFromCurvesAndVols;
import net.finmath.marketdata2.model.curves.Curve;
import net.finmath.marketdata2.model.curves.CurveInterpolation.ExtrapolationMethod;
import net.finmath.marketdata2.model.curves.CurveInterpolation.InterpolationEntity;
import net.finmath.marketdata2.model.curves.CurveInterpolation.InterpolationMethod;
import net.finmath.marketdata2.model.curves.DiscountCurveInterpolation;
import net.finmath.marketdata2.model.curves.ForwardCurveInterpolation;
import net.finmath.marketdata2.products.Swap;
import net.finmath.montecarlo.RandomVariableFromArrayFactory;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.montecarlo.automaticdifferentiation.backward.RandomVariableDifferentiableAADFactory;
import net.finmath.stochastic.RandomVariable;
import net.finmath.time.RegularSchedule;
import net.finmath.time.Schedule;
import net.finmath.time.TimeDiscretizationFromArray;

/**
 * Preliminary, dependency-free benchmark with explicit warm-up and external JVM forks.
 * This is not JMH and its results must not be used to claim package-wide performance.
 * All operations are sequential; allocation counts cover the current thread only.
 * Run main with --book=16 --nodes=8 --years=10 --warmupMillis=500
 * --measurementMillis=1000 --samples=3. Each operation prices one complete book
 * or computes the named complete gradient(s), not one coupon.
 */
public final class MarketData2RiskBenchmark {
	private static volatile double consumed;
	private static volatile Object consumedObject;

	private final int nodes;
	private final double[] times;
	private final double[] inputs;
	private final List<Swap> rvTrades = new ArrayList<>();
	private final List<net.finmath.marketdata.products.Swap> primitiveTrades = new ArrayList<>();
	private final List<List<Coupon>> cashflows = new ArrayList<>();
	private final net.finmath.marketdata.model.AnalyticModel primitiveModel;
	private final Snapshot passive;
	private final Snapshot active;

	public MarketData2RiskBenchmark(final int book, final int nodes, final int years) {
		if(book < 1 || nodes < 2 || years < 1) {
			throw new IllegalArgumentException("book >= 1, nodes >= 2 and years >= 1 required");
		}
		this.nodes = nodes;
		times = new double[nodes];
		inputs = new double[3 * nodes];
		for(int i = 0; i < nodes; i++) {
			times[i] = (double)i * years / (nodes - 1);
			inputs[i] = Math.exp(-(0.02 + 0.005 * i / nodes) * times[i]);
			inputs[nodes + i] = 0.03 + 0.004 * i / nodes;
			inputs[2 * nodes + i] = 0.032 + 0.003 * i / nodes;
		}
		for(int trade = 0; trade < book; trade++) {
			final int maturity = years - trade % years;
			final int tenor = trade % 2;
			final double periodLength = tenor == 0 ? 0.25 : 0.5;
			final double coupon = 0.025 + 0.0005 * (trade % 11);
			final Schedule floating = new RegularSchedule(new TimeDiscretizationFromArray(0.0, (int)(maturity / periodLength), periodLength));
			final Schedule fixed = new RegularSchedule(new TimeDiscretizationFromArray(0.0, maturity, 1.0));
			final String projection = "forward" + tenor;
			rvTrades.add(new Swap(floating, projection, 0.0, "discount", fixed, null, coupon, "discount", false));
			primitiveTrades.add(new net.finmath.marketdata.products.Swap(floating, projection, 0.0, "discount", fixed, null, coupon, "discount", false));
			final List<Coupon> tradeCashflows = new ArrayList<>();
			for(int period = 0; period < floating.getNumberOfPeriods(); period++) {
				tradeCashflows.add(new Coupon(floating.getPayment(period), floating.getFixing(period), (tenor + 1) * nodes, periodLength, 0.0));
			}
			for(int period = 0; period < fixed.getNumberOfPeriods(); period++) {
				tradeCashflows.add(new Coupon(fixed.getPayment(period), 0.0, -1, 1.0, -coupon));
			}
			cashflows.add(tradeCashflows);
		}
		primitiveModel = primitiveSnapshot(inputs);
		passive = snapshot(false);
		active = snapshot(true);
	}

	/**
	 * Run a benchmark fork. Start several independent JVMs and retain each CSV output.
	 * @param args Named integer arguments documented in the class Javadoc.
	 */
	public static void main(final String[] args) {
		Locale.setDefault(Locale.ROOT);
		final int book = argument(args, "book", 16);
		final int nodes = argument(args, "nodes", 8);
		final int years = argument(args, "years", 10);
		final int warmupMillis = argument(args, "warmupMillis", 500);
		final int measurementMillis = argument(args, "measurementMillis", 1000);
		final int samples = argument(args, "samples", 3);
		if(warmupMillis < 1 || measurementMillis < 1 || samples < 1) {
			throw new IllegalArgumentException("Positive timing and sample arguments required");
		}
		final MarketData2RiskBenchmark benchmark = new MarketData2RiskBenchmark(book, nodes, years);
		benchmark.validate();
		System.out.println("# Preliminary manual harness; not JMH; calibration and quote risk excluded");
		System.out.println("# java=" + System.getProperty("java.runtime.version") + "; vm=" + System.getProperty("java.vm.name"));
		System.out.println("# os=" + System.getProperty("os.name") + " " + System.getProperty("os.version") + "; arch=" + System.getProperty("os.arch") + "; processors=" + Runtime.getRuntime().availableProcessors());
		System.out.println("# vmArgs=" + ManagementFactory.getRuntimeMXBean().getInputArguments());
		System.out.println("# book=" + book + "; nodesPerCurve=" + nodes + "; activeInputs=" + (3 * nodes - 1) + "; maxMaturityYears=" + years + "; warmupMillis=" + warmupMillis + "; measurementMillis=" + measurementMillis + "; samples=" + samples);
		System.out.println("operation,sample,operations,nsPerOperation,currentThreadBytesPerOperation,gcCount,gcMillis,heapBeforeBytes,heapAfterBytes,sumHeapPoolPeaksBytes");
		benchmark.measure("primitive_pv_reused_snapshot", () -> benchmark.primitiveValue(benchmark.primitiveModel), warmupMillis, measurementMillis, samples);
		benchmark.measure("ordinary_rv_pv_reused_snapshot", () -> benchmark.value(benchmark.passive.model).doubleValue(), warmupMillis, measurementMillis, samples);
		benchmark.measure("aad_graph_reused_snapshot", () -> {
			final RandomVariable value = benchmark.value(benchmark.active.model);
			consumedObject = value;
			return value.doubleValue();
		}, warmupMillis, measurementMillis, samples);
		final RandomVariableDifferentiable reused = (RandomVariableDifferentiable)benchmark.value(benchmark.active.model);
		benchmark.measure("aad_reverse_reused_graph", () -> sumGradient(reused), warmupMillis, measurementMillis, samples);
		benchmark.measure("aad_total_aggregate_reused_snapshot", () -> sumGradient(benchmark.value(benchmark.active.model)), warmupMillis, measurementMillis, samples);
		benchmark.measure("aad_all_trade_gradients_reused_snapshot", () -> {
			double sum = 0.0;
			for(final Swap trade : benchmark.rvTrades) {
				sum += sumGradient(trade.getValue(0.0, benchmark.active.model));
			}
			return sum;
		}, warmupMillis, measurementMillis, samples);
		benchmark.measure("aad_fresh_snapshot_and_total_aggregate", () -> sumGradient(benchmark.value(benchmark.snapshot(true).model)), warmupMillis, measurementMillis, samples);
		benchmark.measure("aad_snapshot_creation_only", () -> {
			final Snapshot snapshot = benchmark.snapshot(true);
			consumedObject = snapshot;
			return snapshot.ids.length;
		}, warmupMillis, measurementMillis, samples);
		benchmark.measure("primitive_parameter_central_differences", () -> sum(benchmark.finiteDifferences(1E-6)), warmupMillis, measurementMillis, samples);
		benchmark.measure("analytic_sparse_aggregate_cached_weights", () -> sum(benchmark.analyticGradient(-1)), warmupMillis, measurementMillis, samples);
		benchmark.measure("analytic_sparse_all_trade_cached_weights", () -> {
			double sum = 0.0;
			for(int trade = 0; trade < book; trade++) {
				sum += sum(benchmark.analyticGradient(trade));
			}
			return sum;
		}, warmupMillis, measurementMillis, samples);
		System.out.println("# consumed=" + consumed);
	}

	/** Returns one consumed benchmark workload, shared by the manual and JMH harnesses. */
	public DoubleSupplier workload(final String operation) {
		switch(operation) {
		case "primitive_pv": return () -> primitiveValue(primitiveModel);
		case "ordinary_rv_pv": return () -> value(passive.model).doubleValue();
		case "aad_graph": return () -> { final RandomVariable v=value(active.model); consumedObject=v; return v.doubleValue(); };
		case "aad_reverse": final RandomVariable v=value(active.model); return () -> sumGradient(v);
		case "aad_total": return () -> sumGradient(value(active.model));
		case "aad_all_trades": return () -> { double sum=0;for(final Swap trade:rvTrades) { sum+=sumGradient(trade.getValue(0,active.model)); }return sum; };
		case "aad_fresh": return () -> sumGradient(value(snapshot(true).model));
		case "aad_snapshot": return () -> { final Snapshot fresh=snapshot(true);consumedObject=fresh;return fresh.ids.length; };
		case "primitive_parameter_fd": return () -> sum(finiteDifferences(1E-6));
		case "analytic_aggregate": return () -> sum(analyticGradient(-1));
		case "analytic_all_trades": return () -> { double sum=0;for(int trade=0;trade<rvTrades.size();trade++) { sum+=sum(analyticGradient(trade)); }return sum; };
		default: throw new IllegalArgumentException("Unknown benchmark operation: "+operation);
		}
	}

	private Snapshot snapshot(final boolean aad) {
		final RandomVariableDifferentiableAADFactory factory = new RandomVariableDifferentiableAADFactory();
		final RandomVariable[] discount = new RandomVariable[nodes];
		final RandomVariable[] forward0 = new RandomVariable[nodes];
		final RandomVariable[] forward1 = new RandomVariable[nodes];
		final long[] ids = new long[inputs.length];
		final RandomVariable[][] groups = { discount, forward0, forward1 };
		for(int index = 0; index < inputs.length; index++) {
			final RandomVariable input = aad && index != 0 ? factory.createRandomVariable(inputs[index]) : new RandomVariableFromDoubleArray(inputs[index]);
			groups[index / nodes][index % nodes] = input;
			ids[index] = input instanceof RandomVariableDifferentiable ? ((RandomVariableDifferentiable)input).getID() : -1;
		}
		// Constants remain passive; only deliberately selected input nodes are AAD leaves.
		final AnalyticModel model = new AnalyticModelFromCurvesAndVols(new RandomVariableFromArrayFactory(), new Curve[] {
				DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("discount", times, discount, InterpolationMethod.LINEAR, ExtrapolationMethod.CONSTANT, InterpolationEntity.VALUE),
				ForwardCurveInterpolation.createForwardCurveFromForwards("forward0", times, forward0, 0.25),
				ForwardCurveInterpolation.createForwardCurveFromForwards("forward1", times, forward1, 0.5)
		});
		return new Snapshot(model, ids);
	}

	private net.finmath.marketdata.model.AnalyticModel primitiveSnapshot(final double[] values) {
		final double[][] groups = new double[3][nodes];
		for(int group = 0; group < groups.length; group++) {
			System.arraycopy(values, group * nodes, groups[group], 0, nodes);
		}
		return new net.finmath.marketdata.model.AnalyticModelFromCurvesAndVols(new net.finmath.marketdata.model.curves.Curve[] {
				net.finmath.marketdata.model.curves.DiscountCurveInterpolation.createDiscountCurveFromDiscountFactors("discount", times, groups[0],
						net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationMethod.LINEAR,
						net.finmath.marketdata.model.curves.CurveInterpolation.ExtrapolationMethod.CONSTANT,
						net.finmath.marketdata.model.curves.CurveInterpolation.InterpolationEntity.VALUE),
				net.finmath.marketdata.model.curves.ForwardCurveInterpolation.createForwardCurveFromForwards("forward0", times, groups[1], 0.25),
				net.finmath.marketdata.model.curves.ForwardCurveInterpolation.createForwardCurveFromForwards("forward1", times, groups[2], 0.5)
		});
	}

	private RandomVariable value(final AnalyticModel model) {
		RandomVariable result = model.getRandomVariableForConstant(0.0);
		for(final Swap trade : rvTrades) {
			result = result.add(trade.getValue(0.0, model));
		}
		return result;
	}

	private double primitiveValue(final net.finmath.marketdata.model.AnalyticModel model) {
		double result = 0.0;
		for(final net.finmath.marketdata.products.Swap trade : primitiveTrades) {
			result += trade.getValue(0.0, model);
		}
		return result;
	}

	private double[] finiteDifferences(final double step) {
		final double[] gradient = new double[inputs.length];
		for(int index = 1; index < inputs.length; index++) {
			final double[] bumped = inputs.clone();
			bumped[index] += step;
			final double up = primitiveValue(primitiveSnapshot(bumped));
			bumped[index] -= 2 * step;
			final double down = primitiveValue(primitiveSnapshot(bumped));
			gradient[index] = (up - down) / (2 * step);
		}
		return gradient;
	}

	private double[] analyticGradient(final int selectedTrade) {
		final double[] gradient = new double[inputs.length];
		for(int trade = 0; trade < cashflows.size(); trade++) {
			if(selectedTrade >= 0 && selectedTrade != trade) {
				continue;
			}
			for(final Coupon coupon : cashflows.get(trade)) {
				final double discount = coupon.discount.interpolate(inputs);
				final double forward = coupon.forward == null ? coupon.fixedAmount : coupon.forward.interpolate(inputs);
				coupon.discount.add(gradient, coupon.accrual * forward);
				if(coupon.forward != null) {
					coupon.forward.add(gradient, coupon.accrual * discount);
				}
			}
		}
		gradient[0] = 0.0; // D(0)=1 is fixed, not an active input.
		return gradient;
	}

	public void validate() {
		final double reference = primitiveValue(primitiveModel);
		assertClose(reference, value(passive.model).doubleValue(), 1E-11, "ordinary RV PV");
		final RandomVariable value = value(active.model);
		assertClose(reference, value.doubleValue(), 1E-11, "AAD PV");
		final double[] analytic = analyticGradient(-1);
		final Map<Long, RandomVariable> derivatives = ((RandomVariableDifferentiable)value).getGradient();
		for(int index = 1; index < inputs.length; index++) {
			final RandomVariable derivative = derivatives.get(active.ids[index]);
			if(derivative == null && analytic[index] != 0.0) {
				throw new AssertionError("Required derivative absent for input " + index);
			}
			// A structurally unused curve/node is deliberately allowed to be absent.
			assertClose(analytic[index], derivative == null ? 0.0 : derivative.doubleValue(), 1E-9, "AAD input " + index);
		}
		for(final double step : new double[] { 1E-4, 1E-5, 1E-6 }) {
			final double[] finite = finiteDifferences(step);
			for(int index = 1; index < inputs.length; index++) {
				assertClose(analytic[index], finite[index], 1E-7, "FD input " + index + " step " + step);
			}
		}
		System.out.println("# validation=PV and all active input derivatives agree with independent cashflow formula and three finite-difference steps; value=" + reference);
	}

	private void measure(final String name, final DoubleSupplier operation, final int warmupMillis, final int measurementMillis, final int samples) {
		final long warmupEnd = System.nanoTime() + warmupMillis * 1000000L;
		do {
			consumed = operation.getAsDouble();
		} while(System.nanoTime() < warmupEnd);
		final AllocationCounter allocation = new AllocationCounter();
		for(int sample = 1; sample <= samples; sample++) {
			consumedObject = null;
			for(final MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
				pool.resetPeakUsage();
			}
			final long heapBefore = heapUsed();
			final long gcCountBefore = gc(false);
			final long gcMillisBefore = gc(true);
			final long allocatedBefore = allocation.bytes();
			final long start = System.nanoTime();
			final long end = start + measurementMillis * 1000000L;
			long count = 0;
			do {
				consumed = operation.getAsDouble();
				count++;
			} while(System.nanoTime() < end);
			final long elapsed = System.nanoTime() - start;
			final long allocatedAfter = allocation.bytes();
			long peak = 0;
			for(final MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
				if(pool.getType() == MemoryType.HEAP) {
					peak += pool.getPeakUsage().getUsed();
				}
			}
			System.out.printf(Locale.ROOT, "%s,%d,%d,%.1f,%.1f,%d,%d,%d,%d,%d%n", name, sample, count, (double)elapsed / count,
					allocatedBefore < 0 || allocatedAfter < 0 ? -1.0 : (double)(allocatedAfter - allocatedBefore) / count,
					gc(false) - gcCountBefore, gc(true) - gcMillisBefore, heapBefore, heapUsed(), peak);
		}
		consumedObject = null;
	}

	private static double sumGradient(final RandomVariable value) {
		double sum = value.doubleValue();
		for(final RandomVariable derivative : ((RandomVariableDifferentiable)value).getGradient().values()) {
			sum += derivative.doubleValue();
		}
		return sum;
	}

	private static double sum(final double[] values) {
		double sum = 0.0;
		for(final double value : values) {
			sum += value;
		}
		return sum;
	}

	private static int argument(final String[] args, final String name, final int fallback) {
		for(final String arg : args) {
			if(arg.startsWith("--" + name + "=")) {
				return Integer.parseInt(arg.substring(name.length() + 3));
			}
		}
		return fallback;
	}

	private static void assertClose(final double expected, final double actual, final double tolerance, final String description) {
		if(!Double.isFinite(actual) || Math.abs(actual - expected) > tolerance * Math.max(1.0, Math.abs(expected))) {
			throw new AssertionError(description + ": expected " + expected + ", got " + actual);
		}
	}

	private static long heapUsed() {
		return ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
	}

	private static long gc(final boolean millis) {
		long total = 0;
		for(final GarbageCollectorMXBean collector : ManagementFactory.getGarbageCollectorMXBeans()) {
			final long value = millis ? collector.getCollectionTime() : collector.getCollectionCount();
			if(value >= 0) {
				total += value;
			}
		}
		return total;
	}

	private static final class Snapshot {
		private final AnalyticModel model;
		private final long[] ids;
		private Snapshot(final AnalyticModel model, final long[] ids) {
			this.model = model;
			this.ids = ids;
		}
	}

	private final class Coupon {
		private final Weights discount;
		private final Weights forward;
		private final double accrual;
		private final double fixedAmount;
		private Coupon(final double payment, final double fixing, final int forwardOffset, final double accrual, final double fixedAmount) {
			discount = new Weights(payment, 0);
			forward = forwardOffset < 0 ? null : new Weights(fixing, forwardOffset);
			this.accrual = accrual;
			this.fixedAmount = fixedAmount;
		}
	}

	private final class Weights {
		private final int left;
		private final int right;
		private final double rightWeight;
		private Weights(final double time, final int offset) {
			int interval = 0;
			while(interval < nodes - 2 && times[interval + 1] < time) {
				interval++;
			}
			left = offset + interval;
			right = left + 1;
			rightWeight = Math.max(0.0, Math.min(1.0, (time - times[interval]) / (times[interval + 1] - times[interval])));
		}
		private double interpolate(final double[] values) {
			return values[left] * (1.0 - rightWeight) + values[right] * rightWeight;
		}
		private void add(final double[] values, final double amount) {
			values[left] += amount * (1.0 - rightWeight);
			values[right] += amount * rightWeight;
		}
	}

	private static final class AllocationCounter {
		private final Object bean = ManagementFactory.getThreadMXBean();
		private Method getBytes;
		private AllocationCounter() {
			try {
				final Class<?> type = Class.forName("com.sun.management.ThreadMXBean");
				if(type.isInstance(bean) && (Boolean)type.getMethod("isThreadAllocatedMemorySupported").invoke(bean)) {
					type.getMethod("setThreadAllocatedMemoryEnabled", boolean.class).invoke(bean, true);
					getBytes = type.getMethod("getThreadAllocatedBytes", long.class);
				}
			} catch(final ReflectiveOperationException | SecurityException exception) {
				getBytes = null;
			}
		}
		private long bytes() {
			try {
				return getBytes == null ? -1 : (Long)getBytes.invoke(bean, Thread.currentThread().getId());
			} catch(final ReflectiveOperationException exception) {
				return -1;
			}
		}
	}
}
