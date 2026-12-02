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
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;

/**
 * Attack / interact with the entity picked through a portal.
 *
 * <p>Immersive Portals wraps {@code Minecraft.startAttack} and
 * {@code startUseItem} so that, while the crosshair is on a portal, they run
 * with {@code hitResult} replaced by the block hit of the world behind the
 * portal. Vanilla therefore breaks that block instead of hitting the entity
 * seen through the portal. These run at the head of both methods and send the
 * packet for the entity picked by {@link GameRendererEntityPickMixin}, which
 * the swap cannot hide.
 *
 * <p>Only the packet is sent, no client-side prediction: the target lives in
 * another level, so a predicted hit would apply its damage and knockback a
 * second time, on stale coordinates.
 *
 * <p>Holding a button behaves exactly like vanilla: a held left click does not
 * attack again (vanilla only attacks on the click), and a held right click
 * re-uses only after the vanilla {@code rightClickDelay} of 4 ticks, which this
 * handler sets itself because cancelling {@code startUseItem} would otherwise
 * bypass it and spam the packet every tick.
 */
@Mixin(Minecraft.class)
public abstract class ClientAttackMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Shadow
    protected int missTime;

    @Shadow
    protected int rightClickDelay;

    @Shadow
    public LocalPlayer player;

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void ipvelocityfix$attackThroughPortal(CallbackInfoReturnable<Boolean> cir) {
        Entity target = CrossPortalEntityTarget.get();
        if (FixConfig.debugLogging()) {
            IPVELOCITYFIX_LOGGER.info(
                    "[ip_velocity_fix] [crossPortal] startAttack: target={} missTime={} handsBusy={}",
                    target == null ? "null" : target.getName().getString(), missTime,
                    player != null && player.isHandsBusy());
        }
        if (missTime > 0 || !FixConfig.ENTITY_ATTACK_THROUGH_PORTAL.get()) {
            return;
        }
        target = crossPortalTarget();
        if (target == null || player.isHandsBusy()) {
            return;
        }
        attack(target);
        cir.setReturnValue(true);
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void ipvelocityfix$useOnEntityThroughPortal(CallbackInfo ci) {
        Entity target = CrossPortalEntityTarget.get();
        if (FixConfig.debugLogging()) {
            IPVELOCITYFIX_LOGGER.info(
                    "[ip_velocity_fix] [crossPortal] startUseItem: target={} handsBusy={}",
                    target == null ? "null" : target.getName().getString(),
                    player != null && player.isHandsBusy());
        }
        if (!FixConfig.ENTITY_ATTACK_THROUGH_PORTAL.get()) {
            return;
        }
        target = crossPortalTarget();
        if (target == null || player.isHandsBusy()) {
            return;
        }
        // Vanilla startUseItem sets rightClickDelay = 4 before anything else. A
        // held right click must not chain one interaction per tick.
        rightClickDelay = 4;
        player.connection.send(ServerboundInteractPacket.createInteractionPacket(
                target, player.isShiftKeyDown(), InteractionHand.MAIN_HAND));
        player.swing(InteractionHand.MAIN_HAND);
        if (FixConfig.debugLogging()) {
            IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] [crossPortal] use sent for {}",
                    target.getName().getString());
        }
        ci.cancel();
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void ipvelocityfix$keepAttackingThroughPortal(boolean leftClick, CallbackInfo ci) {
        if (!FixConfig.ENTITY_ATTACK_THROUGH_PORTAL.get()) {
            return;
        }
        // Vanilla would mine the block behind the entity for the whole hold.
        // Like vanilla against a same-level entity, holding attacks nothing:
        // only the click itself attacks.
        if (crossPortalTarget() != null) {
            ci.cancel();
        }
    }

    private void attack(Entity target) {
        player.connection.send(ServerboundInteractPacket.createAttackPacket(target, player.isShiftKeyDown()));
        player.resetAttackStrengthTicker();
        player.swing(InteractionHand.MAIN_HAND);
        if (FixConfig.debugLogging()) {
            IPVELOCITYFIX_LOGGER.info("[ip_velocity_fix] [crossPortal] attack sent for {}",
                    target.getName().getString());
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
