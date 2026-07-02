package so.alaz.cleansingpotions.item;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import so.alaz.cleansingpotions.config.CleansingConfig;
import so.alaz.cleansingpotions.entity.CleansingArrowEntity;

public class CleansingArrowItem extends ArrowItem {

    // Vanilla AbstractArrow base damage; there is no getter, so mirror the constant.
    private static final double ARROW_BASE_DAMAGE = 2.0;

    public CleansingArrowItem(Properties properties) {
        super(properties);
    }

    @Override
    public AbstractArrow createArrow(Level level, ItemStack ammo, LivingEntity shooter, ItemStack weapon) {
        CleansingArrowEntity arrow = new CleansingArrowEntity(level, shooter, ammo, weapon);
        arrow.setBaseDamage(ARROW_BASE_DAMAGE * CleansingConfig.get().arrowDamageMultiplier);
        return arrow;
    }
}
