# Unified marketdata API

`net.finmath.marketdata` uses `RandomVariable` (RV) for curve, surface and
product valuations. The same methods support deterministic prices, scenarios
and first-order AAD with selected market inputs.

## Migrating a 6.x caller

```java
// Migrate a 6.x scalar caller by adding AsDouble.
double price = swap.getValueAsDouble(0.0, model);

// Carry scenarios and selected input dependencies through pricing logic.
RandomVariable value = swap.getValue(0.0, model);
```

The return-type change requires recompiling consumers and custom implementations.
When migrating a caller of the former `marketdata2` package, use
`net.finmath.marketdata` imports, `DiscountCurve` and `ForwardCurve`. The
intermediate branch used `getValueAsRandomVariable(...)` for RV valuation.
That method is now `getValue(...)`.

| Quantity | RV access | Passive deterministic access |
|---|---|---|
| Product PV | `swap.getValue(t, model)` | `swap.getValueAsDouble(t, model)` |
| Discount factor | `discount.getDiscountFactor(model, t)` | `discount.getDiscountFactorAsDouble(model, t)` |
| Projected forward | `forward.getForward(model, t)` | `forward.getForwardAsDouble(model, t)` |
| Curve parameters | `curve.getParameter()` | `curve.getParameterAsDouble()` |

`getParameter()` returns `RandomVariable[]`. The scalar adapter returns `double[]`.
The scalar valuation adapters reject active or scenario-valued results. For an
active deterministic result, the caller can explicitly use `value.doubleValue()`
at the reporting boundary. Double constructor arguments create passive constants.

Custom products implement `RandomVariable getValue(double, AnalyticModel)`.
For example, this `AnalyticProduct` values a discounted unit payment at time 1
for evaluation times before payment.

```java
AnalyticProduct payment = (evaluationTime, model) -> {
    DiscountCurve discount = model.getDiscountCurve("ois");
    return discount.getDiscountFactor(model, 1.0)
            .div(discount.getDiscountFactor(model, evaluationTime));
};
```

Implement curve and surface valuations using their corresponding RV entry points.
Parameter transformations overload on `double[]` and `RandomVariable[]`.
Implement the RV transformation pair when the transformation should carry AAD
or scenario inputs. The model's RV parameter-map clone is named
`getCloneForParameterAsRandomVariable` to distinguish the erased map types.
Swap descriptors retain the `InterestRateSwapProductDescriptor` contract.
`getDescriptorAsRandomVariable` retains selected coupon and notional inputs.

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
scalar valuation tests use the `AsDouble` methods. Analytic formulas and finite
differences provide independent references for the AAD tests.

Java 11 and Java 8 source trees are manually maintained mirrors in this checkout.
No generated duplicate source was edited. The release script is not executed.
See [benchmark definitions and results](unified-marketdata-benchmarks.md).

## Migration status

The duplicate `marketdata2` source and tests have been removed. All 97
former `marketdata2` source files have canonical destinations in the [migration inventory](unified-marketdata-inventory.md).
The JMH profile is now `marketdata-jmh`.

The [benchmark validation record](benchmarks/marketdata-three-api-2026-11-14/validation.json)
records the tests at the November benchmark checkpoint, before the public method rename.

The original scalar serialized curve fixtures and swaption lattices remain
readable through small field migration adapters. This does not promise arbitrary
historic serialized application-graph compatibility. Subclasses that specialize
a built-in valuation override its RV entry point so the scalar adapter and AAD
callers share that implementation.

One legacy surface test used a normal-volatility target as a lognormal surface
input in its comparison. The corrected test verifies quote conversion and the
normal fit's actual stationarity at three finite-difference steps. It uses an
explicit optimizer tolerance instead of depending on a rounded historic parameter
vector from a different inverse/stopping implementation.

Passive option/cap prices exactly at intrinsic report zero implied volatility.
Active nonidentifiable inversions still fail explicitly.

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
