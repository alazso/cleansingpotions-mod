package so.alaz.cleansingpotions.metrics;

//? fabric {
import dev.faststats.fabric.FastStatsFabric;
import so.alaz.cleansingpotions.Constants;

// Creates the Fabric FastStats context. This class holds every dev.faststats type the entrypoint
// needs, so the entrypoint and this class link without FastStats, and the missing classes fail when
// start runs.
public final class FabricFastStats {

    public static void start() {
        FastStatsBridge.start(() -> FastStatsFabric.builder(Constants.MOD_ID));
    }

    private FabricFastStats() {
    }
}
//?}
