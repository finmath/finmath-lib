# Canonical source migration inventory

Baseline: `3169406f9a4e9c6c440468d74834e6979887c76e`.

All existing RV economic implementations moved into `net.finmath.marketdata`.
Primary valuation methods now return RVs. Scalar callers migrate to the `AsDouble`
adapters. The tests cover these adapters, compare with independent analytic values
and check gradients against finite differences. See the [API migration guide](unified-marketdata.md).

| Baseline `marketdata2` source | Canonical source under `marketdata` |
|---|---|
| `calibration/CalibratedCurves.java` | `calibration/CalibratedCurves.java` |
| `calibration/CalibrationSensitivity.java` | `sensitivity/CalibrationSensitivity.java` |
| `calibration/MarketDataInputs.java` | `sensitivity/MarketDataInputs.java` |
| `calibration/ParameterAggregation.java` | `calibration/ParameterAggregation.java` |
| `calibration/ParameterObject.java` | `calibration/ParameterObject.java` |
| `calibration/ParameterTransformation.java` | `calibration/ParameterTransformation.java` |
| `calibration/SensitivityResult.java` | `sensitivity/SensitivityResult.java` |
| `calibration/Solver.java` | `calibration/Solver.java` |
| `calibration/package-info.java` | `calibration/package-info.java` |
| `interpolation/RandomVariableGridInterpolation.java` | `interpolation/RandomVariableGridInterpolation.java` |
| `interpolation/RationalFunctionInterpolation.java` | `interpolation/RationalFunctionInterpolation.java` |
| `interpolation/package-info.java` | `interpolation/package-info.java` |
| `model/AnalyticModel.java` | `model/AnalyticModel.java` |
| `model/AnalyticModelFromCurvesAndVols.java` | `model/AnalyticModelFromCurvesAndVols.java` |
| `model/bond/Bond.java` | `model/bond/Bond.java` |
| `model/bond/BondCurve.java` | `model/bond/BondCurve.java` |
| `model/bond/package-info.java` | `model/bond/package-info.java` |
| `model/cds/CDS.java` | `model/cds/CDS.java` |
| `model/cds/package-info.java` | `model/cds/package-info.java` |
| `model/curves/AbstractCurve.java` | `model/curves/AbstractCurve.java` |
| `model/curves/AbstractForwardCurve.java` | `model/curves/AbstractForwardCurve.java` |
| `model/curves/Curve.java` | `model/curves/Curve.java` |
| `model/curves/CurveBuilder.java` | `model/curves/CurveBuilder.java` |
| `model/curves/CurveFactory.java` | `model/curves/CurveFactory.java` |
| `model/curves/CurveFromProductOfCurves.java` | `model/curves/CurveFromProductOfCurves.java` |
| `model/curves/CurveInterpolation.java` | `model/curves/CurveInterpolation.java` |
| `model/curves/DiscountCurveFromForwardCurve.java` | `model/curves/DiscountCurveFromForwardCurve.java` |
| `model/curves/DiscountCurveFromProductOfCurves.java` | `model/curves/DiscountCurveFromProductOfCurves.java` |
| `model/curves/DiscountCurveInterface.java` | `model/curves/DiscountCurve.java` |
| `model/curves/DiscountCurveInterpolation.java` | `model/curves/DiscountCurveInterpolation.java` |
| `model/curves/DiscountCurveNelsonSiegelSvensson.java` | `model/curves/DiscountCurveNelsonSiegelSvensson.java` |
| `model/curves/DiscountCurveRenormalized.java` | `model/curves/DiscountCurveRenormalized.java` |
| `model/curves/ForwardCurveFromDiscountCurve.java` | `model/curves/ForwardCurveFromDiscountCurve.java` |
| `model/curves/ForwardCurveInterface.java` | `model/curves/ForwardCurve.java` |
| `model/curves/ForwardCurveInterpolation.java` | `model/curves/ForwardCurveInterpolation.java` |
| `model/curves/ForwardCurveNelsonSiegelSvensson.java` | `model/curves/ForwardCurveNelsonSiegelSvensson.java` |
| `model/curves/ForwardCurveWithFixings.java` | `model/curves/ForwardCurveWithFixings.java` |
| `model/curves/IndexCurveFromDiscountCurve.java` | `model/curves/IndexCurveFromDiscountCurve.java` |
| `model/curves/PiecewiseCurve.java` | `model/curves/PiecewiseCurve.java` |
| `model/curves/SeasonalCurve.java` | `model/curves/SeasonalCurve.java` |
| `model/curves/locallinearregression/CurveEstimation.java` | `model/curves/locallinearregression/CurveEstimation.java` |
| `model/curves/locallinearregression/Partition.java` | `model/curves/locallinearregression/Partition.java` |
| `model/curves/locallinearregression/package-info.java` | `model/curves/locallinearregression/package-info.java` |
| `model/curves/package-info.java` | `model/curves/package-info.java` |
| `model/package-info.java` | `model/package-info.java` |
| `model/volatilities/AbstractVolatilitySurface.java` | `model/volatilities/AbstractVolatilitySurface.java` |
| `model/volatilities/AbstractVolatilitySurfaceParametric.java` | `model/volatilities/AbstractVolatilitySurfaceParametric.java` |
| `model/volatilities/CapletVolatilities.java` | `model/volatilities/CapletVolatilities.java` |
| `model/volatilities/CapletVolatilitiesParametric.java` | `model/volatilities/CapletVolatilitiesParametric.java` |
| `model/volatilities/CapletVolatilitiesParametricDisplacedFourParameterAnalytic.java` | `model/volatilities/CapletVolatilitiesParametricDisplacedFourParameterAnalytic.java` |
| `model/volatilities/CapletVolatilitiesParametricFourParameterPicewiseConstant.java` | `model/volatilities/CapletVolatilitiesParametricFourParameterPicewiseConstant.java` |
| `model/volatilities/ConstantLocalVolatility.java` | `model/volatilities/ConstantLocalVolatility.java` |
| `model/volatilities/DupireLocalVolatility.java` | `model/volatilities/DupireLocalVolatility.java` |
| `model/volatilities/LocalVolatility.java` | `model/volatilities/LocalVolatility.java` |
| `model/volatilities/OptionData.java` | `model/volatilities/OptionData.java` |
| `model/volatilities/OptionQuoteConversion.java` | `model/volatilities/OptionQuoteConversion.java` |
| `model/volatilities/OptionSmileData.java` | `model/volatilities/OptionSmileData.java` |
| `model/volatilities/OptionSurfaceData.java` | `model/volatilities/OptionSurfaceData.java` |
| `model/volatilities/OptionSurfaceDataInterpolated.java` | `model/volatilities/OptionSurfaceDataInterpolated.java` |
| `model/volatilities/PiecewiseConstantVolatility.java` | `model/volatilities/PiecewiseConstantVolatility.java` |
| `model/volatilities/SwaptionATMMarketDataFromArray.java` | `model/volatilities/SwaptionATMMarketDataFromArray.java` |
| `model/volatilities/SwaptionDataLattice.java` | `model/volatilities/SwaptionDataLattice.java` |
| `model/volatilities/SwaptionMarketData.java` | `model/volatilities/SwaptionMarketData.java` |
| `model/volatilities/VolatilitySurface.java` | `model/volatilities/VolatilitySurface.java` |
| `model/volatilities/package-info.java` | `model/volatilities/package-info.java` |
| `model/volatility/caplet/CapShiftedVol.java` | `model/volatility/caplet/CapShiftedVol.java` |
| `model/volatility/caplet/CapTenorStructure.java` | `model/volatility/caplet/CapTenorStructure.java` |
| `model/volatility/caplet/CapVolMarketData.java` | `model/volatility/caplet/CapVolMarketData.java` |
| `model/volatility/caplet/CapletCalibrationKernel.java` | `model/volatility/caplet/CapletCalibrationKernel.java` |
| `model/volatility/caplet/CapletVolBootstrapping.java` | `model/volatility/caplet/CapletVolBootstrapping.java` |
| `model/volatility/caplet/CapletVolatilitySurface.java` | `model/volatility/caplet/CapletVolatilitySurface.java` |
| `model/volatility/caplet/package-info.java` | `model/volatility/caplet/package-info.java` |
| `model/volatility/caplet/smile/LinearSmileInterpolater.java` | `model/volatility/caplet/smile/LinearSmileInterpolater.java` |
| `model/volatility/caplet/smile/SmileInterpolationExtrapolationMethod.java` | `model/volatility/caplet/smile/SmileInterpolationExtrapolationMethod.java` |
| `model/volatility/caplet/smile/package-info.java` | `model/volatility/caplet/smile/package-info.java` |
| `model/volatility/caplet/tenorconversion/CorrelationProvider.java` | `model/volatility/caplet/tenorconversion/CorrelationProvider.java` |
| `model/volatility/caplet/tenorconversion/CorrelationProviderTenorBasis.java` | `model/volatility/caplet/tenorconversion/CorrelationProviderTenorBasis.java` |
| `model/volatility/caplet/tenorconversion/TenorConverter.java` | `model/volatility/caplet/tenorconversion/TenorConverter.java` |
| `model/volatility/caplet/tenorconversion/package-info.java` | `model/volatility/caplet/tenorconversion/package-info.java` |
| `package-info.java` | `package-info.java` |
| `products/AbstractAnalyticProduct.java` | `products/AbstractAnalyticProduct.java` |
| `products/AnalyticProduct.java` | `products/AnalyticProduct.java` |
| `products/Cap.java` | `products/Cap.java` |
| `products/Cashflow.java` | `products/Cashflow.java` |
| `products/CouponObservation.java` | `products/CouponObservation.java` |
| `products/Deposit.java` | `products/Deposit.java` |
| `products/Forward.java` | `products/Forward.java` |
| `products/ForwardRateAgreement.java` | `products/ForwardRateAgreement.java` |
| `products/MarketForwardRateAgreement.java` | `products/MarketForwardRateAgreement.java` |
| `products/Performance.java` | `products/Performance.java` |
| `products/Portfolio.java` | `products/Portfolio.java` |
| `products/Swap.java` | `products/Swap.java` |
| `products/SwapAnnuity.java` | `products/SwapAnnuity.java` |
| `products/SwapDescriptor.java` | `products/SwapDescriptor.java` |
| `products/SwapLeg.java` | `products/SwapLeg.java` |
| `products/SwapLegDescriptor.java` | `products/SwapLegDescriptor.java` |
| `products/package-info.java` | `products/package-info.java` |

## API and numerical exceptions

- Where scalar and RV valuations take identical arguments, the RV method retains the financial name and the scalar method adds `AsDouble`. Constructors accept `double[]` and `RandomVariable[]` overloads where applicable.
- Generic map factories accept validated Number or RV entries where generic erasure prevents overloads. Existing RV entries retain dependency identity.
- Legacy scalar interpolation enum types remain public; conversion to the RV interpolation enum is internal.
- Stochastic optimizer selection uses `Solver.withStochasticOptimizer` and surface `getCloneCalibratedWithStochasticOptimizer`, preserving legacy literal-null calls.
- Swap descriptors keep their original double descriptor types; `getDescriptorAsRandomVariable` provides the RV descriptor.
- Serialized curve points, NSS/index curves and swaption lattices read legacy double fields; new scenario payloads roundtrip. This is tested compatibility for those formats, not a blanket promise for every historic serialized application graph.
- Scalar valuation adapters accept passive deterministic results. Custom product implementations perform valuation in the RV entry point.
- The RV core retains its documented corrections to interpolation, seasonality, deposits, FRA dependency handling, CDS and tenor conversion. See the earlier [feature audit](marketdata2-aad-parity.md) for those independent regression references.
- Passive option prices rounded to intrinsic report zero implied volatility; selected active degenerate inversions still fail explicitly.

The optional primitive residual fast path is not a second public implementation and
is not introduced in this consolidation. The benchmark measures the adapter cost
openly against a frozen pre-change double implementation.
