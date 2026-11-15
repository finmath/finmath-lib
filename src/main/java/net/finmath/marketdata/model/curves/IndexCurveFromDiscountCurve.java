/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 28 Oct 2014
 */

package net.finmath.marketdata.model.curves;

import net.finmath.marketdata.internal.ScalarAdapter;

import net.finmath.marketdata.model.AnalyticModel;
import net.finmath.stochastic.RandomVariable;

/**
 * An index curve there the value at time t is given by indexValue / discountCurve.getValueAsRandomVariable(t).
 *
 * @author Christian Fries
 * @version 1.0
 */
public class IndexCurveFromDiscountCurve extends AbstractCurve implements Curve {

	private static final long serialVersionUID = -3760460344256117452L;
	private static final java.io.ObjectStreamField[] serialPersistentFields = {
			new java.io.ObjectStreamField("indexValue",double.class),
			new java.io.ObjectStreamField("discountCurve",DiscountCurve.class),
			new java.io.ObjectStreamField("randomVariableIndexValue",RandomVariable.class)
	};

	private RandomVariable indexValue;
	private DiscountCurve discountCurve;

	/**
	 * @param name The name of this curve.
	 * @param indexValue The index value at the discount curve's t=0, i.e., the reference date of the discount curve.
	 * @param discountCurve The discont curve.
	 */
	public IndexCurveFromDiscountCurve(final String name, final RandomVariable indexValue, final DiscountCurve discountCurve) {
		super(name, discountCurve.getReferenceDate());

		this.indexValue = indexValue;
		this.discountCurve = discountCurve;
	}

	@Override
	public RandomVariable[] getParameterAsRandomVariable() {
		return discountCurve.getParameterAsRandomVariable();
	}

	@Override
	public void setParameter(final RandomVariable[] parameter) {
		discountCurve.setParameter(parameter);
	}

	@Override
	public RandomVariable getValueAsRandomVariable(final AnalyticModel model, final double time) {
		return indexValue.div(discountCurve.getDiscountFactorAsRandomVariable(model, time));
	}

	@Override
	public Curve getCloneForParameter(final RandomVariable[] parameter) throws CloneNotSupportedException {
		return new IndexCurveFromDiscountCurve(getName(), indexValue, (DiscountCurve)discountCurve.getCloneForParameter(parameter));
	}

	@Override
	public CurveBuilder getCloneBuilder() throws CloneNotSupportedException {
		throw new CloneNotSupportedException();
	}

	/** Legacy passive scalar adapter to the RV implementation. */
	public IndexCurveFromDiscountCurve(final String name, final double indexValue, final DiscountCurve discountCurve) { this(name, ScalarAdapter.toRandomVariable(indexValue), discountCurve); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double[] getParameter() { return ScalarAdapter.toDoubleArray(getParameterAsRandomVariable()); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public void setParameter(final double[] parameter) { setParameter(ScalarAdapter.toRandomVariableArray(parameter)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public double getValue(final AnalyticModel model, final double time) { return ScalarAdapter.toDouble(getValueAsRandomVariable(model, time)); }

	/** Legacy passive scalar adapter to the RV implementation. */
	public Curve getCloneForParameter(final double[] parameter) throws CloneNotSupportedException  { return getCloneForParameter(ScalarAdapter.toRandomVariableArray(parameter)); }

	private void writeObject(final java.io.ObjectOutputStream output) throws java.io.IOException {
		final java.io.ObjectOutputStream.PutField fields = output.putFields();
		fields.put("indexValue",indexValue.isDeterministic() ? indexValue.doubleValue() : Double.NaN);
		fields.put("discountCurve",discountCurve);
		fields.put("randomVariableIndexValue",indexValue);
		output.writeFields();
	}
	private void readObject(final java.io.ObjectInputStream input) throws java.io.IOException, ClassNotFoundException {
		final java.io.ObjectInputStream.GetField fields = input.readFields();
		discountCurve = (DiscountCurve)fields.get("discountCurve",null);
		indexValue = (RandomVariable)fields.get("randomVariableIndexValue",null);
		if(indexValue == null) { indexValue = ScalarAdapter.toRandomVariable(fields.get("indexValue",0.0)); }
		if(discountCurve == null) { throw new java.io.InvalidObjectException("Index curve requires its discount curve."); }
	}
}
