package fr.killi.ipvelocityfix.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import fr.killi.ipvelocityfix.FixConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.CrossPortalEntityRenderer;
import qouteall.imm_ptl.core.render.FrontClipping;
import qouteall.q_misc_util.my_util.Plane;

/**
 * Rebuild the half of a straddling entity that pokes into the viewer's
 * dimension when that entity stands in another one.
 *
 * <p>Immersive Portals draws that half as a projection at the portal's
 * destination, through the main render pass, and clips it with the
 * destination portal's inner plane. Under Veil that clip plane is not honoured
 * the way IP expects, so nothing of the projection survives and a mob
 * straddling a portal in the other dimension only shows the half drawn inside
 * the portal view. Passing no plane leaves the projection unclipped, which
 * puts the missing half back.
 *
 * <p>Only projections of entities whose level is not the viewer's are
 * affected; the same-dimension case keeps IP's clip.
 */
@Mixin(CrossPortalEntityRenderer.class)
public abstract class RemoteProjectionClipMixin {
    @Unique
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Unique
    private static boolean ipvelocityfix$loggedUnclippedProjection;

    @Unique
    private static long ipvelocityfix$lastProjectionLog;

    @Redirect(
            method = "renderProjectedEntity",
            at = @At(
                    value = "INVOKE",
                    target = "Lqouteall/imm_ptl/core/render/FrontClipping;setupInnerClipping(Lqouteall/q_misc_util/my_util/Plane;Lorg/joml/Matrix4f;D)V"))
    private static void ipvelocityfix$setupProjectionClipping(
            Plane clipping, Matrix4f modelView, double adjustment,
            Entity entity, Portal collidingPortal, PoseStack matrixStack) {
        if (clipping != null && ipvelocityfix$isRemoteEntity(entity)) {
            if (FixConfig.debugLogging() && !ipvelocityfix$loggedUnclippedProjection) {
                ipvelocityfix$loggedUnclippedProjection = true;
                IPVELOCITYFIX_LOGGER.info(
                        "[ip_velocity_fix] [crossPortal] projection of {} from {} into {} drawn without its "
                                + "clip plane",
                        entity.getName().getString(),
                        entity.level().dimension().location(),
                        collidingPortal.getDestDim().location());
            }
            FrontClipping.setupInnerClipping(null, modelView, adjustment);
            return;
        }
        FrontClipping.setupInnerClipping(clipping, modelView, adjustment);
    }

    /**
     * True for an entity of a client world that is not the one being rendered. The projection of such an entity is
     * drawn in the viewer's world, so IP's clip plane, built from the portal in the entity's own world, does not
     * describe it.
     */
    @Unique
    private static boolean ipvelocityfix$isRemoteEntity(Entity entity) {
        return FixConfig.REMOTE_PROJECTION_CLIP_FIX.get()
                && entity.level() != Minecraft.getInstance().level;
    }

    /** Debug: whether the projection pass runs, and in which world. */
    @Inject(method = "renderEntityProjections", at = @At("HEAD"))
    private static void ipvelocityfix$logProjectionPass(PoseStack matrixStack, CallbackInfo ci) {
        if (!FixConfig.debugLogging()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - ipvelocityfix$lastProjectionLog < 1000) {
            return;
        }
        ipvelocityfix$lastProjectionLog = now;
        Minecraft minecraft = Minecraft.getInstance();
        IPVELOCITYFIX_LOGGER.info(
                "[ip_velocity_fix] [crossPortal] projection pass in {} at camera ({})",
                minecraft.level == null ? "none" : minecraft.level.dimension().location(),
                minecraft.gameRenderer.getMainCamera().getPosition());
    }

    /**
     * Debug: whether the actual entity draw is reached for a remote projection, and with which camera offset.
     */
    @Inject(method = "renderEntity", at = @At("HEAD"))
    private static void ipvelocityfix$logProjectionDraw(
            Entity entity, Portal transformingPortal, PoseStack matrixStack, CallbackInfo ci) {
        if (!FixConfig.debugLogging() || !ipvelocityfix$isRemoteEntity(entity)) {
            return;
        }
        Vec3 cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 instant = entity.xo == 0 && entity.yo == 0
                ? entity.position()
                : new Vec3(entity.xo, entity.yo, entity.zo).lerp(entity.position(), 1.0);
        IPVELOCITYFIX_LOGGER.info(
                "[ip_velocity_fix] [crossPortal] projection draw of {} from {} at ({}) to {}: "
                        + "camera ({}), destDim={}, clipEnabled={}",
                entity.getName().getString(),
                entity.level().dimension().location(),
                String.format("%.2f,%.2f,%.2f", entity.getX(), entity.getY(), entity.getZ()),
                String.format("%.2f,%.2f,%.2f", instant.x, instant.y, instant.z),
                String.format("%.2f,%.2f,%.2f", cameraPos.x, cameraPos.y, cameraPos.z),
                transformingPortal.getDestDim().location(),
                FrontClipping.isClippingEnabled);
    }

    /** Debug: the geometry a remote projection is about to be drawn with. */
    @Inject(method = "renderProjectedEntity", at = @At("HEAD"))
    private static void ipvelocityfix$logRemoteProjection(
            Entity entity, Portal collidingPortal, PoseStack matrixStack, CallbackInfo ci) {
        if (!FixConfig.debugLogging() || !ipvelocityfix$isRemoteEntity(entity)) {
            return;
        }
        Vec3 cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 projected = collidingPortal.transformPoint(entity.position());
        Plane inner = collidingPortal.getInnerClipping();
        IPVELOCITYFIX_LOGGER.info(
                "[ip_velocity_fix] [crossPortal] projecting {} from {} at ({}) to ({}) in {}: "
                        + "camera ({}), {} blocks from camera, portal origin ({}), inner clipping {}",
                entity.getName().getString(),
                entity.level().dimension().location(),
                String.format("%.2f,%.2f,%.2f", entity.getX(), entity.getY(), entity.getZ()),
                String.format("%.2f,%.2f,%.2f", projected.x, projected.y, projected.z),
                collidingPortal.getDestDim().location(),
                String.format("%.2f,%.2f,%.2f", cameraPos.x, cameraPos.y, cameraPos.z),
                String.format("%.2f", projected.distanceTo(cameraPos)),
                collidingPortal.getOriginPos(),
                inner == null
                        ? "none"
                        : String.format("pos=(%.2f,%.2f,%.2f) normal=(%.2f,%.2f,%.2f)",
                                inner.pos().x, inner.pos().y, inner.pos().z,
                                inner.normal().x, inner.normal().y, inner.normal().z));
    }
}
