package so.alaz.cleansingpotions.gametest;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import so.alaz.cleansingpotions.core.CleanseMode;
import so.alaz.cleansingpotions.item.MilkVariant;
import so.alaz.cleansingpotions.item.ModItems;
import so.alaz.cleansingpotions.metrics.MetricsGameTestAccess;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class BrewingGameTest {

    /** Ticks a test allows for one brew: the 400 ticks a brew takes, plus 20 spare. */
    private static final int ONE_BREW = 420;

    private static final String COUNTERS = "cleansingpotions-gametest:counters";

    private static final int BOTTLE_SLOT = 0;
    private static final int REAGENT_SLOT = 3;
    private static final int FUEL_SLOT = 4;

    private record Step(ItemStack input, Item reagent, Item output) {
    }

    private static ItemStack waterBottle() {
        return PotionContents.createItemStack(Items.POTION, Potions.WATER);
    }

    private static Item potion(MilkVariant variant, CleanseMode mode) {
        return ModItems.get(variant, mode);
    }

    private static ItemStack stack(MilkVariant variant, CleanseMode mode) {
        return new ItemStack(potion(variant, mode));
    }

    private static BrewingStandBlockEntity loadedStand(GameTestHelper helper, BlockPos pos, ItemStack input, Item reagent) {
        helper.setBlock(pos, Blocks.BREWING_STAND);
        BrewingStandBlockEntity stand = helper.getBlockEntity(pos, BrewingStandBlockEntity.class);
        stand.setItem(BOTTLE_SLOT, input);
        stand.setItem(REAGENT_SLOT, new ItemStack(reagent));
        stand.setItem(FUEL_SLOT, new ItemStack(Items.BLAZE_POWDER));
        return stand;
    }

    @GameTest(maxTicks = ONE_BREW + 40)
    public void milkTurnsWaterIntoCleansing(GameTestHelper helper) {
        BrewingStandBlockEntity stand = loadedStand(helper, new BlockPos(1, 1, 1), waterBottle(), Items.MILK_BUCKET);
        helper.succeedWhen(() -> {
            helper.assertTrue(stand.getItem(BOTTLE_SLOT).is(potion(MilkVariant.REGULAR, CleanseMode.ALL)),
                "the water bottle did not become a Potion of Cleansing");
            //? if <26.3 {
            // 26.2 doBrew reads the crafting remainder after shrinking the stack, so a one-item
            // reagent reads it from an empty stack and leaves nothing behind.
            helper.assertTrue(stand.getItem(REAGENT_SLOT).isEmpty(),
                "the reagent slot holds " + stand.getItem(REAGENT_SLOT));
            //?} else {
            /*helper.assertTrue(stand.getItem(REAGENT_SLOT).is(Items.BUCKET),
                "the reagent slot holds " + stand.getItem(REAGENT_SLOT));
            *///?}
        });
    }

    @GameTest(maxTicks = ONE_BREW + 40)
    public void everyOutcomeBrews(GameTestHelper helper) {
        List<Step> steps = new ArrayList<>();
        steps.add(new Step(waterBottle(), Items.MILK_BUCKET, potion(MilkVariant.REGULAR, CleanseMode.ALL)));
        steps.add(new Step(stack(MilkVariant.REGULAR, CleanseMode.ALL), Items.HONEY_BOTTLE,
            potion(MilkVariant.REGULAR, CleanseMode.NEGATIVE_ONLY)));
        steps.add(new Step(stack(MilkVariant.REGULAR, CleanseMode.ALL), Items.FERMENTED_SPIDER_EYE,
            potion(MilkVariant.REGULAR, CleanseMode.POSITIVE_ONLY)));
        for (CleanseMode mode : CleanseMode.values()) {
            steps.add(new Step(stack(MilkVariant.REGULAR, mode), Items.GUNPOWDER, potion(MilkVariant.SPLASH, mode)));
            steps.add(new Step(stack(MilkVariant.SPLASH, mode), Items.DRAGON_BREATH, potion(MilkVariant.LINGERING, mode)));
        }

        List<BrewingStandBlockEntity> stands = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            Step step = steps.get(i);
            stands.add(loadedStand(helper, new BlockPos(1 + (i % 3) * 2, 1, 1 + (i / 3) * 2), step.input(), step.reagent()));
        }

        helper.succeedWhen(() -> {
            for (int i = 0; i < steps.size(); i++) {
                Step step = steps.get(i);
                helper.assertTrue(stands.get(i).getItem(BOTTLE_SLOT).is(step.output()),
                    "stand " + i + " holds " + stands.get(i).getItem(BOTTLE_SLOT) + ", expected " + step.output());
            }
        });
    }

    @GameTest(maxTicks = ONE_BREW + 40)
    public void honeyOnSoothingDoesNothing(GameTestHelper helper) {
        BrewingStandBlockEntity soothing = loadedStand(helper, new BlockPos(1, 1, 1),
            stack(MilkVariant.REGULAR, CleanseMode.NEGATIVE_ONLY), Items.HONEY_BOTTLE);
        BrewingStandBlockEntity purging = loadedStand(helper, new BlockPos(3, 1, 1),
            stack(MilkVariant.REGULAR, CleanseMode.POSITIVE_ONLY), Items.HONEY_BOTTLE);
        BrewingStandBlockEntity splash = loadedStand(helper, new BlockPos(5, 1, 1),
            stack(MilkVariant.SPLASH, CleanseMode.ALL), Items.HONEY_BOTTLE);

        helper.startSequence().thenExecuteAfter(ONE_BREW, () -> {
            helper.assertTrue(soothing.getItem(BOTTLE_SLOT).is(potion(MilkVariant.REGULAR, CleanseMode.NEGATIVE_ONLY)),
                "honey changed a Soothing potion");
            helper.assertTrue(purging.getItem(BOTTLE_SLOT).is(potion(MilkVariant.REGULAR, CleanseMode.POSITIVE_ONLY)),
                "honey changed a Purging potion");
            helper.assertTrue(splash.getItem(BOTTLE_SLOT).is(potion(MilkVariant.SPLASH, CleanseMode.ALL)),
                "honey changed a Cleansing splash potion");
            helper.assertTrue(soothing.getItem(REAGENT_SLOT).is(Items.HONEY_BOTTLE), "the honey was consumed");
        }).thenSucceed();
    }

    @GameTest
    public void bottleSlotsAcceptEveryPotionExceptLingering(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, Blocks.BREWING_STAND);
        BrewingStandBlockEntity stand = helper.getBlockEntity(pos, BrewingStandBlockEntity.class);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BrewingStandMenu menu = new BrewingStandMenu(0, player.getInventory(), stand,
            new SimpleContainerData(BrewingStandBlockEntity.NUM_DATA_VALUES));

        for (MilkVariant variant : MilkVariant.values()) {
            boolean accepted = variant != MilkVariant.LINGERING;
            for (CleanseMode mode : CleanseMode.values()) {
                ItemStack potion = stack(variant, mode);
                helper.assertTrue(stand.canPlaceItem(BOTTLE_SLOT, potion) == accepted,
                    "canPlaceItem(" + potion + ") should be " + accepted);
                helper.assertTrue(menu.getSlot(BOTTLE_SLOT).mayPlace(potion) == accepted,
                    "mayPlace(" + potion + ") should be " + accepted);
            }
        }
        helper.succeed();
    }

    @GameTest
    public void anOccupiedBottleSlotRefusesAPotion(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, Blocks.BREWING_STAND);
        BrewingStandBlockEntity stand = helper.getBlockEntity(pos, BrewingStandBlockEntity.class);
        stand.setItem(BOTTLE_SLOT, stack(MilkVariant.REGULAR, CleanseMode.ALL));
        helper.assertFalse(stand.canPlaceItem(BOTTLE_SLOT, stack(MilkVariant.REGULAR, CleanseMode.ALL)),
            "canPlaceItem accepted a potion for an occupied slot");
        helper.succeed();
    }

    /**
     * Runs in the counters test environment, so no other test brews while it reads the shared counters.
     * Expects one count per brewed bottle, none for a bottle that matched no recipe, and none for a
     * vanilla brew.
     */
    @GameTest(environment = COUNTERS, maxTicks = ONE_BREW + 40)
    public void everyBrewedBottleIsCounted(GameTestHelper helper) {
        long brewedBefore = MetricsGameTestAccess.potionsBrewed();
        Map<String, Number> byRecipeBefore = MetricsGameTestAccess.brewsByRecipe();

        BrewingStandBlockEntity threeWater = loadedStand(helper, new BlockPos(1, 1, 1), waterBottle(), Items.MILK_BUCKET);
        threeWater.setItem(1, waterBottle());
        threeWater.setItem(2, waterBottle());
        BrewingStandBlockEntity waterAndCleansing = loadedStand(helper, new BlockPos(3, 1, 1), waterBottle(), Items.MILK_BUCKET);
        waterAndCleansing.setItem(1, stack(MilkVariant.REGULAR, CleanseMode.ALL));
        BrewingStandBlockEntity soothing = loadedStand(helper, new BlockPos(5, 1, 1),
            stack(MilkVariant.REGULAR, CleanseMode.ALL), Items.HONEY_BOTTLE);
        BrewingStandBlockEntity purging = loadedStand(helper, new BlockPos(1, 1, 3),
            stack(MilkVariant.REGULAR, CleanseMode.ALL), Items.FERMENTED_SPIDER_EYE);
        BrewingStandBlockEntity splash = loadedStand(helper, new BlockPos(3, 1, 3),
            stack(MilkVariant.REGULAR, CleanseMode.NEGATIVE_ONLY), Items.GUNPOWDER);
        BrewingStandBlockEntity lingering = loadedStand(helper, new BlockPos(5, 1, 3),
            stack(MilkVariant.SPLASH, CleanseMode.POSITIVE_ONLY), Items.DRAGON_BREATH);
        BrewingStandBlockEntity awkward = loadedStand(helper, new BlockPos(1, 1, 5), waterBottle(), Items.NETHER_WART);

        Map<String, Long> expected = Map.of("cleansing", 4L, "soothing", 1L, "purging", 1L, "splash", 1L, "lingering", 1L);
        helper.succeedWhen(() -> {
            Item cleansing = potion(MilkVariant.REGULAR, CleanseMode.ALL);
            for (int slot = 0; slot < 3; slot++) {
                helper.assertTrue(threeWater.getItem(slot).is(cleansing), "bottle " + slot + " of three did not brew");
            }
            helper.assertTrue(waterAndCleansing.getItem(BOTTLE_SLOT).is(cleansing), "the water beside a Cleansing potion did not brew");
            helper.assertTrue(waterAndCleansing.getItem(1).is(cleansing), "milk changed a Cleansing potion");
            helper.assertTrue(soothing.getItem(BOTTLE_SLOT).is(potion(MilkVariant.REGULAR, CleanseMode.NEGATIVE_ONLY)),
                "honey did not brew Soothing");
            helper.assertTrue(purging.getItem(BOTTLE_SLOT).is(potion(MilkVariant.REGULAR, CleanseMode.POSITIVE_ONLY)),
                "a fermented spider eye did not brew Purging");
            helper.assertTrue(splash.getItem(BOTTLE_SLOT).is(potion(MilkVariant.SPLASH, CleanseMode.NEGATIVE_ONLY)),
                "gunpowder did not brew a Soothing splash potion");
            helper.assertTrue(lingering.getItem(BOTTLE_SLOT).is(potion(MilkVariant.LINGERING, CleanseMode.POSITIVE_ONLY)),
                "dragon's breath did not brew a Purging lingering potion");
            PotionContents awkwardContents = awkward.getItem(BOTTLE_SLOT).get(DataComponents.POTION_CONTENTS);
            helper.assertTrue(awkwardContents != null && awkwardContents.is(Potions.AWKWARD),
                "nether wart did not brew an Awkward Potion");

            long brewed = MetricsGameTestAccess.potionsBrewed() - brewedBefore;
            helper.assertTrue(brewed == 8, "potions_brewed rose by " + brewed + ", expected 8");
            Map<String, Number> byRecipe = MetricsGameTestAccess.brewsByRecipe();
            Set<String> keys = new HashSet<>(byRecipe.keySet());
            keys.addAll(byRecipeBefore.keySet());
            keys.addAll(expected.keySet());
            for (String key : keys) {
                long rise = count(byRecipe, key) - count(byRecipeBefore, key);
                long wanted = expected.getOrDefault(key, 0L);
                helper.assertTrue(rise == wanted, "brews_by_recipe." + key + " rose by " + rise + ", expected " + wanted);
            }
        });
    }

    private static long count(Map<String, Number> counts, String key) {
        Number value = counts.get(key);
        return value == null ? 0L : value.longValue();
    }
}
