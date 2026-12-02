package fr.killi.ipvelocityfix.mixin.client;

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
 * Containers behind a portal.
 *
 * <p>When the crosshair raycast through a portal lands on a block,
 * {@code BlockManipulationClient.updatePointedBlock} records the remote world and
 * hit in {@code remotePointedDim} / {@code remoteHitResult}; the click is then
 * replayed in that world, which is how a chest behind a portal opens.
 *
 * <p>This runs at the end of that method and drops the remote target when the
 * block it landed on holds a {@link Container} block entity, so a container can
 * no longer be opened through a portal while mining and placing keep working.
 */
@Mixin(value = BlockManipulationClient.class, remap = false)
public abstract class BlockManipulationClientMixin {
    @Inject(method = "updatePointedBlock", at = @At("RETURN"), remap = false)
    private static void ipvelocityfix$noContainerThroughPortal(float partialTick, CallbackInfo ci) {
        if (!FixConfig.NO_CONTAINER_ACCESS_THROUGH_PORTAL.get()) {
            return;
        }
        if (BlockManipulationClient.remotePointedDim == null) {
            return;
        }
        if (!(BlockManipulationClient.remoteHitResult instanceof BlockHitResult hitResult)) {
            return;
        }
        final ClientLevel remoteWorld = BlockManipulationClient.getRemotePointedWorld();
        if (remoteWorld == null) {
            return;
        }
        if (remoteWorld.getBlockEntity(hitResult.getBlockPos()) instanceof Container) {
            BlockManipulationClient.remotePointedDim = null;
            BlockManipulationClient.remoteHitResult = null;
        }
    }
}
