package fr.killi.ipvelocityfix.mixin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import fr.killi.ipvelocityfix.FixConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationServer;

/**
 * Cross-portal block actions, enforced on the server.
 *
 * <p>The client redirects a click that landed on a cross-portal target
 * ({@code MixinMultiPlayerGameMode}, driven by
 * {@code BlockManipulationClient.remotePointedDim}) to
 * {@code BlockManipulationServer.RemoteCallables}. Those decode the packet and
 * replay it in the destination world through {@code doProcessPlayerAction}
 * (mining, and breaking/placing on the far half of a straddling ship) and
 * {@code doProcessUseItemOn} (using an item on a block: opening a chest, using a
 * lever, placing a block).
 *
 * <p>Both are reached only from that redirected path - normal same-world
 * interaction never goes through them - so refusing here stops the action
 * without touching anything the player does in their own world, and without
 * depending on the client having honoured the pick.
 */
@Mixin(value = BlockManipulationServer.class, remap = false)
public abstract class BlockManipulationServerMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Inject(method = "doProcessPlayerAction", at = @At("HEAD"), cancellable = true, remap = false)
    private static void ipvelocityfix$noCrossPortalBreak(ServerLevel world, ServerPlayer player,
            ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        if (!FixConfig.NO_BLOCK_INTERACTION_THROUGH_PORTAL.get()) {
            return;
        }

        if (FixConfig.debugLogging()) {
            IPVELOCITYFIX_LOGGER.info(
                    "[ip_velocity_fix] [crossPortal] refused cross-portal {} by {} in {} at {}",
                    packet.getAction(), player.getGameProfile().getName(), world.dimension().location(),
                    packet.getPos());
        }

        ci.cancel();
    }

    @Inject(method = "doProcessUseItemOn", at = @At("HEAD"), cancellable = true, remap = false)
    private static void ipvelocityfix$noCrossPortalUse(ServerLevel world, ServerPlayer player,
            ServerboundUseItemOnPacket packet, CallbackInfo ci) {
        if (FixConfig.NO_BLOCK_INTERACTION_THROUGH_PORTAL.get()) {
            if (FixConfig.debugLogging()) {
                IPVELOCITYFIX_LOGGER.info(
                        "[ip_velocity_fix] [crossPortal] refused cross-portal item use by {} in {} at {}",
                        player.getGameProfile().getName(), world.dimension().location(),
                        packet.getHitResult().getBlockPos());
            }
            ci.cancel();
            return;
        }

        if (!FixConfig.NO_CONTAINER_ACCESS_THROUGH_PORTAL.get()) {
            return;
        }

        final BlockPos pos = packet.getHitResult().getBlockPos();
        if (!world.isLoaded(pos) || !(world.getBlockEntity(pos) instanceof Container)) {
            return;
        }

        if (FixConfig.debugLogging()) {
            IPVELOCITYFIX_LOGGER.info(
                    "[ip_velocity_fix] [crossPortal] refused cross-portal container use by {} at {}",
                    player.getGameProfile().getName(), pos);
        }

        ci.cancel();
    }
}
