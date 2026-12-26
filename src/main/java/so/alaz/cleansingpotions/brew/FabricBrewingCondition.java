package so.alaz.cleansingpotions.brew;

//? if fabric && >=26.3 {
/*import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditionType;
//? if >=26.4 {
/^import net.minecraft.core.HolderGetter;
^///?} else {
import net.minecraft.resources.RegistryOps;
//?}
import so.alaz.cleansingpotions.config.CleansingConfig;
import so.alaz.cleansingpotions.item.MilkVariant;

public record FabricBrewingCondition(MilkVariant variant) implements ResourceCondition {

    public static final ResourceConditionType<FabricBrewingCondition> TYPE = ResourceConditionType.create(
        BrewingCondition.ID,
        BrewingCondition.VARIANT_CODEC.xmap(FabricBrewingCondition::new, FabricBrewingCondition::variant));

    @Override
    public ResourceConditionType<?> getType() {
        return TYPE;
    }

    // Runs on a data-load worker thread.
    //? if >=26.4 {
    /^@Override
    public boolean test(HolderGetter.Provider registries) {
        return CleansingConfig.get().brewingAllowed(variant);
    }
    ^///?} else {
    @Override
    public boolean test(RegistryOps.RegistryInfoLookup registryInfo) {
        return CleansingConfig.get().brewingAllowed(variant);
    }
    //?}
}
*///?}
