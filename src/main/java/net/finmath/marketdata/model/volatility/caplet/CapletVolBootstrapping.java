package net.finmath.marketdata.model.volatility.caplet;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.finmath.exception.CalculationException;
import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;
import net.finmath.marketdata.model.volatility.caplet.tenorconversion.CorrelationProvider;
import net.finmath.marketdata.model.volatility.caplet.tenorconversion.TenorConverter;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.Schedule;
import net.finmath.time.ScheduleGenerator;
import net.finmath.time.ScheduleGenerator.DaycountConvention;
import net.finmath.time.ScheduleGenerator.Frequency;
import net.finmath.time.ScheduleGenerator.ShortPeriodConvention;
import net.finmath.time.businessdaycalendar.BusinessdayCalendar;
import net.finmath.time.businessdaycalendar.BusinessdayCalendar.DateRollConvention;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarExcludingTARGETHolidays;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarExcludingWeekends;

/**
 * Exact cap-price bootstrap in expiry blocks. New caplets between quoted expiries
 * share a volatility per strike. Each whole strike block is solved jointly because
 * nearest-maturity iso-moneyness shifts can couple adjacent smile columns. Unlike
 * the primitive sequential neighbor-overwrite algorithm, every quote in a block is
 * repriced by the final matrix. Caller market-data arrays are never mutated.
 *
 * Numerical iterations are passive and independent per scenario. At the converged
 * solution, analytic vega Jacobians in the solved log-volatility coordinates are
 * factored and connected residual graphs supply the implicit derivative. Quote,
 * strike, shift, curve and earlier-block dependencies are retained. Nonpositive
 * seeds, invalid option domains, excessive residuals and singular/ill-conditioned
 * blocks fail explicitly. No AAD graphs are cached between calls.
 */
public class CapletVolBootstrapping {
	private final CapVolMarketData marketData;
	private final DiscountCurve discountCurve;
	private final ForwardCurve forwardCurve;
	private final CorrelationProvider correlationProvider;
	private final AnalyticModel model;
	private final double[] maturities;

	/** Creates a bootstrap using a defensive market-data snapshot. */
	public CapletVolBootstrapping(final CorrelationProvider correlationProvider, final CapVolMarketData marketData, final AnalyticModel parsedModel) {
		this.marketData = marketData.snapshot();
		this.correlationProvider = correlationProvider;
		model = parsedModel;
		final String currency = marketData.getCapTenorStructure().name();
		forwardCurve = parsedModel.getForwardCurve("Forward_" + currency + "_" + marketData.getIndex());
		discountCurve = parsedModel.getDiscountCurve(currency + "_" + marketData.getDiscountIndex());
		if(forwardCurve == null || discountCurve == null || discountCurve.getReferenceDate() == null) { throw new IllegalArgumentException("Cap bootstrap requires the named projection/discount curves and a discount reference date."); }
		final int tenor = marketData.getUnderlyingTenorInMonths();
		final int count = marketData.getMaxExpiryInMonths()/tenor-1;
		if(count < 1) { throw new IllegalArgumentException("Cap quotes must contain at least one future caplet."); }
		maturities = new double[count];
		for(int i=0; i<count; i++) { maturities[i] = (i+1)*tenor/12.0; }
		for(int row=0; row<marketData.getNumberOfExpiryDates(); row++) {
			if(marketData.getExpiryInMonths(row)%tenor != 0 || marketData.getExpiryInMonths(row) <= tenor) { throw new IllegalArgumentException("Cap expiries must align with the underlying tenor and contain future caplets."); }
		}
	}
	/** Creates a bootstrap without a tenor-change correlation provider. */
	public CapletVolBootstrapping(final CapVolMarketData marketData, final AnalyticModel model) { this(null, marketData, model); }

	/** @return Bootstrapped maturity-by-strike RV volatilities. @throws CalculationException If tenor conversion fails. */
	public RandomVariable[][] getCapletVolMatrixAsRandomVariable() throws CalculationException {
		return getResult().getCapletVolatilities();
	}

	/**
	 * Computes one bootstrap result with immutable successful-solve diagnostics.
	 * Each invocation computes afresh; retain this result to retrieve values and
	 * diagnostics without solving twice. No previous result is cached on the bootstrap.
	 * @return Values and per-expiry/per-path exact-derivative diagnostics.
	 * @throws CalculationException If tenor conversion fails.
	 */
	public BootstrapResult getResult() throws CalculationException {
		final List<BlockDiagnostics> diagnostics = new ArrayList<>();
		final CapVolMarketData quotes = convertedMarketData();
		final int columns = quotes.getNumberOfStrikes();
		final RandomVariable[][] matrix = filled(maturities.length, columns, new Scalar(1));
		int previousCount = 0;
		for(int expiry=0; expiry<quotes.getNumberOfExpiryDates(); expiry++) {
			final int currentCount = quotes.getExpiryInMonths(expiry)/quotes.getUnderlyingTenorInMonths()-1;
			final CapletVolatilitySurface referenceSurface = surface(matrix);
			final CapletVolatilitySurface[] basisSurfaces = new CapletVolatilitySurface[columns];
			for(int column=0; column<columns; column++) {
				final RandomVariable[][] basis = copy(matrix);
				for(int row=previousCount; row<currentCount; row++) { basis[row][column] = new Scalar(2); }
				basisSurfaces[column] = surface(basis);
			}
			final List<List<CapletCalibrationKernel.Coupon>> equations = new ArrayList<>();
			final RandomVariable[] targets = new RandomVariable[columns], initial = new RandomVariable[columns];
			for(int column=0; column<columns; column++) {
				final RandomVariable strike = quotes.getStrikeAsRandomVariable(column);
				final CapShiftedVol cap = cap(quotes.getExpiryInMonths(expiry), strike);
				initial[column] = quotes.getCapVolDataAsRandomVariable(expiry, column);
				targets[column] = cap.getValueAsPriceAsRandomVariable(0, model.addVolatilitySurfaces(new CapletVolatilitySurface("bootstrap", discountCurve.getReferenceDate(), initial[column], maturities, quotes.getStrikeVectorAsRandomVariable(), forwardCurve, QuotingConvention.VOLATILITYLOGNORMAL, discountCurve)));
				final List<CapletCalibrationKernel.Coupon> coupons = new ArrayList<>();
				for(final CapShiftedVol.Observation observation : cap.observations(0, model)) {
					final RandomVariable referenceVol = referenceSurface.getValueAsRandomVariable(model, observation.getMaturity(), strike, QuotingConvention.VOLATILITYLOGNORMAL);
					final RandomVariable[] weights = new RandomVariable[columns];
					RandomVariable known = referenceVol;
					for(int parameter=0; parameter<columns; parameter++) {
						weights[parameter] = basisSurfaces[parameter].getValueAsRandomVariable(model, observation.getMaturity(), strike, QuotingConvention.VOLATILITYLOGNORMAL).sub(referenceVol);
						known = known.sub(weights[parameter]);
					}
					coupons.add(new CapletCalibrationKernel.Coupon(observation.getForwardAsRandomVariable().add(quotes.getShiftAsRandomVariable()), strike.add(quotes.getShiftAsRandomVariable()), observation.getUnit(), observation.getMaturity(), known, weights, true));
				}
				equations.add(coupons);
			}
			final CapletCalibrationKernel.Result fitted = CapletCalibrationKernel.solveWithDiagnostics(equations, targets, initial);
			diagnostics.add(new BlockDiagnostics(quotes.getExpiryInMonths(expiry), fitted.getResidualNorms(), fitted.getConditionNumbers()));
			for(int row=previousCount; row<currentCount; row++) { matrix[row] = fitted.getVolatilitiesAsRandomVariable(); }
			previousCount = currentCount;
		}
		return new BootstrapResult(matrix, diagnostics);
	}

	/** Immutable result; RV values retain this calculation's graph, diagnostics do not. */
	public static final class BootstrapResult {
		private final RandomVariable[][] volatilities;
		private final List<BlockDiagnostics> diagnostics;
		private BootstrapResult(final RandomVariable[][] volatilities, final List<BlockDiagnostics> diagnostics) {
			this.volatilities = copy(volatilities);
			this.diagnostics = Collections.unmodifiableList(new ArrayList<>(diagnostics));
		}
		/** @return Defensive matrix retaining the original active identities. */
		public RandomVariable[][] getCapletVolatilities() { return copy(volatilities); }
		/** @return Ordered successful expiry-block diagnostics. */
		public List<BlockDiagnostics> getDiagnostics() { return diagnostics; }
	}

	/** Successful exact-equation calibration diagnostics in log-volatility coordinates. */
	public static final class BlockDiagnostics {
		private final int expiryInMonths;
		private final double[] residualNorms, conditionNumbers;
		private BlockDiagnostics(final int expiryInMonths, final double[] residualNorms, final double[] conditionNumbers) {
			this.expiryInMonths = expiryInMonths;
			this.residualNorms = residualNorms.clone(); this.conditionNumbers = conditionNumbers.clone();
		}
		/** @return Expiry identifying this simultaneous strike block. */
		public int getExpiryInMonths() { return expiryInMonths; }
		/** @return Euclidean price-residual norms, one per independently fitted scenario. */
		public double[] getResidualNorms() { return residualNorms.clone(); }
		/** @return Spectral condition numbers of the log-volatility equation Jacobians. */
		public double[] getConditionNumbers() { return conditionNumbers.clone(); }
		/** @return True: unsuccessful or invalid solves throw instead of creating this result. */
		public boolean isConverged() { return true; }
		/** @return True for the analytic implicit derivative of the converged exact equations. */
		public boolean isExactDerivative() { return true; }
		/** @return Derivative provider: analytic vega Jacobians and RV-connected residuals. */
		public String getDerivativeMethod() { return "ANALYTIC_IMPLICIT"; }
	}

	/**
	 * Inverts each cap price under the supplied caplet matrix to a flat shifted cap quote.
	 * All output quotes use the target tenor, including expiries preceding a tenor change.
	 * The original mixed-tenor market-data container remains unchanged.
	 */
	public RandomVariable[][] calculateCapVolsFromCapletVolsAsRandomVariable(final RandomVariable[][] capletVolatilities) {
		final CapletVolatilitySurface surface = surface(capletVolatilities);
		final RandomVariable[][] result = new RandomVariable[marketData.getNumberOfExpiryDates()][marketData.getNumberOfStrikes()];
		for(int expiry=0; expiry<result.length; expiry++) {
			for(int column=0; column<result[expiry].length; column++) {
				final CapShiftedVol cap = cap(marketData.getExpiryInMonths(expiry), marketData.getStrikeAsRandomVariable(column));
				result[expiry][column] = cap.getImpliedVolatilityAsRandomVariable(0, model.addVolatilitySurfaces(surface), QuotingConvention.VOLATILITYLOGNORMAL);
			}
		}
		return result;
	}
	public AnalyticModel getParsedModel() { return model; }
	public DiscountCurve getDiscountCurve() { return discountCurve; }
	public ForwardCurve getForwardCurve() { return forwardCurve; }
	public double[] getCapletFixingTimeVectorInYears() { return maturities.clone(); }

	private CapVolMarketData convertedMarketData() throws CalculationException {
		final CapVolMarketData result = marketData.snapshot();
		if(marketData.getUnderlyingTenorInMonths() == marketData.getUnderlyingTenorInMonthsBeforeChange()) { return result; }
		if(correlationProvider == null) { throw new IllegalArgumentException("Tenor-changing cap data requires a correlation provider."); }
		int before = 0;
		while(before < marketData.getNumberOfExpiryDates() && marketData.getExpiryInMonths(before) <= marketData.getTenorChangeTimeInMonths()) { before++; }
		if(before == 0) { return result; }
		final int[] expiries = new int[before];
		final RandomVariable[][] quotes = new RandomVariable[before][];
		for(int i=0; i<before; i++) { expiries[i] = marketData.getExpiryInMonths(i); quotes[i] = marketData.getVolMatrixAsRandomVariable()[i]; }
		final CapVolMarketData oldData = new CapVolMarketData(marketData.getIndexBeforeChange(), marketData.getDiscountIndex(), marketData.getCapTenorStructure(), expiries, marketData.getStrikeVectorAsRandomVariable(), quotes, marketData.getShiftAsRandomVariable(), marketData.getUnderlyingTenorInMonthsBeforeChange());
		final CapletVolBootstrapping oldBootstrap = new CapletVolBootstrapping(oldData, model);
		final TenorConverter converter = new TenorConverter(correlationProvider, marketData.getUnderlyingTenorInMonthsBeforeChange(), marketData.getUnderlyingTenorInMonths(), oldBootstrap.getCapletFixingTimeVectorInYears(), marketData.getStrikeVectorAsRandomVariable(), oldBootstrap.getCapletVolMatrixAsRandomVariable(), marketData.getCapTenorStructure(), model, marketData.getDiscountIndex(), marketData.getIndexBeforeChange(), marketData.getIndex(), marketData.getShiftAsRandomVariable(), marketData.getShiftAsRandomVariable());
		final CapVolMarketData newData = new CapVolMarketData(marketData.getIndex(), marketData.getDiscountIndex(), marketData.getCapTenorStructure(), expiries, marketData.getStrikeVectorAsRandomVariable(), quotes, marketData.getShiftAsRandomVariable(), marketData.getUnderlyingTenorInMonths());
		final RandomVariable[][] converted = new CapletVolBootstrapping(newData, model).calculateCapVolsFromCapletVolsAsRandomVariable(converter.convertTenorAsRandomVariable());
		for(int row=0; row<before; row++) { for(int column=0; column<result.getNumberOfStrikes(); column++) { result.setCapVolMatrixEntry(row, column, converted[row][column]); } }
		return result;
	}
	private CapletVolatilitySurface surface(final RandomVariable[][] matrix) {
		if(matrix.length != maturities.length) { throw new IllegalArgumentException("Caplet matrix row count differs from bootstrap maturity grid."); }
		return new CapletVolatilitySurface("bootstrap", discountCurve.getReferenceDate(), matrix, maturities, marketData.getStrikeVectorAsRandomVariable(), forwardCurve, QuotingConvention.VOLATILITYLOGNORMAL, discountCurve);
	}
	private CapShiftedVol cap(final int expiry, final RandomVariable strike) {
		final BusinessdayCalendar calendar = new BusinessdayCalendarExcludingTARGETHolidays(new BusinessdayCalendarExcludingWeekends());
		final LocalDate reference = discountCurve.getReferenceDate(), start = calendar.getRolledDate(reference, 2);
		final Schedule schedule = ScheduleGenerator.createScheduleFromConventions(reference, start, reference.plusMonths(expiry), frequency(), DaycountConvention.ACT_365, ShortPeriodConvention.FIRST, DateRollConvention.MODIFIED_FOLLOWING, calendar, -2, 0);
		return new CapShiftedVol(schedule, forwardCurve.getName(), strike, false, discountCurve.getName(), "bootstrap", marketData.getShiftAsRandomVariable());
	}
	private Frequency frequency() {
		switch(marketData.getUnderlyingTenorInMonths()) {
		case 1: return Frequency.MONTHLY;
		case 3: return Frequency.QUARTERLY;
		case 6: return Frequency.SEMIANNUAL;
		case 12: return Frequency.ANNUAL;
		default: throw new IllegalArgumentException("Unsupported cap underlying tenor " + marketData.getUnderlyingTenorInMonths());
		}
	}
	private static RandomVariable[][] filled(final int rows, final int columns, final RandomVariable value) {
		final RandomVariable[][] matrix = new RandomVariable[rows][columns];
		for(final RandomVariable[] row : matrix) { Arrays.fill(row, value); }
		return matrix;
	}
	private static RandomVariable[][] copy(final RandomVariable[][] source) {
		final RandomVariable[][] copy = new RandomVariable[source.length][];
		for(int i=0; i<source.length; i++) { copy[i] = source[i].clone(); }
		return copy;
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double[][] getCapletVolMatrix() throws CalculationException {
		return ScalarAdapter.toDoubleArray(getCapletVolMatrixAsRandomVariable());
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double[][] calculateCapVolsFromCapletVols(final double[][] inputCapletVolMatrix) {
		return ScalarAdapter.toDoubleArray(calculateCapVolsFromCapletVolsAsRandomVariable(ScalarAdapter.toRandomVariableArray(inputCapletVolMatrix)));
	}
}
