package fr.killi.ipvelocityfix.mixin.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import fr.killi.ipvelocityfix.CrossPortalEntityTarget;
import fr.killi.ipvelocityfix.FixConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;

/**
 * Attack / interact with the entity picked through a portal.
 *
 * <p>Immersive Portals wraps {@code Minecraft.startAttack} and
 * {@code startUseItem} so that, while the crosshair is on a portal, they run
 * with {@code hitResult} replaced by the block hit of the world behind the
 * portal. Vanilla therefore breaks that block instead of hitting the entity
 * seen through the portal. These run at the head of both methods and act on
 * the entity picked by {@link GameRendererEntityPickMixin}, which the swap
 * cannot hide.
 *
 * <p>Holding the attack key is cancelled too, for the same reason: vanilla
 * would keep mining the block behind the entity.
 */
@Mixin(Minecraft.class)
public abstract class ClientAttackMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Shadow
    protected int missTime;

    @Shadow
    public LocalPlayer player;

    @Shadow
    public MultiPlayerGameMode gameMode;

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void ipvelocityfix$attackThroughPortal(CallbackInfoReturnable<Boolean> cir) {
        if (missTime > 0 || !FixConfig.ENTITY_ATTACK_THROUGH_PORTAL.get()) {
            return;
        }
        Entity target = crossPortalTarget();
        if (target == null) {
            return;
        }
        if (player.isHandsBusy()) {
            return;
        }
        gameMode.attack(player, target);
        player.swing(InteractionHand.MAIN_HAND);
        if (FixConfig.debugLogging()) {
            IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] [crossPortal] attack sent for {}",
                    target.getName().getString());
        }
        cir.setReturnValue(true);
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void ipvelocityfix$useOnEntityThroughPortal(CallbackInfo ci) {
        if (!FixConfig.ENTITY_ATTACK_THROUGH_PORTAL.get()) {
            return;
        }
        Entity target = crossPortalTarget();
        if (target == null) {
            return;
        }
        if (player.isHandsBusy()) {
            return;
        }
        gameMode.interact(player, target, InteractionHand.MAIN_HAND);
        player.swing(InteractionHand.MAIN_HAND);
        if (FixConfig.debugLogging()) {
            IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] [crossPortal] use sent for {}",
                    target.getName().getString());
        }
        ci.cancel();
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void ipvelocityfix$doNotMineBehindEntity(boolean leftClick, CallbackInfo ci) {
        if (!FixConfig.ENTITY_ATTACK_THROUGH_PORTAL.get()) {
            return;
        }
        // Vanilla does nothing while the crosshair is on an entity; without
        // this, the block behind the entity would be mined instead.
        if (crossPortalTarget() != null) {
            ci.cancel();
        }
    }

    private Entity crossPortalTarget() {
        Entity target = CrossPortalEntityTarget.get();
        if (target == null || player == null) {
            return null;
        }
        // Only when the target really is in another world: same-level picks go
        // through vanilla.
        if (target.level() == player.level()) {
            CrossPortalEntityTarget.clear();
            return null;
        }
        return target;
    }
}
