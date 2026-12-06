package net.finmath.marketdata.model.volatilities;

import net.finmath.marketdata.internal.ScalarAdapter;

import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;

import net.finmath.marketdata.model.volatilities.VolatilitySurface.QuotingConvention;

/**
 * A collection of option prices or implied volatilities for a given maturity.
 *
 * This object is natural in conjunction with FFT methods that run over a whole smile for a fixed maturity.
 *
 * @author Alessandro Gnoatto
 *
 */
public class OptionSmileData{
	private final String underlying;
	private final LocalDate referenceDate;
	private final double[] strikes;
	private final RandomVariable[] strikeInputs;
	private final double maturity;
	private final HashMap<Double,OptionData> smile;

	public OptionSmileData(final String underlying, final LocalDate referenceDate, final double[] strikes, final double maturity, final RandomVariable[] values, final QuotingConvention convention){
		this(underlying,referenceDate,passiveStrikes(strikes),maturity,values,convention);
	}

	/**
	 * Construct a smile retaining selected deterministic node strikes. Map keys are
	 * numerical snapshots, while conversion and supported interpolation use the RVs.
	 * @param underlying Underlying identity.
	 * @param referenceDate Time origin.
	 * @param strikes Selected deterministic node strikes.
	 * @param maturity Passive expiry.
	 * @param values Selected quotes.
	 * @param convention Quote units.
	 */
	public OptionSmileData(final String underlying, final LocalDate referenceDate, final RandomVariable[] strikes, final double maturity, final RandomVariable[] values, final QuotingConvention convention){
		if(strikes.length != values.length) {
			throw new IllegalArgumentException("Number of strikes and market quotes does not coincide");
		}else {
			final int numberOfQuotes = strikes.length;
			smile = new HashMap<>();
			this.strikes = new double[numberOfQuotes];
			this.strikeInputs = strikes.clone();
			for(int i = 0; i< numberOfQuotes; i++) {
				final OptionData option = new OptionData(underlying, referenceDate, strikes[i],maturity,values[i], convention);
				this.strikes[i] = option.getStrikeAsDouble();
				if(smile.put(option.getStrikeAsDouble(),option) != null) { throw new IllegalArgumentException("Duplicate strike snapshot key."); }
			}
			this.underlying = underlying;
			this.referenceDate = referenceDate;
			this.maturity = maturity;
		}
	}

	public String getUnderlying() {
		return underlying;
	}

	public LocalDate getReferenceDate() {
		return referenceDate;
	}

	public double[] getStrikesAsDouble() {
		return strikes.clone();
	}

	/** @return Defensive array of original selected strike inputs. */
	public RandomVariable[] getStrikes() { return strikeInputs.clone(); }

	private static RandomVariable[] passiveStrikes(final double[] strikes) {
		final RandomVariable[] result = new RandomVariable[strikes.length];
		for(int i=0;i<strikes.length;i++) { result[i]=new Scalar(strikes[i]); }
		return result;
	}

	public double getMaturity() {
		return maturity;
	}

	public HashMap<Double, OptionData> getSmile() {
		return new HashMap<>(smile);
	}

	public OptionData getOption(final double strike) {
		return smile.get(strike);
	}

	@Override
	public String toString() {
		return "EquityOptionSmile [underlying=" + underlying + ", strikes=" + Arrays.toString(strikes)
		+ ", maturity=" + maturity + ", smile=" + smile + "]";
	}


	/** Compatibility adapter delegating to the random-variable implementation. */
	public OptionSmileData(final String underlying, final LocalDate referenceDate, final double[] strikes, final double maturity, final double[] values, final QuotingConvention convention) {
		this(underlying, referenceDate, strikes, maturity, ScalarAdapter.toRandomVariableArray(values), convention);
	}
}
