package fr.killi.ipvelocityfix.mixin.client;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.datafixers.util.Pair;

import fr.killi.ipvelocityfix.CrossPortalEntityTarget;
import fr.killi.ipvelocityfix.FixConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationClient;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalUtils;
import qouteall.q_misc_util.my_util.RayTraceResult;

/**
 * Entity pick through a portal.
 *
 * <p>Vanilla {@code GameRenderer.pick} only raycasts entities in the player's
 * own level, and Immersive Portals clears {@code crosshairPickEntity} when the
 * crosshair goes through a portal. When the crosshair is on a portal, this
 * raycasts the entities of the world behind it along the transformed view ray,
 * up to the block hit IP already found, and records the one in front. The
 * crosshair then shows that entity, and {@code ClientAttackMixin} sends the
 * attack / interaction for it.
 *
 * <p>The pick is stored in {@link CrossPortalEntityTarget} rather than in
 * {@code hitResult}, because IP swaps {@code hitResult} for the block hit of
 * the world behind the portal right before an attack is started.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererEntityPickMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Shadow
    private Minecraft minecraft;

    @Unique
    private static long ipvelocityfix$lastClearLog;

    @Inject(method = "pick(F)V", at = @At("RETURN"))
    private void ipvelocityfix$pickEntityThroughPortal(float partialTick, CallbackInfo ci) {
        if (!FixConfig.ENTITY_ATTACK_THROUGH_PORTAL.get()) {
            CrossPortalEntityTarget.clear();
            return;
        }
        if (minecraft.player == null || minecraft.level == null) {
            CrossPortalEntityTarget.clear();
            return;
        }
        if (!BlockManipulationClient.isPointingToPortal()) {
            ipvelocityfix$logClear("not pointing to a portal");
            CrossPortalEntityTarget.clear();
            return;
        }

        double reach = minecraft.player.entityInteractionRange();
        Vec3 cameraPos = minecraft.gameRenderer.getMainCamera().getPosition();
        Vec3 viewVector = minecraft.player.getViewVector(partialTick);

        Optional<Pair<Portal, RayTraceResult>> portalHit =
                PortalUtils.raytracePortalFromEntityView(minecraft.player, partialTick, reach, true,
                        portal -> portal.isInteractableBy(minecraft.player));
        if (portalHit.isEmpty()) {
            ipvelocityfix$logClear("no portal hit on the view ray");
            CrossPortalEntityTarget.clear();
            return;
        }
        Portal portal = portalHit.get().getFirst();
        ClientLevel remoteWorld = ClientWorldLoader.getWorld(portal.getDestDim());
        if (remoteWorld == null) {
            ipvelocityfix$logClear("remote world not loaded");
            CrossPortalEntityTarget.clear();
            return;
        }

        Vec3 from = portal.transformPoint(cameraPos);
        Vec3 to = portal.transformPoint(cameraPos.add(viewVector.scale(reach)));
        // Never target past the block IP already hit behind the portal.
        if (BlockManipulationClient.remoteHitResult != null
                && BlockManipulationClient.remoteHitResult.getType() == HitResult.Type.BLOCK) {
            Vec3 blockHit = BlockManipulationClient.remoteHitResult.getLocation();
            if (from.distanceToSqr(blockHit) < from.distanceToSqr(to)) {
                to = blockHit;
            }
        }

        AABB box = new AABB(from, to).inflate(1.0, 1.0, 1.0);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(remoteWorld, minecraft.player, from, to, box,
                entity -> entity != minecraft.player && entity.isPickable()
                        && !entity.isSpectator() && entity.isAlive(),
                0.3f);
        if (entityHit == null) {
            ipvelocityfix$logClear("no entity on the transformed ray");
            CrossPortalEntityTarget.clear();
            return;
        }
        Entity picked = entityHit.getEntity();
        CrossPortalEntityTarget.set(picked);
        minecraft.crosshairPickEntity = picked;
        if (FixConfig.debugLogging()) {
            IPVELOCITYFIX_LOGGER.info(
                    "[ip_velocity_fix] [crossPortal] picked {} through portal in {}",
                    picked.getName().getString(), portal.getDestDim().location());
        }
    }

    private static void ipvelocityfix$logClear(String reason) {
        if (!FixConfig.debugLogging()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - ipvelocityfix$lastClearLog < 1000) {
            return;
        }
        ipvelocityfix$lastClearLog = now;
        IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] [crossPortal] pick cleared: {}", reason);
    }
}
