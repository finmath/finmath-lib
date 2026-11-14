package net.finmath.marketdata2.products;

import net.finmath.modelling.ProductDescriptor;

/**
 * Dependency-preserving swap description. The leg descriptors retain their RV
 * identities and must be released with the calculation when graphs are no longer
 * needed. This is the RV counterpart of InterestRateSwapProductDescriptor.
 */
public final class SwapDescriptor implements ProductDescriptor {
	private final ProductDescriptor receiver;
	private final ProductDescriptor payer;

	/** @param receiver Receiver leg description. @param payer Payer leg description. */
	public SwapDescriptor(final ProductDescriptor receiver, final ProductDescriptor payer) {
		if(receiver==null || payer==null) { throw new IllegalArgumentException("Swap leg descriptors are required."); }
		this.receiver=receiver;
		this.payer=payer;
	}
	@Override
	public Integer version() { return 1; }
	@Override
	public String name() { return "RandomVariable Interest Rate Swap"; }
	/** @return Receiver description retaining selected active inputs. */
	public ProductDescriptor getLegReceiver() { return receiver; }
	/** @return Payer description retaining selected active inputs. */
	public ProductDescriptor getLegPayer() { return payer; }
	/** @return Reconstructed standard swap. Custom leg descriptors require their own product factory. */
	public Swap toProduct() { return new Swap(product(receiver),product(payer)); }
	private static AnalyticProduct product(final ProductDescriptor descriptor) {
		if(descriptor instanceof SwapLegDescriptor) { return ((SwapLegDescriptor)descriptor).toProduct(); }
		if(descriptor instanceof SwapDescriptor) { return ((SwapDescriptor)descriptor).toProduct(); }
		throw new IllegalArgumentException("Custom leg descriptor requires a corresponding product factory.");
	}
}
