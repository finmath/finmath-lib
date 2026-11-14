package net.finmath.marketdata2.products;

import java.time.LocalDateTime;

import net.finmath.modelling.ProductDescriptor;
import net.finmath.stochastic.RandomVariable;
import net.finmath.time.Schedule;

/**
 * Dependency-preserving swap-leg description. Unlike the primitive descriptor,
 * economically variable amounts are RVs. Copies preserve leaf identity, not just
 * numerical values. This snapshot shares its schedule (which must be immutable)
 * and RV graph with the product and should be released with that calculation.
 */
public final class SwapLegDescriptor implements ProductDescriptor {
	private final LocalDateTime cashFlowEffectiveDate;
	private final Schedule schedule;
	private final String forwardCurveName;
	private final RandomVariable[] notionals;
	private final RandomVariable[] spreads;
	private final String discountCurveName;
	private final String resetCurveName;
	private final boolean notionalExchanged;

	SwapLegDescriptor(final LocalDateTime cashFlowEffectiveDate, final Schedule schedule, final String forwardCurveName,
			final RandomVariable[] notionals, final RandomVariable[] spreads, final String discountCurveName,
			final String resetCurveName, final boolean notionalExchanged) {
		this.cashFlowEffectiveDate = cashFlowEffectiveDate;
		this.schedule = schedule;
		this.forwardCurveName = forwardCurveName;
		this.notionals = notionals.clone();
		this.spreads = spreads.clone();
		this.discountCurveName = discountCurveName;
		this.resetCurveName = resetCurveName;
		this.notionalExchanged = notionalExchanged;
	}

	@Override
	public Integer version() { return 1; }
	@Override
	public String name() { return "RandomVariable Interest Rate Swap Leg"; }
	public RandomVariable[] getNotionals() { return notionals.clone(); }
	public RandomVariable[] getSpreads() { return spreads.clone(); }
	public Schedule getSchedule() { return schedule; }
	public String getForwardCurveName() { return forwardCurveName; }
	public String getDiscountCurveName() { return discountCurveName; }
	public String getDiscountCurveForNotionalResetName() { return resetCurveName; }
	public boolean isNotionalExchanged() { return notionalExchanged; }
	public LocalDateTime getCashFlowEffectiveDate() { return cashFlowEffectiveDate; }

	/** @return A product with the same economic data and active input identities. */
	public SwapLeg toProduct() {
		return new SwapLeg(cashFlowEffectiveDate, schedule, forwardCurveName, notionals, spreads, discountCurveName, resetCurveName, notionalExchanged);
	}
}
