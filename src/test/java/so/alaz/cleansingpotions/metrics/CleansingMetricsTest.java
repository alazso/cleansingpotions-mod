package so.alaz.cleansingpotions.metrics;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import so.alaz.cleansingpotions.core.CleanseMode;
import so.alaz.cleansingpotions.core.EffectDisposition;
import so.alaz.cleansingpotions.item.MilkVariant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

class CleansingMetricsTest {

    @BeforeEach
    void drain() {
        CleansingMetrics.POTIONS_CONSUMED.peek();
        CleansingMetrics.POTIONS_THROWN.peek();
        CleansingMetrics.CLEANSE_OPERATIONS.peek();
        CleansingMetrics.EFFECTS_REMOVED.peek();
        CleansingMetrics.POTIONS_BREWED.peek();
        CleansingMetrics.cleansesByMode();
        CleansingMetrics.potionsByVariant();
        CleansingMetrics.removedByDisposition();
        CleansingMetrics.removedByType();
        CleansingMetrics.brewsByRecipe();
        CleansingMetrics.removedPerCleanse();
        CleansingMetrics.entitiesPerThrow();
        CleansingMetrics.commitAll();
    }

    @Test
    void snapshotOmitsCountersAtZero() {
        CleansingMetrics.potionBrewed(MilkVariant.REGULAR, CleanseMode.ALL);
        CleansingMetrics.brewsByRecipe();
        CleansingMetrics.commitAll();
        assertThat(CleansingMetrics.brewsByRecipe()).isEmpty();
    }

    @Test
    void commitKeepsIncrementsThatLandAfterTheSnapshot() {
        CleansingMetrics.potionBrewed(MilkVariant.SPLASH, CleanseMode.ALL);
        assertThat(CleansingMetrics.brewsByRecipe()).containsEntry("splash", 1L);
        CleansingMetrics.POTIONS_BREWED.peek();
        CleansingMetrics.potionBrewed(MilkVariant.SPLASH, CleanseMode.ALL);
        CleansingMetrics.commitAll();
        assertThat(CleansingMetrics.brewsByRecipe()).containsEntry("splash", 1L);
        assertThat(CleansingMetrics.POTIONS_BREWED.peek()).isEqualTo(1);
    }

    @Test
    void commitWithoutAReadKeepsTheCount() {
        CleansingMetrics.potionBrewed(MilkVariant.LINGERING, CleanseMode.ALL);
        CleansingMetrics.commitAll();
        assertThat(CleansingMetrics.brewsByRecipe()).containsEntry("lingering", 1L);
    }

    @Test
    void aBrewIsKeyedByPotionNameOrByThrowableVariant() {
        CleansingMetrics.potionBrewed(MilkVariant.REGULAR, CleanseMode.ALL);
        CleansingMetrics.potionBrewed(MilkVariant.REGULAR, CleanseMode.NEGATIVE_ONLY);
        CleansingMetrics.potionBrewed(MilkVariant.REGULAR, CleanseMode.POSITIVE_ONLY);
        CleansingMetrics.potionBrewed(MilkVariant.SPLASH, CleanseMode.NEGATIVE_ONLY);
        CleansingMetrics.potionBrewed(MilkVariant.LINGERING, CleanseMode.POSITIVE_ONLY);
        assertThat(CleansingMetrics.POTIONS_BREWED.peek()).isEqualTo(5);
        assertThat(CleansingMetrics.brewsByRecipe()).containsOnly(
            entry("cleansing", 1L), entry("soothing", 1L), entry("purging", 1L),
            entry("splash", 1L), entry("lingering", 1L));
    }

    @Test
    void averageCommitsBothSumAndCount() {
        CleansingMetrics.cleanseCompleted(CleanseMode.ALL, 4);
        CleansingMetrics.cleanseCompleted(CleanseMode.ALL, 2);
        assertThat(CleansingMetrics.removedPerCleanse()).isEqualTo(3.0);
        CleansingMetrics.cleanseCompleted(CleanseMode.ALL, 7);
        CleansingMetrics.commitAll();
        assertThat(CleansingMetrics.removedPerCleanse()).isEqualTo(7.0);
    }

    @Test
    void anAverageWithNoSamplesIsZero() {
        assertThat(CleansingMetrics.removedPerCleanse()).isZero();
        assertThat(CleansingMetrics.entitiesPerThrow()).isZero();
    }

    @Test
    void entitiesPerThrowAveragesEveryThrowIncludingMisses() {
        CleansingMetrics.throwAffected(3);
        CleansingMetrics.throwAffected(0);
        assertThat(CleansingMetrics.entitiesPerThrow()).isEqualTo(1.5);
    }

    @Test
    void committingTwiceSubtractsOnce() {
        CleansingMetrics.potionBrewed(MilkVariant.REGULAR, CleanseMode.NEGATIVE_ONLY);
        CleansingMetrics.potionBrewed(MilkVariant.REGULAR, CleanseMode.NEGATIVE_ONLY);
        CleansingMetrics.POTIONS_BREWED.peek();
        CleansingMetrics.brewsByRecipe();
        CleansingMetrics.commitAll();
        CleansingMetrics.potionBrewed(MilkVariant.REGULAR, CleanseMode.NEGATIVE_ONLY);
        CleansingMetrics.commitAll();
        assertThat(CleansingMetrics.POTIONS_BREWED.peek()).isEqualTo(1);
        assertThat(CleansingMetrics.brewsByRecipe()).containsEntry("soothing", 1L);
    }

    @Test
    void potionCountersSplitByVariant() {
        CleansingMetrics.potionConsumed();
        CleansingMetrics.potionThrown(MilkVariant.SPLASH);
        CleansingMetrics.potionThrown(MilkVariant.SPLASH);
        CleansingMetrics.potionThrown(MilkVariant.LINGERING);
        assertThat(CleansingMetrics.POTIONS_CONSUMED.peek()).isEqualTo(1);
        assertThat(CleansingMetrics.POTIONS_THROWN.peek()).isEqualTo(3);
        assertThat(CleansingMetrics.potionsByVariant())
            .containsEntry("regular", 1L)
            .containsEntry("splash", 2L)
            .containsEntry("lingering", 1L);
    }

    @Test
    void removedEffectsCountByTypeAndDisposition() {
        CleansingMetrics.effectRemoved("MINECRAFT:Poison", EffectDisposition.HARMFUL);
        CleansingMetrics.effectRemoved("minecraft:speed", EffectDisposition.BENEFICIAL);
        assertThat(CleansingMetrics.EFFECTS_REMOVED.peek()).isEqualTo(2);
        assertThat(CleansingMetrics.removedByType())
            .containsOnlyKeys("minecraft:poison", "minecraft:speed");
        assertThat(CleansingMetrics.removedByDisposition())
            .containsEntry("harmful", 1L)
            .containsEntry("beneficial", 1L);
    }

    @Test
    void aCleanseThatRemovedNothingIsNotCounted() {
        CleansingMetrics.cleanseCompleted(CleanseMode.NEGATIVE_ONLY, 0);
        assertThat(CleansingMetrics.CLEANSE_OPERATIONS.peek()).isZero();
        assertThat(CleansingMetrics.cleansesByMode()).isEmpty();
        assertThat(CleansingMetrics.removedPerCleanse()).isZero();

        CleansingMetrics.cleanseCompleted(CleanseMode.NEGATIVE_ONLY, 2);
        assertThat(CleansingMetrics.CLEANSE_OPERATIONS.peek()).isEqualTo(1);
        assertThat(CleansingMetrics.cleansesByMode()).containsEntry("negative_only", 1L);
    }
}
