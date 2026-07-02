package so.alaz.cleansingpotions.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;
import so.alaz.cleansingpotions.config.CleansingConfig;
import so.alaz.cleansingpotions.core.CleanseMode;

import java.util.List;

public final class MilkItemFactory {

    public static ItemStack create(MilkVariant variant, CleanseMode mode) {
        Item item = switch (variant) {
            case REGULAR -> ModItems.CLEANSING;
            case SPLASH -> ModItems.SPLASH;
            case LINGERING -> ModItems.LINGERING;
            case ARROW -> ModItems.ARROW;
        };
        ItemStack stack = new ItemStack(item);
        stack.set(ModComponents.CLEANSE_MODE, mode);
        stack.set(DataComponents.CUSTOM_NAME, name(variant, mode));
        stack.set(DataComponents.LORE, lore(mode));
        stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(
            List.of(), List.of(), List.of(), List.of(0xFF000000 | CleansingConfig.get().color(mode))));
        return stack;
    }

    private static Component name(MilkVariant variant, CleanseMode mode) {
        String text = switch (variant) {
            case REGULAR -> CleansingConfig.get().appearance(mode).name;
            case SPLASH -> "Splash " + CleansingConfig.get().appearance(mode).name;
            case LINGERING -> "Lingering " + CleansingConfig.get().appearance(mode).name;
            case ARROW -> capitalize(mode.potionName()) + " Arrow";
        };
        return Component.literal(text)
            .withStyle(style -> style.withItalic(false).withColor(ChatFormatting.WHITE));
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static ItemLore lore(CleanseMode mode) {
        List<String> lines = CleansingConfig.get().appearance(mode).lore;
        if (lines == null || lines.isEmpty()) {
            return ItemLore.EMPTY;
        }
        List<Component> rendered = lines.stream()
            .map(line -> (Component) Component.literal(line)
                .withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)))
            .toList();
        return new ItemLore(rendered);
    }

    private MilkItemFactory() {
    }
}
