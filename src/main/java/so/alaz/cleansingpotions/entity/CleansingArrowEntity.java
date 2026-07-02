package so.alaz.cleansingpotions.entity;

import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import so.alaz.cleansingpotions.CleansingPotions;
import so.alaz.cleansingpotions.config.CleansingConfig;
import so.alaz.cleansingpotions.core.CleanseMode;
import so.alaz.cleansingpotions.item.MilkItemFactory;
import so.alaz.cleansingpotions.item.MilkVariant;
import so.alaz.cleansingpotions.item.ModComponents;

public class CleansingArrowEntity extends AbstractArrow {

    private static final double PUFF_RADIUS = 1.5;

    private CleanseMode mode = CleanseMode.ALL;

    public CleansingArrowEntity(EntityType<? extends CleansingArrowEntity> type, Level level) {
        super(type, level);
    }

    public CleansingArrowEntity(Level level, LivingEntity shooter, ItemStack ammo, ItemStack weapon) {
        super(ModEntities.CLEANSING_ARROW, shooter, level, ammo, weapon);
        this.mode = ammo.getOrDefault(ModComponents.CLEANSE_MODE, CleanseMode.ALL);
    }

    @Override
    protected ItemStack getDefaultPickupItem() {
        return MilkItemFactory.create(MilkVariant.ARROW, mode);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (level() instanceof ServerLevel && result.getEntity() instanceof LivingEntity target) {
            CleansingPotions.cleanser().cleanse(target, mode);
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (!(level() instanceof ServerLevel server) || !CleansingConfig.get().impactParticles) {
            return;
        }
        AABB box = new AABB(getX() - PUFF_RADIUS, getY() - PUFF_RADIUS, getZ() - PUFF_RADIUS,
            getX() + PUFF_RADIUS, getY() + PUFF_RADIUS, getZ() + PUFF_RADIUS);
        for (LivingEntity entity : level().getEntitiesOfClass(LivingEntity.class, box)) {
            if (entity.distanceToSqr(this) <= PUFF_RADIUS * PUFF_RADIUS) {
                CleansingPotions.cleanser().cleanse(entity, mode);
            }
        }
        server.sendParticles(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0xFF000000 | CleansingConfig.get().color(mode)),
            getX(), getY(), getZ(), 20, PUFF_RADIUS * 0.4, 0.2, PUFF_RADIUS * 0.4, 0.0);
    }
}
