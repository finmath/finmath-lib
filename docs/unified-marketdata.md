# Unified marketdata API

This branch puts the RV financial implementation in `net.finmath.marketdata`.
The existing double API remains as thin adapters. There is one set of curve,
surface and product formulas, supporting passive values, scenarios and selected
first-order AAD inputs. The earlier dual-evaluator prototype was discarded.

## API shape

```java
// Existing deterministic callers keep their signatures.
double pv = swap.getValue(0.0, model);

// Same product and model; the RV method retains scenarios and AAD dependencies.
RandomVariable pvRV = swap.getValueAsRandomVariable(0.0, model);
```

Numeric getters with identical argument lists add `AsRandomVariable`: value,
forward, discount factor and parameter getters. Constructors, builders and
parameter replacement overload `double[]` with `RandomVariable[]` where Java
allows it. The model's RV parameter-map clone is named
`getCloneForParameterAsRandomVariable` because generic maps erase to the same type.

The double adapters accept passive deterministic results. Active AAD nodes and
scenario values require RV methods; the adapter rejects accidental scalar
extraction. A caller may explicitly report an RV result's `doubleValue()` at its
own reporting boundary. Scalar constructor arguments become passive `Scalar`
constants and create no AAD leaves.

Legacy custom curves/products can keep their double implementations. Their RV
fallback supports passive scalar calculations only. Custom implementations must
override the RV entry point to support selected dependencies or scenarios.
`AbstractAnalyticProduct` subclasses implement either valuation entry point.
Parameter transformations implement either the original double pair or the RV
pair; selected AAD transformations require the latter.

Swap descriptors retain the old `InterestRateSwapProductDescriptor` contract.
`getDescriptorAsRandomVariable` retains selected RV coupon/notional inputs.

## Calibration and risk

`Solver` evaluates the same RV products. The original deterministic
`OptimizerFactory` is supported by a small numerical-boundary adapter;
`StochasticOptimizerFactory` retains independent per-path fitting. Neither
averages scenarios into a deterministic problem. Accuracy is the RMS residual,
including nonzero targets, not residual standard deviation.

Optimizer iteration graphs are detached at the calibration boundary. Calibrated
quote risk uses fresh converged equations and `sensitivity.CalibrationSensitivity`:
`G_p dp = -G_q dq`, or the differentiated stationarity equations for weighted and
regularized least squares. The operator factors the system and supports forward,
adjoint and batched solves. Exact objective derivatives include residual
curvature, weights and prior dependencies. `fromObjective` requires the actual
full objective as a second-order `DerivativeStructure` callback; it does not
automatically derive a Hessian from arbitrary RV products or solver settings.
Numerical derivative providers are explicitly labelled. Singular systems and nonconverged residuals fail validation.

`MarketDataInputs` seeds selected leaves and creates passive backend factories.
`SensitivityResult` distinguishes observation, parameter and market-quote layers.
`MarketInput` gives stable economic identifiers and units, independent of AAD IDs.
Observation reports are calculation-scoped and may retain graph nodes; detach
results and release the valuation/model references after calculation. Numeric
sensitivity operators do not retain valuation graphs. A full trade-by-factor
matrix uses a reverse sweep for each trade; one aggregate sweep does not produce
that matrix.

An optional primitive calibration residual fast path can be added behind this
solver if measurements justify it. This change does not introduce a second
public model, curve or product hierarchy, or an unvalidated fast path.

## Examples and validation

`net.finmath.marketdata.calibration.OIS3MCurveAADExampleTest` is runnable and tests
an OIS discount curve and a 3M projection curve, each calibrated from five short
forward contracts and fifteen swaps. It checks all forty quotes by full bump,
recalibration and revaluation at three steps, random directions, observation risk,
aggregate versus trade gradients, and forward/adjoint duality. OIS short contracts
are overnight-implied forwards, not EURIBOR FRAs. Synthetic schedules do not
claim production overnight compounding conventions.

`CalibrationSensitivityTest` covers exact equations, transformations,
nonzero-residual weighted/regularized objectives, quote-dependent weights/priors,
and singular/invalid systems. The current `Solver` exposes no constrained
optimizer. For externally supplied KKT systems, the sensitivity operator requires
the caller to provide the derivatives and establish a stable active set. Existing
primitive API tests remain; migrated AAD tests exercise the canonical API.
Double/RV comparisons now test adapters, while analytic formulas and finite differences provide the
independent derivative references.

Java 11 and Java 8 source trees are manually maintained mirrors in this checkout.
No generated duplicate source was edited. The release script is not executed.
See [benchmark definitions and results](unified-marketdata-benchmarks.md).

## Migration status

The duplicate `marketdata2` source and tests have been removed. The two previous
main-source packages contained 183 Java files and 30,780 lines per maintained
source tree; the canonical package has 102 files and 17,946 lines. All 97
former `marketdata2` source files have canonical destinations in the [migration inventory](unified-marketdata-inventory.md).
Old RV callers change imports, `*CurveInterface` names and the numeric getters
described above. No second compatibility model/product hierarchy is retained.
The JMH profile is now `marketdata-jmh`.

Focused validation passes: 235 tests on native Java 11 and 209 tests on native
Java 8. After the final scenario-normalization compatibility refinement, the
20 affected curve/interpolation tests pass again on each JDK. The broad Java 11
run completed 969 tests with two parser errors; both were corrected and covered
by the focused run and a separate 27-test recheck. Checkstyle passes both source
profiles; Javadoc generation passes on JDK 25. The preceding prototype's
tests and timings are separate evidence, not validation of this consolidation.

The original scalar serialized curve fixtures and swaption lattices remain
readable through small field migration adapters. This does not promise arbitrary
historic serialized application-graph compatibility. Legacy custom subclasses
that override a built-in double method must override the corresponding RV method
to customize RV valuation too.

One legacy surface test used a normal-volatility target as a lognormal surface
input in its comparison. The corrected test verifies quote conversion and the
normal fit's actual stationarity at three finite-difference steps. It uses an
explicit optimizer tolerance instead of depending on a rounded historic parameter
vector from a different inverse/stopping implementation.

The legacy `LocalVolatility` callback also supports passive pathwise asset
values; an active asset requires the RV override. Passive option/cap prices exactly
at intrinsic report zero implied volatility. Active nonidentifiable inversions
still fail explicitly.

Legacy serialized `SwapLeg` object graphs require reconstruction from contract
data or descriptors using the preceding runtime; their old double-array fields
are not covered by the tested curve/lattice migration. Do not serialize selected
AAD graphs for persistent sessions.

Numeric `double[]`/`RandomVariable[]` overloads make an untyped literal `null`
ambiguous. Use `(double[]) null` for a legacy call or `(RandomVariable[]) null`
for an RV call; typed arrays and variables keep their original dispatch.

A separate pre-existing factory bug was corrected: forward-from-discount-factors
uses `(D(start)/D(end)-1)/accrual`. For `[1,.98]` at `[0,.5]`, the rate is
`.04081632653`, not `-100`. Independent value, analytic partials and three-step
finite differences cover both grids with and without an explicit zero-time knot.
Selected normalization or duplicate-knot inputs now fail explicitly instead of
silently disappearing; legacy passive bootstrap initial-guess duplicates retain
their documented no-op behavior.

Passive scenario arrays equal to one on every path remain valid fixed curve
normalizations. Selected AAD normalization inputs fail explicitly; arbitrary
pathwise normalization values also fail validation.
