package fr.killi.ipvelocityfix.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import fr.killi.ipvelocityfix.FixConfig;

/**
 * "Make the mobs chase the player through portal (only works in simple cases)"
 * is Immersive Portals' own comment on
 * {@code ServerTeleportationManager.notifyChasersForPlayer}: when a player
 * crosses a portal, IP looks for the mobs that had the player as target and, a
 * few ticks later, makes them walk into the portal, teleports them and sets the
 * player as their target again on the other side.
 *
 * <p>Cancelling that call leaves the chasers behind. Mobs still walk into a
 * portal on their own if their path happens to lead into it - that is IP's
 * normal entity teleport, not this hook.
 */
@Mixin(targets = "qouteall.imm_ptl.core.teleportation.ServerTeleportationManager", remap = false)
public class ServerTeleportationManagerMixin {
    @Inject(method = "notifyChasersForPlayer", at = @At("HEAD"), cancellable = true, remap = false)
    private static void ipvelocityfix$noChaseThroughPortal(CallbackInfo ci) {
        if (FixConfig.NO_MOB_CHASE_THROUGH_PORTAL.get()) {
            ci.cancel();
        }
    }
}
