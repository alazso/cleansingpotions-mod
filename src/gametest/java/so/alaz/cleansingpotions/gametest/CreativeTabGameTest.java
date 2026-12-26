package so.alaz.cleansingpotions.gametest;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import so.alaz.cleansingpotions.item.ModItems;

import java.util.List;

public class CreativeTabGameTest {

    @GameTest
    public void potionsFollowTheVanillaLingeringPotions(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), true, level.registryAccess());
        CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(ModItems.CREATIVE_TAB);
        List<Item> potions = ModItems.entries().stream().map(ModItems.Entry::item).toList();
        List<Item> shown = tab.getDisplayItems().stream().map(ItemStack::getItem).toList();

        int first = shown.indexOf(potions.getFirst());
        helper.assertTrue(first > 0, "the food and drinks tab does not list " + potions.getFirst());
        helper.assertTrue(shown.get(first - 1) == Items.LINGERING_POTION,
            "the potions follow " + shown.get(first - 1) + ", not a vanilla lingering potion");
        helper.assertTrue(shown.subList(first, Math.min(shown.size(), first + potions.size())).equals(potions),
            "the tab lists the potions as " + shown.subList(first, shown.size()) + ", expected " + potions);
        helper.assertTrue(tab.getSearchTabDisplayItems().stream().map(ItemStack::getItem).toList().containsAll(potions),
            "creative search does not list every potion");
        helper.succeed();
    }
}
