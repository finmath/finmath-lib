package net.finmath.marketdata.model;

import java.io.Serializable;

/**
 * A graph-free economic input identifier and its declared numerical unit.
 * Identity includes both fields: the same label expressed in bp and decimal-rate
 * units denotes two distinct coordinates, not an implicit unit conversion.
 * Use an explicit random-variable multiplication to convert a coordinate
 * while preserving its sensitivity unit. Display coordinates escape
 * percent and slash so distinct pairs cannot have identical display labels.
 */
public final class MarketInput implements Serializable {
	private static final long serialVersionUID = 1L;
	private final String identifier;
	private final String unit;

	/**
	 * @param identifier Stable economic identifier, independent of any AAD node.
	 * @param unit Numerical input unit, for example decimal-rate or discount-factor.
	 */
	public MarketInput(final String identifier, final String unit) {
		if(identifier == null || identifier.trim().isEmpty() || unit == null || unit.trim().isEmpty()) {
			throw new IllegalArgumentException("An economic input requires an identifier and unit.");
		}
		this.identifier = identifier;
		this.unit = unit;
	}
	/** @return Stable economic identifier. */
	public String getIdentifier() { return identifier; }
	/** @return Declared numerical unit. */
	public String getUnit() { return unit; }
	/** @return A display coordinate including its unit. */
	public String getCoordinate() { return escape(identifier) + "/" + escape(unit); }
	private static String escape(final String text) { return text.replace("%","%25").replace("/","%2F"); }
	@Override
	public boolean equals(final Object other) {
		if(this == other) { return true; }
		if(!(other instanceof MarketInput)) { return false; }
		final MarketInput input = (MarketInput)other;
		return identifier.equals(input.identifier) && unit.equals(input.unit);
	}
	@Override
	public int hashCode() { return 31*(31+identifier.hashCode())+unit.hashCode(); }
	@Override
	public String toString() { return getCoordinate(); }
}
