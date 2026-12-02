package fr.killi.ipvelocityfix.mixin;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import fr.killi.ipvelocityfix.FixConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * Mobs following a player through a portal.
 *
 * <p>"make the mobs chase the player through portal (only works in simple
 * cases)" is Immersive Portals' own comment on
 * {@code ServerTeleportationManager.notifyChasersForPlayer}: when a player
 * crosses a portal, IP takes the mobs that had the player as target, walks them
 * into the portal a few ticks later, teleports them and gives them the player as
 * target again on the other side.
 *
 * <p>Simply cancelling that call is not enough, and is worse than nothing: the
 * mobs keep their target, so they keep pathing toward the player's last
 * position - which is the portal - and walk into it on their own, ending up next
 * to the player with the chase still running. This hook clears the target and
 * stops the navigation instead, so the mob forgets the player and stays where it
 * is. Mobs then have to acquire the player again from their own dimension, which
 * a portal does not allow ({@code crossPortal.noLineOfSight}).
 */
@Mixin(targets = "qouteall.imm_ptl.core.teleportation.ServerTeleportationManager", remap = false)
public class ServerTeleportationManagerMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    /** A bit wider than the follow range of most hostile mobs (16-35 blocks). */
    private static final double CHASER_RADIUS = 48.0;

    @Inject(method = "notifyChasersForPlayer", at = @At("HEAD"), cancellable = true, remap = false)
    private static void ipvelocityfix$dropChasers(ServerPlayer player, Portal portal, CallbackInfo ci) {
        if (!FixConfig.NO_MOB_CHASE_THROUGH_PORTAL.get()) {
            return;
        }

        final List<Mob> chasers = player.serverLevel().getEntitiesOfClass(
                Mob.class,
                player.getBoundingBox().inflate(CHASER_RADIUS),
                mob -> mob.getTarget() == player);

        for (Mob chaser : chasers) {
            chaser.setTarget(null);
            chaser.getNavigation().stop();
            chaser.getMoveControl().setWantedPosition(chaser.getX(), chaser.getY(), chaser.getZ(), 0.0);
        }

        if (!chasers.isEmpty() && FixConfig.debugLogging()) {
            IPVELOCITYFIX_LOGGER.info(
                    "[ip_velocity_fix] [crossPortal] dropped {} mob(s) that were chasing {} instead of following it through the portal",
                    chasers.size(), player.getGameProfile().getName());
        }

        ci.cancel();
    }
}
