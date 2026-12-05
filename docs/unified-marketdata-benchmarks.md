# Unified marketdata benchmark

The November 2026 measurements compare the **old double API**, **new double API**
and **new ordinary RandomVariable API** on identical OIS/3M inputs. They predate
the RV-first method names. In the current benchmark, the new double API calls
`getValueAsDouble(...)` and the RV API calls `getValue(...)` on the same products.

## Meaning of the risk names

- `analyticQuoteRisk`: independently coded sparse vanilla-swap parameter partials,
  followed by the cached implicit calibration operator. The swap partials are
  analytic; preparation of that operator uses AAD. This benchmark-only comparator
  supports this fixture, not arbitrary products.
- Historical `primitiveQuoteBumpRecalibrate`: central differences of all forty
  quotes using the original double implementation. Each operation performs eighty
  full recalibrations and book valuations. The new RV-backed double API equivalent
  is named `doubleApiQuoteBumpRecalibrate`.
- `existingSnapshotQuoteRisk`: a fresh aggregate product valuation graph, reverse
  sweep and implicit mapping to all forty quotes. It reuses calibrated parameters,
  selected curve leaves, interpolation caches and the calibration factorization.
  It excludes calibration and snapshot preparation, measured separately below.

An aggregate book gradient uses one reverse sweep. The full trade/hedge matrix
uses a sweep per trade. Its finite-difference comparator shares eighty recalibrated
models across all three trades; it does not perform 240 calibrations.

## Fixture and protocol

Each curve has five short forward contracts and fifteen swaps: forty quotes and
forty parameters overall. The OIS shorts are overnight-implied forwards. The 3M
leg is quarterly; fixed/OIS legs are annual. Three off-market swaps have 15.75Y,
9.5Y and 3.5Y terms with fixed-leg stubs: 145 coupons. The larger PV workload
repeats this book 32 times: 96 trades and 4,640 coupons. The surface query prices
a 5Y caplet with a 2.5% strike using the parametric caplet surface.

Synthetic OIS schedules do not implement production overnight compounding
conventions. The runnable example and all quote derivatives use decimal-rate
units; multiply by `1e-4` for value per bp. Discount-curve parameters are discount
factors; projection parameters are decimal forward rates.

For the recorded measurements, the same compiled `MarketdataApiJmhBenchmark`
ran with separate original/new main-class classpaths. The original 86 primitive financial source files were
verified byte-for-byte against commit `3169406f9a4e9c6c440468d74834e6979887c76e`.
Only the unchanged original double financial classes are timed in that case.
The original primitive finite-difference cases use their baseline risk harness.

JMH 1.37, three independent JVM forks, three 1s warm-up iterations, five 1s
measurement iterations, 512 MiB heap and the GC profiler. Machine: Apple M1 Max,
10 cores, 64 GB, macOS 26.6.2. Compiler/runtime: Oracle JDK 25.0.3, Java 11 source
profile. No owned tests or builds ran concurrently with the final measurements.
The final new-code batch held a scoped macOS sleep assertion.

PV trials validate independent scalar cashflows. Risk trials check all forty
quotes at three bump sizes, analytic/AAD parameter gradients and aggregate versus
trade matrices. JMH consumes returned results. PV calls reuse curve caches.
Calibration uses a flat starting guess, at most 200 iterations, `1e-14` improvement
tolerance and one derivative worker. Quote bumps warm-start from the fitted
solution. The new double API uses the deterministic optimizer adapter; the RV
calibration case uses the pathwise optimizer with deterministic inputs. These
are different solver implementations, so their calibration timings do not isolate
adapter overhead.

## Price-only and calibration results

Times below are means ± JMH-reported error, in microseconds per operation. All
samples and all three forks are retained. Some small workloads have wider timing
ranges; they do not establish a precise cost for the adapter itself.

| Workload | Old double API | New double API | New RV API |
|---|---:|---:|---:|
| One swap | 1.397 ± 0.098 | 2.024 ± 0.380 | 1.758 ± 0.014 |
| Three-trade book | 2.520 ± 0.037 | 3.296 ± 0.074 | 3.533 ± 0.672 |
| 96-trade book | 81.182 ± 0.796 | 104.971 ± 0.528 | 105.039 ± 1.393 |
| Caplet price query | 0.386 ± 0.003 | 1.368 ± 0.016 | 1.185 ± 0.220 |

Allocation in bytes per operation:

| Workload | Old double API | New double API | New RV API |
|---|---:|---:|---:|
| One swap | 3,456 | 6,960 | 6,984 |
| Three-trade book | 6,384 | 12,912 | 13,008 |
| 96-trade book | 204,289 | 413,185 | 415,513 |
| Caplet price query | 112 | 5,472 | 5,080 |

The 96-trade book is about 29% slower through either new API, with about twice
the allocation. The caplet query is about 3.1–3.5 times slower and allocates much
more. The consolidation therefore has a measurable price-only cost. The adapter
and RV entry points are close for the larger book; a second public double hierarchy has not been retained. A future passive numerical kernel or calibration
residual fast path should target measured allocation without duplicating products.

Cold calibration, in milliseconds and MiB allocated per operation:

| API | Time (ms) | Allocation (MiB) | Iterations |
|---|---:|---:|---:|
| Old double | 11.318 ± 0.075 | 18.80 | 8 |
| New double | 13.457 ± 0.153 | 33.59 | 8 |
| New RV | 20.970 ± 0.427 | 62.94 | 14 |

The original and new double fits both take eight iterations; the RV pathwise fit
takes fourteen. The [preflight](examples/unified-ois3m-benchmark-preflight.txt)
reports residuals around `1e-16`, equation norm `1.04e-15` and condition number
86.03. Maximum quote-gradient discrepancies at bump sizes `1e-4`, `1e-5`, `1e-6`
are `1.97e-8`, `1.84e-10`, `2.19e-10` at unit notional. The separate
[runnable example](examples/unified-ois3m-example.txt) includes observation risk
and random directions; the [weighted example](examples/unified-multicurve-weighted-example.txt)
checks nonzero-residual regularized calibration.

## Complete-risk boundaries

These are the three-trade book, forty parameters and forty quotes. Times are
microseconds per operation; allocation is KiB per operation. The risk harness
also exercises AAD implementations during setup, unlike the isolated three-API
price harness. Backend/JVM type profiles are not controlled across these setups,
and their PV/calibration timings differ. Use the preceding table for the requested
three-API comparison.

| Method / computation | Time (µs) | Allocation (KiB) |
|---|---:|---:|
| `aadGraph`: fresh product graph | 18.47 ± 0.08 | 126.63 |
| `aadReverse`: prepared graph sweep | 107.93 ± 1.53 | 125.99 |
| `existingSnapshotParameterRisk`: graph + sweep | 132.26 ± 3.28 | 252.62 |
| `implicitMappingOnly`: cached quote map | 2.12 ± 0.01 | 1.64 |
| `existingSnapshotQuoteRisk`: graph + sweep + quote map | 137.18 ± 4.52 | 254.26 |
| `existingSnapshotAllTradeQuoteRisk`: 3 × 40 matrix | 169.81 ± 5.66 | 299.76 |
| `prepareFactorization`: new leaves/equations/operator | 1,782.18 ± 14.34 | 2,674.80 |
| `freshSnapshotQuoteRisk`: preparation + risk | 1,940.35 ± 22.29 | 2,929.12 |
| `calibrateAndQuoteRisk`: calibration + preparation + risk | 27,152.96 ± 272.62 | 108,321.25 |
| `analyticParameterRisk`: sparse swap partials | 1.572 ± 0.004 | 0.50 |
| `analyticQuoteRisk`: sparse partials + cached quote map | 3.69 ± 0.02 | 2.14 |
| New double: 80 parameter-bumped model valuations | 1,062.00 ± 4.35 | 4,056.59 |
| New double: 80 recalibrations, aggregate gradient | 1,064,240.07 ± 4,722.20 | 3,846,193.25 |
| New double: 80 recalibrations, 3 × 40 matrix | 1,048,575.60 ± 10,202.16 | 3,845,194.12 |
| Old double: 80 parameter-bumped model valuations | 819.26 ± 3.21 | 2,105.96 |
| Old double: 80 recalibrations, aggregate gradient | 785,138.10 ± 9,679.02 | 1,286,256.73 |

`prepareFactorization` includes new selected leaves/model, forty calibration
equation reverse sweeps, diagnostics and matrix factorizations; it is not a timing
of LU alone. `freshSnapshotQuoteRisk` starts from known fitted parameter values.
`calibrateAndQuoteRisk` includes the passive RV calibration from the flat guess.
The analytic comparator precomputes fixture geometry and uses the same
AAD-prepared quote operator; it is not a general analytic calibration engine.

With four request threads, existing-snapshot quote risk takes **165.173 ± 2.155 µs
per request**, versus 137.177 ± 4.521 µs with one thread. Each thread owns
its own model, graph and operator (`Scope.Thread`). This measures concurrent
independent requests, not contention on a shared mutable snapshot. These are
average-time latency measurements, not a throughput benchmark.

GC profiler totals over the fifteen measured iterations were 89 collections / 61 ms
for existing-snapshot quote risk, 74 / 62 ms for fresh snapshots and 195 / 134 ms
for calibration plus risk. Four-thread quote risk recorded 298 / 217 ms. Work
counts differ between cases; these totals are not per-operation pauses. Full profiler GC,
allocation-rate and per-fork samples are retained in the JSON/log files.

## Memory observations

An untimed fresh JVM runs 2,000 existing-snapshot requests, 200 fresh-snapshot
requests and 25 full calibration/risk requests after warm-up. It retains only a
numeric checksum from returned gradients. Requested GC was observed before and
after each stage; this does not guarantee a full collection.

| Stage | Post-GC baseline (bytes) | Post-GC heap delta (bytes) |
|---|---:|---:|
| Existing snapshot | 2,631,600 | 2,808 |
| Fresh snapshot | 2,654,640 | 384 |
| Calibration + risk | 2,655,872 | 240 |

The baseline already contains the validated fixture and a prebuilt AAD graph;
these deltas are additional retained heap, not total snapshot footprint or proof
of leak freedom. Individual pool peaks include a 307 MiB Eden peak; pool maxima
need not occur simultaneously and must not be summed. The separate macOS
`/usr/bin/time -l` measurement reports 470,908,928 bytes (449.1 MiB) process peak
RSS for the entire probe, including setup. Allocation bytes per operation are a
different measurement. See [heap observations](benchmarks/marketdata-three-api-2026-11-14/current-memory.log)
and [process memory](benchmarks/marketdata-three-api-2026-11-14/current-memory-process.log).

## Reproduce and review

Use the same JDK for both runtime classpaths, with no competing CPU-intensive
jobs. Benchmark dependencies remain test-scoped.

```sh
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-25.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
bash scripts/benchmark-marketdata-apis.sh
```

The script compiles the baseline and a copy of the pre-rename benchmark from
`4cf4af2c4` in a temporary directory. The old-double timing runs that benchmark's
test classes with the baseline's primitive implementation. The current benchmark
compiles against the RV-first signatures. On macOS, prefix the script with
`caffeinate -i -s` to keep the machine awake for that command. To repeat the
additional RSS observation, wrap the script's final Java memory-probe command
with `/usr/bin/time -l`.

Raw results: [old double](benchmarks/marketdata-three-api-2026-11-14/old-double-api.json),
[new double/RV](benchmarks/marketdata-three-api-2026-11-14/new-apis.json),
[old 96-trade book](benchmarks/marketdata-three-api-2026-11-14/old-double-scaling.json),
[new 96-trade book](benchmarks/marketdata-three-api-2026-11-14/new-api-scaling.json),
[complete risk](benchmarks/marketdata-three-api-2026-11-14/current-risk.json),
[original primitive bumps](benchmarks/marketdata-three-api-2026-11-14/old-double-risk.json),
[concurrent risk](benchmarks/marketdata-three-api-2026-11-14/current-risk-concurrent.json),
[source checkpoint](benchmarks/marketdata-three-api-2026-11-14/source-checkpoint.json),
[validation](benchmarks/marketdata-three-api-2026-11-14/validation.json).

All new-code measurements were repeated after the final passive scenario
normalization fix. The complete preceding run remains under
`before-normalization-compatibility-fix`; one of its trade-matrix finite-difference
samples took 153 s with ordinary GC time. Its cause is unknown. No samples were
selectively removed from the final run. Earlier dual-evaluator prototype and
`marketdata2` timings describe different implementations and are historical only.
