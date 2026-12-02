package fr.killi.ipvelocityfix.mixin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import fr.killi.ipvelocityfix.FixConfig;
import fr.killi.ipvelocityfix.PortalSight;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Line of sight through a portal between two dimensions.
 *
 * <p>Vanilla {@code LivingEntity#hasLineOfSight} returns false whenever the
 * two entities are in different levels, so a mob on one side of a
 * cross-dimension portal can never see a player on the other side, no matter
 * how close the portal brings them: every {@code TargetGoal} (via
 * {@code Mob.getSensing()}) and {@code EnderMan.isLookingAtMe} end on this
 * check. This allows the check when the sight line goes through a portal
 * linking the two levels and is clear on the destination side (see
 * {@link PortalSight}). Same-level pairs keep vanilla behaviour.
 */
@Mixin(LivingEntity.class)
public abstract class EntityLineOfSightMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Inject(method = "hasLineOfSight", at = @At("HEAD"), cancellable = true)
    private void ipvelocityfix$lineOfSightThroughPortal(Entity other, CallbackInfoReturnable<Boolean> cir) {
        if (!FixConfig.LINE_OF_SIGHT_THROUGH_PORTAL.get()) {
            return;
        }
        final LivingEntity self = (LivingEntity) (Object) this;
        if (self.level() == other.level()) {
            return;
        }
        if (PortalSight.hasLineOfSightThroughPortal(self.level(), self.getEyePosition(),
                other.level(), other.getEyePosition())) {
            cir.setReturnValue(true);
            if (FixConfig.debugLogging()) {
                IPVELOCITYFIX_LOGGER.info(
                        "[ip_velocity_fix] [crossPortal] {} sees {} through portal ({} -> {})",
                        self.getName().getString(), other.getName().getString(),
                        self.level().dimension().location(), other.level().dimension().location());
            }
        }
    }
}
