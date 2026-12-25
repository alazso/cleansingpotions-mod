package so.alaz.cleansingpotions.metrics;

//? neoforge {
/*import dev.faststats.neoforge.FastStatsNeoForge;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import so.alaz.cleansingpotions.Constants;

// Creates the NeoForge FastStats context. This class holds every dev.faststats type the entrypoint
// needs, so the entrypoint and this class link without FastStats, and the missing classes fail when
// start runs.
public final class NeoForgeFastStats {

    public static void start() {
        FastStatsBridge.start(() -> FastStatsNeoForge.builder(Constants.MOD_ID));
        // FastStatsNeoForge shuts a context down only on a dedicated server, at ServerStoppingEvent, so a
        // client has no other final send. A shutdown after a finished send sends nothing.
        NeoForge.EVENT_BUS.addListener((GameShuttingDownEvent event) -> FastStatsBridge.sendFinalBatch());
    }

    private NeoForgeFastStats() {
    }
}
*///?}
