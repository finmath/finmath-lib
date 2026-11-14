package net.finmath.marketdata2.model.volatility.caplet.tenorconversion;

import net.finmath.exception.CalculationException;
import net.finmath.marketdata2.model.AnalyticModel;
import net.finmath.stochastic.RandomVariable;

/** Supplies selected RV correlations for the indicated forward observations. */
@FunctionalInterface
public interface CorrelationProvider {
	/**
	 * @param tenor Forward tenor in months.
	 * @param firstFixingTime First passive fixing time.
	 * @param secondFixingTime Second passive fixing time.
	 * @param model Valuation snapshot.
	 * @param discountIndex Discount index identifier.
	 * @return Forward correlation retaining selected economic input dependencies.
	 * @throws CalculationException If the requested correlation is not identified or valid.
	 */
	RandomVariable getCorrelation(int tenor, double firstFixingTime, double secondFixingTime, AnalyticModel model, String discountIndex) throws CalculationException;
}
