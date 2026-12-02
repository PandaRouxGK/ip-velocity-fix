package fr.killi.ipvelocityfix.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import fr.killi.ipvelocityfix.FixConfig;
import net.minecraft.world.phys.shapes.VoxelShape;
import qouteall.imm_ptl.core.collision.CollisionHelper;
import qouteall.imm_ptl.core.collision.PortalCollisionHandler;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.q_misc_util.my_util.Plane;

/**
 * Patch A — AABB collision path ({@code Entity.move}).
 *
 * <p>{@code PortalCollisionHandler.processThisSideCollisionShape} only removes
 * this-side shapes that are fully contained in the portal's collision
 * exclusion shape. A block behind the portal that extends beyond that box
 * (typically the wall the portal is built into) is kept and stops the entity
 * before it can cross, wiping out its velocity.
 *
 * <p>This inject runs after the original processing and additionally clips
 * every remaining shape against the portal's outer clipping plane: shapes
 * fully behind the plane are discarded ({@code null}, the same signal the
 * original code uses for fully excluded shapes), shapes straddling the plane
 * are clipped to the front half-space. Shapes fully in front are untouched.
 */
@Mixin(PortalCollisionHandler.class)
public abstract class PortalCollisionHandlerMixin {
    @Inject(method = "processThisSideCollisionShape", at = @At("RETURN"), cancellable = true)
    private static void ipvelocityfix$discardBlocksBehindPortal(VoxelShape shape, List<Portal> portals, CallbackInfoReturnable<VoxelShape> cir) {
        if (!FixConfig.DISCARD_BLOCKS_BEHIND_PORTAL.get()) {
            return;
        }
        VoxelShape result = cir.getReturnValue();
        if (result == null || result.isEmpty()) {
            return;
        }

        for (Portal portal : portals) {
            Plane plane = portal.getPortalShape().getOuterClipping(portal.getThisSideState());
            if (plane == null) {
                continue;
            }
            VoxelShape clipped = CollisionHelper.clipVoxelShape(result, plane.pos(), plane.normal());
            if (clipped == null) {
                cir.setReturnValue(null);
                return;
            }
            result = clipped;
        }
        cir.setReturnValue(result);
    }
}
