package net.finmath.marketdata.calibration;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryUsage;
import java.util.List;

/**
 * Untimed memory observation of the validated 40-quote benchmark fixture.
 * Runs independently of JMH: retained heap is the difference between requested-GC
 * observations, not allocation volume. Pool peaks are reported separately because
 * their maxima need not occur simultaneously. Neither metric is process peak RSS.
 */
public final class MarketdataMemoryProbe {

	private static volatile double checksum;

	private MarketdataMemoryProbe() { }

	/**
	 * Run in a fresh JVM with explicit GC enabled, for example -Xms512m -Xmx512m.
	 * Optional arguments replace the three measured iteration counts in stage order.
	 * Output is line-oriented key/value data; results retain only a numeric checksum.
	 * @param args Optional counts for existing snapshot, fresh snapshot, calibration.
	 * @throws Exception If fixture validation or a risk calculation fails.
	 */
	public static void main(final String[] args) throws Exception {
		if(args.length != 0 && args.length != 3) { throw new IllegalArgumentException("Supply either no counts or exactly three positive counts."); }
		final int[] iterations = {2000, 200, 25};
		for(int i=0; i<args.length; i++) {
			iterations[i] = Integer.parseInt(args[i]);
			if(iterations[i] <= 0) { throw new IllegalArgumentException("Iteration counts must be positive."); }
		}
		System.out.println("probe=MarketdataMemoryProbe java=" + System.getProperty("java.runtime.version")
				+ " vm=" + ManagementFactory.getRuntimeMXBean().getVmName()
				+ " args=" + ManagementFactory.getRuntimeMXBean().getInputArguments());
		System.out.println("units=bytes retained=post_gc_heap_delta pools=individual_peak_used rss=not_measured allocation=not_measured");
		System.out.println("gc=requested_collection_count_observed_not_full_gc_guarantee baseline=validated_fixture_including_prebuilt_graph");
		final OIS3MCurveJmhBenchmark benchmark = new OIS3MCurveJmhBenchmark();
		benchmark.setup();
		observe("existingSnapshotQuoteRisk", 200, iterations[0], benchmark::existingSnapshotQuoteRisk);
		observe("freshSnapshotQuoteRisk", 20, iterations[1], benchmark::freshSnapshotQuoteRisk);
		observe("calibrateAndQuoteRisk", 3, iterations[2], benchmark::calibrateAndQuoteRisk);
		System.out.println("consumed_checksum=" + checksum);
	}

	private static void observe(final String stage, final int warmup, final int iterations, final Operation operation) throws Exception {
		final MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
		final List<MemoryPoolMXBean> pools = ManagementFactory.getMemoryPoolMXBeans();
		final long[] peaks = new long[pools.size()];
		run(warmup, operation);
		final boolean beforeGcObserved = collect();
		final long before = memory.getHeapMemoryUsage().getUsed();
		for(final MemoryPoolMXBean pool : pools) { if(pool.isValid()) { pool.resetPeakUsage(); } }
		run(iterations, operation);
		final long beforeFinalGc = memory.getHeapMemoryUsage().getUsed();
		for(int i=0; i<pools.size(); i++) {
			final MemoryUsage peak = pools.get(i).getPeakUsage();
			peaks[i] = peak == null ? -1 : peak.getUsed();
		}
		final boolean afterGcObserved = collect();
		final long after = memory.getHeapMemoryUsage().getUsed();
		System.out.println("stage=" + stage + " warmup=" + warmup + " iterations=" + iterations
				+ " heap_baseline_after_gc=" + before + " heap_before_final_gc=" + beforeFinalGc
				+ " heap_after_gc=" + after + " retained_heap_delta=" + (after-before)
				+ " baseline_gc_observed=" + beforeGcObserved + " final_gc_observed=" + afterGcObserved);
		for(int i=0; i<pools.size(); i++) {
			System.out.println("stage=" + stage + " pool=" + pools.get(i).getName()
					+ " type=" + pools.get(i).getType() + " peak_used=" + peaks[i]);
		}
	}

	private static void run(final int iterations, final Operation operation) throws Exception {
		double total = 0;
		for(int i=0; i<iterations; i++) {
			for(final double value : operation.run()) {
				if(!Double.isFinite(value)) { throw new IllegalStateException("Nonfinite risk result."); }
				total += value;
			}
		}
		checksum += total;
	}

	private static boolean collect() throws InterruptedException {
		final long before = collectionCount();
		System.gc();
		for(int attempt=0; attempt<100 && collectionCount() <= before; attempt++) { Thread.sleep(10); }
		return collectionCount() > before;
	}

	private static long collectionCount() {
		long count = 0;
		for(final GarbageCollectorMXBean collector : ManagementFactory.getGarbageCollectorMXBeans()) {
			if(collector.getCollectionCount() >= 0) { count += collector.getCollectionCount(); }
		}
		return count;
	}

	@FunctionalInterface
	private interface Operation {
		double[] run() throws Exception;
	}
}
