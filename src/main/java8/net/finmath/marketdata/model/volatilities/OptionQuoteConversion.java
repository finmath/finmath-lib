package net.finmath.marketdata.model.volatilities;

import net.finmath.functions.AnalyticFormulas;
import net.finmath.functions.NormalDistribution;
import net.finmath.montecarlo.RandomVariableFromDoubleArray;
import net.finmath.montecarlo.automaticdifferentiation.RandomVariableDifferentiable;
import net.finmath.stochastic.RandomVariable;

/**
 * Black/Bachelier call prices and implied volatilities with explicit first-order rules.
 * Primitive kernels are evaluated independently on each path. Their analytic partials
 * are attached by a local linearization, preserving active forward, volatility/price,
 * strike and payoff-unit dependencies. This is a first-order boundary, not a
 * higher-order AD implementation. Maturity is passive.
 *
 * <p>Zero maturity/volatility prices use intrinsic value, with half delta at the
 * money and the right volatility derivative at zero volatility. Implied volatility
 * requires positive maturity, positive payoff unit and, for selected inputs, a price strictly above intrinsic,
 * and vega greater than 1E-14 in price units. Passive intrinsic prices return the
 * conventional minimum implied volatility zero; this is a value-only reporting
 * convention, not a valid derivative at an unidentifiable inversion. Invalid or degenerate inversions throw
 * rather than returning an unqualified gradient. Black inversion additionally
 * requires positive forward/strike and price below the forward payoff.</p>
 */
public final class OptionQuoteConversion {
	private OptionQuoteConversion() { }

	/**
	 * Price a call using Black or Bachelier.
	 * @param forward Forward observation.
	 * @param volatility Volatility in decimal lognormal or absolute normal units.
	 * @param maturity Passive option maturity.
	 * @param strike Strike (may be active for calibration).
	 * @param payoffUnit Discount factor times accrual/notional.
	 * @param lognormal True for Black, false for Bachelier.
	 * @return Price with connected first-order partials.
	 */
	public static RandomVariable price(final RandomVariable forward, final RandomVariable volatility, final double maturity,
			final RandomVariable strike, final RandomVariable payoffUnit, final boolean lognormal) {
		return evaluate(forward, volatility, maturity, strike, payoffUnit, lognormal, false);
	}

	/**
	 * Invert a call price using implicit differentiation of the pricing equation.
	 * @param forward Forward observation.
	 * @param price Option price.
	 * @param maturity Passive positive maturity.
	 * @param strike Strike.
	 * @param payoffUnit Discount factor times accrual/notional.
	 * @param lognormal True for Black, false for Bachelier.
	 * @return Implied volatility with dSigma=(dPrice-dV/dF dF-dV/dK dK-dV/dU dU)/vega.
	 */
	public static RandomVariable impliedVolatility(final RandomVariable forward, final RandomVariable price, final double maturity,
			final RandomVariable strike, final RandomVariable payoffUnit, final boolean lognormal) {
		return evaluate(forward, price, maturity, strike, payoffUnit, lognormal, true);
	}

	private static RandomVariable evaluate(final RandomVariable forward, final RandomVariable value, final double maturity,
			final RandomVariable strike, final RandomVariable payoffUnit, final boolean lognormal, final boolean inverse) {
		if(!Double.isFinite(maturity) || maturity < 0 || (inverse && maturity == 0)) {
			throw new IllegalArgumentException("Invalid option maturity.");
		}
		final RandomVariable[] inputs = {forward, value, strike, payoffUnit};
		int paths = 1;
		double time = Double.NEGATIVE_INFINITY;
		boolean deterministic = true;
		boolean active = false;
		for(final RandomVariable input : inputs) {
			if(input == null) { throw new IllegalArgumentException("Null option input."); }
			active |= input instanceof RandomVariableDifferentiable;
			if(!input.isDeterministic()) {
				if(!deterministic && paths != input.size()) { throw new IllegalArgumentException("Inconsistent scenario dimensions."); }
				deterministic = false;
				paths = input.size();
			}
			time = Math.max(time, input.getFiltrationTime());
		}
		final double[] values = new double[paths];
		final double[][] partials = new double[4][paths];
		for(int path=0; path<paths; path++) {
			final double f=forward.get(path), x=value.get(path), k=strike.get(path), unit=payoffUnit.get(path);
			if(!Double.isFinite(f) || !Double.isFinite(x) || !Double.isFinite(k) || !Double.isFinite(unit) || unit <= 0 || (lognormal && f <= 0)) {
				throw new IllegalArgumentException("Invalid option input on path " + path);
			}
			double sigma = x;
			if(inverse) {
				final double intrinsic = unit*Math.max(f-k,0);
				if(!active && x == intrinsic && (!lognormal || k > 0)) {
					// Passive reporting convention: zero is the smallest volatility consistent
					// with a rounded intrinsic price. Its derivative is not identified.
					values[path] = 0;
					continue;
				}
				if(x < intrinsic || (active && x == intrinsic) || (lognormal && (k<=0 || x>=unit*f))) {
					throw new IllegalArgumentException("Price outside strictly invertible option range on path " + path);
				}
				sigma = lognormal ? AnalyticFormulas.blackScholesOptionImpliedVolatility(f,maturity,k,unit,x)
						: AnalyticFormulas.bachelierOptionImpliedVolatility(f,maturity,k,unit,x);
			}
			if(!Double.isFinite(sigma) || sigma < 0) { throw new IllegalArgumentException("Invalid volatility on path " + path); }
			final double[] kernel = kernel(f,sigma,maturity,k,unit,lognormal);
			for(final double entry : kernel) { if(!Double.isFinite(entry)) { throw new IllegalArgumentException("Nonfinite option kernel; rescale inputs on path " + path); } }
			if(inverse) {
				if((active && kernel[2] <= 1E-14) || Math.abs(kernel[0]-x)>1E-10*Math.max(1,Math.abs(x))) {
					throw new IllegalArgumentException("Ill-conditioned or unconverged volatility inversion on path " + path);
				}
				values[path] = sigma;
				if(!active) { continue; }
				partials[0][path] = -kernel[1]/kernel[2];
				partials[1][path] = 1/kernel[2];
				partials[2][path] = -kernel[3]/kernel[2];
				partials[3][path] = -kernel[4]/kernel[2];
			} else {
				values[path] = kernel[0];
				for(int i=0; i<4; i++) { partials[i][path] = kernel[i+1]; }
			}
		}
		// Passive scalar observations must not override a selected array backend.
		// For genuinely mixed backends follow their declared RV dispatch priority,
		// retaining input order at equal priority.
		RandomVariable backend=forward.getValues();
		for(final RandomVariable input:inputs) {
			final RandomVariable candidate=input.getValues();
			if(candidate instanceof RandomVariableDifferentiable) { throw new IllegalArgumentException("Differentiable backend must expose passive getValues() at the option-kernel boundary."); }
			if(candidate.getTypePriority()>backend.getTypePriority()) { backend=candidate; }
		}
		RandomVariable result = backend.mult(0).add(variable(time,values,deterministic));
		for(int i=0; i<inputs.length; i++) {
			if(inputs[i] instanceof RandomVariableDifferentiable) {
				// Explicit first-order primitive-kernel boundary. Never use determinism to remove activity.
				final RandomVariable underlying = ((RandomVariableDifferentiable)inputs[i]).getValues();
				if(underlying instanceof RandomVariableDifferentiable) { throw new IllegalArgumentException("Differentiable backend must expose passive getValues() at the option-kernel boundary."); }
				result = inputs[i].sub(underlying).mult(variable(time,partials[i],deterministic)).add(result);
			}
		}
		return result;
	}

	private static RandomVariable variable(final double time, final double[] values, final boolean deterministic) {
		return deterministic ? new RandomVariableFromDoubleArray(time,values[0]) : new RandomVariableFromDoubleArray(time,values);
	}

	private static double[] kernel(final double f, final double sigma, final double maturity, final double k, final double unit, final boolean black) {
		final double rootTime=Math.sqrt(maturity), standardDeviation=sigma*rootTime;
		if(standardDeviation == 0 || (black && k <= 0)) {
			final double delta = f>k ? 1 : f<k ? 0 : 0.5;
			final double vega = f==k ? unit*rootTime*(black ? f : 1)/Math.sqrt(2*Math.PI) : 0;
			return new double[] {unit*Math.max(f-k,0),unit*delta,vega,-unit*delta,Math.max(f-k,0)};
		}
		final double d1=black ? (Math.log(f)-Math.log(k))/standardDeviation+standardDeviation/2 : (f-k)/standardDeviation;
		final double d2=black ? d1-standardDeviation : d1;
		final double n1=NormalDistribution.cumulativeDistribution(d1), n2=NormalDistribution.cumulativeDistribution(d2);
		final double density=Math.exp(-d1*d1/2)/Math.sqrt(2*Math.PI);
		final double undiscounted=black ? f*n1-k*n2 : (f-k)*n1+standardDeviation*density;
		return new double[] {unit*undiscounted,unit*n1,unit*rootTime*density*(black ? f : 1),-unit*n2,undiscounted};
	}
}
