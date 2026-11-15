> Historical `marketdata2` checkpoint. This branch subsequently consolidates the implementation under `marketdata`; see [the canonical API](unified-marketdata.md), [migration inventory](unified-marketdata-inventory.md), and [three-API benchmarks](unified-marketdata-benchmarks.md). Test counts and timings below belong to the earlier checkpoint.

# marketdata2 performance measurements

For the consolidated RV implementation and its double API adapters,
see [unified marketdata benchmarks](unified-marketdata-benchmarks.md). The results
below describe the earlier marketdata2 implementation checkpoint.


JMH 1.37 measurements now cover swap PV, aggregate and per-trade parameter risk,
small exact calibration, a coupled 40-quote OIS/3M calibration and its quote risk,
implicit quote mapping, and a parametric caplet surface.
The earlier manual harness remains a preliminary record, separately identified
below. These results measure the delivered workloads; they do not establish an
acceptable overhead for every product.

## Measured JMH configuration and reproduction

The main swap, calibration/surface and scaling runs use **two independent JVM
forks, two 500 ms warm-up iterations, three 500 ms measurement iterations, one
JMH worker thread**, average time mode and the GC profiler. The explicitly
labelled concurrent-request runs use four worker threads. The separate 40-quote
OIS/3M run uses three forks and longer iterations, as specified in its section.
The benchmark source annotations have longer defaults for the earlier workloads;
their reported runs override them. Those workloads have six measurement samples each.
Results are consumed by JMH; each trial checks values and selected gradients
against independent analytic references and central differences at three steps.

Hardware: MacBook Pro `MacBookPro18,2`, Apple M1 Max (10 cores: 8 performance,
2 efficiency), 64 GB RAM, macOS 26.6.2 aarch64. Runtime: Oracle HotSpot JDK
25.0.3+9-LTS-195, `-Xms512m -Xmx512m`, JMH compiler blackhole. The swap,
three-deposit calibration/surface, concurrency and scaling tables were rerun against the complete final tested source,
including the final Scalar/value-backend, option-kernel, zero-volatility boundary,
optimizer-factory and fused-coupon changes. The benchmark snapshot was
`/tmp/finmath-backend-native11.S9kAh4`; all 1,037 measured source/build files were
verified byte-identical to the repository before execution. See the
[measured source checkpoint](benchmarks/marketdata2-2026-11-13/measured-source-checkpoint.json)
for the aggregate SHA-256, file-set definition, exact runtime and commands.
Native JDK 11 compiled the Java-11 JMH profile; JDK 25 normal Javadoc and
Checkstyle passed. Benchmark runtime remained JDK 25 with the same options as
prior measurements. Earlier raw records are archived by checkpoint; no samples
are pooled across source changes. Baseline commit
`c09575a923809d90aed5a16a0e3477f62432eff3` plus the delivered implementation
increment. Runs used a development machine without CPU pinning or thermal
isolation. Short warm-up, only two forks and environment noise limit inference.

Raw data include every sample, JMH confidence estimates, normalized allocation,
allocation rate, GC counts and GC time:

- [Final swap JMH results](benchmarks/marketdata2-2026-11-13/jmh-swaps.json).
- [Final calibration and surface JMH results](benchmarks/marketdata2-2026-11-13/jmh-calibration-surface.json).
- [Earlier calibration/surface checkpoint before the optimizer-factory correction](benchmarks/marketdata2-2026-11-13/jmh-calibration-surface-before-factory-fix.json), archived separately and excluded from current tables.
- [Four-thread swap results](benchmarks/marketdata2-2026-11-13/jmh-swaps-concurrent.json) and [four-thread quote-risk results](benchmarks/marketdata2-2026-11-13/jmh-calibration-concurrent.json).

Earlier [swap](benchmarks/marketdata2-2026-11-13/jmh-swaps-before-fusion.json) and
[concurrent swap](benchmarks/marketdata2-2026-11-13/jmh-swaps-concurrent-before-fusion.json)
checkpoints are preserved for the allocation comparison below. Intermediate
calibration/operator records ending `before-final-kernel.json` are also archived.
The immediately preceding 60-case and memory records are preserved in
[before-final-backend](benchmarks/marketdata2-2026-11-13/before-final-backend).
No checkpoint samples are pooled with final samples.

An earlier attempt on this same final source produced severe timing instability
and a wall-clock interruption: 6,512 seconds elapsed, whereas the JMH reports
accounted for roughly eight minutes. Those complete raw records and the subsequent
three-case stability check remain isolated in
[`final-backend-interrupted`](benchmarks/marketdata2-2026-11-13/final-backend-interrupted).
The **entire 60-configuration set** was then repeated with command-scoped macOS
`caffeinate -i` idle-sleep prevention, after the unrelated JMH job finished naturally.
Only that complete repeat populates the current tables; individual smoke samples
were not substituted. Its elapsed wall/monotonic times agreed at 345.6 seconds,
and the largest within-configuration maximum/minimum sample ratio was 1.142.
These checks rule out the earlier gross instability, without replacing the stated
confidence intervals or making the development machine a controlled laboratory.

The opt-in `marketdata2-jmh` profile adds sources under `src/jmh/java` and test-scope
JMH dependencies; it adds no library runtime dependency. Reproduce the measured
configuration without invoking the release script:

```sh
mvn -Pjava-11,-java-8,marketdata2-jmh -DskipTests test-compile
mvn -Pjava-11,-java-8,marketdata2-jmh dependency:build-classpath \
  -Dmdep.includeScope=test -Dmdep.outputFile=target/marketdata2-benchmark-classpath.txt
mkdir -p target/marketdata2-benchmarks
benchmark_cp="target/test-classes:target/classes:$(cat target/marketdata2-benchmark-classpath.txt)"
/usr/bin/caffeinate -i java -cp "$benchmark_cp" org.openjdk.jmh.Main \
  'net.finmath.marketdata2.benchmark.MarketData2JmhBenchmark.*' \
  -p book=1,32 -p nodes=8 -p years=10 -f 2 -wi 2 -i 3 -w 500ms -r 500ms \
  -t 1 -prof gc -rf json -rff target/marketdata2-benchmarks/jmh-swaps.json
/usr/bin/caffeinate -i java -cp "$benchmark_cp" org.openjdk.jmh.Main \
  'net.finmath.marketdata2.benchmark.CalibrationAndSurfaceJmhBenchmark.*' \
  -f 2 -wi 2 -i 3 -w 500ms -r 500ms -t 1 -prof gc \
  -rf json -rff target/marketdata2-benchmarks/jmh-calibration-surface.json
```

These commands express the recorded options using repository-relative paths.
The final runs used only the tested snapshot's `target/test-classes` and
`target/classes` for project bytecode; stale intermediate main classes were
excluded. The source checkpoint records their absolute paths and verifies the
snapshot matches repository source. The Java-11 JMH profile was compiled
successfully before these runs. Use `-Pjava-8,-java-11,marketdata2-jmh` for the
mirrored source profile.
Longer runs should increase warm-up, measurement duration and forks; retain exact JVM, source state,
hardware and command options with each new result rather than mixing records.

Tables report JMH mean **microseconds per complete named operation**, ± JMH's
99.9% confidence-error estimate, and GC-profiler
normalized **bytes allocated per operation**, rounded to whole bytes. Allocation
is not live/retained memory. Worker count is one except for the explicit concurrency section; an optimizer
may also use internal workers. GC counts/time are available in JSON rather than combined into
an unsupported retained-memory estimate.

## Swaps: numerical workload and results

Three independent curves supply discount factors and 3M/6M forwards, each with
eight evenly spaced nodes, linear interpolation in value and constant extrapolation.
D(0)=1 is passive; the remaining 23 nodes are selected AAD leaves. Constants use an
ordinary RV factory. The one- or 32-swap book has unit notionals, floating-receiver/
fixed-payer direction, no exchanges, annual fixed payments, and quarterly or
semiannual floating payments. Maturities cycle from ten years down to one; fixed
coupons cycle from 2.5% to 3%. Schedules and products are reused. The book loop is
sequential and does not benchmark `Portfolio` parallel-stream scheduling.

Trial setup verifies primitive/ordinary-RV/AAD PV equality, all selected parameter
derivatives against independent sparse cashflow algebra, and central differences
at 1e-4, 1e-5 and 1e-6. Required missing derivatives fail; structurally unused nodes
are explicitly distinguished. These are fixture checks, not general parity proof.

| Operation | One swap: μs/op | One swap: B/op | 32 swaps: μs/op | 32 swaps: B/op |
|---|---:|---:|---:|---:|
| Primitive PV (`primitive_pv`) | 1.141 ± 0.027 | 2,208 | 15.340 ± 0.377 | 33,216 |
| Ordinary RV PV (`ordinary_rv_pv`) | 1.692 ± 0.015 | 9,760 | 26.975 ± 0.392 | 148,261 |
| AAD graph construction (`aad_graph`) | 5.213 ± 0.064 | 44,312 | 81.618 ± 1.013 | 667,417 |
| Reverse on prebuilt graph (`aad_reverse`) | 31.778 ± 0.398 | 49,913 | 308.319 ± 4.516 | 384,252 |
| AAD PV + aggregate gradient (`aad_total`) | 35.205 ± 1.113 | 94,280 | 392.826 ± 10.674 | 1,053,973 |
| AAD all trade gradients (`aad_all_trades`) | 36.691 ± 2.851 | 93,937 | 565.536 ± 23.729 | 1,416,752 |
| Fresh snapshot + AAD aggregate risk (`aad_fresh`) | 43.736 ± 1.796 | 148,225 | 399.580 ± 19.300 | 1,122,038 |
| Snapshot construction only (`aad_snapshot`) | 0.934 ± 0.024 | 5,296 | 1.057 ± 0.012 | 5,296 |
| Primitive full parameter central differences (`primitive_parameter_fd`) | 196.076 ± 21.843 | 660,403 | 1027.340 ± 16.241 | 2,208,590 |
| Sparse analytic aggregate gradient (`analytic_aggregate`) | 0.224 ± 0.006 | 208 | 3.343 ± 0.021 | 208 |
| Sparse analytic all trade gradients (`analytic_all_trades`) | 0.230 ± 0.017 | 208 | 4.478 ± 0.145 | 6,656 |

Ordinary RV price-only valuation took **1.48×** the primitive time for one swap and
**1.76×** for 32 swaps, with **4.42×/4.46×** allocation respectively. The primitive
execution path remains unchanged. Aggregate AAD PV plus parameter gradient took
35.205/392.826 μs, compared with 196.076/1027.340 μs for the complete primitive
central parameter gradient. These compare the named full-gradient computations;
they are not a comparison against one primitive PV. They do not include calibration.

Operation boundaries matter:

- `aad_graph` creates a valuation graph on existing selected leaves and cached
  curve observations. It performs no reverse sweep. `aad_reverse` sweeps a prebuilt
  aggregate graph, including gradient allocation and consumption, with no PV work.
- `aad_total` creates the aggregate graph and performs one sweep. `aad_all_trades`
  creates and sweeps each trade separately and consumes its derivatives. It does
  not retain a complete dense matrix after the operation. One aggregate sweep
  does not produce the per-trade Jacobian.
- `aad_fresh` includes new selected leaves, model/curve construction, interpolation
  preparation, valuation and sweep. `aad_snapshot` excludes lazy interpolation and
  calibration. Fresh and reused snapshot rows are separate measurements; their differences
  include preparation, allocation and measurement uncertainty.
- `primitive_parameter_fd` reconstructs two primitive models and values the entire
  book for each selected parameter. It does not recalibrate market quotes.
- The sparse analytic comparators use cached cashflow/interpolation weights and
  produce gradients only. Weight preparation and PV are excluded. They show the
  value of specialized vanilla cashflow algebra, not a general AAD replacement.

### Measured coupon-kernel allocation change

The final increment uses fused RV multiply-add operations in swap coupon
accumulation and positive notional exchanges, preserving the same valuation
and selected dependencies and derivatives. Final derivative regressions passed before measurement.
The measured allocation target was the per-coupon temporary RV. The observed
before/final allocation comparison is:

| Operation | One swap before → final B/op | 32 swaps before → final B/op |
|---|---:|---:|
| Ordinary RV PV | 11,680 → 9,760 | 176,420 → 148,261 |
| AAD graph | 54,195 → 44,312 | 811,225 → 667,417 |
| AAD aggregate PV + gradient | 109,513 → 94,280 | 1,273,559 → 1,053,973 |
| AAD all-trade gradients | 109,193 → 93,937 | 1,636,337 → 1,416,752 |

Ordinary-RV allocation fell about 16%/16% for one/32 swaps; aggregate AAD
allocation fell about 14%/17%. The 32-swap aggregate AAD time changed from
475.749 ± 32.900 to 392.826 ± 10.674 μs; single-swap
ordinary-RV time changed from 1.701 ± 0.021 to 1.692 ± 0.015 μs.
The before/final checkpoints also differ in scalar/value-backend dispatch and
Java source profile, so these observations do not isolate the fused expression
as the sole cause. Original primitive implementations were not migrated to RV
arithmetic, and no universal price-only speedup is inferred.

## Book, node and coupon scaling

A separate final-source run crosses book sizes 1/128, nodes per curve 4/32 and
maximum maturity 2/20 years, for primitive PV, ordinary RV PV and complete
aggregate AAD risk: **24 measured configurations**, each with the same two forks,
two 500 ms warm-ups, three 500 ms measurements and one worker. The full
[scaling JSON](benchmarks/marketdata2-2026-11-13/jmh-scaling.json) permits comparisons
holding two configuration dimensions fixed. Trial setup validates each fixture.

The table shows the two size extremes. The smaller has 11 selected parameters and
10 coupons; the larger has 95 selected parameters and 5,632 coupons. There are
always three curves. These endpoint ratios combine book, factor and coupon growth
and must not be interpreted as a pure factor-count scaling law.

| Operation | 1 swap / 4 nodes / 2 years: μs/op | B/op | 128 swaps / 32 nodes / 20 years: μs/op | B/op |
|---|---:|---:|---:|---:|
| Primitive PV | 0.251 ± 0.016 | 480 | 104.720 ± 1.834 | 243,073 |
| Ordinary RV PV | 0.407 ± 0.005 | 2,208 | 200.178 ± 2.231 | 1,075,742 |
| Complete aggregate AAD PV + gradient | 6.064 ± 0.153 | 21,320 | 2899.871 ± 66.570 | 7,469,009 |

At the large endpoint, ordinary RV PV was about 1.91× the primitive time; complete
aggregate AAD PV plus risk took 2.900 ms and allocated 7.47 MB per book operation.
No finite-difference gradient comparator was timed in this scaling grid, so its
primitive PV row is not evidence for a relative full-risk speed claim.

```sh
/usr/bin/caffeinate -i java -cp "$benchmark_cp" org.openjdk.jmh.Main \
  'net.finmath.marketdata2.benchmark.MarketData2JmhBenchmark.*' \
  -p book=1,128 -p nodes=4,32 -p years=2,20 \
  -p operation=primitive_pv,ordinary_rv_pv,aad_total \
  -f 2 -wi 2 -i 3 -w 500ms -r 500ms -t 1 -prof gc -rf json \
  -rff target/marketdata2-benchmarks/jmh-scaling.json
```

## Calibration: numerical workload and results

The fixture solves three actual deposit zero-PV calibration equations
`D(t_i) (1 + q_i t_i) - 1 = 0` at 0.5, 1 and 2 years. Both paths use the same
initial discount guesses, model equations and requested tolerance. Downstream
PV is `0.02 D(0.5) + 0.03 D(1) + 1.04 D(2)`. Trial setup independently checks the
closed-form solution and quote gradient, plus full primitive quote bumps and
recalibration at 1e-4, 1e-5 and 1e-6. This is a small diagonal exact calibration,
not a coupled multi-curve or nonzero-residual least-squares workload.

The three quote-risk methods below return the same ordered vector,
`(dV/dq_6M, dV/dq_1Y, dV/dq_2Y)`. Quotes are decimal rates
`q=(0.02,0.025,0.03)`; multiplying a derivative by `1e-4` gives the local PV
change for a one-basis-point quote move. With `t=(0.5,1,2)` and fixed cashflows
`c=(0.02,0.03,1.04)`, this particular calibration has a closed-form solution:

```text
p_i = D(t_i) = 1 / (1 + q_i t_i)
V   = sum_i c_i p_i
dV/dq_i = -c_i t_i / (1 + q_i t_i)^2
```

- **`analyticQuoteRisk`** evaluates the last formula directly and returns its
  three numbers. It runs no calibration, AAD graph or separate PV calculation.
  It is an independent analytic reference specialized to this deposit fixture.
- **`primitiveQuoteBumpRecalibrate`** shifts each quote up and down by `1e-5`
  (0.1 bp), recalibrates a fresh primitive curve for each shift, revalues the fixed
  cashflows and forms a central difference. One invocation performs **six full
  calibrations and six revaluations**, producing all three quote sensitivities.
- **`existingSnapshotQuoteRisk`** reuses an already calibrated model and prepared
  calibration-sensitivity operator. Each invocation builds a fresh downstream AAD
  PV graph, obtains the three discount-factor derivatives by reverse sweep, then
  maps them to quote derivatives with the cached implicit operator. Calibration,
  initial parameter seeding, equation Jacobians and factorization were prepared
  outside this timed method; `prepareFactorization` measures the latter preparation
  separately.

For this example the implicit map solves `G_p^T lambda = V_p` and returns
`-G_q^T lambda`, where `G_p=diag(1+q_i t_i)`, `G_q=diag(p_i t_i)` and
`V_p=c`. It gives the analytic derivative above without recalibrating for each
quote. The PV has no additional direct dependence on `q` in this fixture.

These calibration timings therefore describe **three deposit instruments, three
parameters and three downstream cashflows on one discount curve**. The separate
three-curve swap-book and scaling tables measure parameter risk on supplied curves;
they contain no market-quote calibration. The larger calibrated OIS/3M example
below has separate instrument counts and validation results; these three-deposit
timings do not describe its performance.

| Method | μs/op | B/op | Included work |
|---|---:|---:|---|
| `primitiveCalibration` | 207.523 ± 6.956 | 47,499 | Initial primitive model/products, optimizer and calibrated model |
| `ordinaryRVCalibration` | 231.127 ± 35.097 | 72,861 | Initial passive RV model/products, optimizer and calibrated model |
| `prepareFactorization` | 2.921 ± 0.070 | 8,672 | Fresh AAD equation graph at a known solution, Jacobians, convergence/conditioning checks and reusable factorization |
| `existingSnapshotQuoteRisk` | 0.604 ± 0.015 | 2,552 | Fresh downstream PV graph, parameter reverse sweep and implicit quote mapping at the prepared snapshot |
| `primitiveQuoteBumpRecalibrate` | 1245.002 ± 34.478 | 285,937 | Complete central quote gradient: six fresh primitive calibrations and revaluations |
| `analyticQuoteRisk` | 0.003802 ± 0.000059 | 40 | Closed-form gradient for this specific deposit/cashflow system; no calibration |

Preparation and reuse are reported separately: 2.921 μs/8,672 bytes prepares the
AAD equation derivatives and factorization after calibration; 0.604 μs/2,552 bytes
values and maps risk at an existing snapshot. The 1,245.002 μs bump comparator
includes six recalibrations, as required for a full quote gradient. A comparison
with existing-snapshot mapping amortizes calibration/preparation; an initial
request must also create its calibrated snapshot. These rows do not measure the
entire initial-request pipeline as one operation.

The final ordinary-RV calibration took 231.127 ± 35.097 μs versus
207.523 ± 6.956 μs for the primitive calibration. Allocation was
72,861 versus 47,499 bytes. These paths use distinct optimizer implementations,
so the comparison does **not** isolate RV arithmetic. Both now forward their
requested tolerance and worker limits. The earlier checkpoint did not forward
those settings through the stochastic factory; its superficially much faster RV
calibration is preserved only as archived raw data and is not a final performance
claim. Longer runs and an instrumented iteration/thread comparison would improve
attribution. The tiny closed-form analytic row has fixed inputs and is strongly
amenable to JVM constant folding; it is only a specialized lower-cost comparator,
not a representative dynamic calibration.

## Larger OIS/3M correctness example

[`OIS3MCurveAADExampleTest`](../src/test/java/net/finmath/marketdata2/calibration/OIS3MCurveAADExampleTest.java)
is a runnable AAD example with **40 quotes and 40 fitted parameters**. The Java 8
source tree contains the same example. Its inputs are synthetic decimal rates.

| Curve | Short-end instruments | Swap instruments | Fitted parameters |
|---|---|---|---|
| OIS discount | 5 overnight-forward contracts, 3Mx6M through 15Mx18M | 15 OIS swaps, tenors 2Y through 16Y | 20 discount factors, log-linear interpolation |
| 3M projection | 5 3M FRAs, 3Mx6M through 15Mx18M | 15 fixed/3M swaps, tenors 2Y through 16Y | 20 3M forward nodes, linear interpolation |

All swaps start at 3M. Fixed legs pay annually and the 3M floating legs quarterly.
Schedules use exact year fractions. The OIS floating leg uses discount-ratio
forwards and telescopes to `D(start)-D(end)`; it assumes no payment lag, observation
shift, lockout or lookback. The OIS short contracts use the FRA formula on the
overnight-implied forward, whose PV equals the corresponding one-period forward
OIS. They are **not EURIBOR FRA quotes used to construct the OIS curve**. The
time-zero discount factor is fixed at one; the 3M starting discount factor is
interpolated from that anchor and the first 6M node. This is a reproducible
numerical example, not a production calendar/convention template.

The example jointly calibrates both curves with passive RVs. It then seeds fresh
parameter and quote leaves, evaluates the actual 40 zero-PV equations with AAD,
and prepares `CalibrationSensitivity.fromAAD`. Its Jacobian includes the effect
of OIS discounting on the fitted 3M curve. Quote coupon derivatives are the actual
signed instrument PV01s, not an assumed `G_q=-I`.

It values a 15.75Y swap and 9.5Y/3.5Y hedge swaps with fixed contractual coupons,
off the calibration maturity grid and with fixed-leg stubs. Output includes:

- Scalar/AAD book PV and an independent primitive cashflow-value check.
- All 40 labelled parameter sensitivities and 40 calibrated quote sensitivities.
- Separate trade/hedge sweeps and their agreement with one aggregate sweep.
- 63 fixing-level coupon observations for the longest trade.
- All quote bumps at `1e-4`, `1e-5`, `1e-6`, with both curves fully recalibrated
  for every bump, plus a reproducible random direction and forward/adjoint duality.

The 240 individual-quote and six directional recalibrations use passive warm
starts from the base fit, with no implicit-operator shortcut in the bumped fits.
The executable test checks every fitted residual and rejects absent required
AAD dependencies. The central-difference tolerance is `5*h*h + 1e-8` in
unit-notional PV per decimal rate: an O(h²) allowance plus calibration/rounding
noise at the smallest bump.

The [recorded Java 11 output](examples/marketdata2-ois3m-aad-output.txt) reports
calibration equation norm **1.04e-15**, Jacobian condition **86.03**, and identical
scalar/AAD book PV **−32,070.57320745 EUR** at 1m base notionals and book weights
`[1,-0.4,0.25]`. Maximum quote-gradient discrepancies at the three bump sizes are
**1.97e-8, 1.94e-10 and 1.81e-9** per decimal rate at unit notional. Printed risk
columns use **EUR per bp**: trade/hedge columns are unweighted sensitivities of
each 1m candidate instrument; only the book columns apply `[1,-0.4,0.25]`.
The source's
linear-forward interpolation is an explicit model choice; signed and alternating
off-grid quote exposures are retained rather than smoothed after differentiation.

Run its checks or print the full report:

```sh
mvn -Pjava-11,-java-8 -Dtest=OIS3MCurveAADExampleTest test
mvn -Pjava-11,-java-8 dependency:build-classpath \
  -Dmdep.includeScope=test -Dmdep.outputFile=target/marketdata2-example-classpath.txt
example_cp="target/test-classes:target/classes:$(cat target/marketdata2-example-classpath.txt)"
java -cp "$example_cp" net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest
```

Select `-Pjava-8,-java-11` for the mirrored Java 8 source profile. This new
test passed on actual Oracle Java 8u181 and Java 11.0.21, with compilation and
Checkstyle passing for both profiles; its `main` was also run on Java 11.
The test was validated separately from the earlier full-suite checkpoints.
The corresponding JMH benchmark below uses the same fixture definitions and
adds independent primitive `marketdata` calibration/product comparators. The
earlier timing tables and raw measurements above are unchanged.

## Coupled 40-quote OIS/3M JMH results

[`OIS3MCurveJmhBenchmark`](../src/jmh/java/net/finmath/marketdata2/calibration/OIS3MCurveJmhBenchmark.java)
measures the two-curve, 40-instrument calibration described above and the weighted
three-trade book. Its primitive comparator uses the original `marketdata` curves,
products and solver; the independent cashflow formula is a validation reference.
PV timings use unit notionals and book weights `[1,-0.4,0.25]`. Parameter gradients
have 20 discount-factor and 20 decimal-forward coordinates; quote gradients have
40 decimal-rate coordinates. The three-trade result is an **unweighted 3×40
matrix**. Multiplication by `1e6 * 1e-4` converts a quote derivative into EUR per bp
for a 1m candidate instrument; reporting and printing are outside the timings.

This run used **three independent JVM forks, three one-second warm-up iterations,
five one-second measurement iterations and one JMH worker**, giving 15 samples
per method. It used JMH 1.37, the same M1 Max/JDK 25 machine, 512 MB heap, GC
profiler and command-scoped idle-sleep prevention as above. Long operations finish
before an iteration ends, so the one-second duration is a target rather than a
per-operation limit. The isolated Java-11 compiled snapshot contains 1,040 measured
source/build files, SHA-256
`efaa8d0855ad26a003b9080df3e5a241fffbd679c0c0325d890b5d54c8550b56`;
it was verified unchanged after the run. See the separate
[source checkpoint and exact command](benchmarks/marketdata2-2026-11-13/ois3m-40-quotes/source-checkpoint.json),
[complete JMH samples and GC metrics](benchmarks/marketdata2-2026-11-13/ois3m-40-quotes/jmh-ois3m.json),
[execution log](benchmarks/marketdata2-2026-11-13/ois3m-40-quotes/jmh-ois3m.log) and
[validation output](benchmarks/marketdata2-2026-11-13/ois3m-40-quotes/validation.txt).
No samples are pooled with the older benchmarks.

Both calibration paths use a maximum of 200 iterations, a `1e-14` optimizer
improvement tolerance and one derivative worker. Cold fits use the same flat
initial parameters. Primitive and RV calibration took **8 and 14 iterations**,
with residual RMS **1.29e-16 and 1.64e-16**, respectively. The requested improvement
tolerance is not an absolute residual guarantee; the fixture checks the actual
residuals. Primitive/RV/AAD book PV agrees at **−0.0320705732074477** per unit
notional. The AAD equation norm is **1.04e-15**, with Jacobian condition **86.03**
in the declared parameter coordinates.

Every trial validates all 40 quote derivatives for each trade and the aggregate
against primitive full bump-and-recalibrate results at `1e-4`, `1e-5` and `1e-6`.
Maximum aggregate discrepancies are **1.97e-8, 2.05e-10 and 2.05e-10** per decimal
rate. These are primitive recalibration checks; the correctness example above
separately reports its RV recalibration checks. Parameter bumps, independent
cashflow prices, aggregate versus matrix risk, and the complete cold-request
result are also checked. Validation is outside timed operations.

| Method | μs/op | B/op | Included work |
|---|---:|---:|---|
| `primitivePV` | 2.609 ± 0.029 | 6,384 | Weighted three-trade primitive PV at existing curves |
| `ordinaryRVPV` | 4.292 ± 0.047 | 23,592 | Same book with ordinary deterministic RVs |
| `aadGraph` | 18.165 ± 1.421 | 129,664 | Fresh aggregate PV graph on existing leaves/curve caches |
| `aadReverse` | 104.225 ± 0.390 | 129,017 | Complete parameter sweep of a prebuilt aggregate graph |
| `existingSnapshotParameterRisk` | 128.917 ± 0.838 | 258,681 | Fresh aggregate PV graph and 40-parameter gradient |
| `primitiveParameterBumps` | 807.704 ± 6.357 | 2,156,502 | Complete 40-parameter central gradient: 80 models and book PVs, no calibration |
| `implicitMappingOnly` | 2.107 ± 0.008 | 1,680 | Cached implicit mapping of an already computed parameter adjoint |
| `existingSnapshotQuoteRisk` | 127.175 ± 1.979 | 260,361 | Fresh aggregate PV graph, reverse sweep and complete 40-quote mapping |
| `existingSnapshotAllTradeQuoteRisk` | 164.690 ± 3.067 | 306,953 | Three fresh trade graphs/sweeps and the complete 3×40 quote matrix |
| `primitiveQuoteBumpRecalibrate` | 771,366.451 ± 9,107.138 | 1,317,537,161 | Aggregate 40-quote central gradient: 80 warm-started joint calibrations and book PVs |
| `primitiveAllTradeQuoteBumpRecalibrate` | 770,871.508 ± 7,472.985 | 1,317,540,253 | Complete 3×40 matrix, sharing 80 warm-started joint calibrations across the trades |
| `prepareFactorization` | 1,725.028 ± 69.414 | 2,730,006 | New leaves/model/equations, 40 equation sweeps, diagnostics and factorizations at known fitted parameters |
| `freshSnapshotQuoteRisk` | 1,850.158 ± 73.222 | 2,991,423 | Complete new snapshot preparation and aggregate quote risk, excluding calibration |
| `primitiveCalibration` | 11,641.083 ± 91.391 | 19,696,724 | Cold primitive calibration, including initial curves/products |
| `ordinaryRVCalibration` | 24,942.962 ± 109.316 | 107,932,114 | Cold passive RV calibration, including initial curves/products |
| `calibrateAndQuoteRisk` | 27,339.400 ± 328.903 | 111,033,715 | Complete cold RV calibration, AAD snapshot preparation, aggregate PV and quote risk |

Ordinary RV PV took **1.65×** the primitive time and **3.70×** its allocation for
this book. Complete AAD parameter risk took 128.917 μs versus 807.704 μs for the
complete primitive central parameter gradient. The passive RV cold calibration
took **24.943 ms** versus **11.641 ms** for the primitive path; its different
iteration count and optimizer implementation prevent attributing that ratio
solely to RV arithmetic.

Complete aggregate quote risk took **127.175 μs at a prepared snapshot**,
**1.850 ms including new snapshot preparation at known fitted parameters**, and
**27.339 ms including cold calibration**. The complete primitive central quote
gradient took **771.366 ms**, using 80 joint recalibrations warm-started from the
passive base solution. The base calibration is excluded from that bump method,
as it is from existing-snapshot risk. These distinct preparation boundaries are
part of the result; a cached-risk time is not the cost of an initial request.
The quoted 1.318 GB allocated per finite-difference operation is allocation over
all 80 fits, not retained memory or a heap-size requirement.

The implicit operator solves `G_p^T lambda = V_p` and returns `-G_q^T lambda`.
Here `G` contains the actual 40 zero-PV product equations, including signed quote
coupon derivatives; it does not assume `G_q=-I`. The fixed contractual coupons
in the valued book have no direct `V_q` term. `prepareFactorization` includes
fresh parameter/quote seeding, equation graphs and their reverse sweeps, SVD
conditioning diagnostics, and forward/transpose LU factorizations. It is not an
LU-only microbenchmark. `implicitMappingOnly` starts with an already supplied
parameter gradient and performs only the cached dense adjoint mapping. It is
**not an analytic full-risk calculation**: no new `analyticQuoteRisk` row is
defined for this coupled fixture. The earlier method with that name remains the
three-deposit closed-form comparator.

The aggregate is differentiated in one sweep; the all-trade method performs three
separate sweeps and returns the matrix. Primitive all-trade bumps share their
calibrations, explaining their similar cost to aggregate bumps. Bumps use
`h=1e-5` decimal rate (0.1 bp); both curves are jointly solved each time. Reused
AAD methods retain their selected input leaves and curve caches but build fresh
valuation graphs, except `aadReverse`, which deliberately reuses its output graph.
Schedules and downstream products are reused. Cold fits construct their initial
curves and calibration products inside the operation.

Do not subtract separately benchmarked means to infer component costs:
`existingSnapshotParameterRisk` measured 128.917 μs while the method adding quote
mapping measured 127.175 μs. Their independent measurements overlap within the
reported uncertainty; mapping has positive work, measured separately at 2.107 μs.
All 16 methods have finite confidence estimates and all 15 samples are retained.
Wall and monotonic elapsed times agreed at 564.750/564.755 seconds. The largest
within-method sample maximum/minimum ratio was **1.200** for `aadGraph`; its three
fork means were **16.362, 18.916 and 19.217 μs**, so graph-only timing has visible
fork variation. The corresponding ratios were 1.094 for preparation, 1.085 for
fresh-snapshot risk, 1.046 for existing-snapshot quote risk and 1.028 for aggregate
quote bumps. These checks show no interruption like the earlier archived run,
but do not eliminate ordinary development-machine or JVM variation. This new
fixture measures single-thread requests; its concurrency and retained-memory
behaviour are not inferred from the earlier different workloads.

After the build and `benchmark_cp` commands above, reproduce this run with:

```sh
/usr/bin/caffeinate -i java -cp "$benchmark_cp" org.openjdk.jmh.Main \
  'net.finmath.marketdata2.calibration.OIS3MCurveJmhBenchmark.*' \
  -f 3 -wi 3 -i 5 -w 1s -r 1s -t 1 -prof gc -foe true \
  -rf json -rff target/marketdata2-benchmarks/jmh-ois3m.json
```

## Parametric caplet surface: numerical workload and results

The surface fixture prices a two-year Black caplet using four selected integrated
volatility parameters `(a,b,c,d)=(0.2,0.03,0.4,0.1)`, fixed forward 0.04, strike
0.035 and payoff unit `0.5 exp(-0.02 * 2.5)`. It exercises integrated surface
arithmetic and the explicit option differentiation kernel. Forward, strike and
discounting are passive here. Setup checks primitive/RV values and all four
parameter gradients against central differences at three steps.

| Method | μs/op | B/op | Included work |
|---|---:|---:|---|
| `primitiveSurfacePrice` | 0.410 ± 0.008 | 64 | Primitive volatility integration and caplet price on an existing surface |
| `ordinarySurfacePrice` | 1.394 ± 0.026 | 6,024 | Ordinary RV volatility integration and caplet price |
| `surfaceGraph` | 11.297 ± 0.172 | 104,461 | AAD integrated-volatility and option-price graph construction |
| `surfaceFullGradient` | 46.153 ± 1.273 | 175,821 | Fresh price graph and all four selected parameter derivatives |
| `primitiveSurfaceParameterBumps` | 3.280 ± 0.084 | 1,584 | Eight primitive prices on bumped surfaces for the complete four-parameter central gradient |

For this fixture, ordinary RV PV took **3.40×** the primitive time
and approximately **94×** its allocation. Complete AAD parameter risk took
46.153 μs and 175,821 bytes, versus 3.280 μs and 1,584 bytes for the complete primitive
central gradient—about **14.1× slower** and **111× more allocation** in this small
four-parameter workload. Correctness checks pass; these observations identify
scope for profiling and optimization rather than an acceptable-slowdown claim.
The graph-only row is not end-to-end risk. No surface calibration, smile
interpolation, local volatility, inversion or caplet bootstrapping is included.

## Concurrent request measurements

The same two-fork/two-warm-up/three-measurement/500 ms settings were repeated with
four JMH worker threads. Each thread owns its input snapshot and graphs; this
measures simultaneous independent requests, not concurrent traversal of one
shared mutable graph. The quote-risk operator is likewise prepared per thread.
Shared-factorization concurrency performance remains a separate experiment.

| Operation | One worker: μs/op | Four workers: μs/op | One worker: B/op | Four workers: B/op |
|---|---:|---:|---:|---:|
| 32-swap aggregate AAD PV/risk | 392.826 ± 10.674 | 700.518 ± 37.251 | 1,053,973 | 1,051,667 |
| 32-swap all-trade AAD risk | 565.536 ± 23.729 | 801.542 ± 20.403 | 1,416,752 | 1,416,748 |
| Existing-snapshot implicit quote risk | 0.604 ± 0.015 | 1.602 ± 0.170 | 2,552 | 2,672 |

Times are per operation under the stated concurrency, not the time for all four
workers together. Per-request latency increased; the 32-swap aggregate result has
a wider interval than its single-worker measurement. These short average-time
runs do not justify a precise scaling or throughput claim. Normalized allocation remains per request.
The immutable economic state is thread owned here, so this test cannot by itself
prove safe simultaneous use of the same snapshot graph.

After the preceding build/classpath commands, reproduce these additional runs:

```sh
/usr/bin/caffeinate -i java -cp "$benchmark_cp" org.openjdk.jmh.Main \
  'net.finmath.marketdata2.benchmark.MarketData2JmhBenchmark.*' \
  -p book=32 -p nodes=8 -p years=10 -p operation=aad_total,aad_all_trades \
  -f 2 -wi 2 -i 3 -w 500ms -r 500ms -t 4 -prof gc -rf json \
  -rff target/marketdata2-benchmarks/jmh-swaps-concurrent.json
/usr/bin/caffeinate -i java -cp "$benchmark_cp" org.openjdk.jmh.Main \
  'net.finmath.marketdata2.benchmark.CalibrationAndSurfaceJmhBenchmark.existingSnapshotQuoteRisk' \
  -f 2 -wi 2 -i 3 -w 500ms -r 500ms -t 4 -prof gc -rf json \
  -rff target/marketdata2-benchmarks/jmh-calibration-concurrent.json
```

## Graph retention, sampled heap and process peak memory

`GraphMemoryProbe` is a separate experiment, not a JMH timing. It warms 1,000
parametric-caplet graph/sweep operations, keeps the validated input surface and
selected leaves live, then retains 0, 32 or 256 freshly constructed output graphs.
It requests and observes two garbage collections before each live-heap reading,
sweeps all retained graphs, releases every output graph, and measures again.
A one-millisecond sampler records total heap occupancy during creation, sweep and
release. A finite gradient checksum consumes the calculation. Two independent
JVMs use the same JDK and 512 MB heap as JMH. Each complete process was also
wrapped with macOS `/usr/bin/time -l` to record the OS resident-memory high-water
mark, including JVM/native memory, independently of heap sampling.

Raw heap records: [fork 1](benchmarks/marketdata2-2026-11-13/graph-memory-fork-1.csv),
[fork 2](benchmarks/marketdata2-2026-11-13/graph-memory-fork-2.csv). OS resource logs:
[fork 1](benchmarks/marketdata2-2026-11-13/graph-memory-fork-1.resources.txt),
[fork 2](benchmarks/marketdata2-2026-11-13/graph-memory-fork-2.resources.txt).
Values below are the observed ranges across those two forks, in bytes.

| Retained graphs | Live-heap increase while retained | After-sweep live increase | Live increase after release | Sampled total heap peak |
|---:|---:|---:|---:|---:|
| 0 | 3,672 | 3,672 | 3,656 | 2,264,832–2,267,192 |
| 32 | 2,308,704 | 2,309,584 | 1,088 | 6,690,320–6,692,680 |
| 256 | 18,468,504 | 18,468,504 | 648 | 38,579,640–38,582,000 |

The 256 retained graphs added about 18.47 MB (17.61 MiB), approximately
72.1 KB per graph beyond the shared snapshot. After all graphs were released and
observed GC completed, live heap returned to a delta of 648 bytes from the
preceding baseline. This supports bounded graph ownership for this fixture; it
is not a universal absence-of-leaks claim. The zero-graph control records probe/
runtime bookkeeping; the 32-graph post-release delta was 1,088 bytes.

The largest observed simultaneous heap reading was about 38.58 MB (36.79 MiB).
It includes baseline/runtime objects and temporary sweep allocations. **Sampling
can miss the true peak**; these are sampled total-heap maxima, not sums of memory
pool maxima or exact AAD graph object sizes. Forced-GC deltas are VM-dependent
estimates and exclude native memory. No gradient maps or intermediate adjoints
are retained after each sweep. The OS high-water measurement below supplies
process peak resident memory without relying on this sampler. Object-by-object
attribution and concurrent retention profiling would be optional refinements.

The OS-reported **maximum resident set size** was:

| Independent fork | Maximum RSS, bytes | MiB |
|---|---:|---:|
| 1 | 305,545,216 | 291.39 |
| 2 | 306,692,096 | 292.48 |

On this macOS version, `getrusage(2)` documents `ru_maxrss` in **bytes**, not KiB.
These are OS process high-water marks across startup, fixture validation, warm-up,
graph construction/sweeps and release. They include resident JVM/native overhead
and are distinct from the sampled Java-heap peak and post-GC retained-heap delta.
They are not graph-exclusive sizes and are not summed across separate JVM forks.
The fixed heap configuration and warm-up workload are part of the result.

```sh
for fork in 1 2; do
  /usr/bin/caffeinate -i /usr/bin/time -l java -Xms512m -Xmx512m -cp "$benchmark_cp" \
    net.finmath.marketdata2.benchmark.GraphMemoryProbe 0,32,256 \
    > "target/marketdata2-benchmarks/graph-memory-fork-${fork}.csv" \
    2> "target/marketdata2-benchmarks/graph-memory-fork-${fork}.resources.txt"
done
```

## Earlier manual-harness record

`src/test/java/net/finmath/marketdata2/benchmark/MarketData2RiskBenchmark.java`
(and its Java-8 mirror) also provides a standalone manual harness. Its original
four CSV records remain in the same results directory: two independent forks for
book size one and two for book size 32, 200 ms warm-up and two 300 ms samples per
operation. These precede the JMH runs and are **not JMH samples**; they are not
pooled into the tables above. Their fixed operation order makes JIT/thermal/GC
order effects an additional limitation. Earlier median ordinary-RV/primitive PV
ratios were 1.56×/1.99×; use the JMH records for the current reported comparison.

To reproduce that preliminary harness using the compiled test classpath:

```sh
for book in 1 32; do
  for fork in 1 2; do
    java -Xms512m -Xmx512m -cp "$benchmark_cp" \
      net.finmath.marketdata2.benchmark.MarketData2RiskBenchmark \
      --book="$book" --nodes=8 --years=10 \
      --warmupMillis=200 --measurementMillis=300 --samples=2 \
      > "target/marketdata2-benchmarks/manual-book-${book}-fork-${fork}.csv"
  done
done
```

Its optional HotSpot ThreadMXBean allocation counter measures current-thread
allocation (`-1` means unavailable); GC counters are process totals. Heap-before/
after readings and the sum of individual pool peaks are **not retained graph size
or exact simultaneous peak heap**. No forced GC was used. A bounded final result,
fixture snapshots and a prebuilt reverse graph remain live by design.

## Coverage and further performance work

The representative performance requirements are measured: primitive/passive/AAD
PV, graph construction, prebuilt reverse and complete risk; aggregate versus
all-trade sensitivities; finite differences and full quote recalibration; snapshot
and factorization preparation versus reuse; specialized analytic comparison;
non-swap surface risk; one versus four concurrent workers; allocation, GC,
retained-heap estimates and OS process peak resident memory. The scaling grid
varies nodes, coupons and books independently. Fixtures span one calibrated curve,
three swap-book curves and a four-parameter volatility surface with passive forward
and discount observations. Surface overhead is reported rather than concealed.

These results do not assert uniform performance or an acceptable slowdown across
all APIs. Further work can improve confidence or guide optimization:

- Longer runs and more forks to narrow the reported uncertainty; instrumented
  optimizer iteration/thread comparisons and profiling of surface AAD overhead.
- Shared-factorization concurrency, per-object retention attribution, and concurrent
  graph-retention studies beyond the measured independent-request experiments.
- Additional curve counts, coupled/weighted calibration, more product families,
  interpolated/local-volatility surfaces, inversion and bootstrapping workloads.
- Initial calibration-plus-factorization-plus-risk requests measured as one
  operation and production reuse distributions, beyond the separately reported
  component costs.

The current records support the stated representative comparisons. Broader
statistical rigor and product-specific optimization remain follow-up work, not
unmeasured substitutes for the delivered allocation, retention and peak results.
