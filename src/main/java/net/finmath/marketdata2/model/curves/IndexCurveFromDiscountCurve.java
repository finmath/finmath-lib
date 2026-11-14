/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 28 Oct 2014
 */

package net.finmath.marketdata2.model.curves;

import net.finmath.marketdata2.model.AnalyticModel;
import net.finmath.stochastic.RandomVariable;

/**
 * An index curve there the value at time t is given by indexValue / discountCurve.getValue(t).
 *
 * @author Christian Fries
 * @version 1.0
 */
public class IndexCurveFromDiscountCurve extends AbstractCurve implements Curve {

	private static final long serialVersionUID = -3760460344256117452L;

	private final RandomVariable indexValue;
	private final DiscountCurveInterface discountCurve;

	/**
	 * @param name The name of this curve.
	 * @param indexValue The index value at the discount curve's t=0, i.e., the reference date of the discount curve.
	 * @param discountCurve The discont curve.
	 */
	public IndexCurveFromDiscountCurve(final String name, final RandomVariable indexValue, final DiscountCurveInterface discountCurve) {
		super(name, discountCurve.getReferenceDate());

		this.indexValue = indexValue;
		this.discountCurve = discountCurve;
	}

	@Override
	public RandomVariable[] getParameter() {
		return discountCurve.getParameter();
	}

	@Override
	public void setParameter(final RandomVariable[] parameter) {
		discountCurve.setParameter(parameter);
	}

	@Override
	public RandomVariable getValue(final AnalyticModel model, final double time) {
		return indexValue.div(discountCurve.getDiscountFactor(model, time));
	}

	@Override
	public Curve getCloneForParameter(final RandomVariable[] parameter) throws CloneNotSupportedException {
		return new IndexCurveFromDiscountCurve(getName(), indexValue, (DiscountCurveInterface)discountCurve.getCloneForParameter(parameter));
	}

	@Override
	public CurveBuilder getCloneBuilder() throws CloneNotSupportedException {
		throw new CloneNotSupportedException();
	}
}
