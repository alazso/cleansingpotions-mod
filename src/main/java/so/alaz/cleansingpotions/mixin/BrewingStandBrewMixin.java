package so.alaz.cleansingpotions.mixin;

// From 26.3 the brewing stand makes each bottle from a minecraft:brewing recipe. Listed in
// cleansingpotions.mixins.26.3.json, which the jars for 26.3 and later ship as cleansingpotions.mixins.json.
//? if >=26.3 {
/*import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import so.alaz.cleansingpotions.item.CleansingItem;
import so.alaz.cleansingpotions.item.MilkItemFactory;
import so.alaz.cleansingpotions.metrics.CleansingMetrics;

@Mixin(BrewingStandBlockEntity.class)
public abstract class BrewingStandBrewMixin {

    // doBrew assembles once per bottle slot that matches a recipe. With require = 0, a game or loader
    // update that removes this call leaves brews uncounted instead of stopping the game from loading.
    @ModifyExpressionValue(method = "doBrew", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/crafting/BrewingRecipe;assemble(Lnet/minecraft/world/item/crafting/BrewingInput;)Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack cleansingpotions$countBrew(ItemStack result) {
        if (result.getItem() instanceof CleansingItem) {
            CleansingMetrics.potionBrewed(MilkItemFactory.variantOf(result), MilkItemFactory.modeOf(result));
        }
        return result;
    }
}
*///?}
