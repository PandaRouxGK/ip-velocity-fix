package fr.killi.ipvelocityfix.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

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
 * destination and clips it with the destination portal's inner plane. Under
 * Veil that clip plane is not honoured the way IP expects: nothing of the
 * projection survives, so a mob straddling a portal in the other dimension
 * only shows the half drawn inside the portal view. Passing no plane leaves
 * the projection unclipped, which puts the missing half back.
 *
 * <p>Only projections of entities whose level is not the viewer's are
 * affected; the same-dimension case, where IP's clip lands on the right
 * geometry, keeps it.
 */
@Mixin(CrossPortalEntityRenderer.class)
public abstract class RemoteProjectionClipMixin {
    @Unique
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Unique
    private static boolean ipvelocityfix$loggedUnclippedProjection;

    @Redirect(
            method = "renderProjectedEntity",
            at = @At(
                    value = "INVOKE",
                    target = "Lqouteall/imm_ptl/core/render/FrontClipping;setupInnerClipping(Lqouteall/q_misc_util/my_util/Plane;Lorg/joml/Matrix4f;D)V"))
    private static void ipvelocityfix$setupProjectionClipping(
            Plane clipping, Matrix4f modelView, double adjustment,
            Entity entity, Portal collidingPortal, PoseStack matrixStack) {
        if (clipping != null
                && FixConfig.REMOTE_PROJECTION_CLIP_FIX.get()
                && entity.level() != Minecraft.getInstance().level) {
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
