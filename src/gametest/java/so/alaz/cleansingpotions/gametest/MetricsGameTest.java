package so.alaz.cleansingpotions.gametest;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import so.alaz.cleansingpotions.metrics.CleansingMetrics;

/**
 * The game test run starts with metrics on in the mod's config, so the entrypoint creates the FastStats
 * context through the platform builder.
 */
public class MetricsGameTest {

    @GameTest
    public void fastStatsContextStarted(GameTestHelper helper) {
        helper.assertTrue(CleansingMetrics.backendActive(),
            "the FastStats context did not start, and the log says FastStats is unavailable");
        helper.succeed();
    }
}
