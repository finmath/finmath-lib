package net.finmath.marketdata.model.volatilities;

import net.finmath.marketdata.internal.ScalarAdapter;

import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

import java.time.LocalDate;
import java.util.HashMap;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;

/**
 * An option quote surface with the ability to query option quotes for different strikes and maturities.
 *
 * The surface is constructed as a collection of smiles. The choice of this dimension is convenient in view of calibration via FFT methods.
 *
 * This class does not perform any interpolation of market quotes. It merely represents a container of information.
 *
 * The class provides also the ability to perform the conversion among different quoting conventions and hence can be used both for a calibration on prices or implied volatilities.
 *
 * Normal, lognormal and price conversions preserve quote, stored strike and curve
 * dependencies through explicit first-order option rules. Dates and maturity remain
 * passive. Numerical node keys are snapshot lookup coordinates; selected RV node
 * identities are retained. Returned containers are defensive copies.
 *
 * @author Alessandro Gnoatto
 */
public class OptionSurfaceData {

	private final String underlying;
	private final LocalDate referenceDate;
	private final DiscountCurve discountCurve; //\exp(-r*T) needed e.g. for application of the B&S formula
	private final DiscountCurve equityForwardCurve; //S0*\exp((r-d)*T)
	private final QuotingConvention convention; //either price or volatility (lognormal/normal)
	private final HashMap<Double, OptionSmileData> surface;
	private final double[] maturities;

	/**
	 * This is a very restrictive constructor that assumes that for each maturity we have the same number of option quotes.
	 *
	 * @param underlying The name of the underlying of this surface.
	 * @param referenceDate The reference date for this market data (t=0).
	 * @param strikes The vector of strikes.
	 * @param maturities The vector of maturities.
	 * @param values The matrix of values per (strike, maturity)
	 * @param convention The quoting convention (@see net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention).
	 * @param discountCurve A discount curve for discounting (funding/collateral rate).
	 * @param equityForwardCurve A the discount curve for forwarding (repo rate (e.g. funding minus dividents).
	 */
	public OptionSurfaceData(final String underlying, final LocalDate referenceDate, final double[] strikes,
			final double[] maturities, final RandomVariable[][] values, final QuotingConvention convention, final DiscountCurve discountCurve,
			final DiscountCurve equityForwardCurve) {
		this(underlying,referenceDate,passiveStrikes(strikes),maturities,values,convention,discountCurve,equityForwardCurve);
	}

	/**
	 * Construct a rectangular quote surface with selected deterministic stored strikes.
	 * @param underlying Underlying identity.
	 * @param referenceDate Time origin.
	 * @param strikes Selected deterministic node strikes.
	 * @param maturities Passive expiry coordinates.
	 * @param values Quotes indexed by strike then maturity.
	 * @param convention Quote units.
	 * @param discountCurve Discount curve.
	 * @param equityForwardCurve Forward level curve.
	 */
	public OptionSurfaceData(final String underlying, final LocalDate referenceDate, final RandomVariable[] strikes,
			final double[] maturities, final RandomVariable[][] values, final QuotingConvention convention, final DiscountCurve discountCurve,
			final DiscountCurve equityForwardCurve) {
		if(strikes.length != values.length || maturities.length != values[0].length ) {
			throw new IllegalArgumentException("Inconsistent number of strikes, maturities or values");
		}else {
			surface = new HashMap<>();

			for(int j = 0; j< maturities.length; j++) {

				final RandomVariable[] valuesOfInterest = new RandomVariable[strikes.length];

				for(int i= 0; i< strikes.length; i++) {
					valuesOfInterest[i] = values[i][j];
				}

				final OptionSmileData jthSmile = new OptionSmileData(underlying, referenceDate, strikes, maturities[j], valuesOfInterest, convention);
				surface.put(maturities[j],jthSmile);
			}

			this.underlying = underlying;
			this.referenceDate = referenceDate;
			this.discountCurve = discountCurve;
			this.equityForwardCurve = equityForwardCurve;
			this.convention = convention;
			this.maturities = maturities.clone();

		}
	}

	private static RandomVariable[] passiveStrikes(final double[] strikes) {
		final RandomVariable[] result = new RandomVariable[strikes.length];
		for(int i=0;i<strikes.length;i++) { result[i]=new Scalar(strikes[i]); }
		return result;
	}


	/**
	 * Creates an equity option surface from an array of smiles.
	 *
	 * @param smiles The option smile data.
	 * @param discountCurve A discount curve for discounting (funding/collateral rate).
	 * @param equityForwardCurve A the discount curve for forwarding (repo rate (e.g. funding minus dividents).
	 */
	public OptionSurfaceData(final OptionSmileData[] smiles, final DiscountCurve discountCurve,
			final DiscountCurve equityForwardCurve) {

		final OptionSmileData firstSmile = smiles[0];
		final String myUnderlying = firstSmile.getUnderlying();
		final LocalDate myReferenceDate = firstSmile.getReferenceDate();
		final QuotingConvention myConvention = firstSmile.getSmile().get(firstSmile.getStrikes()[0]).getConvention();

		final HashMap<Double, OptionSmileData> mySurface = new HashMap<>();
		final double[] mats = new double[smiles.length];

		for(int t = 0; t<smiles.length;t++) {
			final double maturity = smiles[t].getMaturity();
			mats[t] = maturity;

			if(!(java.util.Objects.equals(smiles[t].getReferenceDate(), myReferenceDate))) {
				throw new IllegalArgumentException("All reference dates must be equal");
			}

			if(!(java.util.Objects.equals(smiles[t].getUnderlying(), myUnderlying))) {
				throw new IllegalArgumentException("Option must be written on the same underlying");
			}

			final QuotingConvention testConvention = smiles[t].getSmile().get(smiles[t].getStrikes()[0]).getConvention();
			if(!(testConvention.equals(myConvention))) {
				throw new IllegalArgumentException("Convention must be the same for all points in the surface");
			}

			mySurface.put(maturity, smiles[t]);
		}
		underlying = myUnderlying;
		referenceDate = myReferenceDate;
		this.discountCurve = discountCurve;
		this.equityForwardCurve = equityForwardCurve;
		surface = mySurface;
		convention = myConvention;
		maturities = mats;

	}

	public DiscountCurve getDiscountCurve() {
		return discountCurve;
	}

	public DiscountCurve getEquityForwardCurve() {
		return equityForwardCurve;
	}


	public String getName() {
		return underlying;
	}

	public LocalDate getReferenceDate() {
		return referenceDate;
	}

	public QuotingConvention getQuotingConvention() {
		return convention;
	}

	public HashMap<Double, OptionSmileData> getSurface(){
		return new HashMap<>(surface);
	}

	public double[] getMaturities() {
		return maturities.clone();
	}

	public RandomVariable getValueAsRandomVariable(final double maturity, final double strike){
		return getValueAsRandomVariable(maturity, strike, convention);
	}


	public RandomVariable getValueAsRandomVariable(final double maturity, final double strike, final QuotingConvention quotingConvention)  {

		return getValueAsRandomVariable(null,maturity,strike,quotingConvention);
	}


	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double maturity, final double strike,
			final QuotingConvention quotingConvention) {
		final OptionSmileData smile = surface.get(maturity);
		if(smile == null || smile.getOption(strike) == null) { throw new IllegalArgumentException("No quote at requested maturity/strike."); }
		final OptionData option = smile.getOption(strike);
		return convertQuoteAsRandomVariable(model, maturity, option.getStrikeAsRandomVariable(), option.getValueAsRandomVariable(), quotingConvention);
	}

	/**
	 * Convert a quote with selected dependencies; normal/lognormal conversions are
	 * routed through price, using an explicit first-order pricing/inversion rule.
	 * @param model Optional curve context.
	 * @param maturity Option maturity.
	 * @param strike Selected strike.
	 * @param value Quote in this surface's convention.
	 * @param target Requested convention.
	 * @return Converted quote with all selected first-order dependencies.
	 */
	protected RandomVariable convertQuoteAsRandomVariable(final AnalyticModel model, final double maturity, final RandomVariable strike,
			final RandomVariable value, final QuotingConvention target) {
		if(target == convention) { return value; }
		if(discountCurve == null || equityForwardCurve == null) { throw new IllegalArgumentException("Quote conversion requires discount and forward curves."); }
		final RandomVariable forward = equityForwardCurve.getValueAsRandomVariable(model, maturity);
		final RandomVariable payoff = discountCurve.getValueAsRandomVariable(model, maturity);
		final RandomVariable price = convention == QuotingConvention.PRICE ? value
				: OptionQuoteConversion.price(forward, value, maturity, strike, payoff, convention == QuotingConvention.VOLATILITYLOGNORMAL);
		return target == QuotingConvention.PRICE ? price
				: OptionQuoteConversion.impliedVolatility(forward, price, maturity, strike, payoff, target == QuotingConvention.VOLATILITYLOGNORMAL);
	}

	public OptionSmileData getSmile(final double maturity) {
		return surface.get(maturity);
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public OptionSurfaceData(final String underlying, final LocalDate referenceDate, final double[] strikes,
			final double[] maturities, final double[][] values, final QuotingConvention convention, final DiscountCurve discountCurve,
			final DiscountCurve equityForwardCurve) {
		this(underlying, referenceDate, strikes, maturities, ScalarAdapter.toRandomVariableArray(values), convention, discountCurve, equityForwardCurve);
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getValue(final double maturity, final double strike) {
		return ScalarAdapter.toDouble(getValueAsRandomVariable(maturity, strike));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getValue(final double maturity, final double strike, final QuotingConvention quotingConvention) {
		return ScalarAdapter.toDouble(getValueAsRandomVariable(maturity, strike, quotingConvention));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getValue(final AnalyticModel model, final double maturity, final double strike,
			final QuotingConvention quotingConvention) {
		return ScalarAdapter.toDouble(getValueAsRandomVariable(model, maturity, strike, quotingConvention));
	}
}
