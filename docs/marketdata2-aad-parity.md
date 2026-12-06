> Historical `marketdata2` checkpoint. This branch subsequently consolidates the implementation under `marketdata`; see [the canonical API](unified-marketdata.md), [migration inventory](unified-marketdata-inventory.md), and [three-API benchmarks](unified-marketdata-benchmarks.md). Test counts and timings below belong to the earlier checkpoint.

# marketdata2 class and feature parity inventory

Status: **baseline counterpart/API audit and final cross-profile correctness validation complete**.
The final native Java 11 focused run passed **137 marketdata2 tests and 4 optimizer tests**.
The same 141-test focused scope passed on actual native Java 8. Both full
source-profile checkpoints passed **939 tests with zero failures/errors and two
existing skips** before the final nine focused refinements. See [final verification](#final-verification) and the
[current counterpart mapping](#current-counterpart-mapping-and-validation-status).

The baseline inventory and dated implementation increments below are historical
records. Their “missing”, “open” and “pending” labels describe the state at that
increment, not the current source. The current matrix and final verification
supersede those labels; source counts alone do not establish numerical correctness.

## Authority and build convention

Baseline commit: `c09575a923809d90aed5a16a0e3477f62432eff3` on
`feature/2026-11-complete-aad-for-marketdata`, inspected 2026-11-13. The worktree was
clean before this task. This matches the handover audit commit; this inventory was
nevertheless derived from the local source. Baseline counts are 86 primitive Java
files (74 non-package-info public types) and 40 marketdata2 Java files (33
non-package-info types). File counts are not a completion criterion.

`README.md` and `src/site/markdown/building.md` explicitly maintain duplicated
Java 11 (`src/main/java`, `src/test/java`) and Java 8 (`src/main/java8`,
`src/test/java8`) source trees. No source-generation/synchronization tool was found
in tracked files, build profiles or repository guidance. Corresponding changes
must be synchronized while preserving Java-8 compatibility; the trees are not
generated output. `pom.xml` selects source/target 11 with `-Pjava-11,-java-8`, or
1.8 with `-Pjava-8,-java-11`. Java 11 has `module-info.java`; Java 8 does not.
New public packages require Java-11 module exports. Maven generates build metadata
and the OSGi manifest, not these Java sources. `maven-release.sh` runs compile,
Javadoc, Checkstyle and tests for both profiles before release preparation; it
must not be executed to validate a development change because later steps publish.
No `AGENTS.md` was found in the repository or checked ancestor directories.
Coding conventions are in `src/site/markdown/codingconventions.md` and
`checkstyle/finmath-checkstyle.xml` (tabs, explicit interface types, public Javadoc,
effectively immutable/thread-safe classes). The PR template is
`.github/PULL_REQUEST_TEMPLATE.md`.

Initial environment: Oracle JDK 25.0.3+9-LTS-195, Maven 3.6.3, macOS 26.6.2,
aarch64. The initial audit was source-only. Build/test evidence added during implementation
is recorded in the dated ledger and final verification below; merely naming a
source test is not equivalent to executing it.

## Reading the inventory

Every row refers to the primitive source below `src/main/java/net/finmath/marketdata`.
A counterpart without a prefix has the same relative path under `marketdata2`.
**Existing/open** means source exists but complete API/value/AAD parity is not
validated. **Missing** means no counterpart exists at the baseline. **Primitive
shell** means a matching filename still exposes primitive economic arithmetic.
Numeric counterpart APIs may replace `double`/`double[]` with
`RandomVariable`/`RandomVariable[]`; metadata need not change. Dates, counts,
schedules, convention enums and fixed contractual inputs are passive. The active
input column identifies inputs that must retain dependencies when selected, not
an instruction to seed every numeric field.

Test codes: **R** = existing marketdata2 references in
`analytic/model/curves/test/CalibrationTest` and
`analytic/model/curves/test/TestCurvesFromLIBORModel`; **P** = primitive reference
tests (listed by family below); **N** = no focused parity/AAD test found. Tests are
under `src/test/java/net/finmath`, with analogous Java-8 paths. Every row still
needs explicit value-parity and selected-input derivative coverage unless an
implementation ledger entry below says otherwise.

## Public class and feature matrix

| Primitive relative API | marketdata2 counterpart / baseline status | Features and numerical modes | Selected active inputs | Baseline gap / validation still required | Tests |
|---|---|---|---|---|---|
| `calibration/CalibratedCurves` | `calibration/CalibratedCurves` — Existing/open | CalibrationSpec; deposit/FRA/swap/basis products; automatic curve creation; symbol/map/regex quote shifts; iterative calibration | quotes, curve parameters, target values | RV solver shell exists; quotes/spreads are double; no implicit quote-risk snapshot/operator | R, P; no focused AAD |
| `calibration/ParameterAggregation` | `calibration/ParameterAggregation` — Existing/open | Aggregate and split parameters across objects; replacement map; parameter clone | ordered parameter RVs and object identity | RV arrays exist; deterministic ordering, aliasing, empty and size checks need validation | R, P; no focused AAD |
| `calibration/ParameterObject` | `calibration/ParameterObject` — Existing/open | Read, set and clone parameter vectors | parameter RVs | RV contract exists; identity-preserving clone contract needs tests | R, P; no focused AAD |
| `calibration/ParameterTransformation` | `calibration/ParameterTransformation` — Existing/open | Original/solver coordinate maps; positivity via exp/log example | solver parameters; quote-dependent transform data if introduced | RV maps exist; transformed implicit derivatives absent | R, P; no focused AAD |
| `calibration/Solver` | `calibration/Solver` — Existing/open | Targets; custom optimizer; parameter transformation; calibration iterations/accuracy | parameters, targets, calibration-product quotes | Nonzero target subtraction discarded; accuracy uses standard deviation; no converged-system sensitivity provider | R, P; no focused AAD |
| `model/AnalyticModel` | `model/AnalyticModel` — Existing/open | Curve/surface registration and lookup; immutable add/clone; parameter clone; reference date | curve/surface parameter graphs and selected factory | RV interface exists; reference-date parity absent; surface interface still primitive | R, P; no focused AAD |
| `model/AnalyticModelFromCurvesAndVols` | `model/AnalyticModelFromCurvesAndVols` — Existing/open | Empty/date/array/collection/map constructors; name lookup and date consistency; clones | factory and curve/surface graph identities | Clone loses injected factory; reference date and date-aware constructors absent | R, P; no focused AAD |
| `model/bond/Bond` | — Missing | Fixed/floating coupons, recovery/survival/basis, accrued interest; yield/spread valuation and inversion | discount, survival, basis, projected coupons, recovery, selected quote/yield/spread | Missing; root inversions require implicit rules | P; N for RV |
| `model/bond/BondCurve` | — Missing | Reference/spread combination; all four DISCOUNTFACTOR/ZERORATE Type combinations; zero rates | reference and spread curve observations | Missing | P; N for RV |
| `model/cds/CDS` | — Missing | Fixed/floating fees; upfront; accrued fee; conventional spread; DISCRETE/JPM/JPM_NOACCFEE; CLEAN/DIRTY; finer discretization | discount, survival, recovery, forwards and selected calibration fees | Missing; branch/limit conventions and fee inversion need tests | P; N for RV |
| `model/curves/AbstractCurve` | `model/curves/AbstractCurve` — Existing/open | Name/date, batched values, clone and parameter clone | parameter dependencies | RV base exists; clone semantics unverified | R, P; no focused AAD |
| `model/curves/AbstractForwardCurve` | `model/curves/AbstractForwardCurve` — Existing/open | Calendar/code/numeric payment offsets; batched forwards; discount curve identity | forward parameters and linked curve observations | RV base exists; complete constructor and convention parity unverified | R, P; no focused AAD |
| `model/curves/Curve` | `model/curves/Curve` — Existing/open | Date/name/value/batched value, builder, parameter clone; Serializable primitive contract | parameters and evaluated observations | RV API exists; primitive Serializable interface contract differs | R, P; no focused AAD |
| `model/curves/CurveBuilder` | `model/curves/CurveBuilder` — Existing/open | Clone builder, add points, build | point RV identity | RV API exists; backend/graph identity checks needed | R, P; no focused AAD |
| `model/curves/CurveFactory` | — Missing | Index with seasonality; historical fixings, seasonal estimation, zero-rate forwards, lag/type conventions | index fixings when selected, seasonal adjustments, forward zero rates | Missing | P; N for RV |
| `model/curves/CurveFromProductOfCurves` | — Missing | Multiply embedded constituent curve values | all constituent parameters | Missing | P; N for RV |
| `model/curves/CurveInterpolation` | `model/curves/CurveInterpolation` — Existing/open | Builder and public Point; all interpolation/extrapolation/entities; getPoints/getTimes; fixed/calibratable points | point RVs; dates and knot locations passive unless explicitly extended | RV exists; five spline modes silently become linear; Point/getPoints/getTimes parity absent; equality shortcut needs identity audit | R, P; no focused AAD |
| `model/curves/DiscountCurve` | `model/curves/DiscountCurveInterface` — Existing/open | Discount factor by maturity/model | discount-factor parameters | Maps to DiscountCurveInterface; intentional existing name difference | R, P; no focused AAD |
| `model/curves/DiscountCurveFromForwardCurve` | `model/curves/DiscountCurveFromForwardCurve` — Existing/open | Compound forwards by name or object; time scaling and fractional periods | forwards and linked model curves | RV exists; cross-curve, fractional-period, pathwise and factory tests needed | R, P; no focused AAD |
| `model/curves/DiscountCurveFromProductOfCurves` | — Missing | Product discount factors by curve names or embedded curves | constituent discount factors | Missing | P; N for RV |
| `model/curves/DiscountCurveInterpolation` | `model/curves/DiscountCurveInterpolation` — Existing/open | Factories from discount factors, continuous/annualized zero rates, forward rates; zero-rate vectors | DF/zero/forward input RVs | RV factories exist; full overload/entity and mixed-backend validation missing | R, P; no focused AAD |
| `model/curves/DiscountCurveNelsonSiegelSvensson` | — Missing | Six-parameter NSS, time scaling, zero rates, builder/clone | NSS coefficients and selected scale | Missing; zero-time and decay limits need independent tests | P; N for RV |
| `model/curves/DiscountCurveRenormalized` | — Missing | Spot-date normalization of named discount curve; clone | base discount factors at maturity and spot | Missing | P; N for RV |
| `model/curves/ForwardCurve` | `model/curves/ForwardCurveInterface` — Existing/open | Forwards with natural or explicit payment offset, batched forwards, linked discount curve | forward and linked discount parameters | Maps to ForwardCurveInterface; intentional existing name difference | R, P; no focused AAD |
| `model/curves/ForwardCurveFromDiscountCurve` | `model/curves/ForwardCurveFromDiscountCurve` — Existing/open | Forward from discount ratio; reference/discount names; day-count and period offset | both discount observations | RV exists; primitive overload/convention parity and chain rule need tests | R, P; no focused AAD |
| `model/curves/ForwardCurveInterpolation` | `model/curves/ForwardCurveInterpolation` — Existing/open | Forward/DF factories; FORWARD, FORWARD_TIMES_DISCOUNTFACTOR, ZERO, DISCOUNTFACTOR entities; offset adjustment | forward points, discount factors and linked discount curve | RV exists; underlying spline fallback and selected-input factory coverage unresolved | R, P; no focused AAD |
| `model/curves/ForwardCurveNelsonSiegelSvensson` | — Missing | NSS forward ratios with calendars/day counts/time scaling/period offset | NSS coefficients and linked discount values | Missing | P; N for RV |
| `model/curves/ForwardCurveWithFixings` | — Missing | Fixed-time window and projected forwards; offset overload; clones | future forwards; historical fixing constants for future market risk | Missing; endpoint regime and remaining discount risk must be explicit | P; N for RV |
| `model/curves/IndexCurveFromDiscountCurve` | — Missing | Index level divided by discount factor | index level and discount observations | Missing | P; N for RV |
| `model/curves/PiecewiseCurve` | — Missing | Base/fixed-part interval, metadata/accessors, Builder and clones | selected branch curve parameters | Missing; interval endpoints need documented derivative convention | P; N for RV |
| `model/curves/SeasonalCurve` | — Missing | Calendar seasonal curve, Builder/clones; estimated seasonal adjustments from CPI histories | selected seasonal factors and estimation input levels | Missing | P; N for RV |
| `model/curves/locallinearregression/CurveEstimation` | — Missing | Local linear regression; NORMAL/LAPLACE/CAUCHY kernels; bandwidth/partition/weight | dependent observations and any selected kernel/weight inputs | Missing; regression linear system needs connected derivative | P; N for RV |
| `model/curves/locallinearregression/Partition` | — Missing | Interval membership, reference points, distances and weighting | selected continuous weights; structural partition passive | Missing counterpart; passive metadata sharing may be intentional with documentation | P; N for RV |
| `model/volatilities/AbstractVolatilitySurface` | `model/volatilities/AbstractVolatilitySurface` — Primitive shell | Name/date/clone; day count; normal/lognormal/price conversion | volatility/price, forward, discount, selected strike/displacement | Filename exists but double-valued and imports primitive marketdata model/curves; not an RV counterpart | P; N for RV |
| `model/volatilities/AbstractVolatilitySurfaceParametric` | — Missing | Parameter interface and cloned calibration using targets/transforms/custom optimizer | surface parameters and calibration quotes/targets | Missing; embedded calibration must use converged-system quote mapping | P; N for RV |
| `model/volatilities/CapletVolatilities` | — Missing | Strike/maturity caplet surface, quote conversion, file import | caplet observations, forwards and discount factors | Missing | P; N for RV |
| `model/volatilities/CapletVolatilitiesParametric` | — Missing | Analytic integrated four-parameter volatility; parameter cloning and quote conversions | a,b,c,d, forward/discount inputs | Missing | P; N for RV |
| `model/volatilities/CapletVolatilitiesParametricDisplacedFourParameterAnalytic` | — Missing | Displaced integrated analytic four-parameter volatility and calibratable displacement options | volatility coefficients, displacement, forward/discount inputs | Missing | P; N for RV |
| `model/volatilities/CapletVolatilitiesParametricFourParameterPicewiseConstant` | — Missing | Four-parameter volatility integrated on time grid; clone | a,b,c,d | Missing; preserve existing Picewise spelling or document mapping | P; N for RV |
| `model/volatilities/ConstantLocalVolatility` | — Missing | Constant local volatility and replacement clone | volatility RV | Missing | P; N for RV |
| `model/volatilities/DupireLocalVolatility` | — Missing | AUTOMATIC, DUPIRE_FROM_PRICES, GATHERAL_FROM_IMPLIED_VOLATILITIES; numerical surface derivatives; FLOOR_AT_ZERO/ABSOLUTE_VALUE/THROW_EXCEPTION | surface nodes, forward/discount inputs; selected variance floor | Missing; differentiate surface finite-difference formulas; document floors/absolute-value kinks | P; N for RV |
| `model/volatilities/LocalVolatility` | — Missing | Local volatility by time and asset value | volatility parameters; asset value where supported | Missing | P; N for RV |
| `model/volatilities/OptionData` | — Missing | Underlying/date/strike/maturity/value/convention container | option quote/value; strike only if selected economically | Missing; values must be RV, identifiers/dates may stay passive | P; N for RV |
| `model/volatilities/OptionSmileData` | — Missing | Strike-keyed options for maturity and conventions | option quote RVs | Missing; selected dependencies must survive container transformations | P; N for RV |
| `model/volatilities/OptionSurfaceData` | — Missing | Maturity/strike lookup and quote conversion; discount/equity-forward context | option quotes and linked curves | Missing | P; N for RV |
| `model/volatilities/OptionSurfaceDataInterpolated` | — Missing | Sorted/unsorted factories; strike and maturity interpolation/extrapolation; quote-convention clone; node extraction | option nodes and linked curves | Missing; requires all interpolation modes and connected inversions | P; N for RV |
| `model/volatilities/PiecewiseConstantVolatility` | — Missing | Time-grid selection and extrapolation; volatility/time-grid clones; node access | volatility nodes | Missing; interval-knot convention needed | P; N for RV |
| `model/volatilities/SwaptionATMMarketDataFromArray` | — Missing | ATM volatility matrix; option maturity/tenor lookup; price conversion | volatility nodes and forward/discount inputs | Missing | P; N for RV |
| `model/volatilities/SwaptionDataLattice` | — Missing | Maturity/tenor/moneyness lattice, conversion, displacement, append, grid access; payer normal/lognormal vol and payer/receiver price | quote nodes, displacement and linked curves | Missing; bp moneyness versus decimal-rate conversion must be explicit | P; N for RV |
| `model/volatilities/SwaptionMarketData` | — Missing | Option/tenor grids, period lengths, option value/volatility | quote RVs and curve dependencies | Missing | P; N for RV |
| `model/volatilities/VolatilitySurface` | `model/volatilities/VolatilitySurface` — Primitive shell | Surface values with model, normal/lognormal/price conventions | surface quote RVs and curves | Filename exists but returns double and takes primitive model; not an RV counterpart | P; N for RV |
| `model/volatility/caplet/CapShiftedVol` | — Missing | Shifted cap pricing with shifted surface | volatilities, forwards, discounts, selected shift/strike | Missing | P; N for RV |
| `model/volatility/caplet/CapTenorStructure` | — Missing | EUR and USD tenor metadata | none | Missing local enum; sharing primitive metadata is acceptable with documented mapping | P; N for RV |
| `model/volatility/caplet/CapVolMarketData` | — Missing | Cap quote matrix, strikes, expiries, tenor change/index metadata; entry replacement | cap quote RVs, shift and selected strikes | Missing; replacement must preserve active identity | P; N for RV |
| `model/volatility/caplet/CapletVolBootstrapping` | — Missing | Bootstrap caplet matrix; rebuild caps; tenor changes/correlation | cap quote RVs, curves, correlations | Missing; each inverse/bootstrap boundary needs implicit derivative and conditioning diagnostics | P; N for RV |
| `model/volatility/caplet/CapletVolatilitySurface` | — Missing | Constant or matrix caplet surface; smile interpolation and quote conversion | volatility nodes, curves, selected strike | Missing | P; N for RV |
| `model/volatility/caplet/smile/LinearSmileInterpolater` | — Missing | Linear smile interpolation/extrapolation by row | volatility nodes; evaluation strike if selected | Missing | P; N for RV |
| `model/volatility/caplet/smile/SmileInterpolationExtrapolationMethod` | — Missing | Smile evaluation strategy | volatility nodes and selected strike | Missing | P; N for RV |
| `model/volatility/caplet/tenorconversion/CorrelationProvider` | — Missing | Tenor-specific correlation lookup | selected correlation inputs and implied inputs | Missing | P; N for RV |
| `model/volatility/caplet/tenorconversion/CorrelationProviderTenorBasis` | — Missing | 3M/6M correlation recovery using cap markets and bootstrapping | cap quotes, curve values and derived correlations | Missing; embedded inversion/calibration dependencies required | P; N for RV |
| `model/volatility/caplet/tenorconversion/TenorConverter` | — Missing | Volatility matrix tenor conversion using correlation and curves | volatility/correlation/forward observations | Missing | P; N for RV |
| `products/AbstractAnalyticProduct` | `products/AbstractAnalyticProduct` — Existing/open | Analytic model convenience overload and generic Model bridge | dependencies of product output | RV base exists; wrong-model behavior/parity unverified | R, P; no focused AAD |
| `products/AnalyticProduct` | `products/AnalyticProduct` — Existing/open | Value by evaluation time and analytic model | all selected economic inputs | RV interface exists | R, P; no focused AAD |
| `products/Cap` | — Missing | Cap prices, normal/lognormal implied cap vol; ATM/moneyness strikes; first-period inclusion | surface values, forwards, discounts and selected quotes/strikes | Missing; implied-vol inverse needs implicit derivative | P; N for RV |
| `products/Cashflow` | `products/Cashflow` — Existing/open | Payer/receiver amount, payment date, discounting and evaluation-time normalization | discounts; selected amount | RV value exists; contractual amount is double | R, P; no focused AAD |
| `products/Deposit` | `products/Deposit` — Existing/open | Rate/PV, fixing/period-end accessors and expiry behavior | discounts; calibration rate | RV value exists; rate is double, quote dependence absent | R, P; no focused AAD |
| `products/Forward` | `products/Forward` — Existing/open | Forward plus spread discounted to payment | forward, discount, selected spread | RV value exists; spread is double | R, P; no focused AAD |
| `products/ForwardRateAgreement` | `products/ForwardRateAgreement` — Existing/open | Payer/receiver scheduled FRA, rate, settlement denominator | forward, discount, selected spread | RV value exists; spread is double | R, P; no focused AAD |
| `products/MarketForwardRateAgreement` | `products/MarketForwardRateAgreement` — Existing/open | Market FRA with offset and discount settlement convention | forward, discount, selected spread | RV value exists; spread is double | R, P; no focused AAD |
| `products/Performance` | `products/Performance` — Existing/open | Ratio of product values | numerator and denominator dependencies | RV value exists; denominator-zero behavior needs test | R, P; no focused AAD |
| `products/Portfolio` | `products/Portfolio` — Existing/open | Weighted aggregation, concatenation, component access; parallel valuation | product inputs; weights fixed unless explicitly selected | RV exists; aggregate versus per-output gradient/concurrency validation absent | R, P; no focused AAD |
| `products/Swap` | `products/Swap` — Existing/open | Receiver-minus-payer legs; constructors; forward swap rates; descriptors | forward, discount, selected quote coupons | RV exists; descriptor/constructor parity incomplete and quoted coupons double | R, P; no focused AAD |
| `products/SwapAnnuity` | `products/SwapAnnuity` — Existing/open | Schedule/tenor annuities; forward-derived discount; evaluation-time normalization | discount observations and linked forwards | RV exists; overload/value/gradient parity needs tests | R, P; no focused AAD |
| `products/SwapLeg` | `products/SwapLeg` — Existing/open | Fixed/floating cashflows; notional exchanges/resets; per-period notionals/spreads; effective date; descriptor | forward/discount/reset observations; quoted coupons | RV exists only for constant double spread/unit notional; period arrays/effective date/descriptor absent | R, P; no focused AAD |

## Required mode-level completion matrix

| Feature group | Required cases | Baseline status |
|---|---|---|
| Curve and surface interpolation | PIECEWISE_CONSTANT (left alias), PIECEWISE_CONSTANT_LEFTPOINT, PIECEWISE_CONSTANT_RIGHTPOINT, LINEAR, CUBIC_SPLINE, AKIMA, AKIMA_CONTINUOUS, HARMONIC_SPLINE, HARMONIC_SPLINE_WITH_MONOTONIC_FILTERING | RV rational dispatch implements only the first four; all five spline modes silently fall into LINEAR. Primitive kernel is `net.finmath.interpolation.RationalFunctionInterpolation`; RV counterpart is `marketdata2.interpolation.RationalFunctionInterpolation`. |
| Extrapolation | DEFAULT, CONSTANT, LINEAR below/above grid and at endpoints | Existing branches require parity/gradient tests, including each interpolation method. |
| Curve entities | VALUE, LOG_OF_VALUE, LOG_OF_VALUE_PER_TIME; time zero | Existing RV branches; zero-time limits and knot conventions require validation. |
| Forward entities | FORWARD, FORWARD_TIMES_DISCOUNTFACTOR, ZERO, DISCOUNTFACTOR; natural/changed payment offsets | Existing RV branches; cross-curve discount dependencies require validation. |
| Public nested types | CurveInterpolation.Point/Builder and enums; SeasonalCurve.Builder; PiecewiseCurve.Builder; CalibratedCurves.CalibrationSpec; BondCurve.Type; CDS enums; CurveEstimation.Distribution; surface quoting enums; Dupire enums | Included in owning rows. RV CurveInterpolation.Point is private and has no getPoints/getTimes counterpart. Missing owning classes imply missing nested types. |
| Models | Reference-date consistency; array/collection/map constructors; add-one/add-many; parameter clones; surface clones | RV model lacks reference-date API and loses injected factory in clone at baseline. |
| Parametric curves | NSS zero/near-zero time and decay, all six parameters; calendar/day-count conventions | Missing. |
| Seasonal/index | Explicit or estimated seasonality; historical fixed window; lag/type conventions | Missing. |
| Regression | NORMAL/LAPLACE/CAUCHY; partition weighting; linear solve derivatives | Missing. |
| Volatility conventions | PRICE, VOLATILITYNORMAL, VOLATILITYLOGNORMAL in every supported direction; zero expiry/vega/domain limits | Current surface shells call primitive pricing/inverse kernels. Explicit derivative rules and diagnostics required. |
| Swaption lattice | PAYERVOLATILITYLOGNORMAL, PAYERVOLATILITYNORMAL, PAYERPRICE, RECEIVERPRICE; displacement, bp offsets | Missing. |
| Local volatility | Constant/piecewise; Dupire/Gatheral/automatic; floor/absolute/throw policy | Missing. |
| Cap bootstrap/tenor | Cap-to-caplet inversion and reverse construction; tenor changes; 3M/6M correlation and tenor conversion | Missing. |
| Products | Every row above; expired payments, normalization, payer/receiver, stubs/day counts, schedule mismatch, multi-curve and already-fixed coupons | Existing RV products only partially cover primitive constructors/features; Cap/Bond/CDS absent. |
| Bond/CDS | Yield/spread roots; accrued interest/fee; four BondCurve combinations; three CDS valuation models, clean/dirty and fine grid | Missing. |

## Calibration and risk architecture inventory

| Capability | Baseline and completion requirement |
|---|---|
| Targets and accuracy | Solver discards `values[i].sub(target)` return. Reported accuracy uses value standard deviation then subtracts target. Correct to residual-size units and add nonzero-target/nonzero deterministic-residual regressions. |
| Stochastic calibration | Existing default is StochasticPathwiseOptimizerFactoryLevenbergMarquardt. Preserve per-path fitted parameters; do not silently replace with expectation fit or deterministic extraction. Reporting may aggregate explicitly declared path residual squares. |
| Exact fit quote risk | Missing. At the converged snapshot derive actual G_p and G_q, including coupon quote derivatives and nonzero targets; use cached solves, forward directions and adjoints; reject invalid/singular calibrations. |
| Weighted/regularized least squares | No marketdata2 objective/quote-risk definition provider. Required extension must differentiate full stationarity equations, including residual curvature, weights, priors and regularization. A Gauss-Newton or numerical reference must be explicitly labelled. |
| Transforms/constraints | ParameterTransformation maps to and from solver coordinates. Existing Solver passes only infinite optimizer bounds; there is no public equality/general inequality constraint API here. Differentiate in solver coordinates, include transform derivatives, diagnose singular/branch-changing transforms. Any newly supported active constraints require KKT sensitivity/active-set diagnostics; a new general constrained optimizer is not required for baseline parity. |
| Observation risk | Missing labelled observation stage. Swap observations need curve/index, fixing/accrual/payment dates, representation and convention; independent forward and discount partials must chain back correctly. |
| Parameter risk | RV arithmetic provides a partial foundation, but no labelled stable economic identifiers/units/result layer. AAD IDs are not durable keys. |
| Calibrated quote risk | Missing separate explicit quote mapping/results, direct quote effects, snapshot factorization and convergence/conditioning status. `getGradient()` on the existing valuation alone must not be described as calibrated quote risk. |
| Full output-by-factor Jacobian | Missing validated repeated/batched reverse sweeps; aggregate portfolio reverse sweep is not all per-trade gradients. |
| Selected inputs/passive constants | Existing model factory produces constants via createRandomVariable, so an AAD factory can create leaves for arithmetic constants. Add deliberate passive creation/selected seeding without collapsing deterministic active RVs. |
| Identity/caches | CurveInterpolation uses Arrays.equals in getCloneForParameter; audit RV equality and guarantee equal-valued distinct leaves replace dependencies. Interpolation/model cache ownership must be snapshot-local and immutable/concurrency tested. |
| Mixed dispatch | Validate active/passive operands in both orders for each reused RV arithmetic kernel; no missing-gradient-as-zero test fallback. |
| Nonsmooth rules | Require local conventions for min/max/cap/floor/abs, interpolation knots, monotonicity filters and fixed-window branches; central differences only in smooth regions. |
| Graph lifetime | No explicit risk snapshot/observation-stage ownership contract. Allow extracted labelled numbers and release valuation graphs; avoid persistent intermediate-gradient retention. |
| Benchmarks | No marketdata2 benchmark suite at baseline. Required comparison includes primitive PV, ordinary RV PV, AAD construction, reverse sweep, total risk, parameter FD, quote recalibration FD, implicit mapping and analytic swap derivatives with allocation/GC/memory/forks. |

## Existing reference tests and gaps

Primitive curve references: `marketdata/model/curves/CurveTest`,
`DiscountCurveSerializationTest`, `CalibrationTest`, `CalibrationMultiCurveTest`,
`DiscountCurveNelsonSiegelSvenssonTest`, `ForwardCurveNelsonSiegelSvenssonTest`,
`NelsonSiegelSvenssonCalibrationTest`, `NelsonSiegelSvenssonBondCalibrationTest`,
`marketdata/model/curves/locallinearregression/CurveEstimationTest` and
`interpolation/RationalFunctionInterpolationTest`.
Primitive product references: `marketdata/products/SwapTest`, `DepositTest`,
`marketdata/model/bond/BondValuationTest`, `AccruedInterestTest`,
`marketdata/model/cds/CDSTest`.
Primitive volatility references: `marketdata/model/volatilities/CapletVolatilitiesTest`,
`CapletVolatilitiesParametricTest`, `CapletVolatilitiesParametricCalibrationTest`;
other downstream tests may exercise data containers indirectly. This list denotes
reference fixtures by family, not individual proof for every row marked P.
Only the two analytic/model/curves test files cited as R import marketdata2 at the
baseline; neither establishes the full requested AAD contract.

Required independent fixtures remain: analytic floating-coupon partials;
observation-to-parameter chain rules; central differences at several step sizes;
fully recalibrated quote bumps and random directions; exact-fit forward/adjoint
duality; nonzero-residual weighted/regularized stationarity; transformed systems;
singular/nonconverged cases; active-set transitions if constraints are introduced;
factory and identity-preserving clones; concurrent snapshots; path-by-path scalar
comparisons; rate units and bp rescaling; portfolio sum and full hedge matrix.

## Package metadata and API mapping

Primitive package-info files cover root, calibration, model, curves,
curves.locallinearregression, bond, cds, volatilities, volatility.caplet,
volatility.caplet.smile, volatility.caplet.tenorconversion, products. Existing RV
package-info files cover root, calibration, interpolation, model, curves,
volatilities, products. Missing packages need counterpart documentation and module
exports when implemented. Diagrams are descriptive artifacts, not public APIs.

Existing intentional names `ForwardCurveInterface` and `DiscountCurveInterface`
should be preserved where practical; adopting primitive names requires aliases or
a migration path. A matching primitive volatility shell cannot retain the same
return-type-only signature and also become RV-valued: callers need a documented
RV API migration, not a wrap of primitive results. Passive shared enums/schedules
are allowed without duplicating dates/labels, but economic quote values must remain
connected. The primitive package and its double execution path stay unchanged.

## Implementation ledger

Baseline rows above are frozen observations of the starting commit. Add verified
changes below with source/test names, commands/results, numerical modes and
remaining gaps. A row can be closed only after its full feature set and required
selected derivatives are implemented and independently tested. Passing one swap
example does not close model, calibration or package parity.

2026-11-13, initial repair increment (tests pending at ledger update):

- `AnalyticModelFromCurvesAndVols.clone()` preserves the injected factory in both
  source profiles; addCurve/addCurves/parameter clones require regression coverage.
- `Solver` assigns target subtraction, validates target-vector length and reports
  `sqrt(mean_instruments E_path[(value - target)^2])`; the path aggregation is a
  reporting statistic and does not change the existing pathwise optimization.
- `ModelAndSolverRegressionTest` adds six focused tests; all six passed in the
  Java-11 profile as reported by the coordinating implementation run. Both
  profiles passed the selected 35-test pre-change baseline; full-suite results
  remain separate.
- Follow-up lead: `StochasticPathwiseOptimizerFactoryLevenbergMarquardt` stores
  `errorTolerance` and `maxThreads` but apparently does not pass them to the created
  optimizer. Reverify convergence/stopping behavior before advertising calibration
  tolerances or exact quote-risk validity; this shared optimizer issue is not
  repaired by the model/solver increment.

No full parity rows are closed by these focused repairs.

2026-11-13, preliminary benchmark increment:

- `MarketData2RiskBenchmark` in both test trees measures primitive/ordinary-RV PV,
  AAD graph/reverse/full aggregate/per-trade risk, fresh snapshot construction,
  primitive parameter finite differences and cached sparse analytic gradients.
- Four independent fork runs (one/32-swap books, two forks each) passed startup
  value/aggregate-gradient validation. Commands, elapsed/allocation/GC/heap data
  and limitations are in `marketdata2-aad-benchmarks.md` and its raw CSV directory.
- This is explicitly an interim non-JMH harness. Quote recalibration, factorization,
  non-swap/surface workloads, concurrency and retained-memory profiling remain open.

2026-11-13, curve/interpolation implementation increment (baseline table remains frozen):

- Both Java 11 and Java 8 trees now contain `CurveFromProductOfCurves`,
  `DiscountCurveFromProductOfCurves`, `DiscountCurveRenormalized`, `PiecewiseCurve`,
  `ForwardCurveWithFixings`, `IndexCurveFromDiscountCurve`, `SeasonalCurve`,
  `DiscountCurveNelsonSiegelSvensson`, `ForwardCurveNelsonSiegelSvensson`,
  `CurveFactory`, and local-regression `CurveEstimation` / `Partition` counterparts.
  Economic ordinates, index levels, seasonal fixings/adjustments and all six NSS
  parameters are RVs. Dates, times, NSS time scaling and local-regression geometry,
  bandwidth and kernel choice are passive specifications. The local-regression
  dependent observations are active and are fitted independently per path.
- `RationalFunctionInterpolation` now implements all nine interpolation and all
  three extrapolation modes; `CurveInterpolation` exposes cubic and both Akima
  modes in addition to its existing enums. All three curve interpolation entities
  are exercised. Cubic coefficients use a tridiagonal RV right-hand-side solve;
  Akima and harmonic coefficients use RV algebra. Scalar queries remain primitive
  abscissae; the additional `getValue(RandomVariable)` overload supports active,
  pathwise abscissae needed by smile interpolation.
- Explicit control boundaries: interpolation interval/limiter decisions and NSS
  positive-tau regimes use passive masks computed from `getValues()`, retaining
  active economic branch expressions. This declares a local fixed-regime
  derivative, without stochastic AAD density/Dirac contributions. Strict-positive
  tests select the nonpositive branch at equality. Absolute-value derivatives use
  the backend convention (AAD: +1 at zero). Active abscissae select right-interval
  derivatives at interior smooth knots and left-interval derivatives at the last
  knot; piecewise-constant modes return the exact knot ordinate with zero local
  abscissa derivative. Akima with fewer than four points uses a natural spline;
  two-point harmonic interpolation is linear; singleton interpolation is constant.
- Curve parameter replacement always creates a fresh curve/cache, even for equal
  numbers with different AAD identities. Constructor arrays are copied without
  cloning their RV nodes; cloned interpolation curves have their own initialization
  lock. Per-snapshot soft query caches and coefficient graphs are released with
  their owning snapshot. Concurrent immutable snapshot valuations are covered.
- Derived object-based curves retain their component snapshots; named product and
  renormalized curves resolve components through the supplied valuation model.
  Piecewise/fixing intervals are open and use the base curve at either endpoint.
  Historical fixings are passive when supplied as passive RVs, while discount
  dependencies of their cashflows remain active.
- Local regression forms the defined discrete-kernel normal equations and uses a
  passive pivoted LU followed by RV triangular solves. The primitive kernel
  densities/matrix factorization depend only on passive specifications, so the
  RV RHS solve is the explicit, exact linear differentiation boundary. There is
  no inverse, pseudoinverse, averaging of paths, or optimizer-iteration graph.
  Singular normal matrices fail explicitly under Commons Math LU's threshold.
  Partition metadata shares the primitive implementation with defensive arrays.

Intentional corrections demonstrated by independent curve fixtures:

1. Natural cubic boundary conditions: through `(0,0), (1,1), (2,0)`, the value at
   `0.5` is `0.6875`, independently given by `1.5*x - 0.5*x^3`. The primitive
   boundary matrix gives `0.5` and has nonzero left endpoint curvature. The RV
   implementation uses natural endpoints and agrees with Commons Math's natural
   spline reference. Primitive source remains unchanged.
2. Harmonic endpoint monotonicity filtering caps magnitudes above three times the
   adjacent secant. The primitive inequality increases smaller derivatives instead.
   Independent Hermite fixtures test both the uncapped `1.6` endpoint slope and
   a raw `6.5` slope capped to `3`; midpoint values are `0.7` and `0.875`.
3. Supplied `CurveFactory` monthly seasonal adjustments follow the documented
   **annualized** log-rate units, dividing by twelve before exponentiation. A
   February annualized adjustment `0.12` gives factor `exp(0.01)` and derivative
   `factor/12`; the primitive implementation omitted this division.
4. NSS short-maturity loadings use a stable Taylor expansion; `getZeroRate(0)` is
   the analytic limit rather than a cancellation-prone discount-factor quotient.
   Nonpositive tau retains the primitive zero-factor regime, with zero local tau
   derivative at/below the boundary. Parameter arrays are defensive.
5. `IndexCurveFromDiscountCurve.getCloneForParameter` replaces the underlying
   discount parameters while retaining the index RV. Unsupported point additions
   on NSS and product-curve builders produce explicit exceptions rather than an
   ignored addition or a null builder. Null replacement vectors fail explicitly.
6. `CurveInterpolation.getTimes()` supplies a defensive copy of passive knots for
   downstream integration grids, matching the primitive counterpart.
7. Log-value-per-time normalization at time zero requires value one on **every**
   path, correcting the former any-path check.

Verified focused Java-11 test results reported by the coordinating run:

| Test class | Tests passed | Evidence |
| --- | ---: | --- |
| `RationalFunctionInterpolationAADTest` | 8 | Every mode/extrapolation, three entities, primitive or independent natural-spline values, central differences at multiple steps, pathwise branches, exact knot/limiter fixtures, active abscissae, equal-valued leaf replacement, concurrent caches, invalid grids |
| `DerivedCurvesAADTest` | 5 | Six NSS parameter gradients at three bump sizes and primitive values; NSS forward calendar/daycount values; pathwise nonpositive-tau regimes; independent product/renormalization/index partials; historical fixing discount risk; seasonal primitive values and bumps |
| `RegressionAndFactoryAADTest` | 4 | All three kernels, affine reproduction, translation equivariance, independent path fits, multiple-step observation bumps, singular failure, partition ownership, factory rate and seasonal-unit derivatives |

These 17 tests passed within the 46-test focused Java-11 run. The NSS finite-
difference steps are `1e-5`, `1e-6`, `1e-7`; the initially larger `1e-4` step showed
expected third-order-price / second-order-central-difference truncation at 50-year
maturity, so the smaller steps allow a tighter `1e-6` absolute sensitivity tolerance.
The mirrored Java-8 tests require separate profile execution. A subsequent focused
`ModelAndAggregationContractTest` (five tests) was added for date validation,
factory/parameter clones including alias updates, null parameter vectors, aggregate
ordering/dimensions and rejection without backing-array mutation;
its execution status is to be recorded by the coordinating run.

Remaining curve verification gaps (these prevent declaring the entire curve row
family closed): noisy-data local-regression values against an independent general
reference/native primitive implementation; exhaustive CurveFactory fixing-lag
`-2M/-3M/-4M` and estimated-seasonality combinations; explicit derivative fixtures
for every Akima tie and limiter transition; broader builder/serialization and
forward-entity combinations. The primitive regression tests silently bypass native
JBLAS assertions when that library is unavailable; their passing status alone is
not evidence of numerical parity. Existing unrelated primitive behavior is intact.

2026-11-13, caplet surface and cap increment:

- Added `CapletVolatilitiesParametricFourParameterPicewiseConstant` with RV
  instantaneous volatility integration, parameter replacement and pathwise values.
- Added `CapletVolatilitiesParametricDisplacedFourParameterAnalytic`, reusing
  `CapletVolatilitiesParametric` integration and the explicit Black/normal
  quote-conversion boundary. Calibratable displacement is first in the five-entry
  parameter vector; excluding it from calibration does not strip selected risk.
- Corrected the new integrated parametric implementation's nonunit time scaling to
  divide integrated variance by maturity, matching the primitive definition (the
  integration upper bound is maturity times timeScaling).
- Added `CapletVolatilities`, retaining quote-node and curve/strike dependencies
  through log-smile cubic interpolation and the iso-moneyness shift. It uses the
  corrected natural spline already established in the RV interpolation increment.
  Primitive knot values agree; interior values intentionally differ where the
  primitive cubic endpoint assembly violates the natural boundary conditions.
  An independent Apache Commons Math natural spline is the regression reference.
- Added `Cap`: fixed or selected strike, moneyness strike through RV ATM forward,
  price, normal/lognormal flat implied cap volatility, projection from forward or
  discount curves, expired-payment handling, and per-path inversion. The root is
  solved without an AAD iteration tape; the local derivative is
  `(dTarget - dFlatPriceHoldingSigma) / totalCapVega`. Intrinsic/zero-vega or
  unconverged inversions fail explicitly. Cap products do not cache market graphs.
- Added an active-strike `VolatilitySurface.getValue` overload. Its compatibility
  default only accepts passive deterministic strikes; unsupported active/scenario
  strikes throw. The new caplet surfaces implement the overload. Added RV-strike
  conversion in `AbstractVolatilitySurface`; double overloads create passive strike
  constants. `Cap.getStrike()` returns the RV (documented numeric counterpart).
- The file reader now explicitly defaults passive file quotes to lognormal and
  diagnoses malformed data/I/O failures; primitive code formerly left the quote
  convention unset and swallowed parse failures. Log-smile nodes must be positive
  and finite. Node dates/strikes are passive coordinates; query strikes may be active.
- `CapAndSmileAADTest`: six tests passed in an isolated JUnit4 run against compiled
  project classes, with latest source tests compiled into `/tmp/finmath-cap-tests`.
  Tests cover primitive nonunit scaling and discrete-integration values, displaced
  parameter/shift/strike gradients, smile node/forward/query-strike gradients,
  moneyness and fixed-strike cap price/implicit-volatility gradients over three
  finite-difference steps, clone identity, normal/lognormal scenario inversions and
  expired-inversion diagnostics. Both source/test trees are synchronized.
- Remaining coverage includes file-reader regressions, degenerate zero-volatility
  surface conventions beyond the explicit inverse diagnostics, exhaustive cap
  schedule/day-count/stub combinations, selected passive backends other than the
  tested standard RV backend, and full calibrated surface quote-risk integration.
  This increment does not close missing option/swaption data, local Dupire
  volatility, caplet bootstrap, smile/tenor-conversion packages or the overall task.

Scalar-boundary and lifetime review for the cap/smile increment:

| Boundary | Purpose and connected derivative |
|---|---|
| Surface default active-strike overload | Only passive deterministic compatibility arguments are extracted via doubleValue; differentiable or scenario strike inputs are rejected unless the surface overrides the RV-strike method. |
| Smile quote get(path) validation | Checks positive finite log-interpolation domain only; actual interpolation uses the original RV.log() nodes. It never replaces active deterministic inputs with numbers. |
| Cap ATM annuity getMin | Domain guard against nonpositive annuity. The actual ATM numerator/annuity quotient is RV arithmetic. |
| Cap inverse target/observation get(path) | Explicit primitive numerical root-solving boundary. Every scenario is solved independently; there is no getAverage or dispersion-based objective. Nonfinite/intrinsic target, unsupported Black domain, failed bracketing, total vega at most 1e-14 and repricing error above 1e-11 times max(1,abs(price)) produce diagnostics. |
| Cap inverse isDeterministic/size | Determines whether the numerical root/vega buffer is scalar or pathwise; this never decides whether an input is active. Inconsistent non-deterministic lengths are rejected. Selected deterministic dependencies are reattached through the full target and fixed-sigma price graphs. |
| Cap inverse getValues | Removes only the numeric part in zero-valued first-order expressions. The returned sigma is the solved scalar/path value plus `(target-targetValues-flat+flatValues)/vega`; this is an explicit first-order rule, not higher-order AAD. |
| Root and analytic-vega arrays | Local to one inversion; iterations operate on primitive path values and do not build an optimizer tape. The final graph retains the target and fixed-sigma price calculations only. The product has no graph-valued cache. Caller retains/reclaims the returned graph normally. |

The inverse tolerance is in cap price units at unit notional, and the vega floor
is a declared numerical policy, not a claim of validity at a degenerate inverse.
Parameter/quote unit labels and a full calibration diagnostic snapshot remain the
responsibility of the separate risk/calibration API. The new cap inverse does not
implicitly differentiate calibration of the underlying volatility surface.

2026-11-13, model, swap, observation and explicit calibration-example increment:

- `AnalyticModelFromCurvesAndVols.clone()` retains the exact injected RV factory.
  `Solver` assigns target subtraction and reports residual RMS over instruments and
  paths: `sqrt(mean_i(E[(value_i-target_i)^2]))`. This reporting extraction does not
  change the existing pathwise fitting objective. Target vector dimensions are
  validated. `getAccuracy()` is a residual-size diagnostic, not a convergence or
  derivative-validity certificate. The shared pathwise optimizer factory's ignored
  stopping-tolerance/thread settings remain a separately recorded baseline issue.
- `SwapLeg` now supports primitive counterpart period notionals/spreads, effective
  cashflow dates, differing schedule/model reference dates, notional resets and
  exchanges. New RV constructors preserve quote-coupon/notional dependencies;
  primitive contractual amounts are passive `Scalar` values. Dates and accrual
  fractions remain passive. Already fixed rates must be supplied by the projection
  curve as passive known observations; discount dependencies remain live.
- `ForwardCurveInterpolation.getForward(model,fixing,paymentOffset)` now performs
  the primitive counterpart's stub-tenor accrual rescaling, retaining RV operations:
  `((1+F*h)^(H/h)-1)/H`. Its independent derivative is
  `(1+F*h)^(H/h-1)`. Invalid nonpositive offsets fail explicitly.
- The empty notional-reset name is compared by string content; a separately
  allocated empty string now has the documented no-reset meaning.
- `SwapLeg.getSpread()` remains the old deterministic numerical reporting accessor.
  It is not used by valuation. `getSpreadAsRandomVariable()` preserves a shared
  spread identity and refuses to coalesce distinct equal-valued period inputs.
  `getSpreads()`/`getNotionals()` return defensive arrays retaining original nodes.
- `SwapLegDescriptor` is the intentional counterpart of the primitive
  `InterestRateSwapLegProductDescriptor`: economic amounts are RVs and
  `toProduct()` preserves their dependencies, effective date and reset curve.
  Shared schedules are required to be immutable. This descriptor retains the
  calculation graph; it is not a graph-free persistence format.
- `CouponObservation` and `SwapLeg.getCouponObservations` use the same economic
  valuation loop. Observations are ordered by schedule and labelled by projection
  curve, discount curve, reference date, fixing/accrual/payment times, accrual
  fraction and day-count class. In the declared representation
  `V = N * alpha * R * D / D0`, `R` is the all-in rate, `N` the effective reset
  notional, `D` the payment discount factor and `D0` the evaluation discount
  factor. Four partial derivatives are exposed; retained input RV graphs provide
  the observation-to-parameter chain. The rate derivative is per decimal rate.
  These coordinates may be linked: they must not be treated as independent market
  factors or added to parameter/quote risk. **These are coupon observations only;
  notional-exchange cashflows are not included in this observation view.** Complete
  leg/portfolio parameter gradients still include notional exchanges.
- `MarketDataInputs.active` deliberately creates labelled selected leaves, even
  for equal numerical values. `passiveFactory` delegates constant creation to the
  selected differentiable factory's own non-differentiable backend. Passing that
  factory into the model avoids creating an AAD leaf for every model constant.
  Input objects are immutable but calculation-local; their economic identifier and
  unit, not their node ID, belong in persistent reports.
- `MultiCurveSwapAADExampleTest` is both a runnable `main` and an executable
  regression. It calibrates three discount-factor quotes as nonzero targets and
  two projection quotes as fixed coupons in actual zero-PV swaps. A fresh AAD
  graph at the converged solution supplies full `G_p` and signed annuity `G_q`
  to `CalibrationSensitivity.fromAAD`. The pricing graph ends at calibrated
  parameters; quote risk is obtained explicitly using the operator. Optimizer
  iterations and initial guesses do not define economic risk.
- The example reports scalar/AAD values, coupon observations, parameter risk,
  quote risk with units, a separately swept trade/hedge matrix and an aggregate
  sweep. All quote bumps and a direction are independently recalibrated at
  `1e-4`, `1e-5`, `1e-6`. A second example has deliberately nonzero residuals,
  quote-dependent weights and a quote-dependent regularisation prior. Its complete
  stationarity derivatives are explicitly marked `ANALYTIC`, including residual
  curvature, rather than claiming that they came from the first-order AAD graph.

Example verification command (Java 11; select the corresponding Java 8 profile
for the mirrored example):

```sh
mvn -Pjava-11,-java-8 -Dtest=MultiCurveSwapAADExampleTest test
```

For console output from `main`, compile the tests, build a test dependency
classpath, and run
`net.finmath.marketdata2.calibration.MultiCurveSwapAADExampleTest` with
`target/test-classes`, `target/classes` and that dependency classpath. The example
uses JUnit assertions in its main method as executable numerical checks.

2026-11-13, bond and CDS increment:

- `Bond` now covers zero/fixed/floating coupons, optional survival and basis
  factors, recovery, promised-cashflow spread/yield pricing, accrued interest and
  selected RV contractual inputs. Recovery is evaluated algebraically even at
  zero, preserving its local derivative. Missing named curves fail explicitly;
  an omitted survival curve is treated as unit survival (including recovery).
  As in the primitive API, forward values normalize by the discount curve only;
  broader conditional-survival valuation semantics are not silently introduced.
- Bond spread/yield inversion is an explicit deterministic first-order boundary.
  Connected coupon/reference-curve cashflows are evaluated once; a passive
  bisection finds a root in `[-2,2]`; the result attaches
  `ds/dx = -(partial_x PV - partial_x price) / partial_s PV`. It retains price,
  coupon and reference-curve dependencies without recording root iterations.
  Roots outside the bracket, nonfinite/stochastic inputs, price slopes smaller
  than `1e-12` and repricing residuals above `1e-11*max(1,abs(price))` fail
  explicitly. Ordinary bond prices remain pathwise. Higher-order inverse AAD is
  not claimed.
- `BondCurve` supports all four reference/spread discount-factor/zero-rate
  combinations with RV operations and parameter replacement of both embedded
  curves (reference coordinates first, spread coordinates second). It corrects
  the primitive baseline's uninitialized shadow name/reference-date fields and
  passes model context to both components in every mode. It also implements the
  RV discount-curve interface so model registration can find it. A point builder
  is explicitly unsupported for this derived curve; clone component parameters.
- `CDS` supports DISCRETE, JPM and JPM_NOACCFEE, fixed/floating fees, upfront,
  clean/dirty prices, recovery curves, and finer integration on discount and
  survival knots. Discrete pricing matches the primitive reference fixture.
  Continuous pricing integrates under piecewise constant forward interest/hazard
  rates, preserving all RV dependencies and pathwise prices. Small combined-rate
  arguments use the eighth-order local series for the zeroth/first exponential
  moments, avoiding removable `0/0` singularities. Finer integration requires
  component interpolation curves with exposed knots; it diagnoses an unavailable
  grid instead of silently pretending to refine another curve implementation.
- **Intentional CDS corrections:** continuous protection starts at the maximum
  of effective, accrual-start and evaluation times; accrued default premium uses
  elapsed accrual time and its day-count scaling, and does not restart at finer
  knots or multiply by accrual length twice. The primitive baseline used a
  different formula in these cases. Independent constant-rate integral fixtures,
  zero-combined-rate limits and finer-grid invariance are the regression authority.
  An upfront already paid before evaluation is excluded (payment at evaluation
  remains included). Conventional spread now zeros the selected no-upfront
  valuation model with its actual clean/dirty convention, rather than using an
  unrelated discrete approximation for JPM products.
- Recovery payoff uses `1-min(recovery,1)`. For the standard AAD backend its local
  derivative is `-1` below one and zero at/above one, independent of the backend's
  indicator smoothing settings. A two-path boundary test deliberately widens the
  indicator-smoothing window to distinguish this cap rule from a smoothed CHOOSE.
  Conventional-spread division validates a positive finite premium annuity;
  `getMin()` there is a domain diagnostic, not a replacement of active values.

Verification status for these increments:

| Test class | Focused status | Scope |
|---|---|---|
| `ModelAndSolverRegressionTest` | 6 passed | Factory identity, active curve dependencies, actual nonzero-target/pathwise calibration, deterministic residual and instrument/path RMS, target dimensions |
| `SwapLegAADTest` | 10 passed | Independent coupon partials, signed quote coupon annuity, stub primitive parity, notional exchanges, scenario values, repeated trade matrix versus aggregate sweep, historical fixing, effective dates, passive prices, observation chain |
| `MultiCurveSwapAADExampleTest` | 2 passed | Actual recalibration versus implicit quote risk; nonlinear weighted/regularized stationarity example |
| `BondAADTest` | 5 passed | Primitive/independent credit bond prices, coupon/recovery/discount/survival/basis partials, zero-recovery derivative, inverse analytic/FD references and diagnostics, path prices, all bond-curve modes and leaf replacement |
| `CDSAADTest` | 5 passed in the 68-test Java-11 compile/JavaDoc/Checkstyle/test snapshot | Discrete primitive parity; independent JPM/JPM_NOACCFEE integral, fine-grid invariance, zero-rate limit and FD, model-consistent conventional spread, scenarios and recovery tie |
| Additional CDS cap regression | Pending coordinated latest-source rerun | Two active recovery paths at 0.9999 and 1.0001 under a widened indicator-smoothing setting |

The coordinating Java-8 snapshot had passed 62 tests including the five bond tests
before the CDS increment. Final dual-profile results are recorded separately by the
coordinator. These rows do not close all required parity or reporting features:
full observation risk for notional exchanges, exhaustive schedule/day-count/reset
combinations, CDS floating-fee/clean-date-shift/accrual fixtures, bond accrued-date
and floating-rate fixtures, general calibrated bond/CDS quote-risk integration,
full model snapshot lifecycle, and whole-package performance coverage remain to be
validated. No primitive `marketdata` implementation was changed by this increment.

2026-11-13, caplet metadata / smile / tenor-conversion increment (verification pending):

- Added `model.volatility.caplet.CapTenorStructure`, `CapVolMarketData`, both
  `smile` APIs and all three `tenorconversion` APIs in both source profiles.
  Currency, expiries, tenors and schedules remain passive. Cap volatility quotes,
  strike nodes and shifts use RVs. Metadata array getters are defensive;
  `snapshot()` isolates the explicit legacy setter while preserving selected RV
  identities. Lookup by a primitive strike is an explicit deterministic metadata
  selection boundary; scenario-valued strike grids use column indices.
- `LinearSmileInterpolater` supports active/pathwise query strikes and strike
  nodes. It preserves the primitive zero-right-quote missing-data sentinel and
  constant extrapolation. At an exact knot it returns the ordinate and declares
  zero local query-strike derivative. Interval and sentinel masks are passive;
  all economic interpolation arithmetic remains active.
- `TenorConverter` supports both directions for divisible tenors on regular grids,
  with distinct old/new projection curves, selected correlations and displacements.
  Normal forward-diffusion weights are
  `nu[k] = delta[k]*(1+Delta*F_long)/(Delta*(1+delta[k]*F_short[k]))`.
  For **lognormal** quotes the variance aggregation uses effective weights
  `nu[k]*(F_short[k]+shift_short)/(F_long+shift_long)`; strike mapping uses the
  unscaled normal weights. Constructor overloads without shifts select zero shifts.
  Long-to-short conversion explicitly selects equal component volatilities at a
  given strike; unrestricted disaggregation is underdetermined. Initial short
  fixing periods use the first available long interval. This is a volatility
  aggregation/selection model, not an exact replication of every cap price.
- Intentional primitive corrections: old forward curve lookup uses `oldIndex`
  rather than erroneously resolving both curves with `newIndex`; the short grid
  initializes every output row and retains the required short/long accrual ratio;
  shifted-lognormal diffusion scaling is included rather than applying normal-vol
  weights to lognormal quotes. Invalid tenor ratios, incomplete long-tenor horizons,
  nonpositive accrual/shifted-forward factors, nonpositive variance or out-of-range
  correlations produce explicit diagnostics.
- `CorrelationProviderTenorBasis` solves the adjacent-pair linear variance equation
  in RV arithmetic. It retains cap quote, forward, mapped strike and shift
  dependencies through bootstrapping/smiles. Actual schedule fixing times replace
  the primitive expression that added absolute model times twice. Only diagonals
  and observed adjacent 3M pairs are identified: requests for other 3M pairs or
  1M/6M off-diagonals throw rather than returning an uncalibrated zero correlation.
  Diagnostic matrices use null for unidentified/unprepared entries. Fixing queries
  select their nearest represented quarter-year observation, with lower ties.
  Input metadata is snapshotted, and the provider retains at most one model graph;
  changed model identity or registered curve/surface identities invalidate it.
- `CapletTenorAADTest` adds nine focused tests: metadata ownership/identity, linear
  smile primitive parity, independent active query/node partials, pathwise sentinel
  behavior, distinct-curve long aggregation, equal-short-volatility round trips,
  several-step correlation bumps, invalid domains, explicit adjacent-correlation
  derivatives, unidentified-pair failures, same-curve primitive tenor parity,
  pathwise correlation derivatives, active displacement partials and an independent
  compounded-forward diffusion-chain-rule check. Execution results are pending the
  coordinating build after all caplet components are present.

Remaining caplet-tenor integration checks: full market-data bootstrap-to-inferred-
correlation quote bumps with independently rebootstraped 3M/6M markets; nonflat
smile disaggregation fixtures documenting the selected solution; full tenor-change
bootstrap integration and cache invalidation under changed curve identities.
These are verification gaps, not claims of completed package parity.


2026-11-13, option-data, local-volatility and swaption-data increment:

- `OptionData`, `OptionSmileData` and `OptionSurfaceData` retain selected RV quote
  identities; the stored-strike follow-up below also retains selected deterministic
  node strikes. Dates and maturities remain metadata. Array
  and map access is defensive. Price, normal and lognormal conversions use the
  connected option kernel and embedded forward/discount curves. This intentionally
  corrects the primitive surface's zero result for normal-quote conversions.
- `OptionSurfaceDataInterpolated` supplies the constructor and sorted/unsorted
  factory families, both interpolation axes and all nine advertised interpolation
  modes and three extrapolation modes. Query strikes may be active RVs. Conversion
  clones preserve economic dependencies. Natural cubic uses the corrected natural
  endpoint equations described above; primitive cubic interior parity is therefore
  intentionally not asserted. Other metadata and sorting operations are passive.
- `DupireLocalVolatility` implements price Dupire and lognormal Gatheral formulae
  through RV arithmetic, including the spot-dependent finite-difference strike
  increment. Its derivative is the derivative of the declared numerical stencil.
  Formula selection, comparisons and validation are passive control boundaries;
  no quote/curve/asset value is detached in economic arithmetic. Negative-variance
  policies are explicit: throw, absolute value, or floor. The zero/floored local
  volatility derivative is zero; positive floor equality uses the unfloored branch.
  Degenerate/nonfinite denominator values fail explicitly.
- `SwaptionMarketData`, `SwaptionATMMarketDataFromArray` and `SwaptionDataLattice`
  now retain RV quotes and displacement. ATM prices use Black, the actual forward
  swap rate and annuity; the baseline primitive ATM price method was unimplemented.
  Lattice payer/receiver price and normal/lognormal conversions preserve active
  par-strike, quote, curve and displacement dependencies. Fixed strike offsets
  remain integer basis-point metadata. Lattice metadata caches hold primitive
  indices only, are safely published, and return defensive nested arrays. The
  baseline non-comparable Pair TreeMap key is corrected with an explicit comparator.
- The RV static `Swap.getForwardSwapRate` helper now forwards the actual
  payment-minus-fixing tenor at both call sites, matching the primitive helper and
  the repaired forward-curve stub adjustment. This closes a demonstrated lattice
  value mismatch without changing primitive code.

`OptionAndLocalVolatilityAADTest` has eight tests: independent Black and normal
conversion references; all 27 interpolation/extrapolation combinations on affine
fixtures, selected quote/strike derivatives and three finite-difference steps;
unsorted factories and conversion clones; independent Gatheral and natural-spline
price-Dupire references; scenario values, denominator/floor/asset boundary policy;
lattice primitive price parity, convention round trips, active displacement and
quote derivatives, defensive metadata; and ATM price vega/tenor diagnostics. All
eight passed an isolated JUnit run, then the coordinator's latest 94-test snapshot.

These focused checks do not certify every non-affine surface/grid combination,
all financial conventions, stencil-convergence accuracy, or every local-volatility
branch. Surface interpolation retains its input graph for its object lifetime;
request-scoped surfaces must be released after result extraction. Lattice metadata
caches do not retain valuation graphs. Full labelled surface observation reporting,
quote calibration integration and whole-package performance validation remain open.

## Current counterpart mapping and validation status

This table supersedes baseline **presence** statuses without changing the frozen
starting-commit audit. The 74 top-level public types each have a current source
counterpart. **This is an API mapping, not a completion proof**: each row names
focused evidence and its contract or explicit limitation. The final method-level
audit also checked inherited methods, overloads and advertised numerical modes. Numerical contracts and
intentional corrections are detailed in the implementation ledger above.

The current implementation column describes source capabilities. Test-family
counts overlap across rows and must not be summed. Tests are named rather than
repeating superseded counts from incremental runs; the final report records the
coordinated Java 11 and Java 8 results. The final Java 11 run includes the stored-caplet-strike, native-price,
public-overload and FloatArray-backend tests. Finite test coverage does not imply every Cartesian
combination of calendars, constructors and inputs was exercised. Such additional
combinations are coverage opportunities, not automatically missing functionality.
Both source trees are synchronized; profile results remain separate.

| Primitive public type | Current RV counterpart | Focused evidence | Contract, intentional mapping, and verified boundary |
|---|---|---|---|
| `calibration/CalibratedCurves` | `calibration/CalibratedCurves` — implemented | ActiveContractInputsTest; MultiCurveSwapAADExampleTest | RV specification quotes, shift helpers and specification accessors are implemented. Quote mapping uses the explicit converged-equation operator; a generic automatic model/operator snapshot is optional integration convenience. |
| `calibration/ParameterAggregation` | `calibration/ParameterAggregation` — implemented | ModelAndAggregationContractTest | Ordered splitting, null/empty vectors, replacement identity and rejected-setter ownership covered; arbitrary source Set ordering remains caller-defined. |
| `calibration/ParameterObject` | `calibration/ParameterObject` — implemented | ModelAndAggregationContractTest | Ordered splitting, null/empty vectors, replacement identity and rejected-setter ownership covered; arbitrary source Set ordering remains caller-defined. |
| `calibration/ParameterTransformation` | `calibration/ParameterTransformation` — implemented | CalibrationSensitivityTest | Solver-coordinate chain rules covered on analytic transform; arbitrary user transforms require a matching residual/objective derivative provider. |
| `calibration/Solver` | `calibration/Solver` — implemented | ModelAndSolverRegressionTest; CalibrationSensitivityTest | Nonzero targets, residual RMS and pathwise fits are supported. Weighted/regularized risk uses the separate exact objective provider; optimizer-iteration gradients are not advertised as calibrated quote risk. |
| `model/AnalyticModel` | `model/AnalyticModel` — implemented | ModelAndSolverRegressionTest; ModelAndAggregationContractTest | Factory/date/alias/clone contracts are implemented. Custom mutable components must respect the documented snapshot contract. |
| `model/AnalyticModelFromCurvesAndVols` | `model/AnalyticModelFromCurvesAndVols` — implemented | ModelAndSolverRegressionTest; ModelAndAggregationContractTest | Factory/date/alias/clone contracts are implemented. Custom mutable components must respect the documented snapshot contract. |
| `model/bond/Bond` | `model/bond/Bond` — implemented | BondAADTest | Product, credit, scenarios and implicit yield/spread sensitivity are implemented. Dates and settlement schedules are passive specifications. |
| `model/bond/BondCurve` | `model/bond/BondCurve` — implemented | BondAADTest | All four bond-curve representations and ordered parameter clones are implemented. Base name/date/single-time methods are inherited. |
| `model/cds/CDS` | `model/cds/CDS` — implemented | CDSAADTest | All three valuation modes, continuous limits, fine-grid integration, upfront fees and spread risk are implemented. Recovery cap/branch conventions are explicit. |
| `model/curves/AbstractCurve` | `model/curves/AbstractCurve` — implemented | DerivedCurvesAADTest; MultiCurveSwapAADExampleTest | RV base contract and inherited clone/value methods are implemented; dates and metadata remain passive. |
| `model/curves/AbstractForwardCurve` | `model/curves/AbstractForwardCurve` — implemented | DerivedCurvesAADTest; CurveApiParityAADTest | Calendar/payment-offset conventions and public payment-roll getter are implemented; calendar coordinates remain passive. |
| `model/curves/Curve` | `model/curves/Curve` — implemented | RationalFunctionInterpolationAADTest; concrete curve tests | Serializable marker restored; scalar curve roundtrip preserves name/date/value after cache population. Active graph serialization is not a durable risk-identifier format. |
| `model/curves/CurveBuilder` | `model/curves/CurveBuilder` — implemented | RationalFunctionInterpolationAADTest; DerivedCurvesAADTest | Builders retain selected RV leaf identity. Built snapshots own their copied point arrays and caches. |
| `model/curves/CurveFactory` | `model/curves/CurveFactory` — implemented | RegressionAndFactoryAADTest | RV CPI/rate/seasonal inputs, fixing lags and seasonal-estimation branches are implemented. Annualized seasonal factors are converted to monthly factors, correcting the primitive unit error. |
| `model/curves/CurveFromProductOfCurves` | `model/curves/CurveFromProductOfCurves` — implemented | DerivedCurvesAADTest | Object-bound product curve retains component dependencies; name-based variants resolve registered model curves as documented. |
| `model/curves/CurveInterpolation` | `model/curves/CurveInterpolation` — implemented | RationalFunctionInterpolationAADTest; RandomVariableGridInterpolationAADTest | All9 interpolation modes,3 extrapolations,3 entities and public Point/getPoints/getTimes are implemented. Numeric equality never substitutes old active leaves; branch/knot conventions, identity, concurrency and serialization have focused fixtures. |
| `model/curves/DiscountCurve` | `model/curves/DiscountCurveInterface` — implemented | SwapLegAADTest; DerivedCurvesAADTest | Intentionally mapped to DiscountCurveInterface/ForwardCurveInterface; exercised through implementations rather than standalone interface tests. |
| `model/curves/DiscountCurveFromForwardCurve` | `model/curves/DiscountCurveFromForwardCurve` — implemented | SwapLegAADTest; MultiCurveSwapAADExampleTest | Linked forward-to-discount conversion retains RV dependencies and existing payment-offset/daycount conventions. |
| `model/curves/DiscountCurveFromProductOfCurves` | `model/curves/DiscountCurveFromProductOfCurves` — implemented | DerivedCurvesAADTest | Direct and model-name component products retain dependencies; parameter ownership follows the documented component representation. |
| `model/curves/DiscountCurveInterpolation` | `model/curves/DiscountCurveInterpolation` — implemented | ModelAndSolverRegressionTest; ActiveContractInputsTest; CurveApiParityAADTest | Discount-factor, continuous/annualized zero-rate and forward-rate factories are present, including the deprecated no-reference-date flags/modes overload. Rate inputs remain selected RVs through factory transforms. |
| `model/curves/DiscountCurveNelsonSiegelSvensson` | `model/curves/DiscountCurveNelsonSiegelSvensson` — implemented | DerivedCurvesAADTest | All6 economic parameters retain gradients; zero-time limits and nonpositive decay regimes are explicit. timeScaling is a passive model convention. |
| `model/curves/DiscountCurveRenormalized` | `model/curves/DiscountCurveRenormalized` — implemented | DerivedCurvesAADTest | Spot-normalized discount ratios retain underlying dependencies; builder/setParameter unsupported behavior matches the derived primitive contract. |
| `model/curves/ForwardCurve` | `model/curves/ForwardCurveInterface` — implemented | SwapLegAADTest; DerivedCurvesAADTest | Intentionally mapped to DiscountCurveInterface/ForwardCurveInterface; exercised through implementations rather than standalone interface tests. |
| `model/curves/ForwardCurveFromDiscountCurve` | `model/curves/ForwardCurveFromDiscountCurve` — implemented | SwapLegAADTest; CurveApiParityAADTest | Both scalar daycount scaling and the actual-calendar DayCountConvention constructor are implemented. Independent analytic/pathwise fixtures cover ACT360,30E360,ACTACT, explicit offsets and calendar tenors. |
| `model/curves/ForwardCurveInterpolation` | `model/curves/ForwardCurveInterpolation` — implemented | SwapLegAADTest; DerivedCurvesAADTest | All four forward interpolation entities are implemented in RV arithmetic. Explicit payment-offset conversion preserves the continuous-accrual transformation and selected dependencies. |
| `model/curves/ForwardCurveNelsonSiegelSvensson` | `model/curves/ForwardCurveNelsonSiegelSvensson` — implemented | DerivedCurvesAADTest | All6 parameters, calendar conventions, period offsets and explicit payment offsets are implemented. timeScaling remains passive. |
| `model/curves/ForwardCurveWithFixings` | `model/curves/ForwardCurveWithFixings` — implemented | DerivedCurvesAADTest; SwapLegAADTest | Open-interval fixing replacement and clone paths are implemented. Fixed coupons retain remaining discount risk. |
| `model/curves/IndexCurveFromDiscountCurve` | `model/curves/IndexCurveFromDiscountCurve` — implemented | DerivedCurvesAADTest | Selected index base and discount-curve parameters remain connected through the reciprocal discount transformation. |
| `model/curves/PiecewiseCurve` | `model/curves/PiecewiseCurve` — implemented | DerivedCurvesAADTest; SwapLegAADTest | Base/fixed-interval branch selection, builders and parameter clones are implemented; interval endpoints follow the documented open-interval rule. |
| `model/curves/SeasonalCurve` | `model/curves/SeasonalCurve` — implemented | DerivedCurvesAADTest; RegressionAndFactoryAADTest | Direct monthly factors, RV fixing-history estimation and builder paths are implemented; calendar and averaging-window geometry are passive. |
| `model/curves/locallinearregression/CurveEstimation` | `model/curves/locallinearregression/CurveEstimation` — implemented | RegressionAndFactoryAADTest | All3 kernels and exact active-RHS linear solves are implemented, with explicit singular-system failure. Independent abscissae, bandwidth and partition geometry are passive model specifications. |
| `model/curves/locallinearregression/Partition` | `model/curves/locallinearregression/Partition` — implemented | RegressionAndFactoryAADTest | Shares inherited primitive geometry/accessors with defensive input/output arrays. Geometry and relative reference-point weight are passive specifications. |
| `model/volatilities/AbstractVolatilitySurface` | `model/volatilities/AbstractVolatilitySurface` — implemented | OptionQuoteConversionTest; CapAndSmileAADTest | All quote conversions use connected first-order rules. The default active/scenario-strike method explicitly requires a corresponding implementation; built-in economic surfaces supply it. |
| `model/volatilities/AbstractVolatilitySurfaceParametric` | `model/volatilities/AbstractVolatilitySurfaceParametric` — implemented | ParametricVolatilityAADTest; ParametricSurfaceCalibrationTest | Embedded parameter fitting remains RV-valued; converged equation/objective differentiation uses the explicit sensitivity provider. A generic automatic calibrated-snapshot wrapper is optional integration convenience. |
| `model/volatilities/CapletVolatilities` | `model/volatilities/CapletVolatilities` — implemented | CapAndSmileAADTest; CapletStoredStrikeAADTest | Selected stored/query strikes, quotes and conversion dependencies are implemented. Double strike grids retain the passive fast path; RV stored grids use deterministic sorting keys and retain active spline geometry. Scenario stored-node keys fail explicitly. |
| `model/volatilities/CapletVolatilitiesParametric` | `model/volatilities/CapletVolatilitiesParametric` — implemented | ParametricVolatilityAADTest; CapAndSmileAADTest; CurveApiParityAADTest; ParametricNativePriceAADTest | All constructor forms, time scales and native quote conventions including PRICE are supported. Integrated shape and quote inversion retain all4 coefficients; c=0 uses the analytic limit. An identically zero integrated norm selects a finite zero subgradient per path. |
| `model/volatilities/CapletVolatilitiesParametricDisplacedFourParameterAnalytic` | `model/volatilities/CapletVolatilitiesParametricDisplacedFourParameterAnalytic` — implemented | ParametricVolatilityAADTest; CapAndSmileAADTest | Displacement, calibration-selection flag, all4 shape parameters and active strikes are supported with connected shifted price conversion. |
| `model/volatilities/CapletVolatilitiesParametricFourParameterPicewiseConstant` | `model/volatilities/CapletVolatilitiesParametricFourParameterPicewiseConstant` — implemented | ParametricVolatilityAADTest; CapAndSmileAADTest | Discrete integrated variance, all4 parameters, zero-decay regime and pathwise values are supported; zero integrated norms select the documented zero subgradient. Time-grid coordinates are passive. |
| `model/volatilities/ConstantLocalVolatility` | `model/volatilities/ConstantLocalVolatility` — implemented | OptionAndLocalVolatilityAADTest | Selected constant local volatility retains its dependency; asset independence is explicit. |
| `model/volatilities/DupireLocalVolatility` | `model/volatilities/DupireLocalVolatility` — implemented | OptionAndLocalVolatilityAADTest | Automatic, Gatheral and price formulas plus all variance policies are implemented. Surface derivative stencils are explicitly numerical approximations and retain market-input derivatives through the stencil. |
| `model/volatilities/LocalVolatility` | `model/volatilities/LocalVolatility` — implemented | OptionAndLocalVolatilityAADTest | Built-in RV implementations supply active-asset dispatch. The interface default diagnoses an absent custom RV asset rule. |
| `model/volatilities/OptionData` | `model/volatilities/OptionData` — implemented | OptionAndLocalVolatilityAADTest; StoredOptionStrikeAADTest | Selected quote and deterministic stored-strike identities are retained; primitive strike getter is an explicit snapshot lookup key. Scenario-valued stored strikes are explicitly unsupported by keyed containers. |
| `model/volatilities/OptionSmileData` | `model/volatilities/OptionSmileData` — implemented | OptionAndLocalVolatilityAADTest; StoredOptionStrikeAADTest | RV quote/stored-strike inputs, defensive ownership and connected quote conversions are implemented. Duplicate strike keys fail explicitly; scenario-valued moving-node keys have no single snapshot lookup key and are explicitly unsupported. |
| `model/volatilities/OptionSurfaceData` | `model/volatilities/OptionSurfaceData` — implemented | OptionAndLocalVolatilityAADTest; StoredOptionStrikeAADTest | RV quote/stored-strike inputs, defensive ownership and connected quote conversions are implemented. Duplicate strike keys fail explicitly; scenario-valued moving-node keys have no single snapshot lookup key and are explicitly unsupported. |
| `model/volatilities/OptionSurfaceDataInterpolated` | `model/volatilities/OptionSurfaceDataInterpolated` — implemented | OptionAndLocalVolatilityAADTest; StoredOptionStrikeAADTest | All interpolation/extrapolation modes and selected query/node strikes are supported through the RV-grid kernel. Smooth node motion, sorted/unsorted factories and conversion-clone identity are tested. Scenario stored-node keys are explicitly unsupported; pathwise quotes and query strikes are supported. |
| `model/volatilities/PiecewiseConstantVolatility` | `model/volatilities/PiecewiseConstantVolatility` — implemented | OptionAndLocalVolatilityAADTest | Selected time-bucket values and active-asset independence are implemented with explicit endpoint selection and defensive arrays. |
| `model/volatilities/SwaptionATMMarketDataFromArray` | `model/volatilities/SwaptionATMMarketDataFromArray` — implemented | OptionAndLocalVolatilityAADTest | RV ATM quotes and price/convention transformations retain selected values; maturity/tenor matrix axes are passive metadata. |
| `model/volatilities/SwaptionDataLattice` | `model/volatilities/SwaptionDataLattice` — implemented | OptionAndLocalVolatilityAADTest | Quote/displacement conversion, append and schedule metadata APIs are present. Integer bp moneyness remains an explicit passive quote-grid coordinate. |
| `model/volatilities/SwaptionMarketData` | `model/volatilities/SwaptionMarketData` — implemented | OptionAndLocalVolatilityAADTest | RV ATM quote interface is implemented; metadata/time-discretization contracts remain passive. |
| `model/volatilities/VolatilitySurface` | `model/volatilities/VolatilitySurface` — implemented | OptionQuoteConversionTest; CapAndSmileAADTest | Active strike overloads and all quote-convention modes are available. Unsupported custom active dispatch fails explicitly rather than extracting and wrapping a scalar. |
| `model/volatility/caplet/CapShiftedVol` | `model/volatility/caplet/CapShiftedVol` — implemented | CapletBootstrapAADTest | Selected shifted strike/volatility/curve pricing and implicit flat-vol inversion are implemented with consistent shifted units. |
| `model/volatility/caplet/CapTenorStructure` | `model/volatility/caplet/CapTenorStructure` — implemented | CapletTenorAADTest | EUR/USD enum metadata counterpart; labels and counts remain passive. |
| `model/volatility/caplet/CapVolMarketData` | `model/volatility/caplet/CapVolMarketData` — implemented | CapletTenorAADTest | Selected RV strikes/shift/quotes, defensive arrays and independent metadata snapshots are implemented. Deterministic strike lookup is an explicit key boundary; integer columns support scenario data. |
| `model/volatility/caplet/CapletVolBootstrapping` | `model/volatility/caplet/CapletVolBootstrapping` — implemented | CapletBootstrapAADTest; CapletCorrelationIntegrationTest | Coupled shifted-price bootstrap, exact implicit block derivatives, diagnostics and both tenor-change directions are implemented. Integrated chain, both tenor directions and identity-cache fixtures passed the final Java 11 focused run. |
| `model/volatility/caplet/CapletVolatilitySurface` | `model/volatility/caplet/CapletVolatilitySurface` — implemented | CapletBootstrapAADTest | Selected RV matrix/strike-grid evaluation and quote conversion are implemented. Base surface metadata/conversion overloads are inherited; nearest-maturity and smile conventions are explicit. |
| `model/volatility/caplet/smile/LinearSmileInterpolater` | `model/volatility/caplet/smile/LinearSmileInterpolater` — implemented | CapletTenorAADTest | RV node/query weights, constant extrapolation, exact-knot and zero-right-quote sentinel conventions are implemented and tested pathwise. |
| `model/volatility/caplet/smile/SmileInterpolationExtrapolationMethod` | `model/volatility/caplet/smile/SmileInterpolationExtrapolationMethod` — implemented | CapletTenorAADTest | Selected query method and passive double convenience overload are implemented; custom methods must retain their own selected economic inputs. |
| `model/volatility/caplet/tenorconversion/CorrelationProvider` | `model/volatility/caplet/tenorconversion/CorrelationProvider` — implemented | CapletTenorAADTest | RV correlation lookup supports selected/pathwise factors; valid covariance/PSD model specification remains caller responsibility; converter rejects invalid computed variance/correlation domain. |
| `model/volatility/caplet/tenorconversion/CorrelationProviderTenorBasis` | `model/volatility/caplet/tenorconversion/CorrelationProviderTenorBasis` — implemented | CapletTenorAADTest; CapletCorrelationIntegrationTest | Adjacent3M inference is implemented through full cap bootstraps with model/curve identity cache invalidation. Unidentified1M/6M and nonadjacent3M requests replace primitive TODO zero stubs with explicit failure; no correlation model is invented. |
| `model/volatility/caplet/tenorconversion/TenorConverter` | `model/volatility/caplet/tenorconversion/TenorConverter` — implemented | CapletTenorAADTest; CapletBootstrapAADTest | Both directions on divisible regular grids preserve shifted-lognormal diffusion units and distinct index curves. Disaggregation declares equal-short-vol solution selection; unsupported unidentified correlations require an explicit provider. |
| `products/AbstractAnalyticProduct` | `products/AbstractAnalyticProduct` — implemented | Product-family regression suites | RV product/model bridge is implemented; concrete economic calculations preserve selected inputs. |
| `products/AnalyticProduct` | `products/AnalyticProduct` — implemented | Product-family regression suites | RV valuation interface is implemented; passive contractual dates/schedules use shared infrastructure. |
| `products/Cap` | `products/Cap` — implemented | CapAndSmileAADTest | Price, moneyness and implicit flat-volatility inversion retain strike/curve/surface inputs, with explicit expired/inversion-domain diagnostics. |
| `products/Cashflow` | `products/Cashflow` — implemented | ActiveContractInputsTest | Selected contractual amount, expiry and evaluation-time discount normalization are implemented. |
| `products/Deposit` | `products/Deposit` — implemented | ActiveContractInputsTest | Selected contractual/calibration rate and curve dependence are implemented under the existing schedule and settlement conventions. |
| `products/Forward` | `products/Forward` — implemented | ActiveContractInputsTest | Selected contractual spread and forward/discount dependence are implemented under existing payment-offset conventions. |
| `products/ForwardRateAgreement` | `products/ForwardRateAgreement` — implemented | ActiveContractInputsTest | Selected spread and rate/discount dependence are implemented, including settlement normalization. |
| `products/MarketForwardRateAgreement` | `products/MarketForwardRateAgreement` — implemented | ActiveContractInputsTest | Selected spread and market-settlement denominator retain RV arithmetic; contractual difference is discounted using the underlying rate, correcting the old RV spread-dependent denominator. |
| `products/Performance` | `products/Performance` — implemented | ActiveContractInputsTest | RV numerator/denominator ratio retains dependency algebra; denominator domain behavior follows the RV arithmetic contract. |
| `products/Portfolio` | `products/Portfolio` — implemented | SwapLegAADTest; MultiCurveSwapAADExampleTest; ActiveContractInputsTest | Aggregate versus per-trade/hedge Jacobians and portfolio combinations are supported. Position weights are passive contractual quantities; separate sweeps are used for per-output gradients. |
| `products/Swap` | `products/Swap` — implemented | SwapLegAADTest; MultiCurveSwapAADExampleTest; ActiveContractInputsTest | Constructor forms, selected RV coupons, notionals/reset behavior and descriptor mapping are implemented. RV descriptor preserves selected contract inputs; observation/parameter/quote layers are distinct. |
| `products/SwapAnnuity` | `products/SwapAnnuity` — implemented | SwapLegAADTest; MultiCurveSwapAADExampleTest | RV discounted annuity and related swap-rate APIs preserve curve dependencies under passive schedule conventions. |
| `products/SwapLeg` | `products/SwapLeg` — implemented | SwapLegAADTest; MultiCurveSwapAADExampleTest | Selected coupons/spreads/notionals, reset paths, historical fixings and labelled coupon observations are implemented; remaining discount risk survives fixed coupons. |

2026-11-13, shifted caplet surfaces and coupled cap bootstrap increment:

| Primitive public API | RV counterpart and intentional mapping |
|---|---|
| `CapShiftedVol` | Same product role and double convenience constructor; RV strike and displacement constructors added. `getValueAsPrice` returns RV. Inherited flat-volatility inversion is overridden to use the shifted pricing equation consistently. `getShift` exposes the selected RV. |
| `CapletVolatilitySurface` | Matrix `RV[][]`, flat quote `RV`, selected strike grid `RV[]`; passive `double[]` grid and flat-double conveniences. Name/date/curve getters and quote-conversion functions are inherited from the RV abstract surface. Both query-strike overloads preserve selected dependencies; the no-model overload now honors requested quote conversion. |
| `CapletVolBootstrapping` | Both constructor forms retained with RV market metadata and model. `getCapletVolMatrix` and `calculateCapVolsFromCapletVols` use `RV[][]`; curve/model getters use RV interfaces. Fixing times remain passive, defensive `double[]`, available after construction. Added `getResult`, immutable `BootstrapResult` and `BlockDiagnostics` for successful-solve diagnostics. |

Numerical definitions and corrections:

- Caplet matrix smiles select the nearest passive maturity, selecting the earlier
  row on a tie; off-node maturities adjust query strike by the change in the
  **forward observation**, not an arbitrary curve interpolation entity. Linear
  smile interpolation/extrapolation uses the separately documented RV smile
  conventions. Strike grids and query strikes may be active. Arrays are copied
  and query graphs are not cached.
- The shifted cap adds the same selected displacement to forward and strike in
  Black/Bachelier pricing. The initial fixed period follows the existing cap-market
  convention: exclude fixings earlier than half the fixing-to-payment interval.
  A zero volatility now prices intrinsic value rather than dropping the caplet.
  An independent intrinsic fixture covers this primitive-baseline correction.
  Ordinary and shifted flat implied volatilities are distinct coordinates.
- The bootstrap groups unknown caplet volatilities by quote expiry, constant
  between quoted expiries at each strike. **All strike coordinates in each new
  expiry block are fitted simultaneously.** Nearest-maturity iso-moneyness
  adjustments couple smile columns. The primitive algorithm temporarily copied
  the current column into its neighbor and subsequently overwrote that neighbor;
  this could change prices of previously fitted strike quotes. The new block
  equation uses the final smile matrix directly, and a nonflat projection fixture
  checks all quote round trips together.
- Root and inverse directions use the same spot-start rule (two TARGET business
  days), fixing lag, expiry, day count and holiday adjustment. The primitive
  inverse used a different schedule start. Tenor changes operate on a private
  metadata snapshot: bootstrap the earlier tenor, apply the selected-correlation
  conversion, then invert with **target-tenor** schedules. The original primitive
  path reused an old-tenor inverse and overwrote the caller's quote matrix.
  `calculateCapVolsFromCapletVols` returns target-tenor quotes for every expiry;
  it does not claim to return the original mixed-tenor quote representation.
- Cap quote, caplet quote and selected strike/shift units are explicit in the
  economic definition: Black volatilities are decimal lognormal volatilities;
  strikes, forwards and shifts are decimal rates. Derivatives returned by the
  graph are per such unit. A one-percent-volatility-point change is `0.01`; a
  one-basis-point rate change is `0.0001`.

Implicit derivative and diagnostic boundary:

1. At each expiry, RV affine smile coefficients are computed with all current
   unknown nodes at a positive unit reference. Positive basis perturbations avoid
   treating the smile's zero-quote sentinel as a differentiable zero-vol node.
   These coefficient graphs retain strike-grid, query-strike and forward-adjustment
   dependencies; previously calibrated blocks remain RV inputs.
2. Each scenario solves the square **cap price equations** in `u=log(sigma)`.
   Iterations use extracted scalar prices/coefficients and analytic vega
   Jacobians. No active optimiser iteration is retained. Initial quotes select
   numerical starting points; their economic dependence enters through target
   cap prices, not through the starting-point values.
3. At convergence, the actual `G_u` is factored. For each output coordinate, a
   transposed linear solve supplies the local implicit rule applied to the
   connected residual graph. There is no explicit inverse or pseudoinverse and
   no Gauss-Newton derivative approximation. The resulting `exp(u)` output
   retains quote, curve, displacement, strike and previous-block dependencies.
   This is a first-order boundary; higher-order calibration AAD is not claimed.
4. Nonpositive seeds, invalid shifted-Black domains, nonfinite Jacobians,
   unqualified convergence and singular/ill-conditioned systems fail explicitly.
   Accepted component price residuals are at most
   `1e-11*max(1,abs(targetPrice))`; spectral condition number must not exceed
   `1e10`; Jacobian matrix norm below `1e-14` is rejected. These are declared
   unit-notional price/log-volatility numerical policies. Strictly positive
   log-volatility coordinates have no active-set multiplier system; the
   zero-volatility/intrinsic boundary is not reported as a valid inverse.
5. `getResult()` computes one immutable result. Its ordered diagnostics identify
   expiry blocks and report Euclidean price residual norms and spectral
   condition numbers per independently fitted path, successful convergence,
   exact-local-derivative status and `ANALYTIC_IMPLICIT` provenance. The old
   `getCapletVolMatrix()` delegates to a new computation. Callers should retain
   one result if they need both values and diagnostics; there is no hidden
   long-lived result/graph cache. Numeric diagnostic arrays are defensive and
   graph-free. Result RV matrices retain the current calculation graph and must
   be released after reporting.

| Extraction/control boundary | Reason and preserved dependence |
|---|---|
| `Coupon.get(path)` inside root calculations | Independent scenario fitting of extracted values. The original RV observations, affine coefficients and targets remain in the final residual graph. No expectation averaging is used. |
| `isDeterministic()` and scenario sizes | Shape/broadcast validation only; deterministic AAD leaves remain active. |
| Primitive Black/Bachelier price and vega in iterations | Analytic equation Jacobian in log-volatility coordinates. Connected pricing residuals use `OptionQuoteConversion`'s explicit first-order kernel. |
| `residual-residual.getValues()` | Zero-valued first-order connection at the converged solution, multiplied by solved passive adjoint coefficients. It is deliberately an implicit differentiation boundary. |
| Nearest maturity, strike intervals and sentinels | Declared passive local-regime choices. At knots/sentinel transitions, the smile's documented local convention applies; the bootstrap does not claim a smooth global derivative across regime changes. |

`CapletBootstrapAADTest` initially had **six passing tests in the coordinated
94-test focused run**: surface smile/price conversion gradients, shifted cap and
inverse/intrinsic behavior, all-strike quote round trips with nonflat forwards,
full rebootstrap checks for both cap quotes and selected forward/strike/shift
inputs at `1e-4`, `1e-5`, `1e-6`, independent scenario fits, snapshot ownership and
zero-volatility diagnostics. Two additional tests are awaiting the latest-source
coordinated rerun: per-block diagnostics and equal-valued replacement-leaf graph
isolation; and a real 3M-to-6M tenor-switch bootstrap with an independently derived
shifted-lognormal variance, old-quote/correlation gradients and shift bumps.
The latter uses one old-tenor 12-month quote, a 24-month target-tenor quote,
constant matched 3M/6M forwards, displacement `0.02` and correlation `0.5`.

Remaining verification regimes are explicit despite class coverage: multiple
pre-change quote expiries and downward-tenor switch composition; nonflat/active
smile grids in the tenor-switch path; concurrent bootstrap calls; nonstandard RV
backends; near-rank-deficient multi-strike systems; broad expiry/fixing/day-count
combinations; and block/strike/path-count performance scaling. Minimal fixtures
for these extensions should derive from `CapletBootstrapAADTest`'s
`switchedFirstVol` and `lastVol` helpers, changing one regime at a time and comparing
full rebootstrap derivatives. A zero quote already supplies a concrete rejected
boundary fixture: a fresh bootstrap of that snapshot throws instead of emitting
an unqualified exact gradient. The pricing and sensitivity corrections above are
confined to `marketdata2`; the primitive implementations remain unchanged.


2026-11-13, stored option strike dependency follow-up:

- `OptionData` accepts `RandomVariable strike` and exposes
  `getStrikeAsRandomVariable()`. The existing `getStrike()` returns the numerical
  snapshot key only. `OptionSmileData` and rectangular `OptionSurfaceData` accept
  RV strike arrays. The smile RV getter returns a defensive array retaining input
  identities. An active deterministic RV is never replaced by its key in economic
  calculations. Duplicate snapshot keys fail instead of overwriting a node.
- Plain quote-container conversion uses the stored RV strike, so selecting a node
  strike gives the Black/Bachelier strike partial even when lookup uses its numeric
  key. Interpolated queries distinguish moving stored nodes from moving query
  strikes: both can be selected, with different economic derivatives. Sorted and
  unsorted factories, smile normalization and convention clones preserve stored
  node identities. `getNodeStrikesAsRandomVariables()` exposes those inputs.
- Strike interpolation now uses the RV-abscissa kernel, including RV spacings,
  spline coefficients and local offsets. All advertised modes remain available.
  The local convention holds node ordering and interpolation regime fixed; invalid
  ordering is diagnosed. Conversion clones convert each quote at its selected
  stored strike and preserve that same strike in the cloned geometry.

`StoredOptionStrikeAADTest` adds three independently checked tests: analytic Black
stored-strike partial and three finite-difference steps; non-affine node-motion
gradients for all six smooth modes and three extrapolation settings; unsorted
factory and convention-clone identity, conversion at a moving node, inverse
roundtrip, equal-valued replacement leaves, and scenario-key diagnostics. Those
three tests and the eight existing option/local-volatility tests passed together
in an isolated JUnit run. Piecewise moving-knot conventions and pathwise geometry
are additionally tested at the interpolation-kernel level by its owner.

The stored-node container deliberately requires a finite deterministic snapshot
key, although quote values and interpolation queries can remain scenario-valued.
For example, constructing `OptionData` with strike
`new RandomVariableFromDoubleArray(0, new double[] {99,101})` throws an explicit
`IllegalArgumentException`. This is a visible unsupported domain, not an averaged
strike. Supporting it would require a separate stable node identifier and per-path
lookup/ordering contract; the lower-level RV-grid interpolator already supports
pathwise node geometry. The minimum deterministic selected-input requirement is
implemented; broad invalid-input combinations and all shape/limiter transition
fixtures remain validation gaps.


2026-11-13, final interpolation/curve API audit increment:

- Added the `RandomVariable[]` knot-coordinate interpolation constructor while
  retaining the existing double-knot fast path. Every coefficient width,
  natural-spline triangular solve, Akima/harmonic weight and evaluation offset
  retains selected coordinate dependencies. Interval selection and limiter
  decisions are passive local-regime controls, with strict per-path knot ordering.
  Duplicate/crossing knots and incompatible scenario shapes fail explicitly.
  `RandomVariableGridInterpolationAADTest` covers all nine modes and three
  extrapolations against the passive-geometry reference, three knot-bump sizes,
  independent linear partials, translation symmetry, pathwise geometry and
  degenerate limiter branches. Passive identities use priority-zero `Scalar` to
  preserve selected FloatArray/DoubleArray backends; deterministic/pathwise
  FloatArray fixtures also verify that passive valuation creates no AAD graph.
  `StoredOptionStrikeAADTest` independently exercises
  the option-container integration.
- Restored the actual-calendar `ForwardCurveFromDiscountCurve` constructor and
  accrual calculation, the public payment-roll getter, the no-reference-date
  zero-rate factory with parameter flags/modes, and both parametric caplet
  convenience constructors. `CurveApiParityAADTest` checks independent forward
  partials and primitive values for ACT/360, 30E/360 and ACT/ACT through leap-year
  and stub dates, plus selected zero-rate and shape-parameter dependencies.
- Added selected stored strike nodes to `CapletVolatilities`, preserving original
  RV identity when sorting by deterministic snapshot keys. Its double-grid
  constructor continues to use the passive-geometry kernel. The selected-node
  test compares price gradients with independent natural-spline interpolation
  and Black prices, and verifies that a query moving with its stored node cancels
  interpolation geometry risk while retaining direct contractual strike risk.
- Restored native `PRICE` in the integrated parametric caplet surface's advertised
  quoting conventions. The shape's RMS output is interpreted in the declared
  native quote units, as in the primitive API. `ParametricNativePriceAADTest`
  uses independent Simpson integration and Black/Bachelier inversions to check
  all four parameter derivatives; invalid inverse-option domains are diagnosed.
- `Curve` again carries the primitive `Serializable` marker. The curve test
  roundtrip checks passive values and metadata after populating interpolation
  caches; durable economic risk identifiers never rely on serialized AAD node IDs.

The final method-name/arity scan and source review found no remaining missing
numerical public method in the mapped classes after these fixes and the root
agent's swap/calibration-specification additions. Apparent omissions on
`BondCurve`, `Partition` and `CapletVolatilitySurface` are inherited methods;
`Portfolio.applyAsDouble` is an anonymous implementation detail. Detailed
`toString` formatting on bond/CDS/cap objects is intentionally not an economic
counterpart contract. This scan is a review aid, not a substitute for independent
value/gradient tests.

A generic automatically packaged model-plus-calibration-sensitivity snapshot is
an optional integration convenience. The implemented API instead exposes the
converged-equation/objective provider and forward/adjoint operator explicitly;
callers must reconstruct the actual calibrated equations/objective in the stated
coordinates and add direct quote dependence. The primitive solver exposes no
active inequality/equality constraint optimizer, so adding one is outside baseline
parity; user-supplied constrained optimality systems require their declared KKT
provider and stable active set. Likewise, primitive tenor-correlation TODO methods
that returned zero do not establish identified correlations: their explicit
failure policy is an intentional correction, not an omitted correlation model.

The final verification below and the performance report are the authoritative
validation status for this source increment. Earlier ledger entries are
chronological evidence and should not be mistaken for current open implementation
items after the superseding matrix and tests above.


## Final verification

The final focused source passed on **actual Oracle Java 8u181 and Java 11.0.21**:
**141 tests (137 marketdata2 and four optimizer regressions), zero failures,
errors or skips**, compilation and Checkstyle. Tested snapshots were compared
byte-for-byte with the current maintained source trees. Native Javadoc passes with
`-Ddoclint=none`; the older strict doclets reject unchanged baseline comments and
links outside marketdata2, as detailed in the implementation record. Normal JDK 25 Javadoc and Checkstyle also passed on the final tested source.

| Final focused verification group | Test count | Result on native Java 8 and 11 |
|---|---:|---|
| Calibration, contractual inputs, quote conversion, result metadata and examples | 34 | Pass |
| Interpolation, active query/knot coordinates, cache/leaf identity and backend dispatch | 15 | Pass |
| Model and parameter aggregation contracts | 5 | Pass |
| Bond and CDS families | 11 | Pass |
| Derived curves, calendar/API parity, factories, regression and backend preservation | 16 | Pass |
| Cap, smile, local/option volatility, stored strikes, native-price and zero-norm conventions | 26 | Pass |
| Caplet bootstrap, tenor conversion and inferred-correlation integration | 20 | Pass |
| Swap legs, observations, aggregate/per-trade gradients and schedule/reset cases | 10 | Pass |
| Relevant stochastic optimizer regressions | 4 | Pass |
| Compilation, Checkstyle and Javadoc with documented legacy-doclint workaround | — | Pass |
| Java 11 JMH profile compilation | — | Pass |

The independent full Java 8 source-profile checkpoint on Oracle JDK 25 passed
**939 tests, zero failures/errors, two pre-existing skips**, normal Javadoc and
Checkstyle. That checkpoint includes the first 132 focused tests; the final nine
backend/invalid-domain refinements are validated by the final 141-test runs above.
The corresponding full native Java 11 checkpoint also passed **939 tests, zero
failures/errors and two existing skips**, compilation and Checkstyle. These counts
are separate, not an assertion that a final 948-test full suite was executed.

The final refinements select a zero subgradient at zero integrated volatility,
retain the direct square root on positive paths, and diagnose invalid variance.
Passive identities/query wrappers and option-kernel backend dispatch preserve
selected FloatArray data through derived curves, regression, surfaces and quote
conversion, including active operands in either order. Empty calibration products
or fitted/transformed parameter sets fail before optimization.

This records executed checks and explicit model domains. It does not assert every
possible input combination, custom objective provider or mutable backend is valid
without its own contract tests. Measured performance and source-checkpoint details
are in the benchmark report.

After this implementation checkpoint, `OIS3MCurveAADExampleTest` added one
separately executed regression in each native Java 8/11 profile, with compilation
and Checkstyle passing. It calibrates 40 OIS/3M quotes, validates all quote bumps
at three steps and a random direction, and checks off-grid/stub trade risk and
aggregate/per-trade consistency. This follow-up changes no production code and
does not alter the full-suite checkpoint counts above. Its economic conventions,
output and commands are in the benchmark report's larger-example section.
