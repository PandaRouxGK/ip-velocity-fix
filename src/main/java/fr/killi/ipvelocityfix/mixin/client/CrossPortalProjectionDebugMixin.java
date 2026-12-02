package fr.killi.ipvelocityfix.mixin.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import fr.killi.ipvelocityfix.FixConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPMcHelper;
import qouteall.imm_ptl.core.ducks.IEEntity;
import qouteall.imm_ptl.core.portal.Portal;

/**
 * Debug: the portal collision state of entities near a portal, in every client
 * world.
 *
 * <p>Immersive Portals draws the half of a straddling entity that pokes into
 * the viewer's own dimension as a projection, and only for entities its
 * collision handler reports as colliding with a portal. A remote-world entity
 * that straddles a portal but is never marked colliding is therefore half
 * drawn. This prints, once a second, such entities with their collision state.
 */
@Mixin(Minecraft.class)
public abstract class CrossPortalProjectionDebugMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Unique
    private static long ipvelocityfix$lastLog;

    @Inject(method = "tick", at = @At("RETURN"))
    private void ipvelocityfix$logPortalCollisions(CallbackInfo ci) {
        if (!FixConfig.debugLogging()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - ipvelocityfix$lastLog < 1000) {
            return;
        }
        ipvelocityfix$lastLog = now;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        for (Level level : new Level[] {
                ClientWorldLoader.getWorld(Level.OVERWORLD),
                ClientWorldLoader.getWorld(Level.NETHER) }) {
            if (!(level instanceof ClientLevel clientLevel)) {
                continue;
            }
            for (Entity entity : clientLevel.entitiesForRendering()) {
                if (!(entity instanceof LivingEntity) || entity instanceof Player) {
                    continue;
                }
                Portal nearest = null;
                double nearestDistance = Double.MAX_VALUE;
                for (Portal portal : IPMcHelper.getNearbyPortals(entity, 8).toList()) {
                    double distance = portal.getDistanceToNearestPointInPortal(entity.position());
                    if (distance < nearestDistance) {
                        nearestDistance = distance;
                        nearest = portal;
                    }
                }
                boolean colliding = ((IEEntity) entity).ip_isCollidingWithPortal();
                if (!colliding && nearestDistance > 3.0) {
                    continue;
                }
                Portal collidingPortal = ((IEEntity) entity).ip_getCollidingPortal();
                IPVELOCITYFIX_LOGGER.info(
                        "[ip_velocity_fix] [crossPortal] projection {} in {} at ({}): colliding={}, "
                                + "collidingPortalDest={}, nearestPortalIn={} at {} blocks, inPlayerLevel={}",
                        entity.getName().getString(), entity.level().dimension().location(),
                        String.format("%.1f,%.1f,%.1f", entity.getX(), entity.getY(), entity.getZ()),
                        colliding,
                        collidingPortal == null ? "none" : collidingPortal.getDestDim().location().toString(),
                        nearest == null ? "none" : nearest.getDestDim().location().toString(),
                        String.format("%.2f", nearestDistance),
                        entity.level() == minecraft.level);
            }
        }
    }
}
