package fr.killi.ipvelocityfix;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.entity.shooter.ShooterDataHolder;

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
 * <p>{@code initialData()} also wipes the state of the action in progress, in
 * particular {@code reloadTimestamp} / {@code reloadStateType}. TACZ ticks its
 * reload from those two fields, so a reload that was running during the
 * crossing used to be cancelled on the server only: no ammo was ever
 * transferred, the reload state synced to the client went back to
 * {@code NOT_RELOADING}, and the gun stayed unusable until it was drawn again.
 * The in-progress action state is therefore saved around the refresh and put
 * back, so the reload (and a bolt action or melee wind-up) simply continues on
 * the other side.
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

        final IGunOperator gunOperator = IGunOperator.fromLivingEntity(player);
        final ShooterDataHolder data = gunOperator.getDataHolder();

        final long reloadTimestamp = data.reloadTimestamp;
        final ReloadState.StateType reloadStateType = data.reloadStateType;
        final long boltTimestamp = data.boltTimestamp;
        final boolean isBolting = data.isBolting;

        gunOperator.initialData();

        if (FixConfig.TACZ_KEEP_RELOAD.get()) {
            data.reloadTimestamp = reloadTimestamp;
            data.reloadStateType = reloadStateType;
            data.boltTimestamp = boltTimestamp;
            data.isBolting = isBolting;
            if (FixConfig.debugLogging() && (reloadTimestamp != -1 || isBolting)) {
                org.slf4j.LoggerFactory.getLogger("ip_velocity_fix").info(
                        "[ip_velocity_fix] [tacz] refreshed gun state of {} after a portal, kept {} (bolting {})",
                        player.getGameProfile().getName(), reloadStateType, isBolting);
            }
        }
    }
}
