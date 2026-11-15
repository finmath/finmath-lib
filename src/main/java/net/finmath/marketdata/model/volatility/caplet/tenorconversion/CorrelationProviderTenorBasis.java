package net.finmath.marketdata.model.volatility.caplet.tenorconversion;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.volatilities.VolatilitySurface;

import net.finmath.exception.CalculationException;
import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.volatility.caplet.CapVolMarketData;
import net.finmath.marketdata.model.volatility.caplet.CapletVolBootstrapping;
import net.finmath.marketdata.model.volatility.caplet.smile.LinearSmileInterpolater;
import net.finmath.marketdata.model.volatility.caplet.smile.SmileInterpolationExtrapolationMethod;
import net.finmath.marketdata.products.Swap;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.time.Schedule;
import net.finmath.time.ScheduleGenerator;
import net.finmath.time.ScheduleGenerator.DaycountConvention;
import net.finmath.time.ScheduleGenerator.Frequency;
import net.finmath.time.ScheduleGenerator.ShortPeriodConvention;
import net.finmath.time.businessdaycalendar.BusinessdayCalendar.DateRollConvention;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarExcludingTARGETHolidays;
import net.finmath.time.businessdaycalendar.BusinessdayCalendarExcludingWeekends;

/**
 * Infers adjacent 3M-forward correlations from bootstrapped 3M/6M cap data.
 * The linear variance equation is solved directly in RV arithmetic, retaining
 * quote, curve, strike and shift dependencies. Calendar-adjusted schedule fixing
 * dates determine the forward observations; they are not added to absolute model
 * times a second time. Only the observed adjacent pairs are identified. Requests
 * for other pairs or 1M/6M off-diagonal correlations fail explicitly: this class
 * does not assume that unidentified correlations are zero.
 *
 * <p>Input market data is snapshotted at construction. At most one model's
 * bootstrapped graph is retained, and all access is synchronized. Changing model
 * identity or a registered curve/surface identity rebuilds the cache; callers must use immutable model snapshots.
 * Release this provider to release its current graph. Unidentified matrix entries
 * are null in diagnostic matrix copies, never numerical zero.
 */
public class CorrelationProviderTenorBasis implements CorrelationProvider {
	private final CapVolMarketData data3M;
	private final CapVolMarketData data6M;
	private AnalyticModel cachedModel;
	private Map<String,Curve> cachedCurves;
	private Map<String,VolatilitySurface> cachedSurfaces;
	private CapletVolBootstrapping bootstrap3M;
	private CapletVolBootstrapping bootstrap6M;
	private RandomVariable[][] vol3M;
	private RandomVariable[][] vol6M;
	private RandomVariable[][] correlation3M;

	/** @param data3M Three-month cap market data. @param data6M Six-month cap market data. */
	public CorrelationProviderTenorBasis(final CapVolMarketData data3M, final CapVolMarketData data6M) {
		if(data3M.getUnderlyingTenorInMonths() != 3 || data6M.getUnderlyingTenorInMonths() != 6) {
			throw new IllegalArgumentException("Tenor-basis inference requires 3M and 6M market data.");
		}
		this.data3M = data3M.snapshot();
		this.data6M = data6M.snapshot();
	}

	/** @param first First fixing. @param second Second fixing. @param model Snapshot. @return Diagonal unity. @throws CalculationException If unidentified. */
	public RandomVariable get6MCorrelationAsRandomVariable(final double first, final double second, final AnalyticModel model) throws CalculationException {
		if(first == second) { return new Scalar(1); }
		throw new CalculationException("6M off-diagonal correlations are not identified by adjacent 3M/6M cap quotes.");
	}

	/** @param first First fixing. @param second Second fixing. @param model Snapshot. @return Identified adjacent correlation. @throws CalculationException If unidentified or inconsistent. */
	public synchronized RandomVariable get3MCorrelationAsRandomVariable(final double first, final double second, final AnalyticModel model) throws CalculationException {
		final int size = data3M.getMaxExpiryInMonths()/3-1;
		final int row = nearest(first,size), column = nearest(second,size);
		if(row == column) { return new Scalar(1); }
		final int lower = Math.min(row,column), upper = Math.max(row,column);
		if(lower%2 != 1 || upper != lower+1 || lower<1) {
			throw new CalculationException("Requested 3M forward pair is not identified by adjacent 3M/6M cap quotes.");
		}
		prepare(model);
		if(correlation3M[row][column] == null) { inferPair((lower-1)/2,model); }
		return correlation3M[row][column];
	}

	private static int nearest(final double time, final int length) throws CalculationException {
		if(!Double.isFinite(time) || length <= 0) { throw new CalculationException("Invalid fixing grid or query."); }
		int nearest = 0;
		for(int i=1; i<length; i++) {
			if(Math.abs(time-(i+1)*0.25) < Math.abs(time-(nearest+1)*0.25)) { nearest = i; }
		}
		return nearest;
	}

	private void prepare(final AnalyticModel model) throws CalculationException {
		if(model == null) { throw new CalculationException("Correlation inference requires a model snapshot."); }
		if(cachedModel == model && correlation3M != null && sameIdentities(cachedCurves,model.getCurves()) && sameIdentities(cachedSurfaces,model.getVolatilitySurfaces())) { return; }
		final CapletVolBootstrapping new3M = new CapletVolBootstrapping(data3M,model);
		final CapletVolBootstrapping new6M = new CapletVolBootstrapping(data6M,model);
		final RandomVariable[][] newVol3M = new3M.getCapletVolMatrixAsRandomVariable();
		final RandomVariable[][] newVol6M = new6M.getCapletVolMatrixAsRandomVariable();
		bootstrap3M = new3M;
		bootstrap6M = new6M;
		vol3M = newVol3M;
		vol6M = newVol6M;
		correlation3M = new RandomVariable[vol3M.length][vol3M.length];
		for(int i=0; i<correlation3M.length; i++) { correlation3M[i][i] = new Scalar(1); }
		cachedModel = model;
		cachedCurves = new HashMap<>(model.getCurves());
		cachedSurfaces = new HashMap<>(model.getVolatilitySurfaces());
	}

	private void inferPair(final int pair, final AnalyticModel model) throws CalculationException {
		if(pair >= vol6M.length || 2*pair+2 >= vol3M.length) { throw new CalculationException("Insufficient caplet horizon for correlation inference."); }
		final LocalDate reference = bootstrap3M.getDiscountCurve().getReferenceDate();
		if(reference == null) { throw new CalculationException("Calendar-based correlation inference requires a reference date."); }
		final Schedule shortSchedule = schedule(reference,pair,Frequency.QUARTERLY);
		final Schedule longSchedule = schedule(reference,pair,Frequency.SEMIANNUAL);
		final RandomVariable atm = Swap.getForwardSwapRateAsRandomVariable(shortSchedule,shortSchedule,bootstrap3M.getForwardCurve(),bootstrap3M.getParsedModel());
		final RandomVariable longForward = bootstrap6M.getForwardCurve().getForwardAsRandomVariable(bootstrap6M.getParsedModel(),longSchedule.getFixing(0));
		final double longAccrual = longSchedule.getPeriodLength(0);
		final RandomVariable[] forward = new RandomVariable[2], weight = new RandomVariable[2], volatility = new RandomVariable[2];
		RandomVariable sumWeight = new Scalar(0);
		for(int k=0; k<2; k++) {
			final double shortAccrual = shortSchedule.getPeriodLength(k);
			forward[k] = bootstrap3M.getForwardCurve().getForwardAsRandomVariable(bootstrap3M.getParsedModel(),shortSchedule.getFixing(k));
			final RandomVariable denominator = forward[k].mult(shortAccrual).add(1);
			if(!(denominator.getMin() > 0)) { throw new CalculationException("Nonpositive short accrual factor in correlation inference."); }
			final RandomVariable normalWeight = longForward.mult(longAccrual).add(1).div(denominator).mult(shortAccrual/longAccrual);
			sumWeight = sumWeight.add(normalWeight);
			final RandomVariable shortShifted = forward[k].add(data3M.getShiftAsRandomVariable()), longShifted = longForward.add(data6M.getShiftAsRandomVariable());
			if(!(shortShifted.getMin() > 0) || !(longShifted.getMin() > 0)) { throw new CalculationException("Shifted forwards must be positive for lognormal correlation inference."); }
			weight[k] = normalWeight.mult(shortShifted).div(longShifted);
		}
		if(!(sumWeight.getMin() > 0)) { throw new CalculationException("Singular tenor weights in correlation inference."); }
		final SmileInterpolationExtrapolationMethod smile3M = new LinearSmileInterpolater(vol3M,data3M.getStrikeVectorAsRandomVariable());
		final SmileInterpolationExtrapolationMethod smile6M = new LinearSmileInterpolater(vol6M,data6M.getStrikeVectorAsRandomVariable());
		for(int k=0; k<2; k++) {
			final RandomVariable mappedStrike = forward[k].add(atm.sub(longForward).div(sumWeight));
			volatility[k] = smile3M.calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(mappedStrike,2*pair+1+k);
		}
		final RandomVariable rho = inferCorrelation(weight[0],weight[1],volatility[0],volatility[1],smile6M.calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(atm,pair));
		correlation3M[2*pair+1][2*pair+2] = rho;
		correlation3M[2*pair+2][2*pair+1] = rho;
	}

	static RandomVariable inferCorrelation(final RandomVariable firstWeight, final RandomVariable secondWeight,
			final RandomVariable firstVolatility, final RandomVariable secondVolatility, final RandomVariable longVolatility) throws CalculationException {
		final RandomVariable first = firstWeight.mult(firstVolatility), second = secondWeight.mult(secondVolatility);
		final RandomVariable denominator = first.mult(second).mult(2);
		if(!(denominator.getMin() > 0) || !Double.isFinite(denominator.getMax())) { throw new CalculationException("Singular adjacent-tenor correlation equation."); }
		final RandomVariable result = longVolatility.squared().sub(first.squared()).sub(second.squared()).div(denominator);
		if(!(result.getMin() >= -1) || !(result.getMax() <= 1)) { throw new CalculationException("Cap quotes imply a correlation outside [-1,1]."); }
		return result;
	}

	private static Schedule schedule(final LocalDate reference, final int pair, final Frequency frequency) {
		return ScheduleGenerator.createScheduleFromConventions(reference,reference.plusMonths(6L*(pair+1)),reference.plusMonths(6L*(pair+2)),
				frequency,DaycountConvention.ACT_365,ShortPeriodConvention.FIRST,DateRollConvention.MODIFIED_FOLLOWING,
				new BusinessdayCalendarExcludingTARGETHolidays(new BusinessdayCalendarExcludingWeekends()),-2,0);
	}

	RandomVariable get1MCorrelation(final double first, final double second, final AnalyticModel model) throws CalculationException {
		if(first == second) { return new Scalar(1); }
		throw new CalculationException("1M off-diagonal correlations are not identified by 3M/6M cap quotes.");
	}

	/** @return Defensive copy of the last prepared 3M matrix, or null before preparation. */
	public synchronized RandomVariable[][] getiCap3MCapletVolMatrixAsRandomVariable() { return copy(vol3M); }
	/** @return Defensive copy of the last prepared 6M matrix, or null before preparation. */
	public synchronized RandomVariable[][] getiCap6MCapletVolMatrixAsRandomVariable() { return copy(vol6M); }
	/** @return Prepared correlation entries; null cells explicitly denote unidentified/unprepared pairs. */
	public synchronized RandomVariable[][] getCorrelationMatrix3MAsRandomVariable() { return copy(correlation3M); }
	/** @return No 6M off-diagonal matrix is identified; always null. */
	public RandomVariable[][] getCorrelationMatrix6MAsRandomVariable() { return null; }
	/** @return Last prepared 3M bootstrapper, or null. */
	public synchronized CapletVolBootstrapping getICap3MCapletVolBootrapper() { return bootstrap3M; }
	/** @return Last prepared 6M bootstrapper, or null. */
	public synchronized CapletVolBootstrapping getICap6MCapletVolBootrapper() { return bootstrap6M; }

	@Override
	public RandomVariable getCorrelationAsRandomVariable(final int tenor, final double first, final double second, final AnalyticModel model, final String discountIndex) throws CalculationException {
		switch(tenor) {
		case 1: return get1MCorrelation(first,second,model);
		case 3: return get3MCorrelationAsRandomVariable(first,second,model);
		case 6: return get6MCorrelationAsRandomVariable(first,second,model);
		default: throw new CalculationException("Unsupported tenor for 3M/6M correlation inference.");
		}
	}

	private static boolean sameIdentities(final Map<String,?> previous, final Map<String,?> current) {
		if(previous == null || previous.size() != current.size()) { return false; }
		for(final Map.Entry<String,?> entry : previous.entrySet()) {
			if(current.get(entry.getKey()) != entry.getValue()) { return false; }
		}
		return true;
	}

	private static RandomVariable[][] copy(final RandomVariable[][] matrix) {
		if(matrix == null) { return null; }
		final RandomVariable[][] result = new RandomVariable[matrix.length][];
		for(int i=0; i<matrix.length; i++) { result[i] = matrix[i].clone(); }
		return result;
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double get6MCorrelation(final double firstForwardFixingTimeVectorInYears, final double secondForwardFixingTimeVectorInYears, final AnalyticModel analyticModel) throws CalculationException {
		return ScalarAdapter.toDouble(get6MCorrelationAsRandomVariable(firstForwardFixingTimeVectorInYears, secondForwardFixingTimeVectorInYears, analyticModel));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double get3MCorrelation(final double firstForwardFixingTimeVectorInYears, final double secondForwardFixingTimeVectorInYears, final AnalyticModel analyticModel) throws CalculationException {
		return ScalarAdapter.toDouble(get3MCorrelationAsRandomVariable(firstForwardFixingTimeVectorInYears, secondForwardFixingTimeVectorInYears, analyticModel));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double[][] getiCap3MCapletVolMatrix() {
		return ScalarAdapter.toDoubleArray(getiCap3MCapletVolMatrixAsRandomVariable());
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double[][] getiCap6MCapletVolMatrix() {
		return ScalarAdapter.toDoubleArray(getiCap6MCapletVolMatrixAsRandomVariable());
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double[][] getCorrelationMatrix3M() {
		return ScalarAdapter.toDoubleArray(getCorrelationMatrix3MAsRandomVariable());
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double[][] getCorrelationMatrix6M() {
		return ScalarAdapter.toDoubleArray(getCorrelationMatrix6MAsRandomVariable());
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getCorrelation(final int oldTenor, final double firstForwardFixingTimeVectorInYears, final double secondForwardFixingTimeVectorInYears, final AnalyticModel analyticModel, final String indexForDiscount) throws CalculationException {
		return ScalarAdapter.toDouble(getCorrelationAsRandomVariable(oldTenor, firstForwardFixingTimeVectorInYears, secondForwardFixingTimeVectorInYears, analyticModel, indexForDiscount));
	}
}
