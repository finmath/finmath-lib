package net.finmath.marketdata.model.volatility.caplet;

import net.finmath.marketdata.internal.ScalarAdapter;

import net.finmath.stochastic.RandomVariable;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;

/**
 * This class is a container for all the cap data needed to perform the caplet bootstrapping.
 *
 * Numeric quotes, strike nodes and displacement retain selected RV dependencies.
 * Array getters are defensive. The explicit setter mutates this container only;
 * consumers needing a stable calibration definition should retain snapshot().
 * Dates, currency, expiry and tenor counts remain passive metadata.
 *
 * @author Daniel Willhalm
 * @author Christian Fries (review and fixes)
 */
public class CapVolMarketData {

	private final CapTenorStructure capTenorStructure;
	private final double[] expiryVectorInYears;
	private final int[] expiryVectorInMonths;
	private final RandomVariable[] strikeVector;
	private final RandomVariable[][] capVolatilities;
	private final RandomVariable shift;
	private final int underlyingTenorInMonths;
	private final int tenorChangeTimeInMonths;
	private final int underlyingTenorInMonthsBeforeChange;
	private final String index;
	private final String indexBeforeChange;
	private final String discountIndex;

	/**
	 * The constructor of the cap volatility market data class.
	 * In case the underlying tenor changes throughout the expiry dates two indexes
	 * and tenors are submitted as parameters.
	 *
	 * @param shift The shift of the volatilities.
	 * @param underlyingTenorInMonths The underlying tenor in months.
	 * @param underlyingTenorInMonthsBeforeChange The underlying tenor in months before the tenor change.
	 * @param capVolatilities The matrix with cap volatilities as entries.
	 * @param expiryVectorInMonths The expiry dates given in months.
	 * @param strikeVector The caplet strikes.
	 * @param index The forward curve index.
	 * @param indexBeforeChange The forward curve index before the tenor change.
	 * @param discountIndex The discount curve index.
	 * @param capTenorStructure Enum that determines the currency.
	 * @param tenorChangeTimeInMonths The time in months after which the tenor changes.
	 */
	public CapVolMarketData(
			final String index,
			final String discountIndex,
			final String indexBeforeChange,
			final CapTenorStructure capTenorStructure,
			final int[] expiryVectorInMonths,
			final RandomVariable[] strikeVector,
			final RandomVariable[][] capVolatilities,
			final RandomVariable shift,
			final int underlyingTenorInMonths,
			final int tenorChangeTimeInMonths,
			final int underlyingTenorInMonthsBeforeChange) {
		super();
		this.capTenorStructure = capTenorStructure;
		this.expiryVectorInMonths = expiryVectorInMonths.clone();
		this.strikeVector = strikeVector.clone();
		this.capVolatilities = copy(capVolatilities);
		this.shift = shift;
		this.underlyingTenorInMonths = underlyingTenorInMonths;
		this.tenorChangeTimeInMonths = tenorChangeTimeInMonths;
		this.underlyingTenorInMonthsBeforeChange = underlyingTenorInMonthsBeforeChange;
		this.index = index;
		this.indexBeforeChange = indexBeforeChange;
		this.discountIndex = discountIndex;

		if(expiryVectorInMonths.length == 0 || strikeVector.length == 0 || expiryVectorInMonths.length != capVolatilities.length || underlyingTenorInMonths <= 0) {
			throw new IllegalArgumentException("Cap market-data dimensions and tenor must be positive and compatible.");
		}
		for(int row=0; row<capVolatilities.length; row++) {
			if(capVolatilities[row].length != strikeVector.length || expiryVectorInMonths[row] <= 0 || (row>0 && expiryVectorInMonths[row] <= expiryVectorInMonths[row-1])) {
				throw new IllegalArgumentException("Expiry dates must increase and volatility rows must match strikes.");
			}
			for(final RandomVariable volatility : capVolatilities[row]) { validateVolatility(volatility); }
		}
		for(int column=0; column<strikeVector.length; column++) {
			if(strikeVector[column] == null || !Double.isFinite(strikeVector[column].getMin()) || !Double.isFinite(strikeVector[column].getMax())
					|| (column>0 && strikeVector[column].getValues().sub(strikeVector[column-1].getValues()).getMin() <= 0)) {
				throw new IllegalArgumentException("Strike nodes must be finite and strictly increasing on every path.");
			}
		}
		if(shift == null || !Double.isFinite(shift.getMin()) || !Double.isFinite(shift.getMax())) {
			throw new IllegalArgumentException("Shift must be finite.");
		}

		expiryVectorInYears = new double[this.expiryVectorInMonths.length];
		for (int i = 0; i < this.expiryVectorInMonths.length; i++) {
			expiryVectorInYears[i] = (this.expiryVectorInMonths[i])/12.0;
		}
	}

	/**
	 * Overloaded constructor of the cap volatility market data class
	 * that assumes no tenor change.
	 *
	 * @param index The forward curve index.
	 * @param discountIndex The discount curve index.
	 * @param capVolatilities The matrix with cap volatilities as entries.
	 * @param expiryVectorInMonths The expiry dates given in months.
	 * @param strikeVector The caplet strikes.
	 * @param capTenorStructure Enum that determines the currency.
	 * @param shift The shift of the volatilities.
	 * @param underlyingTenorInMonths The underlying tenor in months.
	 */
	public CapVolMarketData(final String index, final String discountIndex, final CapTenorStructure capTenorStructure, final int[] expiryVectorInMonths, final RandomVariable[] strikeVector, final RandomVariable[][] capVolatilities, final RandomVariable shift, final int underlyingTenorInMonths) {
		this(index, discountIndex, null, capTenorStructure, expiryVectorInMonths, strikeVector, capVolatilities, shift, underlyingTenorInMonths, 0, underlyingTenorInMonths);
	}

	/**
	 * Convenience construction with a passive strike grid and shift.
	 * @param index Forward index.
	 * @param discountIndex Discount index.
	 * @param structure Currency.
	 * @param expiries Expiries in months.
	 * @param strikes Passive strike grid.
	 * @param volatilities Selected volatility inputs.
	 * @param shift Passive displacement.
	 * @param tenor Underlying tenor in months.
	 */
	public CapVolMarketData(final String index, final String discountIndex, final CapTenorStructure structure,
			final int[] expiries, final double[] strikes, final RandomVariable[][] volatilities, final double shift, final int tenor) {
		this(index, discountIndex, structure, expiries, variables(strikes), volatilities, new RandomVariableFromDoubleArray(shift), tenor);
	}

	/**
	 * Convenience construction with a passive grid and displacement and tenor change.
	 * @param index Forward index.
	 * @param discountIndex Discount index.
	 * @param indexBeforeChange Forward index before the change.
	 * @param structure Currency.
	 * @param expiries Expiries in months.
	 * @param strikes Passive strike grid.
	 * @param volatilities Selected volatility inputs.
	 * @param shift Passive displacement.
	 * @param tenor Underlying tenor in months.
	 * @param change Change time in months.
	 * @param previousTenor Tenor before the change.
	 */
	public CapVolMarketData(final String index, final String discountIndex, final String indexBeforeChange, final CapTenorStructure structure,
			final int[] expiries, final double[] strikes, final RandomVariable[][] volatilities, final double shift, final int tenor, final int change, final int previousTenor) {
		this(index, discountIndex, indexBeforeChange, structure, expiries, variables(strikes), volatilities, new RandomVariableFromDoubleArray(shift), tenor, change, previousTenor);
	}

	/** @return A detached container snapshot retaining the selected RV identities. */
	public CapVolMarketData snapshot() {
		return new CapVolMarketData(index, discountIndex, indexBeforeChange, capTenorStructure, expiryVectorInMonths,
				strikeVector, capVolatilities, shift, underlyingTenorInMonths, tenorChangeTimeInMonths, underlyingTenorInMonthsBeforeChange);
	}

	private static RandomVariable[] variables(final double[] values) {
		final RandomVariable[] result = new RandomVariable[values.length];
		for(int i=0; i<values.length; i++) { result[i] = new RandomVariableFromDoubleArray(values[i]); }
		return result;
	}

	private static RandomVariable[][] copy(final RandomVariable[][] matrix) {
		final RandomVariable[][] result = new RandomVariable[matrix.length][];
		for(int i=0; i<matrix.length; i++) { result[i] = matrix[i].clone(); }
		return result;
	}

	private static void validateVolatility(final RandomVariable value) {
		if(value == null || !(value.getMin() >= 0) || !Double.isFinite(value.getMax())) {
			throw new IllegalArgumentException("Volatilities must be finite and nonnegative on every path.");
		}
	}

	public RandomVariable getCapVolDataAsRandomVariable(final int expiry, final double strike) {
		final int row = getRowIndex(expiry), column = getColumnIndex(strike);
		if(row<0 || column<0) { throw new IllegalArgumentException("Expiry/strike quote is not present in this market data."); }
		return capVolatilities[row][column];
	}

	public RandomVariable getCapVolDataAsRandomVariable(final int i, final int j) {
		return capVolatilities[i][j];
	}

	public RandomVariable getShiftAsRandomVariable() {
		return shift;
	}

	public int getNumberOfStrikes() {
		return strikeVector.length;
	}

	public int getNumberOfExpiryDates() {
		return expiryVectorInMonths.length;
	}

	public int getMaxExpiryInMonths() {
		return expiryVectorInMonths[expiryVectorInMonths.length-1];
	}

	public double getMaxExpiryInYears() {
		return expiryVectorInYears[expiryVectorInYears.length-1];
	}

	public int getExpiryInMonths(final int i) {
		return expiryVectorInMonths[i];
	}

	public double getExpiryInYears(final int i) {
		return expiryVectorInYears[i];
	}

	public RandomVariable[][] getVolMatrixAsRandomVariable() {
		return copy(capVolatilities);
	}

	public RandomVariable[] getStrikeVectorAsRandomVariable() {
		return strikeVector.clone();
	}

	public int[] getExpiryVectorInMonths() {
		return expiryVectorInMonths.clone();
	}

	public double[] getExpiryVectorInYears() {
		return expiryVectorInYears.clone();
	}

	public int getRowIndex(final int expiryInMonths) {
		for (int i = 0; i < expiryVectorInMonths.length; i++) {
			if (expiryVectorInMonths[i]==expiryInMonths) {
				return i;
			}
		}
		return -1;
	}

	public RandomVariable getStrikeAsRandomVariable(final int j) {
		return strikeVector[j];
	}

	public int getColumnIndex(final double strike) {
		for (int j = 0; j < strikeVector.length; j++) {
			// Explicit metadata lookup boundary; economic strike arithmetic uses the original RV.
			if(!strikeVector[j].isDeterministic()) { throw new IllegalArgumentException("Use column indices with scenario-valued strike grids."); }
			if (strikeVector[j].doubleValue()==strike) {
				return j;
			}
		}
		return -1;
	}

	public CapTenorStructure getCapTenorStructure() {
		return capTenorStructure;
	}

	public int getUnderlyingTenorInMonths() {
		return underlyingTenorInMonths;
	}

	public int getUnderlyingTenorInMonthsBeforeChange() {
		return underlyingTenorInMonthsBeforeChange;
	}

	public int getTenorChangeTimeInMonths() {
		return tenorChangeTimeInMonths;
	}

	public String getIndex() {
		return index;
	}

	public String getIndexBeforeChange() {
		return indexBeforeChange;
	}

	public String getDiscountIndex() {
		return discountIndex;
	}

	public void setCapVolMatrixEntry(final int i, final int j, final RandomVariable newValue) {
		validateVolatility(newValue);
		capVolatilities[i][j] = newValue;
	}

	public static String getOffsetCodeFromIndex(final String index) {
		final String[] split = index.split("(?<=\\D)(?=\\d)");
		return split[split.length-1];
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public CapVolMarketData(
			final String index,
			final String discountIndex,
			final String indexBeforeChange,
			final CapTenorStructure capTenorStructure,
			final int[] expiryVectorInMonths,
			final double[] strikeVector,
			final double[][] capVolatilities,
			final double shift,
			final int underlyingTenorInMonths,
			final int tenorChangeTimeInMonths,
			final int underlyingTenorInMonthsBeforeChange) {
		this(index, discountIndex, indexBeforeChange, capTenorStructure, expiryVectorInMonths, strikeVector, ScalarAdapter.toRandomVariableArray(capVolatilities), shift, underlyingTenorInMonths, tenorChangeTimeInMonths, underlyingTenorInMonthsBeforeChange);
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public CapVolMarketData(final String index, final String discountIndex, final CapTenorStructure capTenorStructure, final int[] expiryVectorInMonths, final double[] strikeVector, final double[][] capVolatilities, final double shift, final int underlyingTenorInMonths) {
		this(index, discountIndex, capTenorStructure, expiryVectorInMonths, strikeVector, ScalarAdapter.toRandomVariableArray(capVolatilities), shift, underlyingTenorInMonths);
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getCapVolData(final int expiry, final double strike) {
		return ScalarAdapter.toDouble(getCapVolDataAsRandomVariable(expiry, strike));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getCapVolData(final int i, final int j) {
		return ScalarAdapter.toDouble(getCapVolDataAsRandomVariable(i, j));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getShift() {
		return ScalarAdapter.toDouble(getShiftAsRandomVariable());
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double[][] getVolMatrix() {
		return ScalarAdapter.toDoubleArray(getVolMatrixAsRandomVariable());
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double[] getStrikeVector() {
		return ScalarAdapter.toDoubleArray(getStrikeVectorAsRandomVariable());
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public double getStrike(final int j) {
		return ScalarAdapter.toDouble(getStrikeAsRandomVariable(j));
	}

	/** Compatibility adapter delegating to the random-variable implementation. */
	public void setCapVolMatrixEntry(final int i, final int j, final double newValue) {
		setCapVolMatrixEntry(i, j, ScalarAdapter.toRandomVariable(newValue));
	}
}
