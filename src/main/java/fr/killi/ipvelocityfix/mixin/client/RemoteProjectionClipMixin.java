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
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.CrossPortalEntityRenderer;
import qouteall.imm_ptl.core.render.FrontClipping;
import qouteall.q_misc_util.my_util.Plane;

/**
 * Rebuild the half of a straddling entity that pokes into the viewer's
 * dimension when that entity stands in another one.
 *
 * <p>Immersive Portals draws that half as a projection at the portal's
 * destination and clips it with the destination portal's inner plane. Two
 * clips stand in the way of that projection. The one the projection sets up
 * is dropped here. The other is worse: IP redirects the {@code renderEntity}
 * call of {@code LevelRenderer.renderLevel}, and a projection goes through
 * that same call, so {@code beforeRenderingEntity} installs the source
 * portal's outer clip plane over the projection before it is drawn. That
 * plane lives in the source dimension while the projection is drawn at the
 * destination, so it cuts the whole projection away. Under Veil nothing of
 * the projection then survives and a mob straddling a portal in the other
 * dimension only shows the half drawn inside the portal view.
 *
 * <p>Only projections of entities whose level is not the viewer's are
 * affected; the same-dimension case keeps IP's clipping untouched.
 */
@Mixin(CrossPortalEntityRenderer.class)
public abstract class RemoteProjectionClipMixin {
    @Unique
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Unique
    private static boolean ipvelocityfix$loggedUnclippedProjection;

    @Unique
    private static boolean ipvelocityfix$loggedOuterClip;

    /**
     * Immersive Portals ties the outer clip of a straddling entity to the portal it crosses, which a projection
     * drawn in the destination dimension does not share.
     */
    @Inject(method = "beforeRenderingEntity", at = @At("HEAD"), cancellable = true)
    private static void ipvelocityfix$skipOuterClippingForProjection(
            Entity entity, PoseStack matrixStack, CallbackInfo ci) {
        if (ipvelocityfix$isRemoteProjection(entity)) {
            if (FixConfig.debugLogging() && !ipvelocityfix$loggedOuterClip) {
                ipvelocityfix$loggedOuterClip = true;
                IPVELOCITYFIX_LOGGER.info(
                        "[ip_velocity_fix] [crossPortal] projection of {} from {} skips the outer clip of its "
                                + "source portal",
                        entity.getName().getString(), entity.level().dimension().location());
            }
            ci.cancel();
        }
    }

    @Unique
    private static boolean ipvelocityfix$isRemoteProjection(Entity entity) {
        return FixConfig.REMOTE_PROJECTION_CLIP_FIX.get()
                && CrossPortalEntityRenderer.isRenderingEntityProjection
                && entity.level() != Minecraft.getInstance().level;
    }

    @Redirect(
            method = "renderProjectedEntity",
            at = @At(
                    value = "INVOKE",
                    target = "Lqouteall/imm_ptl/core/render/FrontClipping;setupInnerClipping(Lqouteall/q_misc_util/my_util/Plane;Lorg/joml/Matrix4f;D)V"))
    private static void ipvelocityfix$setupProjectionClipping(
            Plane clipping, Matrix4f modelView, double adjustment,
            Entity entity, Portal collidingPortal, PoseStack matrixStack) {
        if (clipping != null && ipvelocityfix$isRemoteProjection(entity)) {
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
}
