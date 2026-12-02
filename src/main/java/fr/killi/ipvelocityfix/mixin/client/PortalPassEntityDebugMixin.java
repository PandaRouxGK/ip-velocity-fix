package fr.killi.ipvelocityfix.mixin.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import fr.killi.ipvelocityfix.FixConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;

/**
 * Debug: what a portal pass does with the entities of the level it renders.
 *
 * <p>Entities of the world behind a portal are drawn during the portal pass.
 * This logs, once a second, the entity count of the level that pass renders,
 * which tells "the entity was never sent to the client" (absent from the list)
 * apart from "the entity is there but culled" (present in the list).
 */
@Mixin(GameRenderer.class)
public abstract class PortalPassEntityDebugMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");
    private static long ipvelocityfix$lastPassLog;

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

}

