/*
 * (c) Copyright Christian P. Fries, Germany. Contact: email@christian-fries.de.
 *
 * Created on 28.11.2012
 */
package net.finmath.marketdata.model;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import net.finmath.marketdata.calibration.ParameterObject;
import net.finmath.marketdata.internal.ScalarAdapter;
import net.finmath.stochastic.RandomVariable;
import net.finmath.stochastic.Scalar;
import net.finmath.marketdata.model.curves.Curve;
import net.finmath.marketdata.model.curves.CurveInterpolation;
import net.finmath.marketdata.model.curves.DiscountCurve;
import net.finmath.marketdata.model.curves.ForwardCurve;
import net.finmath.marketdata.model.volatilities.VolatilitySurface;
import net.finmath.modelling.Model;

/**
 * A collection of objects representing analytic valuations, i.e., curves and volatility surfaces.
 *
 * @author Christian Fries
 * @version 1.0
 */
public interface AnalyticModel extends Model, Cloneable {

	/**
	 * Get a curve by a given curve name.
	 *
	 * @param name The name of the curve.
	 * @return The curve with the corresponding name, given that it is part of this model, otherwise null is return.
	 */
	Curve getCurve(String name);

	/**
	 * Returns an unmodifiable map of all curves.
	 *
	 * @return Map of all curves.
	 */
	Map<String, Curve> getCurves();

	/**
	 * Add a reference to a given curve under a given name to this model. It is not necessary that the name given agrees with
	 * <code>curve.getName()</code>. This method comes in handy, if you like to create curve mappings.
	 *
	 * @param name Name under which the curve is known in the model.
	 * @param curve The curve.
	 * @return A clone of this model, containing the curves of this model which are not known under the given name and the new curve under the given name.
	 */
	AnalyticModel addCurve(String name, Curve curve);

	/**
	 * Create a new analytic model consisting of a clone of this one together with the given curves added.
	 *
	 * @param curves The set of curves to add.
	 * @return A new analytic model.
	 */
	AnalyticModel addCurves(Curve... curves);

	/**
	 * Create a new analytic model consisting of a clone of this one together with the given curves added.
	 *
	 * @param curves The list of curves to add.
	 * @return A new analytic model.
	 */
	AnalyticModel addCurves(Set<Curve> curves);

	/**
	 * Returns a discount curve for a given name.
	 *
	 * @param discountCurveName The name of the requested curve.
	 * @return discount curve corresponding to discountCurveName or null if no discountCurve with this name exists in the model
	 */
	DiscountCurve getDiscountCurve(String discountCurveName);

	/**
	 * Returns a forward curve for a given name.
	 *
	 * @param forwardCurveName The name of the requested curve.
	 * @return forward curve corresponding to forwardCurveName or null if no forwardCurve with this name exists in the model
	 */
	ForwardCurve getForwardCurve(String forwardCurveName);

	/**
	 * Returns a volatility surface for a given name.
	 *
	 * @param name THe name of the requested surface.
	 * @return The volatility surface corresponding to the name.
	 */
	VolatilitySurface getVolatilitySurface(String name);

	/**
	 * Returns an unmodifiable map of all volatility surfaces.
	 *
	 * @return Map of all volatility surfaces.
	 */
	Map<String, VolatilitySurface> getVolatilitySurfaces();

	/**
	 * Create a new analytic model consisting of a clone of this one together with the given volatility surfaces added.
	 *
	 * @param volatilitySurfaces The list of volatility surfaces to add.
	 * @return A new analytic model.
	 */
	AnalyticModel addVolatilitySurfaces(VolatilitySurface... volatilitySurfaces);

	/**
	 * Create a new analytic model consisting of a clone of this one together with the given volatility surfaces added.
	 *
	 * @param volatilitySurfaces The list of volatility surfaces to add.
	 * @return A new analytic model.
	 */
	AnalyticModel addVolatilitySurfaces(Set<VolatilitySurface> volatilitySurfaces);

	AnalyticModel clone();

	AnalyticModel getCloneForParameter(Map<ParameterObject, double[]> curvesParameterPairs) throws CloneNotSupportedException;

	/** @return Common model reference date, or null for a legacy undated implementation. */
	default LocalDate getReferenceDate() { return null; }

	/** @param value Numerical constant. @return RV supplied by the model's numeric backend. */
	default RandomVariable getRandomVariableForConstant(final double value) { return new Scalar(value); }

	/**
	 * Clone with RV replacements. Legacy implementations support this operation
	 * only for passive deterministic replacements; built-in models preserve RVs.
	 * @param curveParameterPairs Objects and selected replacement parameter nodes.
	 * @return The cloned model.
	 * @throws CloneNotSupportedException If an object cannot be cloned.
	 */
	default AnalyticModel getCloneForParameterAsRandomVariable(final Map<ParameterObject, RandomVariable[]> curveParameterPairs) throws CloneNotSupportedException {
		final Map<ParameterObject, double[]> values = new HashMap<>();
		if(curveParameterPairs != null) {
			for(final Map.Entry<ParameterObject, RandomVariable[]> entry : curveParameterPairs.entrySet()) {
				values.put(entry.getKey(), ScalarAdapter.toDoubleArray(entry.getValue()));
			}
		}
		return getCloneForParameter(values);
	}

	/**
	 * Guard the explicit extension boundary for legacy double-only products.
	 * Built-in RV products do not call this method. Custom market objects remain
	 * responsible for declaring hidden economic inputs through their RV methods.
	 */
	default void requireScalarInputs() {
		ScalarAdapter.toDouble(getRandomVariableForConstant(0));
		for(final Curve curve : getCurves().values()) {
			ScalarAdapter.toDoubleArray(curve.getParameterAsRandomVariable());
			if(curve instanceof CurveInterpolation) {
				for(final CurveInterpolation.Point point : ((CurveInterpolation)curve).getPoints()) {
					ScalarAdapter.toDouble(point.getValueAsRandomVariable());
				}
			}
		}
		for(final VolatilitySurface surface : getVolatilitySurfaces().values()) {
			if(surface instanceof ParameterObject) {
				ScalarAdapter.toDoubleArray(((ParameterObject)surface).getParameterAsRandomVariable());
			}
		}
	}

	/**
	 * Legacy mutable registration hook. Prefer addCurve for immutable model use.
	 * @param curve Curve to register.
	 * @deprecated Prefer addCurve.
	 */
	@Deprecated
	default void setCurve(final Curve curve) { throw new UnsupportedOperationException("Use addCurve on immutable models."); }

}
