package net.finmath.marketdata.model.volatility.caplet.tenorconversion;

import net.finmath.marketdata.internal.ScalarAdapter;

import net.finmath.exception.CalculationException;
import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.marketdata.model.volatility.caplet.CapTenorStructure;
import net.finmath.marketdata.model.volatility.caplet.CapletVolatilitySurface;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * RV tenor conversion by weighted forward-volatility aggregation.
 * Quote, forward, strike, displacement and correlation dependencies remain connected.
 * Normal forward-diffusion weights are multiplied by the ratio of shifted short
 * to shifted long forwards before aggregating lognormal volatilities.
 * Input fixing times must form the regular grid implied by the current tenor;
 * tenors must divide one another. Long-to-short conversion uses the explicit
 * equal-short-volatility solution-selection convention: all components of one
 * long interval have the same volatility at a given strike. Early short fixings
 * use the first available long interval. No unique unrestricted short-volatility
 * surface can be recovered from a long-volatility surface alone.
 *
 * <p>Nonpositive accrual denominators, singular weights, nonpositive aggregate
 * variance and out-of-range correlations are explicit calculation failures.
 * Constructor arrays are copied and each conversion creates its own query graph.
 */
public class TenorConverter {
	private final int currentTenorInMonths;
	private final int newTenorInMonths;
	private final double[] fixingTimes;
	private final RandomVariable[] strikes;
	private final CapletVolatilitySurface surface;
	private final CorrelationProvider correlationProvider;
	private final AnalyticModel model;
	private final ForwardCurve oldForward;
	private final ForwardCurve newForward;
	private final String discountIndex;
	private final RandomVariable currentShift;
	private final RandomVariable targetShift;

	/**
	 * @param correlationProvider Correlations for component forwards.
	 * @param currentTenorInMonths Existing tenor.
	 * @param newTenorInMonths Target tenor.
	 * @param fixingTimes Regular fixing grid of the existing caplets.
	 * @param strikes Selected strike grid.
	 * @param volatilities Selected maturity-by-strike volatilities.
	 * @param currency Currency identifier.
	 * @param model Model containing the named curves.
	 * @param discountIndex Discount index suffix, e.g. OIS.
	 * @param oldIndex Existing forward index suffix.
	 * @param newIndex Target forward index suffix.
	 * @param currentShift Selected displacement of the current-tenor lognormal volatility.
	 * @param targetShift Selected displacement of the target-tenor lognormal volatility.
	 */
	public TenorConverter(final CorrelationProvider correlationProvider, final int currentTenorInMonths, final int newTenorInMonths,
			final double[] fixingTimes, final RandomVariable[] strikes, final RandomVariable[][] volatilities,
			final CapTenorStructure currency, final AnalyticModel model, final String discountIndex, final String oldIndex, final String newIndex,
			final RandomVariable currentShift, final RandomVariable targetShift) {
		if(currentTenorInMonths <= 0 || newTenorInMonths <= 0 || fixingTimes.length == 0 || volatilities.length != fixingTimes.length) {
			throw new IllegalArgumentException("Positive tenors and compatible nonempty fixing/volatility arrays are required.");
		}
		for(int i=0; i<fixingTimes.length; i++) {
			if(Math.abs(fixingTimes[i]-(i+1)*currentTenorInMonths/12.0) > 1E-12) {
				throw new IllegalArgumentException("Tenor conversion requires a regular fixing grid starting at one current tenor.");
			}
		}
		this.currentTenorInMonths = currentTenorInMonths;
		this.newTenorInMonths = newTenorInMonths;
		this.fixingTimes = fixingTimes.clone();
		this.strikes = strikes.clone();
		this.correlationProvider = correlationProvider;
		this.model = model;
		this.discountIndex = discountIndex;
		this.currentShift = java.util.Objects.requireNonNull(currentShift,"currentShift");
		this.targetShift = java.util.Objects.requireNonNull(targetShift,"targetShift");
		final DiscountCurve discount = model.getDiscountCurve(currency.name()+"_"+discountIndex);
		oldForward = model.getForwardCurve("Forward_"+currency.name()+"_"+oldIndex);
		newForward = model.getForwardCurve("Forward_"+currency.name()+"_"+newIndex);
		if(discount == null || oldForward == null || newForward == null) {
			throw new IllegalArgumentException("Missing tenor-conversion discount or forward curve.");
		}
		surface = new CapletVolatilitySurface("Tenor "+currentTenorInMonths+" Months", discount.getReferenceDate(), volatilities,
				fixingTimes, strikes, oldForward, QuotingConvention.VOLATILITYLOGNORMAL, discount);
	}

	/**
	 * Constructs an unshifted lognormal conversion.
	 * @param correlationProvider Forward correlations.
	 * @param currentTenorInMonths Current tenor.
	 * @param newTenorInMonths Target tenor.
	 * @param fixingTimes Current fixing grid.
	 * @param strikes Selected strikes.
	 * @param volatilities Selected lognormal volatilities.
	 * @param currency Currency.
	 * @param model Model snapshot.
	 * @param discountIndex Discount index.
	 * @param oldIndex Current forward index.
	 * @param newIndex Target forward index.
	 */
	public TenorConverter(final CorrelationProvider correlationProvider, final int currentTenorInMonths, final int newTenorInMonths,
			final double[] fixingTimes, final RandomVariable[] strikes, final RandomVariable[][] volatilities,
			final CapTenorStructure currency, final AnalyticModel model, final String discountIndex, final String oldIndex, final String newIndex) {
		this(correlationProvider,currentTenorInMonths,newTenorInMonths,fixingTimes,strikes,volatilities,currency,model,discountIndex,oldIndex,newIndex,
				new Scalar(0),new Scalar(0));
	}

	/**
	 * Convenience constructor with passive strike nodes.
	 * @param correlationProvider Correlations for component forwards.
	 * @param currentTenorInMonths Existing tenor.
	 * @param newTenorInMonths Target tenor.
	 * @param fixingTimes Regular fixing grid.
	 * @param strikes Passive strike nodes.
	 * @param volatilities Selected maturity-by-strike volatilities.
	 * @param currency Currency.
	 * @param model Model snapshot.
	 * @param discountIndex Discount index suffix.
	 * @param oldIndex Existing forward index suffix.
	 * @param newIndex Target forward index suffix.
	 */
	public TenorConverter(final CorrelationProvider correlationProvider, final int currentTenorInMonths, final int newTenorInMonths,
			final double[] fixingTimes, final double[] strikes, final RandomVariable[][] volatilities, final CapTenorStructure currency,
			final AnalyticModel model, final String discountIndex, final String oldIndex, final String newIndex) {
		this(correlationProvider, currentTenorInMonths, newTenorInMonths, fixingTimes, variables(strikes), volatilities, currency, model, discountIndex, oldIndex, newIndex);
	}

	/** @return Converted caplet volatilities. @throws CalculationException If conversion is not locally well-defined. */
	public RandomVariable[][] convertTenorAsRandomVariable() throws CalculationException {
		if(currentTenorInMonths == newTenorInMonths || Math.max(currentTenorInMonths,newTenorInMonths)%Math.min(currentTenorInMonths,newTenorInMonths) != 0) {
			throw new CalculationException("Tenors must differ and divide one another.");
		}
		return currentTenorInMonths < newTenorInMonths ? aggregate() : disaggregate();
	}

	private RandomVariable[][] aggregate() throws CalculationException {
		final int n = newTenorInMonths/currentTenorInMonths;
		if((fixingTimes.length+1)%n != 0 || (fixingTimes.length+1)/n <= 1) {
			throw new CalculationException("Input horizon must contain complete target-tenor intervals.");
		}
		final RandomVariable[][] result = new RandomVariable[(fixingTimes.length+1)/n-1][strikes.length];
		final double shortTenor = currentTenorInMonths/12.0, longTenor = newTenorInMonths/12.0;
		for(int row=0; row<result.length; row++) {
			final double fixing = fixingTimes[n-1+n*row];
			final RandomVariable longForward = newForward.getForwardAsRandomVariable(model, fixing);
			final RandomVariable[] componentForward = new RandomVariable[n], weight = new RandomVariable[n];
			RandomVariable sumWeight = new Scalar(0);
			for(int k=0; k<n; k++) {
				componentForward[k] = oldForward.getForwardAsRandomVariable(model, fixing+k*shortTenor);
				final RandomVariable normalWeight = weight(shortTenor,longTenor,longForward,componentForward[k]);
				sumWeight = sumWeight.add(normalWeight);
				weight[k] = lognormalWeight(normalWeight,componentForward[k].add(currentShift),longForward.add(targetShift));
			}
			positive(sumWeight,"Sum of tenor weights");
			for(int column=0; column<strikes.length; column++) {
				final RandomVariable[] componentVol = new RandomVariable[n];
				for(int k=0; k<n; k++) {
					final RandomVariable mappedStrike = componentForward[k].add(strikes[column].sub(longForward).div(sumWeight));
					componentVol[k] = surface.getValueAsRandomVariable(model,fixing+k*shortTenor,mappedStrike,QuotingConvention.VOLATILITYLOGNORMAL);
				}
				RandomVariable variance = new Scalar(0);
				for(int k=0; k<n; k++) {
					for(int l=0; l<n; l++) {
						variance = variance.add(weight[k].mult(weight[l]).mult(correlation(currentTenorInMonths,fixing+k*shortTenor,fixing+l*shortTenor))
								.mult(componentVol[k]).mult(componentVol[l]));
					}
				}
				positive(variance,"Aggregated caplet variance");
				result[row][column] = variance.sqrt();
			}
		}
		return result;
	}

	private RandomVariable[][] disaggregate() throws CalculationException {
		final int n = currentTenorInMonths/newTenorInMonths;
		final RandomVariable[][] result = new RandomVariable[(fixingTimes.length+1)*n-1][strikes.length];
		final double shortTenor = newTenorInMonths/12.0, longTenor = currentTenorInMonths/12.0;
		for(int row=0; row<result.length; row++) {
			final int longRow = Math.max(0,(row+1)/n-1);
			final double fixing = fixingTimes[longRow];
			final RandomVariable longForward = oldForward.getForwardAsRandomVariable(model,fixing);
			final RandomVariable[] weight = new RandomVariable[n];
			for(int k=0; k<n; k++) {
				final RandomVariable shortForward = newForward.getForwardAsRandomVariable(model,fixing+k*shortTenor);
				weight[k] = lognormalWeight(weight(shortTenor,longTenor,longForward,shortForward),shortForward.add(targetShift),longForward.add(currentShift));
			}
			RandomVariable varianceFactor = new Scalar(0);
			for(int k=0; k<n; k++) {
				for(int l=0; l<n; l++) {
					varianceFactor = varianceFactor.add(weight[k].mult(weight[l]).mult(correlation(newTenorInMonths,fixing+k*shortTenor,fixing+l*shortTenor)));
				}
			}
			positive(varianceFactor,"Equal-short-volatility variance factor");
			for(int column=0; column<strikes.length; column++) {
				result[row][column] = surface.getValueAsRandomVariable(model,fixing,strikes[column],QuotingConvention.VOLATILITYLOGNORMAL).div(varianceFactor.sqrt());
			}
		}
		return result;
	}

	private static RandomVariable weight(final double shortTenor, final double longTenor, final RandomVariable longForward, final RandomVariable shortForward) throws CalculationException {
		final RandomVariable numerator = longForward.mult(longTenor).add(1);
		final RandomVariable denominator = shortForward.mult(shortTenor).add(1);
		positive(numerator,"Long accrual factor");
		positive(denominator,"Short accrual factor");
		return numerator.div(denominator).mult(shortTenor/longTenor);
	}

	private static RandomVariable lognormalWeight(final RandomVariable normalWeight, final RandomVariable shortShiftedForward, final RandomVariable longShiftedForward) throws CalculationException {
		positive(shortShiftedForward,"Shifted short forward");
		positive(longShiftedForward,"Shifted long forward");
		return normalWeight.mult(shortShiftedForward).div(longShiftedForward);
	}

	private RandomVariable correlation(final int tenor, final double first, final double second) throws CalculationException {
		final RandomVariable result = correlationProvider.getCorrelationAsRandomVariable(tenor,first,second,model,discountIndex);
		if(result == null || !(result.getMin() >= -1) || !(result.getMax() <= 1)) {
			throw new CalculationException("Correlation must be finite and in [-1,1] on every path.");
		}
		return result;
	}

	private static void positive(final RandomVariable value, final String description) throws CalculationException {
		if(!(value.getMin() > 0) || !Double.isFinite(value.getMax())) { throw new CalculationException(description+" must be finite and positive on every path."); }
	}

	private static RandomVariable[] variables(final double[] values) {
		final RandomVariable[] result = new RandomVariable[values.length];
		for(int i=0; i<values.length; i++) { result[i] = new RandomVariableFromDoubleArray(values[i]); }
		return result;
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public TenorConverter(final CorrelationProvider correlationProvider, final int currentTenorInMonths,
			final int newTenorInMonths, final double[] capletFixingTimeVectorInYears, final double[] strikeVector,
			final double[][] capletVolatilities, final CapTenorStructure capTenorStructure,
			final AnalyticModel analyticModel2, final String indexForDiscount,
			final String indexOldTenor, final String indexNewTenor) {
		this(correlationProvider, currentTenorInMonths, newTenorInMonths, capletFixingTimeVectorInYears, strikeVector, ScalarAdapter.toRandomVariableArray(capletVolatilities), capTenorStructure, analyticModel2, indexForDiscount, indexOldTenor, indexNewTenor);
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double[][] convertTenor() throws CalculationException {
		return ScalarAdapter.toDoubleArray(convertTenorAsRandomVariable());
	}
}
