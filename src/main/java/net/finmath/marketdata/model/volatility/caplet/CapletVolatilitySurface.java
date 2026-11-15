package net.finmath.marketdata.model.volatility.caplet;

import net.finmath.marketdata.internal.ScalarAdapter;

import java.time.LocalDate;
import java.util.Arrays;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.marketdata.model.volatilities.AbstractVolatilitySurface;
import net.finmath.marketdata.model.volatility.caplet.smile.LinearSmileInterpolater;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

/**
 * Caplet matrix surface with nearest-maturity smiles and iso-moneyness adjustment
 * between maturity nodes. Maturity selection is passive; ties select the earlier
 * node. Strike nodes, query strike, quotes and the forward adjustment retain RV
 * dependencies. The no-model overload now honors quote conversion consistently.
 * Arrays are copied; no query graph is cached on the surface.
 */
public class CapletVolatilitySurface extends AbstractVolatilitySurface {
	private final RandomVariable[][] volatilities;
	private final double[] maturities;
	private final RandomVariable[] strikes;
	private final LinearSmileInterpolater smile;

	/** Creates a surface with selected strike-node and volatility inputs. */
	public CapletVolatilitySurface(final String name, final LocalDate referenceDate, final RandomVariable[][] volatilityMatrix,
			final double[] maturityVector, final RandomVariable[] strikeVector, final ForwardCurve forwardCurve,
			final QuotingConvention convention, final DiscountCurve discountCurve) {
		super(name, referenceDate, forwardCurve, discountCurve, convention, null);
		if(maturityVector.length == 0 || volatilityMatrix.length != maturityVector.length) { throw new IllegalArgumentException("Invalid caplet surface dimensions."); }
		maturities = maturityVector.clone();
		strikes = strikeVector.clone();
		volatilities = new RandomVariable[volatilityMatrix.length][];
		for(int i=0; i<maturities.length; i++) {
			if(!Double.isFinite(maturities[i]) || (i>0 && maturities[i] <= maturities[i-1])) { throw new IllegalArgumentException("Maturities must be finite and increasing."); }
			volatilities[i] = volatilityMatrix[i].clone();
		}
		smile = new LinearSmileInterpolater(volatilities, strikes);
	}
	/** Creates a surface with passive strike nodes. */
	public CapletVolatilitySurface(final String name, final LocalDate date, final RandomVariable[][] matrix, final double[] maturities, final double[] strikes, final ForwardCurve forward, final QuotingConvention convention, final DiscountCurve discount) {
		this(name, date, matrix, maturities, variables(strikes), forward, convention, discount);
	}
	/** Creates a flat volatility surface retaining the supplied leaf identity. */
	public CapletVolatilitySurface(final String name, final LocalDate date, final RandomVariable volatility, final double[] maturities, final RandomVariable[] strikes, final ForwardCurve forward, final QuotingConvention convention, final DiscountCurve discount) {
		this(name, date, flat(maturities.length, strikes.length, volatility), maturities, strikes, forward, convention, discount);
	}
	/** Creates a flat volatility surface with passive strike nodes. */
	public CapletVolatilitySurface(final String name, final LocalDate date, final RandomVariable volatility, final double[] maturities, final double[] strikes, final ForwardCurve forward, final QuotingConvention convention, final DiscountCurve discount) {
		this(name, date, volatility, maturities, variables(strikes), forward, convention, discount);
	}
	/** Creates a flat passive volatility surface. */
	public CapletVolatilitySurface(final String name, final LocalDate date, final double volatility, final double[] maturities, final double[] strikes, final ForwardCurve forward, final QuotingConvention convention, final DiscountCurve discount) {
		this(name, date, new Scalar(volatility), maturities, strikes, forward, convention, discount);
	}
	@Override
	public RandomVariable getValueAsRandomVariable(final double maturity, final double strike, final QuotingConvention convention) { return getValueAsRandomVariable(null, maturity, new Scalar(strike), convention); }
	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double maturity, final double strike, final QuotingConvention convention) { return getValueAsRandomVariable(model, maturity, new Scalar(strike), convention); }
	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double maturity, final RandomVariable strike, final QuotingConvention convention) {
		if(maturity <= 0) { return new Scalar(0); }
		int nearest = 0;
		for(int i=1; i<maturities.length; i++) { if(Math.abs(maturities[i]-maturity) < Math.abs(maturities[nearest]-maturity)) { nearest = i; } }
		RandomVariable query = strike;
		if(maturity != maturities[nearest]) {
			if(getForwardCurve() == null) { throw new IllegalArgumentException("Off-node maturity requires a forward curve for iso-moneyness adjustment."); }
			query = query.add(getForwardCurve().getForwardAsRandomVariable(model, maturities[nearest])).sub(getForwardCurve().getForwardAsRandomVariable(model, maturity));
		}
		final RandomVariable quote = smile.calculateInterpolatedExtrapolatedSmileVolatilityAsRandomVariable(query, nearest);
		return convertFromToAsRandomVariable(model, maturity, strike, quote, getQuotingConvention(), convention);
	}
	/** @return A defensive matrix sharing the immutable input RVs. */
	public RandomVariable[][] getVolatilityMatrixAsRandomVariable() {
		final RandomVariable[][] copy = new RandomVariable[volatilities.length][];
		for(int i=0; i<copy.length; i++) { copy[i] = volatilities[i].clone(); }
		return copy;
	}
	private static RandomVariable[] variables(final double[] values) {
		final RandomVariable[] result = new RandomVariable[values.length];
		for(int i=0; i<values.length; i++) { result[i] = new Scalar(values[i]); }
		return result;
	}
	private static RandomVariable[][] flat(final int rows, final int columns, final RandomVariable value) {
		final RandomVariable[][] result = new RandomVariable[rows][columns];
		for(final RandomVariable[] row : result) { Arrays.fill(row, value); }
		return result;
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public CapletVolatilitySurface(final String name, final LocalDate referenceDate, final double[][] volatilityMatrix, final double[] maturityVector, final double[] strikeVector, final ForwardCurve forwardCurve, final QuotingConvention volatilityConvention, final DiscountCurve discountCurve) {
		this(name, referenceDate, ScalarAdapter.toRandomVariableArray(volatilityMatrix), maturityVector, strikeVector, forwardCurve, volatilityConvention, discountCurve);
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getValue(final double maturity, final double strike, final QuotingConvention quotingConvention) {
		return ScalarAdapter.toDouble(getValueAsRandomVariable(maturity, strike, quotingConvention));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getValue(final AnalyticModel model, final double maturity, final double strike, final QuotingConvention quotingConvention) {
		return ScalarAdapter.toDouble(getValueAsRandomVariable(model, maturity, strike, quotingConvention));
	}
}
