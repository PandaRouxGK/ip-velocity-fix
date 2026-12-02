package fr.killi.ipvelocityfix.mixin;

import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.entity.shooter.LivingEntityDrawGun;
import com.tacz.guns.entity.shooter.LivingEntityShoot;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.util.time.GunTime;

import fr.killi.ipvelocityfix.FixConfig;

/**
 * Debug only: log the outcome of every server-side shoot request together with
 * the state that decides it, so a shot the server silently refuses can be
 * traced to the guard that refused it (gun binding, script failure, draw/bolt/
 * reload/sprint cooldown, or the client/server timestamp window).
 *
 * <p>Gated by {@link FixConfig#debugLogging()} and only present when TACZ is
 * installed ({@code ip_velocity_fix_tacz.mixins.json} is {@code required:false}).
 */
@Mixin(LivingEntityShoot.class)
public abstract class LivingEntityShootMixin {
    @Unique
    private static final Logger IPVELOCITYFIX_LOGGER = LoggerFactory.getLogger("ip_velocity_fix");

    @Shadow
    @Final
    private ShooterDataHolder data;

    @Shadow
    @Final
    private LivingEntityDrawGun draw;

    @Inject(
            method = "shoot(Ljava/util/function/Supplier;Ljava/util/function/Supplier;JF)Lcom/tacz/guns/api/entity/ShootResult;",
            at = @At("RETURN"))
    private void ipvelocityfix$logShootResult(Supplier<Float> pitch, Supplier<Float> yaw, long timestamp,
            float chargeProgress, CallbackInfoReturnable<ShootResult> cir) {
        if (!FixConfig.debugLogging()) {
            return;
        }
        IPVELOCITYFIX_LOGGER.info(
                "[ip_velocity_fix] [tacz] server shoot -> {} (gunId {}, currentGunItem {}, scriptFailed {}, drawCooldown {}, bolting {}, reload {}, sprint {}, base {}, now {}, clientStamp {})",
                cir.getReturnValue(),
                this.data.currentGunId,
                this.data.currentGunItem == null ? "null" : "set",
                this.data.gunScriptFailed,
                this.draw.getDrawCoolDown(),
                this.data.isBolting,
                this.data.reloadStateType,
                this.data.sprintTimeS,
                this.data.baseTimestamp,
                GunTime.nowMillis(),
                timestamp);
    }
}
