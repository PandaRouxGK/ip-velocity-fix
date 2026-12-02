package fr.killi.ipvelocityfix;

import com.tacz.guns.api.entity.IGunOperator;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * TACZ gun state after an Immersive Portals teleport.
 *
 * <p>TACZ keeps a {@code ShooterDataHolder} on every living entity (position
 * supplier, gun id, reload/bolt/script state). It refreshes that state when the
 * entity changes dimension, from NeoForge's
 * {@code EntityTravelToDimensionEvent} (TACZ's {@code TravelToDimensionEvent})
 * and when a player entity is rebuilt ({@code ServerPlayer#restoreFrom}).
 *
 * <p>Immersive Portals never calls {@code Entity#changeDimension}: its
 * {@code ServerTeleportationManager} removes the player from the old level and
 * adds it to the new one itself, through
 * {@code ServerLevel#addDuringTeleport}. The travel event therefore never
 * fires, the gun state is left as it was, and after the crossing the client
 * still predicts the shot (fire animation and sound) while the server rejects
 * it - no bullet, no ammo spent - until the gun is drawn again by switching
 * hotbar slots.
 *
 * <p>{@code EntityJoinLevelEvent} is fired by {@code addDuringTeleport}, so it
 * is the one hook IP does trigger. Running TACZ's own {@code initialData()}
 * there restores exactly what a vanilla dimension change restores.
 *
 * <p>Registered from {@link IPVelocityFix} only when TACZ is loaded.
 */
public final class TaczPlayerTeleportRefresh {
    @SubscribeEvent
    public void onPlayerJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!FixConfig.TACZ_REFRESH_GUN_STATE.get()) {
            return;
        }
        IGunOperator.fromLivingEntity(player).initialData();
    }
}
