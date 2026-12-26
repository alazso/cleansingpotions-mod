package so.alaz.cleansingpotions.item;

import net.minecraft.core.component.DataComponents;
//? if >=26.4 {
/*import net.minecraft.core.dispenser.DispenseBehaviorIds;
*///?}
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumables;
//? if <26.4 {
import net.minecraft.world.level.block.DispenserBlock;
//?}
import so.alaz.cleansingpotions.CleansingPotions;
import so.alaz.cleansingpotions.core.CleanseMode;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The nine cleansing potion items, one per variant and mode. 26.3 brewing recipe inputs match an item and its
 * potion contents, not a custom component, so the mode is part of the item's identity. The three Cleansing ids
 * must not change: legacy stacks use them.
 */
public final class ModItems {

    public record Entry(ResourceKey<Item> key, Item item) {
    }

    /** The creative tab that lists the potions. */
    public static final ResourceKey<CreativeModeTab> CREATIVE_TAB = CreativeModeTabs.FOOD_AND_DRINKS;

    private static final List<Entry> ENTRIES = new ArrayList<>();
    private static final Map<MilkVariant, Map<CleanseMode, Item>> BY_VARIANT =
        new EnumMap<>(MilkVariant.class);

    /** Registry path, such as {@code soothing_splash_potion}. */
    private static String path(MilkVariant variant, CleanseMode mode) {
        String base = mode.potionName();
        return switch (variant) {
            case REGULAR -> base + "_potion";
            case SPLASH -> base + "_splash_potion";
            case LINGERING -> base + "_lingering_potion";
        };
    }

    public static void build() {
        for (MilkVariant variant : MilkVariant.values()) {
            Map<CleanseMode, Item> byMode = new EnumMap<>(CleanseMode.class);
            for (CleanseMode mode : CleanseMode.values()) {
                ResourceKey<Item> key = key(path(variant, mode));
                Item.Properties properties = new Item.Properties().setId(key).stacksTo(1);
                Item item = variant == MilkVariant.REGULAR
                    ? new CleansingPotionItem(drinkable(properties), mode)
                    : new CleansingThrowItem(throwable(properties), variant, mode);
                byMode.put(mode, item);
                ENTRIES.add(new Entry(key, item));
            }
            BY_VARIANT.put(variant, byMode);
        }
    }

    /**
     * Applies the CONSUMABLE and USE_REMAINDER components vanilla potions use, which supply the drinking
     * animation, sounds, stat, advancement trigger, and empty bottle.
     */
    private static Item.Properties drinkable(Item.Properties properties) {
        return properties
            .component(DataComponents.CONSUMABLE, Consumables.DEFAULT_DRINK)
            .usingConvertsTo(Items.GLASS_BOTTLE);
    }

    //? if >=26.4 {
    /*/^* Makes dispensers throw the potion with vanilla's thrown potion behaviour. ^/
    private static Item.Properties throwable(Item.Properties properties) {
        return properties.dispensed(DispenseBehaviorIds.THROWN_POTION);
    }
    *///?} else {
    // Dispensers get their behaviour for these items from registerDispenserBehaviors.
    private static Item.Properties throwable(Item.Properties properties) {
        return properties;
    }

    /**
     * Makes dispensers throw the splash and lingering potions. Requires {@link #build} first, and must run
     * on the main thread: {@link DispenserBlock#DISPENSER_REGISTRY} is not thread-safe.
     */
    public static void registerDispenserBehaviors() {
        for (Entry entry : ENTRIES) {
            if (entry.item() instanceof CleansingThrowItem) {
                DispenserBlock.registerProjectileBehavior(entry.item());
            }
        }
    }
    //?}

    /**
     * Appends every potion to a tab's output in registration order: regular, splash, then lingering, each as
     * Cleansing, Soothing, then Purging. Requires {@link #build} first.
     */
    public static void addToCreativeTab(CreativeModeTab.Output output) {
        for (Entry entry : ENTRIES) {
            output.accept(entry.item());
        }
    }

    /** Every item with its registry key, for the loader-specific registration calls. */
    public static List<Entry> entries() {
        return List.copyOf(ENTRIES);
    }

    public static Item get(MilkVariant variant, CleanseMode mode) {
        return BY_VARIANT.get(variant).get(mode);
    }

    private static ResourceKey<Item> key(String name) {
        return ResourceKey.create(Registries.ITEM, CleansingPotions.id(name));
    }

    private ModItems() {
    }
}
