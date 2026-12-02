package fr.killi.ipvelocityfix.mixin.client;

import java.util.function.Predicate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import fr.killi.ipvelocityfix.FixConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;

/**
 * Particles seen through portals.
 *
 * <p>To render what is behind a portal, Immersive Portals switches the client to
 * the destination world and renders it again inside the portal's stencil area.
 * The particle engine follows that switch, so the destination world's particles
 * are drawn inside the portal view as well.
 *
 * <p>Cancelling the particle render for the duration of a portal pass hides
 * those particles while the portal view itself keeps rendering. The player's own
 * world particles are drawn in the main pass and are not affected.
 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    @Inject(
            method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void ipvelocityfix$noParticlesInPortalView(LightTexture lightTexture, Camera camera, float partialTick,
            Frustum frustum, Predicate<ParticleRenderType> renderTypePredicate, CallbackInfo ci) {
        if (FixConfig.NO_PARTICLES_THROUGH_PORTAL.get() && PortalRendering.isRendering()) {
            ci.cancel();
        }
    }
}
