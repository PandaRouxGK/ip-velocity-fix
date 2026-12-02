package fr.killi.ipvelocityfix.mixin.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import fr.killi.ipvelocityfix.FixConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.q_misc_util.my_util.Plane;

/**
 * Debug: what a portal pass does with the entities of the level it renders.
 *
 * <p>Entities of the world behind a portal are drawn during the portal pass,
 * where {@code EntityRenderDispatcher.shouldRender} decides each one. This
 * logs, once a second, the entity count of the rendered level and the decision
 * taken for living entities, with the signed distance to the destination
 * clipping plane that drove it. Used to tell "the entity is not there on the
 * client" from "the entity is there but culled".
 */
@Mixin(GameRenderer.class)
public abstract class PortalPassEntityDebugMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");
    private static long ipvelocityfix$lastPassLog;
    private static long ipvelocityfix$lastDecisionLog;

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void ipvelocityfix$logPassEntities(CallbackInfo ci) {
        if (!FixConfig.debugLogging() || !PortalRendering.isRendering()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - ipvelocityfix$lastPassLog < 1000) {
            return;
        }
        ipvelocityfix$lastPassLog = now;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return;
        }
        int total = 0;
        int living = 0;
        StringBuilder names = new StringBuilder();
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            total++;
            if (entity instanceof LivingEntity) {
                living++;
                if (names.length() < 220) {
                    names.append(entity.getName().getString()).append('@')
                            .append(String.format("%.1f,%.1f,%.1f",
                                    entity.getX(), entity.getY(), entity.getZ()))
                            .append("; ");
                }
            }
        }
        Portal portal = PortalRendering.getRenderingPortal();
        IPVELOCITYFIX_LOGGER.info(
                "[ip_velocity_fix] [crossPortal] portal pass rendering {} (portal {} -> {}): {} entities, {} living [{}]",
                minecraft.level.dimension().location(),
                portal == null ? "?" : portal.getDestDim().location(),
                portal == null ? "?" : portal.level().dimension().location(),
                total, living, names);
    }

    @Inject(method = "shouldRender", at = @At("RETURN"))
    private void ipvelocityfix$logRenderDecision(Entity entity, Frustum frustum, double camX, double camY,
            double camZ, CallbackInfoReturnable<Boolean> cir) {
        if (!FixConfig.debugLogging() || !PortalRendering.isRendering()) {
            return;
        }
        if (!(entity instanceof LivingEntity)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - ipvelocityfix$lastDecisionLog < 1000) {
            return;
        }
        ipvelocityfix$lastDecisionLog = now;
        Portal portal = PortalRendering.getRenderingPortal();
        Plane inner = portal == null ? null : portal.getInnerClipping();
        Vec3 eye = entity.getEyePosition();
        double signedDistance = inner == null ? Double.NaN
                : eye.subtract(inner.pos()).dot(inner.normal());
        IPVELOCITYFIX_LOGGER.info(
                "[ip_velocity_fix] [crossPortal] shouldRender {} in {} at ({}): {} "
                        + "(plane distance {}, plane {}, valve {})",
                entity.getName().getString(), entity.level().dimension().location(),
                String.format("%.1f,%.1f,%.1f", entity.getX(), entity.getY(), entity.getZ()),
                cir.getReturnValue() ? "DRAWN" : "CULLED",
                String.format("%.2f", signedDistance),
                inner == null ? "none"
                        : String.format("(%.1f,%.1f,%.1f) n(%.2f,%.2f,%.2f)",
                                inner.pos().x, inner.pos().y, inner.pos().z,
                                inner.normal().x, inner.normal().y, inner.normal().z),
                String.format("%.2f", -0.01));
    }
}
