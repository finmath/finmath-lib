package net.finmath.marketdata2.benchmark;

import java.util.concurrent.TimeUnit;
import java.util.function.DoubleSupplier;
import org.openjdk.jmh.annotations.*;

/** Complete named PV/risk workloads; fixture validates independent values and gradients at construction. */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations=3,time=1)
@Measurement(iterations=5,time=1)
@Fork(value=3,jvmArgsAppend={"-Xms512m","-Xmx512m"})
public class MarketData2JmhBenchmark {
	@Param({"1","32"}) public int book;
	@Param({"8"}) public int nodes;
	@Param({"10"}) public int years;
	@Param({"primitive_pv","ordinary_rv_pv","aad_graph","aad_reverse","aad_total","aad_all_trades","aad_fresh","aad_snapshot","primitive_parameter_fd","analytic_aggregate","analytic_all_trades"})
	public String operation;
	private DoubleSupplier workload;
	@Setup(Level.Trial)
	public void setup() { final MarketData2RiskBenchmark fixture=new MarketData2RiskBenchmark(book,nodes,years);fixture.validate();workload=fixture.workload(operation); }
	@Benchmark
	public double evaluate() { return workload.getAsDouble(); }
}
