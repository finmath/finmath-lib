> Historical `marketdata2` checkpoint. This branch subsequently consolidates the implementation under `marketdata`; see [the canonical API](unified-marketdata.md), [migration inventory](unified-marketdata-inventory.md), and [three-API benchmarks](unified-marketdata-benchmarks.md). Test counts and timings below belong to the earlier checkpoint.

# marketdata2 AAD implementation record

This record describes the implemented package and its tested numerical contracts.
It is **not a claim that every input combination or RV backend has been validated**.
The authoritative feature checklist is [the parity inventory](marketdata2-aad-parity.md).
The starting commit was `c09575a923809d90aed5a16a0e3477f62432eff3`, on
`feature/2026-11-complete-aad-for-marketdata`; the starting worktree was clean.
Changes are mirrored in the maintained Java 11 and Java 8 source/test trees.
No primitive `net.finmath.marketdata` implementation was changed.

## Numerical and sensitivity contracts

Use `MarketDataInputs.active(factory, economicIdentifier, unit, value)` for each
selected input. Equal numerical values deliberately create independent leaves.
Use `MarketDataInputs.passiveFactory(factory)` for model constants. This delegates
to the selected differentiable factory's own passive backend and avoids creating
independent leaves for arithmetic constants. Ordinary RV valuation uses the same
economic logic with an ordinary factory. Model clones preserve the factory and
reference date. Legacy mutable model registration methods remain for compatibility;
they must not be used to mutate an in-flight calculation's model.

`CouponObservation` exposes partial derivatives in the declared representation
`N * alpha * R * D / D0`: all-in rate, payment discount factor, effective notional,
and evaluation discount factor. It retains curve names, reference/fixing/accrual/
payment times, accrual fraction and convention. Its underlying RV inputs preserve
their parameter graphs. For linked observations, sum partial times input gradient
to map to parameters. Coupon observations exclude notional-exchange payments;
the complete product gradient includes them. This limited observation representation
must not be reported as a general observation-risk API for every product family.

Parameter gradients come from selected economic input leaves, not from durable AAD
node identifiers. `MarketDataInputs.Input` holds economic identifier and units;
`CalibrationSensitivity` holds ordered economic coordinate strings including units.
`SensitivityResult` names its layer explicitly (`OBSERVATION`, `PARAMETER`,
`MARKET_QUOTE`), preserves ordered economic labels and units, and extracts passive
values/derivatives without retaining the AAD graph. Quote mapping requires exact
ordered solver-coordinate label agreement. Missing declared dependencies fail.
Per-decimal-rate sensitivity becomes per-bp sensitivity after multiplying by 1E-4.
Unit labels must distinguish Black/lognormal volatility (decimal per square-root
year) from normal volatility (absolute rate per square-root year), discount factors,
futures price points and currency prices. A one-percentage-point lognormal-volatility
bump is 0.01 in its stored units; a one-bp normal-volatility bump is 1E-4 in its
stored rate units. Labels do not apply an implicit rescaling.
A single reverse sweep of a summed portfolio returns aggregate risk. The example
and benchmarks separately perform repeated sweeps for the full trade/hedge matrix.

## Calibration boundary

`Solver` retains pathwise stochastic calibration semantics. Its accuracy is
`sqrt(mean_instruments E_path[(value-target)^2])`; expectation is used only for this
reporting statistic. Nonzero targets are subtracted as immutable RV operations.
The optimizer tolerance controls improvement in each path's residual RMS; it is
not an absolute convergence certificate. Its configured tolerance and thread count
are now honored, and internally created executors are shut down. Finite bounds
formerly ignored by that factory now fail explicitly. Parametric surface calibration
also honors its default `maxIterations` setting. Economic quote risk uses the
converged-system boundary below, not optimizer iterations.

At a converged deterministic solution, rebuild equations with fresh independent
solver-coordinate and quote leaves. `CalibrationSensitivity.fromAAD` extracts
`G_u` and `G_q` from those actual equations, including quoted contractual coupons,
spreads and targets. A boolean dependency mask declares structural zeros. A missing
required gradient throws; it is never silently treated as zero. Equation values
and derivatives are explicitly extracted at this deterministic numerical boundary.
Scenario-valued equations are rejected by this operator, not silently averaged.

The fitted `Solver` model contains passive parameter values after any parameter
transformation, preserving each scenario and its value backend. Seed fresh fitted
parameter leaves for valuation. This explicit boundary excludes initial guesses
and optimizer-history dependencies from economic risk.

The cached operator solves `G_u du = -G_q dq`, or
`G_u^T lambda = V_u`, followed by `V_q - G_q^T lambda` for total quote risk.
It uses LU solves, batched right-hand sides and optional Jacobian materialization;
no explicit matrix inverse or pseudoinverse is used. SVD supplies a spectral
condition diagnostic and a declared rejection threshold. Nonconverged, singular,
ill-conditioned and nonfinite systems fail explicitly. Direct quote effects must
be supplied to `totalQuoteSensitivity`. Initial guesses do not enter this mapping.
The original valuation's `getGradient()` alone does **not** return calibrated risk.

For weighted/regularized fits, supply the full stationarity system. The numerical
constructor labels explicit derivatives as `ANALYTIC` or `APPROXIMATE`.
`fromObjective` accepts a complete objective expressed with Apache Commons Math
`DerivativeStructure`, and obtains stationarity, Hessian and mixed quote derivatives
with second-order forward AD. Its provenance is `SECOND_ORDER_AD`, not AAD and not
Gauss-Newton. Quote-dependent weights, targets and priors are included when present
in this objective. A module-based application using this callback also reads `commons.math3` (the
Commons Math module already required by finmath). The provider must describe the objective actually calibrated;
the library cannot verify equivalence to a separately coded optimizer objective.
The nonlinear weighted/regularized test uses deliberately nonzero residuals and
checks this provider against an independent analytic system and recalibration.

For `p=T(u)`, equations, objective and downstream adjoints must all use `u`.
The existing curve solver supports a parameter-transformation callback and no
general finite inequality/equality constraint API. The matrix constructor can accept
an explicitly supplied KKT system; its provider must establish active-set stability
and diagnose transitions. No finite-bound/active-set solver is implemented or claimed.
This does not remove an existing supported calibration constraint: the baseline
pathwise factory silently ignored finite bounds, and the curve solver passes only
infinite bounds. Smooth positivity transforms are tested both in calibration and
in implicit mappings; singular or clipped transforms require local validity checks.

## Graph lifetime, dispatch and numerical boundaries

Curves retain their selected input graphs for the life of a market snapshot.
Interpolation caches belong to their curve/parameter instance. Parameter replacement
does not reuse a cache merely because new leaves have equal numerical values.
Input arrays are defensively copied in the new interpolation and curve components;
concurrent clone tests check independent gradients. A quote sensitivity operator
retains only numerical matrices/factorizations, not any objective or valuation graph.
Release value RVs, observation objects, inputs and curve snapshots after extracting
reports. An application should not hold these graphs throughout a long UI session.

`OptionQuoteConversion` is an explicit first-order primitive-kernel boundary:
each scenario's Black/Bachelier value is paired with analytic partials in forward,
volatility/price, strike and payoff unit. Implied volatility uses the implicit
pricing-equation derivative and rejects degenerate prices/vegas/inversions.
Higher derivatives through this local linearization are not supported. Passive
regime tests and reporting extraction are distinct from economic arithmetic.

Interpolation uses RV arithmetic in every advertised mode. Knot ownership and
local limiter/branch conventions are documented in its Javadoc and tested.
The natural cubic spline uses zero endpoint second derivatives; this intentionally
corrects the primitive implementation's asymmetric endpoint system. The harmonic
endpoint limiter caps excessive slopes rather than small slopes, also an intentional
correction. Primitive implementations remain unchanged. CurveFactory annualized
seasonal adjustments divide by 12; an independent test documents that unit correction.
NSS and parametric volatility use stable short-argument evaluations without freezing
the derivative of a small decay parameter.

## API migration

Existing `DiscountCurveInterface`/`ForwardCurveInterface` names are retained.
`SwapLeg` keeps double constructors and adds RV-valued amounts, per-period notionals
and spreads, effective dates and dependency-preserving `SwapLegDescriptor` and
`SwapDescriptor` descriptions. Deposit, FRA, forward and cashflow constructors also
accept selected RV contractual inputs. Calibration specifications retain active
quoted coupons separately from the passive optimization solve. The shifted
specification map now looks up instrument symbols correctly. Specification coupons
and spreads use decimal-rate units; futures quotes use price points with
`rate = 1 - price/100`, so their quote derivative includes the factor `-0.01`.
Use the RV amount accessors for economic calculations; scalar accessors are
explicit reporting boundaries.

The former marketdata2 volatility interfaces were primitive shells. Their
`getValue`/conversion results now return `RandomVariable`, and their model/curve
arguments refer to marketdata2. Custom surface implementations must migrate these
signatures. Extract a scalar only at a reporting boundary. Active-strike overloads
must be explicitly implemented; the default rejects active/stochastic strikes
instead of silently losing their derivatives. Numeric metadata and fixed grids
continue to use primitive types. Stored deterministic option/caplet strike nodes
may be active RVs: their numeric values serve only as sorting/lookup keys, while RV
geometry enters interpolation and quote conversion. Scenario-valued stored keys
are rejected explicitly because the containers have a single common key ordering;
the lower-level RV-knot interpolator supports per-path geometry.

## Reproduction and validation

Environment: Oracle JDK 25.0.3+9-LTS-195, Maven 3.6.3, macOS 26.6.2, Apple M1 Max.
Both source profiles target their configured bytecode levels. Additional runtime
validation uses Oracle JDK 8u181 (x86 under Rosetta) and JDK 11.0.21 (aarch64);
results are recorded separately below.

Initial baseline command, repeated with the Java 8 profile, passed 35 tests:

```sh
mvn -o test -Pjava-11,-java-8 '-Dtest=net.finmath.marketdata.**,net.finmath.marketdata2.**'
```

Focused implementation tests (137 marketdata2 and four optimizer regressions
passed on both native Java 8 and native Java 11):

```sh
mvn -o test -Pjava-11,-java-8 '-Dtest=net.finmath.marketdata2.**.*Test,net.finmath.optimizer.StochasticPathwiseOptimizerFactoryRegressionTest'
mvn -o test -Pjava-8,-java-11 '-Dtest=net.finmath.marketdata2.**.*Test,net.finmath.optimizer.StochasticPathwiseOptimizerFactoryRegressionTest'
mvn -o compile javadoc:javadoc checkstyle:check -Pjava-11,-java-8
```

The runnable example is
`net.finmath.marketdata2.calibration.MultiCurveSwapAADExampleTest` in test sources.
It also runs as a JUnit test. To print its reports, build the test classpath using
the benchmark instructions, then run its `main` with `target/test-classes` and
`target/classes` on that classpath. It shows scalar value, selected input labels,
coupon observations, parameter risk, calibrated quote risk, aggregate/per-trade
risk, quote bump/recalibration checks and weighted/regularized calibration.

```sh
java -cp "$benchmark_cp" net.finmath.marketdata2.calibration.MultiCurveSwapAADExampleTest
```

The final example was also executed directly on Java 11. Scalar and AAD book PV
both equal `0.0018449999999999994`; the calibration residual norm is `3.47E-18`
and its condition number is `2.0833`. Aggregate quote sensitivities in the printed
coordinate order are `[0, 0.0206, -0.019, 0.2925, 0.48]`. The weighted/regularized
example has a nonzero residual of `0.5383222638`, stationarity `-2.22E-16`, and
quote sensitivity of `p²` equal to `1.0723035224`. All printed bump/recalibration
and random-direction checks pass.

A subsequent larger example,
`net.finmath.marketdata2.calibration.OIS3MCurveAADExampleTest`, calibrates an OIS
discount curve and a 3M projection curve from 15 swaps plus five short contracts
each. It checks all 40 quote sensitivities against full recalibration, including
cross-curve dependence, off-grid/stub trades and aggregate versus per-trade risk.
The [fixture definition, output and commands](marketdata2-aad-benchmarks.md#larger-ois3m-correctness-example)
explain the synthetic overnight-forward interpretation of its OIS short contracts.
This additional test changes no production library implementation or previously
measured benchmark workload.

Measured timings, raw independent-fork data, commands and limitations are in
[the benchmark report](marketdata2-aad-benchmarks.md). The opt-in
`marketdata2-jmh` Maven profile keeps JMH dependencies outside the runtime artifact.
It measures primitive/RV/AAD construction, reverse and complete risk separately,
including full quote recalibration, surface pricing, concurrent requests and
post-GC retained-heap estimates. Ordinary RV PV overhead is material, and AAD is
slower than a few primitive bumps for the small parametric surface fixture; no
universal speedup is claimed.

## Additional runtime validation

The final zero-volatility norm boundary selects a zero subgradient on zero paths,
uses the direct square root on strictly positive paths, and rejects negative or
nonfinite integrated variance. Three additional tests cover deterministic and
mixed zero/positive paths, all selected parameter identities and FloatArray values.

Native JDK 8/11 compilation succeeds. Their strict legacy doclets reject existing
Javadocs outside marketdata2 (15 errors on Java 8; eight on Java 11), including
raw `>` characters, `&mapsto;` and an unresolved primitive Dupire reference. Every
implicated file was verified byte-identical to starting commit
`c09575a923809d90aed5a16a0e3477f62432eff3`. No primitive documentation was changed.
The normal JDK 25 Javadoc build passes; the Java 8 doclet is additionally checked
with `-Ddoclint=none` to separate legacy comment errors from runtime validation.

The final focused runs passed **141 tests** (137 marketdata2 and four optimizer
regressions) on each of actual Oracle Java 8u181 and Oracle Java 11.0.21, with no
failures, errors or skips. Compilation, Checkstyle and Javadoc with the documented
legacy-doclint workaround also passed. These include passive-backend dispatch
and empty-calibration diagnostics. The tested source trees were byte-compared
with the final checkout.
The full Java 8 source-profile checkpoint on JDK 25 passed **939 tests, zero
failures/errors, two pre-existing skips**, normal Javadoc and Checkstyle. This
checkpoint includes 132 focused tests; the final nine backend/invalid-domain
refinements have the separate final 141-test runtime validation above. The full
native Java 11 checkpoint also passed **939 tests, zero failures/errors and the
same two existing skips**, with compilation and Checkstyle. Its normal strict
legacy-doclet failure is the unchanged baseline issue described above.

## Coverage and explicit limits

The parity inventory records all 74 baseline public types, individual numerical
modes, intentional API mappings, extraction boundaries and test evidence. New
implementations include curves/regression/seasonality, option and swaption data,
all interpolation modes, local volatility, caplet smile/tenor conversion/bootstrap,
and bond/CDS product and inverse calculations. Calendar and active-strike overloads
are part of the API audit rather than inferred from matching class names.

The caplet bootstrap solves joint strike blocks independently per scenario and
attaches analytic implicit derivatives; it never differentiates optimizer history.
`getResult()` returns an RV matrix plus immutable per-block/path residual norms,
condition numbers and exact-local derivative provenance. The result retains its
current graph; numeric diagnostics do not. Failed, zero-vega, rank-deficient and
nonconverged inversions throw. Correlation inference covers the adjacent 3M pairs
identified by 3M/6M cap quotes; baseline placeholder methods for unidentified pairs
now fail explicitly rather than returning a fabricated zero correlation.

Intentional corrections to the primitive reference include the natural-spline
endpoint system, harmonic limiter, annualized seasonality, forward tenor weights,
CDS integration/accrual limits, deposit expiry return, and the market FRA settlement
denominator `1 + forward * accrual` (the spread does not belong in that denominator).
Independent analytic tests distinguish these corrections from ordinary value parity.
The primitive package remains unchanged.

The generic risk operator is explicit: callers supply the converged equations or
complete objective and coordinate metadata. It cannot infer an objective from an
arbitrary product/optimizer callback, certify a minimum, or validate user-defined
constraint selection. This is part of the API contract, not an automatically
connected quote gradient hidden in `getGradient()`. Deprecated mutable model
registration remains supported; a shared calculation must use stable snapshots.

Domain and validation limits are listed beside the affected inventory entries.
In particular, native stored-node keys must be deterministic, bond yield/spread
inversion is deterministic, and graph-lifetime/performance measurements cover the
reported fixtures rather than every backend or possible production workload.
