package fr.killi.ipvelocityfix.mixin.client;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
import com.mojang.datafixers.util.Pair;
import qouteall.q_misc_util.my_util.RayTraceResult;

/**
 * Entity pick through a portal.
 *
 * <p>Vanilla {@code GameRenderer.pick} only raycasts entities in the player's
 * own level, and Immersive Portals clears {@code crosshairPickEntity} when
 * the crosshair goes through a portal, so an entity behind a portal can
 * never be attacked from the front side. When the player is pointing through
 * a portal, this raycasts the entities of the world behind it (along the
 * transformed view ray, up to the block hit IP already found) and, if one is
 * in front of that block, makes it the crosshair target. The interact packet
 * is then resolved in that world on the server (see
 * {@code ServerInteractThroughPortalMixin}).
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererEntityPickMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Shadow
    private Minecraft minecraft;

    @Inject(method = "pick(F)V", at = @At("RETURN"))
    private void ipvelocityfix$pickEntityThroughPortal(float partialTick, CallbackInfo ci) {
        if (!FixConfig.ENTITY_ATTACK_THROUGH_PORTAL.get()) {
            return;
        }
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        if (!BlockManipulationClient.isPointingToPortal()) {
            return;
        }
        if (minecraft.crosshairPickEntity != null) {
            return;
        }

        double reach = minecraft.player.entityInteractionRange();
        Vec3 cameraPos = minecraft.gameRenderer.getMainCamera().getPosition();
        Vec3 viewVector = minecraft.player.getViewVector(partialTick);

        Optional<Pair<Portal, RayTraceResult>> portalHit =
                PortalUtils.raytracePortalFromEntityView(minecraft.player, partialTick, reach, true,
                        portal -> portal.isInteractableBy(minecraft.player));
        if (portalHit.isEmpty()) {
            return;
        }
        Portal portal = portalHit.get().getFirst();
        ClientLevel remoteWorld = ClientWorldLoader.getWorld(portal.getDestDim());
        if (remoteWorld == null) {
            return;
        }

        Vec3 from = portal.transformPoint(cameraPos);
        Vec3 to = portal.transformPoint(cameraPos.add(viewVector.scale(reach)));
        // Do not target past the block IP already hit behind the portal.
        if (BlockManipulationClient.remoteHitResult != null
                && BlockManipulationClient.remoteHitResult.getType() == HitResult.Type.BLOCK) {
            Vec3 blockHit = BlockManipulationClient.remoteHitResult.getLocation();
            if (from.distanceTo(blockHit) < to.distanceTo(blockHit)) {
                to = blockHit;
            }
        }

        AABB box = minecraft.player.getBoundingBox().expandTowards(viewVector.scale(reach)).inflate(1.0, 1.0, 1.0);
        // The box above is in the player's level coordinates; rebuild it in
        // the remote world from the transformed ray instead.
        box = new AABB(from, to).inflate(1.0, 1.0, 1.0);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(remoteWorld, minecraft.player, from, to, box,
                entity -> entity != minecraft.player && entity.isPickable()
                        && !entity.isSpectator() && entity.isAlive(),
                0.3f);
        if (entityHit == null) {
            return;
        }
        minecraft.crosshairPickEntity = entityHit.getEntity();
        minecraft.hitResult = entityHit;
        if (FixConfig.debugLogging()) {
            IPVELOCITYFIX_LOGGER.info(
                    "[ip_velocity_fix] [crossPortal] picked {} through portal in {}",
                    entityHit.getEntity().getName().getString(), portal.getDestDim().location());
        }
    }
}
