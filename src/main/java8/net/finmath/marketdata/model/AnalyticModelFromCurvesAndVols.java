/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 28.11.2012
 */
package net.finmath.marketdata.model;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;

import net.finmath.marketdata.calibration.ParameterObject;
import net.finmath.marketdata.internal.ScalarAdapter;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.marketdata.model.volatilities.VolatilitySurface;
import net.finmath.montecarlo.RandomVariableFactory;
import net.finmath.montecarlo.RandomVariableFromArrayFactory;
import net.finmath.stochastic.RandomVariable;

/**
 * Implements a collection of market data objects (e.g., discount curves, forward curve)
 * which provide interpolation of market data or other derived quantities
 * ("calibrated curves"). This can be seen as a model to be used in analytic pricing
 * formulas - hence this class is termed <code>AnalyticModelFromCuvesAndVols</code>.
 *
 * @author Christian Fries
 * @version 1.0
 */
public class AnalyticModelFromCurvesAndVols implements AnalyticModel, Serializable, Cloneable {

	/**
	 *
	 */
	private static final long serialVersionUID = 6906386712907555046L;
	private final LocalDate referenceDate;
	private final RandomVariableFactory			randomVariableFactory;
	private final Map<String, Curve>			curvesMap					= new HashMap<>();
	private final Map<String, VolatilitySurface>	volatilitySurfaceMap	= new HashMap<>();

	/**
	 * Create an empty analytic model.
	 */
	public AnalyticModelFromCurvesAndVols() {
		this(new RandomVariableFromArrayFactory(), (LocalDate)null);
	}

	/**
	 * Create an empty analytic model using a given AbstractRandomVariableFactory for construction of result types.
	 *
	 * @param randomVariableFactory given AbstractRandomVariableFactory for construction of result types.
	 */
	public AnalyticModelFromCurvesAndVols(final RandomVariableFactory randomVariableFactory) {
		this(randomVariableFactory, (LocalDate)null);
	}

	/**
	 * Create an analytic model with the given curves.
	 *
	 * @param curves The vector of curves.
	 */
	public AnalyticModelFromCurvesAndVols(final Curve[] curves) {
		this();
		for (final Curve curve : curves) {
			validateDate(curve.getReferenceDate());
			curvesMap.put(curve.getName(), curve);
		}
	}

	/**
	 * Create an analytic model with the given curves  using a given AbstractRandomVariableFactory for construction of result types.
	 *
	 * @param randomVariableFactory given AbstractRandomVariableFactory for construction of result types.
	 * @param curves The vector of curves.
	 */
	public AnalyticModelFromCurvesAndVols(final RandomVariableFactory randomVariableFactory, final Curve[] curves) {
		this(randomVariableFactory);
		for (final Curve curve : curves) {
			validateDate(curve.getReferenceDate());
			curvesMap.put(curve.getName(), curve);
		}
	}

	/**
	 * Create an analytic model with the given curves.
	 *
	 * @param curves A collection of curves.
	 */
	public AnalyticModelFromCurvesAndVols(final Collection<Curve> curves) {
		this();
		for(final Curve curve : curves) {
			validateDate(curve.getReferenceDate());
			curvesMap.put(curve.getName(), curve);
		}
	}

	/** @param referenceDate Common reference date. */
	public AnalyticModelFromCurvesAndVols(final LocalDate referenceDate) {
		this(new RandomVariableFromArrayFactory(), referenceDate);
	}
	/** @param factory Numerical backend. @param referenceDate Common reference date. */
	public AnalyticModelFromCurvesAndVols(final RandomVariableFactory factory, final LocalDate referenceDate) {
		this.randomVariableFactory = java.util.Objects.requireNonNull(factory, "factory");
		this.referenceDate = referenceDate;
	}
	/** @param referenceDate Common reference date. @param curves Curves to register. */
	public AnalyticModelFromCurvesAndVols(final LocalDate referenceDate, final Curve[] curves) {
		this(referenceDate);
		for(final Curve curve : curves) { validateDate(curve.getReferenceDate()); curvesMap.put(curve.getName(),curve); }
	}
	/** @param referenceDate Common reference date. @param curves Curves to register. */
	public AnalyticModelFromCurvesAndVols(final LocalDate referenceDate, final Collection<Curve> curves) {
		this(referenceDate,curves.toArray(new Curve[0]));
	}
	/** @param referenceDate Common reference date. @param curves Named curves. @param surfaces Named surfaces. */
	public AnalyticModelFromCurvesAndVols(final LocalDate referenceDate, final Map<String, Curve> curves, final Map<String, VolatilitySurface> surfaces) {
		this(referenceDate);
		for(final Curve curve : curves.values()) { validateDate(curve.getReferenceDate()); }
		for(final VolatilitySurface surface : surfaces.values()) { validateDate(surface.getReferenceDate()); }
		curvesMap.putAll(curves); volatilitySurfaceMap.putAll(surfaces);
	}
	@Override
	public LocalDate getReferenceDate() { return referenceDate; }
	private void validateDate(final LocalDate date) {
		if(referenceDate != null && date != null && !referenceDate.equals(date)) { throw new IllegalArgumentException("Market data reference date differs from model reference date."); }
	}

	@Override
	public RandomVariable getRandomVariableForConstant(final double value) {
		return randomVariableFactory.createRandomVariable(value);
	}

	@Override
	public Curve getCurve(final String name)
	{
		return curvesMap.get(name);
	}

	@Override
	public  Map<String, Curve> getCurves()
	{
		return Collections.unmodifiableMap(curvesMap);
	}

	@Override
	public AnalyticModel addCurve(final String name, final Curve curve) {
		final AnalyticModelFromCurvesAndVols newModel = clone();
		validateDate(curve.getReferenceDate());
		newModel.curvesMap.put(name, curve);
		return newModel;
	}

	public AnalyticModel addCurve(final Curve curve) {
		final AnalyticModelFromCurvesAndVols newModel = clone();
		validateDate(curve.getReferenceDate());
		newModel.curvesMap.put(curve.getName(), curve);
		return newModel;
	}

	@Override
	public AnalyticModel addCurves(final Curve... curves) {
		final AnalyticModelFromCurvesAndVols newModel = clone();
		for(final Curve curve : curves) {
			validateDate(curve.getReferenceDate());
			newModel.curvesMap.put(curve.getName(), curve);
		}
		return newModel;
	}

	@Override
	public AnalyticModel addCurves(final Set<Curve> curves) {
		final AnalyticModelFromCurvesAndVols newModel = clone();
		for(final Curve curve : curves) {
			validateDate(curve.getReferenceDate());
			newModel.curvesMap.put(curve.getName(), curve);
		}
		return newModel;
	}

	/**
	 * @deprecated This class will become immutable. Use addCurve instead.
	 */
	@Override
	@Deprecated
	public void setCurve(final Curve curve)
	{
		validateDate(curve.getReferenceDate());
		curvesMap.put(curve.getName(), curve);
	}

	/**
	 * Set some curves.
	 *
	 * @param curves Array of curves to set.
	 * @deprecated This class will become immutable. Use addCurve instead.
	 */
	@Deprecated
	public void setCurves(final Curve[] curves) {
		for(final Curve curve : curves) {
			setCurve(curve);
		}
	}

	@Override
	public DiscountCurve getDiscountCurve(final String discountCurveName) {
		DiscountCurve discountCurve = null;
		final Curve curve = getCurve(discountCurveName);
		if(DiscountCurve.class.isInstance(curve)) {
			discountCurve = (DiscountCurve)curve;
		}

		return discountCurve;
	}

	@Override
	public ForwardCurve getForwardCurve(final String forwardCurveName) {
		ForwardCurve forwardCurve = null;
		final Curve curve = getCurve(forwardCurveName);
		if(ForwardCurve.class.isInstance(curve)) {
			forwardCurve = (ForwardCurve)curve;
		}

		return forwardCurve;
	}

	@Override
	public VolatilitySurface getVolatilitySurface(final String name) {
		return volatilitySurfaceMap.get(name);
	}

	@Override
	public Map<String, VolatilitySurface> getVolatilitySurfaces() {
		return Collections.unmodifiableMap(volatilitySurfaceMap);
	}

	public AnalyticModel addVolatilitySurface(final VolatilitySurface volatilitySurface)
	{
		final AnalyticModelFromCurvesAndVols newModel = clone();
		validateDate(volatilitySurface.getReferenceDate());
		newModel.volatilitySurfaceMap.put(volatilitySurface.getName(), volatilitySurface);
		return newModel;
	}

	@Override
	public AnalyticModel addVolatilitySurfaces(final VolatilitySurface... volatilitySurfaces)
	{
		final AnalyticModelFromCurvesAndVols newModel = clone();
		for(final VolatilitySurface volatilitySurface : volatilitySurfaces) {
			validateDate(volatilitySurface.getReferenceDate());
			newModel.volatilitySurfaceMap.put(volatilitySurface.getName(), volatilitySurface);
		}
		return newModel;
	}

	@Override
	public AnalyticModel addVolatilitySurfaces(final Set<VolatilitySurface> volatilitySurfaces) {
		final AnalyticModelFromCurvesAndVols newModel = clone();
		for(final VolatilitySurface volatilitySurface : volatilitySurfaces) {
			validateDate(volatilitySurface.getReferenceDate());
			newModel.volatilitySurfaceMap.put(volatilitySurface.getName(), volatilitySurface);
		}
		return newModel;
	}

	private void setVolatilitySurface(final VolatilitySurface volatilitySurface)
	{
		validateDate(volatilitySurface.getReferenceDate());
		volatilitySurfaceMap.put(volatilitySurface.getName(), volatilitySurface);
	}

	private void set(final Object marketDataObject) {
		if(marketDataObject instanceof Curve) {
			setCurve((Curve)marketDataObject);
		} else if(marketDataObject instanceof VolatilitySurface) {
			setVolatilitySurface((VolatilitySurface)marketDataObject);
		} else {
			throw new IllegalArgumentException("Provided object is not of supported type.");
		}
	}

	@Override
	public AnalyticModelFromCurvesAndVols clone()
	{
		final AnalyticModelFromCurvesAndVols newModel = new AnalyticModelFromCurvesAndVols(randomVariableFactory, referenceDate);
		newModel.curvesMap.putAll(curvesMap);
		newModel.volatilitySurfaceMap.putAll(volatilitySurfaceMap);
		return newModel;
	}

	@Override
	public AnalyticModel getCloneForParameterAsRandomVariable(final Map<ParameterObject, RandomVariable[]> curveParameterPairs) throws CloneNotSupportedException {

		// Build the modified clone of this model
		final AnalyticModelFromCurvesAndVols modelClone = clone();

		// Add modified clones of curves to model clone
		if(curveParameterPairs != null) {
			for(final Entry<ParameterObject, RandomVariable[]> curveParameterPair : curveParameterPairs.entrySet()) {
				final ParameterObject original = curveParameterPair.getKey();
				final ParameterObject newCurve = original.getCloneForParameter(curveParameterPair.getValue());
				// A registered alias refers to the same economic object and must receive the same new graph.
				for(final Entry<String, Curve> entry : modelClone.curvesMap.entrySet()) {
					if(entry.getValue() == original) { entry.setValue((Curve)newCurve); }
				}
				for(final Entry<String, VolatilitySurface> entry : modelClone.volatilitySurfaceMap.entrySet()) {
					if(entry.getValue() == original) { entry.setValue((VolatilitySurface)newCurve); }
				}
				modelClone.set(newCurve);
			}
		}

		return modelClone;
	}

	/** Converts primitive replacement parameters to passive RVs and uses the common clone path. */
	@Override
	public AnalyticModel getCloneForParameter(final Map<ParameterObject, double[]> curveParameterPairs) throws CloneNotSupportedException {
		final Map<ParameterObject, RandomVariable[]> values = new HashMap<>();
		if(curveParameterPairs != null) {
			for(final Entry<ParameterObject, double[]> entry : curveParameterPairs.entrySet()) {
				values.put(entry.getKey(), ScalarAdapter.toRandomVariableArray(entry.getValue()));
			}
		}
		return getCloneForParameterAsRandomVariable(values);
	}

	/** @return The factory propagated through clones and registrations. */
	public RandomVariableFactory getRandomVariableFactory() { return randomVariableFactory; }

	@Override
	public String toString() {
		return "AnalyticModelFromCuvesAndVols: curves=" + curvesMap.keySet();
	}
}
