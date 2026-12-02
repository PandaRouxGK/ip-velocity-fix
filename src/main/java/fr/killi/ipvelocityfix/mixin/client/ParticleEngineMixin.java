package fr.killi.ipvelocityfix.mixin.client;

import java.util.function.Predicate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import fr.killi.ipvelocityfix.FixConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;

/**
 * Particles seen through portals.
 *
 * <p>Immersive Portals renders the world behind a portal with the one and only
 * particle engine: {@code MyGameRenderer} points the engine at the destination
 * world ({@code IEParticleManager.ip_setWorld}) and also replaces
 * {@code client.level} for the duration of the pass, then restores both.
 *
 * <p>Comparing the engine's world with {@code client.level} therefore never
 * detects the portal view, because both were swapped. The player entity itself
 * keeps its own level for the whole pass (only a real teleport moves it), so an
 * engine pointed at a different level than the player's is rendering the world
 * seen through a portal. Cancelling there hides those particles while the portal
 * view and the player's own particles keep rendering.
 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    @Shadow
    protected ClientLevel level;

    @Inject(
            method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void ipvelocityfix$noParticlesInPortalView(LightTexture lightTexture, Camera camera, float partialTick,
            Frustum frustum, Predicate<ParticleRenderType> renderTypePredicate, CallbackInfo ci) {
        if (!FixConfig.NO_PARTICLES_THROUGH_PORTAL.get()) {
            return;
        }

        final Minecraft minecraft = Minecraft.getInstance();
        final boolean renderingRemoteWorld = minecraft.player != null && level != minecraft.player.level();

        if (PortalRendering.isRendering() || renderingRemoteWorld) {
            ci.cancel();
        }
    }
}
