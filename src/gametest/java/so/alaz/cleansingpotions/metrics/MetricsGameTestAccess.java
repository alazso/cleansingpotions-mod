package so.alaz.cleansingpotions.metrics;

import java.util.Map;

/** Reads the package-private brew counters for game tests in other packages. */
public final class MetricsGameTestAccess {

    public static long potionsBrewed() {
        return CleansingMetrics.POTIONS_BREWED.peek();
    }

    public static Map<String, Number> brewsByRecipe() {
        return CleansingMetrics.brewsByRecipe();
    }

    private MetricsGameTestAccess() {
    }
}
