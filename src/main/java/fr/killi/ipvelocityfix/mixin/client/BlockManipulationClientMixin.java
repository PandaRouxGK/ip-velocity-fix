package fr.killi.ipvelocityfix.mixin.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import fr.killi.ipvelocityfix.FixConfig;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.Container;
import net.minecraft.world.phys.BlockHitResult;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationClient;

/**
 * Cross-portal target behind the crosshair.
 *
 * <p>{@code BlockManipulationClient.updatePointedBlock} raycasts the world seen
 * through a portal and records what it hit in the public statics
 * {@code remotePointedDim} / {@code remoteHitResult}. Everything that follows
 * depends on them: {@code isPointingToPortal()} is what makes the client redirect
 * the break/use packets to the other world. Dropping them at the end of the
 * method leaves the click in the player's own world, with the miss result IP
 * already put in {@code client.hitResult}, so no packet is redirected at all.
 *
 * <p>The server refuses those actions as well ({@link fr.killi.ipvelocityfix.mixin.BlockManipulationServerMixin});
 * this half only keeps the crosshair from showing a target that cannot be used.
 */
@Mixin(value = BlockManipulationClient.class, remap = false)
public abstract class BlockManipulationClientMixin {
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Inject(method = "updatePointedBlock", at = @At("RETURN"), remap = false)
    private static void ipvelocityfix$dropCrossPortalTarget(float partialTick, CallbackInfo ci) {
        if (BlockManipulationClient.remotePointedDim == null) {
            return;
        }

        boolean drop = FixConfig.NO_BLOCK_INTERACTION_THROUGH_PORTAL.get();

        if (!drop && FixConfig.NO_CONTAINER_ACCESS_THROUGH_PORTAL.get()
                && BlockManipulationClient.remoteHitResult instanceof BlockHitResult hitResult) {
            final ClientLevel remoteWorld = BlockManipulationClient.getRemotePointedWorld();
            drop = remoteWorld != null && remoteWorld.getBlockEntity(hitResult.getBlockPos()) instanceof Container;
        }

        if (!drop) {
            return;
        }

        if (FixConfig.debugLogging()) {
            IPVELOCITYFIX_LOGGER.info(
                    "[ip_velocity_fix] [crossPortal] dropped cross-portal target in {} at {}",
                    BlockManipulationClient.remotePointedDim.location(),
                    BlockManipulationClient.remoteHitResult == null ? "?" : BlockManipulationClient.remoteHitResult.getLocation());
        }

        BlockManipulationClient.remotePointedDim = null;
        BlockManipulationClient.remoteHitResult = null;
    }
}
