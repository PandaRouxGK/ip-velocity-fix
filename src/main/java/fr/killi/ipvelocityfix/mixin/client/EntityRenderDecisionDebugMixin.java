package fr.killi.ipvelocityfix.mixin.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import fr.killi.ipvelocityfix.FixConfig;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.q_misc_util.my_util.Plane;

/**
 * Debug: the render decision taken for each living entity, and whether it was
 * taken during a portal pass.
 *
 * <p>In a portal pass Immersive Portals culls every entity that is not on the
 * destination side of the portal's clipping plane, and the mob reached through
 * the portal can be visible in the level list yet never drawn. This logs the
 * decision, the pass, and the signed distance to that plane.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDecisionDebugMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");
    private static long ipvelocityfix$lastDecisionLog;

    @Inject(method = "shouldRender", at = @At("RETURN"))
    private void ipvelocityfix$logRenderDecision(Entity entity, Frustum frustum, double camX, double camY,
            double camZ, CallbackInfoReturnable<Boolean> cir) {
        if (!FixConfig.debugLogging() || !(entity instanceof LivingEntity)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - ipvelocityfix$lastDecisionLog < 1000) {
            return;
        }
        ipvelocityfix$lastDecisionLog = now;
        boolean inPass = PortalRendering.isRendering();
        Portal portal = inPass ? PortalRendering.getRenderingPortal() : null;
        Plane inner = portal == null ? null : portal.getInnerClipping();
        Vec3 eye = entity.getEyePosition();
        double signedDistance = inner == null ? Double.NaN
                : eye.subtract(inner.pos()).dot(inner.normal());
        IPVELOCITYFIX_LOGGER.info(
                "[ip_velocity_fix] [crossPortal] shouldRender {} in {} at ({}): {} "
                        + "(pass={}, portal dest={}, plane distance={})",
                entity.getName().getString(), entity.level().dimension().location(),
                String.format("%.1f,%.1f,%.1f", entity.getX(), entity.getY(), entity.getZ()),
                cir.getReturnValue() ? "DRAWN" : "CULLED",
                inPass,
                portal == null ? "none" : portal.getDestDim().location().toString(),
                String.format("%.2f", signedDistance));
    }
}
