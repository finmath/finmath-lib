package net.finmath.marketdata2.benchmark;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.stochastic.RandomVariable;

/**
 * Standalone retained-heap and sampled-occupancy experiment, not a JMH timing.
 * Uses the independently validated parametric caplet surface fixture. Inputs and
 * the snapshot remain live; fresh output graphs are retained and then released.
 * Explicit GC is permitted only for this experiment and is verified by GC counts.
 * VM heap deltas estimate retention; they are not exact object sizes or a census.
 */
public final class GraphMemoryProbe {
	private static final MemoryMXBean MEMORY = ManagementFactory.getMemoryMXBean();
	private static volatile RandomVariable[] retainedGraphs;
	private static volatile double consumedChecksum;

	private GraphMemoryProbe() { }

	/**
	 * Run in independent JVMs using the same fixed heap as the JMH experiments.
	 * @param args Optional comma-separated graph counts, default 0,32,256.
	 * @throws Exception If fixture validation or explicit GC observation fails.
	 */
	public static void main(final String[] args) throws Exception {
		final CalibrationAndSurfaceJmhBenchmark fixture = new CalibrationAndSurfaceJmhBenchmark();
		fixture.setup();
		for(int i=0;i<1000;i++) { consumeGradient(fixture.surfaceGraph()); }
		final String[] counts = (args.length==0 ? "0,32,256" : args[0]).split(",");
		System.out.println("# experiment=parametric-caplet-surface; shared-input-snapshot; forced-GC-retention-estimate; heap-sampling-interval=1ms");
		System.out.println("# java="+System.getProperty("java.version")+"; vm="+System.getProperty("java.vm.name")+"; args="+ManagementFactory.getRuntimeMXBean().getInputArguments());
		System.out.println("graphs,baselineLiveBytes,retainedLiveBytes,retainedDeltaBytes,afterSweepLiveBytes,releasedLiveBytes,releaseDeltaBytes,sampledPeakHeapBytes,creationEndUsedBytes,gcCollections,checksum");
		for(final String text : counts) {
			final int count = Integer.parseInt(text);
			if(count<0) { throw new IllegalArgumentException("Graph count must be nonnegative."); }
			run(fixture,count);
		}
	}

	private static void run(final CalibrationAndSurfaceJmhBenchmark fixture, final int count) throws Exception {
		retainedGraphs=null;
		settleHeap();
		final long baseline=used(), collectionsBefore=collections();
		final PeakSampler sampler=new PeakSampler();
		sampler.start();
		try {
			retain(fixture,count);
			final long creationEnd=used();
			sampler.observe();
			settleHeap();
			final long retained=used();
			sweepRetained();
			sampler.observe();
			settleHeap();
			final long afterSweep=used();
			retainedGraphs=null;
			settleHeap();
			final long released=used();
			sampler.stopSampling();
			System.out.println(count+","+baseline+","+retained+","+(retained-baseline)+","+afterSweep+","+released+","+(released-baseline)+","+sampler.peak()+","+creationEnd+","+(collections()-collectionsBefore)+","+consumedChecksum);
		} finally {
			retainedGraphs=null;
			sampler.stopSampling();
		}
	}

	private static void retain(final CalibrationAndSurfaceJmhBenchmark fixture, final int count) {
		final RandomVariable[] graphs=new RandomVariable[count];
		for(int i=0;i<count;i++) { graphs[i]=fixture.surfaceGraph(); }
		retainedGraphs=graphs;
	}

	private static void sweepRetained() {
		for(final RandomVariable graph : retainedGraphs) { consumeGradient(graph); }
	}

	private static void consumeGradient(final RandomVariable value) {
		final Map<Long,RandomVariable> gradient=((RandomVariableDifferentiable)value).getGradient();
		double checksum=value.doubleValue();
		for(final RandomVariable derivative : gradient.values()) { checksum+=derivative.doubleValue(); }
		if(!Double.isFinite(checksum)) { throw new IllegalStateException("Nonfinite result."); }
		consumedChecksum=checksum;
	}

	private static void settleHeap() throws InterruptedException {
		for(int attempt=0;attempt<2;attempt++) {
			final long previous=collections();
			System.gc();
			final long deadline=System.nanoTime()+2_000_000_000L;
			while(collections()==previous && System.nanoTime()<deadline) { Thread.sleep(10); }
			if(collections()==previous) { throw new IllegalStateException("Explicit GC was not observed; retention estimate is unavailable."); }
			Thread.sleep(20);
		}
	}

	private static long used() { return MEMORY.getHeapMemoryUsage().getUsed(); }
	private static long collections() {
		long count=0;
		for(final GarbageCollectorMXBean collector : ManagementFactory.getGarbageCollectorMXBeans()) { count+=Math.max(0,collector.getCollectionCount()); }
		return count;
	}

	private static final class PeakSampler extends Thread {
		private final AtomicLong peak=new AtomicLong();
		private volatile boolean running=true;
		PeakSampler() { super("finmath-heap-sampler");setDaemon(true);observe(); }
		void observe() { peak.accumulateAndGet(used(),Math::max); }
		long peak() { return peak.get(); }
		void stopSampling() throws InterruptedException { running=false;join(); }
		@Override public void run() {
			while(running) {
				observe();
				try { Thread.sleep(1); } catch(final InterruptedException ignored) { return; }
			}
		}
	}
}
