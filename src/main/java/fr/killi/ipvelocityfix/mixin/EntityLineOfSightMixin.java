package fr.killi.ipvelocityfix.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import fr.killi.ipvelocityfix.FixConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.PortalUtils;

/**
 * Line of sight through a portal.
 *
 * <p>{@code LivingEntity#hasLineOfSight} is the check behind two reported behaviours:
 * a mob acquiring a target across a portal (every {@code TargetGoal} asks
 * {@code mob.getSensing().hasLineOfSight(target)}) and an enderman getting angry
 * at a player who looks at it through one ({@code EnderMan.isLookingAtMe} ends on
 * {@code player.hasLineOfSight(enderman)}).
 *
 * <p>Vanilla only rejects the pairs that are in different levels (and anything
 * further than 128 blocks); a sight line that crosses a portal plane is not
 * considered at all, so for a pair that a portal brings close together - a
 * same-dimension portal, a ship on the other side - the check is done on the
 * raw, untransformed segment and a portal is just a hole in the world.
 *
 * <p>This refuses the check when Immersive Portals' own portal raycast finds a
 * portal on the segment between the two eye positions, which is exactly the
 * "seen through the portal" case. Only pairs involving a player are tested (the
 * two behaviours above need one) and short ranges only, so the cost stays on the
 * mob AI paths that matter.
 */
@Mixin(LivingEntity.class)
public abstract class EntityLineOfSightMixin {
    @Inject(method = "hasLineOfSight", at = @At("HEAD"), cancellable = true)
    private void ipvelocityfix$noLineOfSightThroughPortal(Entity other, CallbackInfoReturnable<Boolean> cir) {
        if (!FixConfig.NO_LINE_OF_SIGHT_THROUGH_PORTAL.get()) {
            return;
        }
        final LivingEntity self = (LivingEntity) (Object) this;
        // Cheap gates first: vanilla already returns false across levels, and only
        // a player-facing check can feed a mob target or an enderman's stare.
        if (self.level() != other.level()) {
            return;
        }
        if (!(self instanceof Player) && !(other instanceof Player)) {
            return;
        }
        final Vec3 from = self.getEyePosition();
        final Vec3 to = other.getEyePosition();
        if (from.distanceToSqr(to) > 64.0 * 64.0) {
            return;
        }
        if (PortalUtils.raytracePortals(self.level(), from, to, true, portal -> true).isPresent()) {
            cir.setReturnValue(false);
        }
    }
}
