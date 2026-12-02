package fr.killi.ipvelocityfix.mixin;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import fr.killi.ipvelocityfix.FixConfig;
import fr.killi.ipvelocityfix.PortalSight;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.IPMcHelper;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * Mobs that target a player in another dimension through a portal.
 *
 * <p>Once line of sight and range allow a cross-portal target (see
 * {@link EntityLineOfSightMixin} and {@link TargetingConditionsMixin}), the
 * mob still has to reach the player: its pathfinding works in its own
 * dimension, where the player's raw coordinates mean nothing. Periodically,
 * a mob whose target lives in another level is sent to the portal linking
 * them; Immersive Portals' own entity teleport then carries it to the
 * player's side, where normal same-level AI takes over.
 *
 * <p>Melee range is likewise measured through the portal, so a mob standing
 * at the portal exit can hit a player standing at the portal entrance.
 */
@Mixin(Mob.class)
public abstract class MobCrossPortalMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Inject(method = "isWithinMeleeAttackRange", at = @At("HEAD"), cancellable = true)
    private void ipvelocityfix$meleeRangeThroughPortal(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
        if (!FixConfig.MOB_TARGET_THROUGH_PORTAL.get()) {
            return;
        }
        final Mob self = (Mob) (Object) this;
        if (self.level() == target.level()) {
            return;
        }
        double dist = PortalSight.distanceThroughPortal(self.level(), self.position(),
                target.level(), target.position());
        // Melee reach is ~2 blocks (attack box vs hitbox); allow a little slack.
        if (dist < 2.5) {
            cir.setReturnValue(true);
        }
    }

    // Mob#serverAiStep is final and runs for every mob on the server; the
    // per-mob customServerAiStep it calls is overridden without super in
    // several mobs, which would skip the hook.
    @Inject(method = "serverAiStep", at = @At("HEAD"))
    private void ipvelocityfix$walkToPortalForCrossPortalTarget(CallbackInfo ci) {
        if (!FixConfig.MOB_TARGET_THROUGH_PORTAL.get()) {
            return;
        }
        final Mob self = (Mob) (Object) this;
        if (!(self.level() instanceof ServerLevel)) {
            return;
        }
        // Runs every tick; throttle the portal search.
        if (self.tickCount % 20 != 0) {
            return;
        }
        LivingEntity target = self.getTarget();
        if (target == null || !(target instanceof Player) || target.level() == self.level()) {
            return;
        }
        Optional<Portal> portal = IPMcHelper.getNearbyPortals(self, 64)
                .filter(p -> p.getDestDim() == target.level().dimension() && p.isInteractable())
                .min(java.util.Comparator.comparingDouble(p -> p.getDistanceToNearestPointInPortal(self.position())));
        if (portal.isEmpty()) {
            return;
        }
        Vec3 portalPos = portal.get().getOriginPos();
        if (self.position().distanceTo(portalPos) < 1.5) {
            // Already at the portal: stepping through it teleports the mob.
            return;
        }
        if (FixConfig.debugLogging()) {
            IPVELOCITYFIX_LOGGER.info(
                    "[ip_velocity_fix] [crossPortal] {} walks to portal to reach {} in {}",
                    self.getName().getString(), target.getName().getString(),
                    target.level().dimension().location());
        }
        self.getNavigation().moveTo(portalPos.x, portalPos.y, portalPos.z, 1.0);
    }
}
