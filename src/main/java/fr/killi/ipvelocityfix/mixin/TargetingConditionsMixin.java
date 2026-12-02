package fr.killi.ipvelocityfix.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import fr.killi.ipvelocityfix.FixConfig;
import fr.killi.ipvelocityfix.PortalSight;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.phys.Vec3;

/**
 * Follow-range check through a portal between two dimensions.
 *
 * <p>{@code TargetingConditions.test} measures the range with the raw
 * coordinates, so a mob in the Nether and a player in the Overworld are
 * ~200 blocks apart in raw terms even when the portal brings them next to
 * each other. When the pair lives in different levels, the distance is
 * measured through the portal instead (see {@link PortalSight}).
 */
@Mixin(TargetingConditions.class)
public abstract class TargetingConditionsMixin {
    @WrapOperation(
            method = "test(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)Z",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;distanceToSqr(DDD)D"))
    private double ipvelocityfix$portalRange(LivingEntity mob, double x, double y, double z,
            Operation<Double> original) {
        double raw = original.call(mob, x, y, z);
        if (!FixConfig.MOB_TARGET_THROUGH_PORTAL.get()) {
            return raw;
        }
        // The coordinates are the target's; the target's level is not
        // available here, so try every portal near the mob: transforming the
        // mob through a portal only lands near the target coordinates for
        // the portal that actually links the two levels.
        double portalDist = PortalSight.distanceThroughAnyPortal(mob.level(), mob.position(),
                new Vec3(x, y, z));
        return portalDist * portalDist < raw ? portalDist * portalDist : raw;
    }
}
