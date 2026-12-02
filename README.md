# IP Velocity Fix

A small NeoForge 1.21.1 companion mod for **Immersive Portals Revamped** (`ip_aeronautics`) that keeps
entity and projectile velocity intact when a solid block sits behind a portal.

Without it, an arrow (or any fast projectile) fired at a portal built into a wall hits the block
*behind* the portal, in the source dimension, and loses all of its velocity — or never crosses at all.
Entities moving through `Entity.move` lose their momentum the same way, because the block behind the
portal is still treated as a wall on this side.

## What it patches

All fixes are independent and toggleable in `config/ip_velocity_fix-common.toml`.

| Toggle | Default | Path | What it does |
| --- | --- | --- | --- |
| `fixes.discardBlocksBehindPortal` | `true` | `Entity.move` (players, mobs, minecarts, move-based projectiles) | After `PortalCollisionHandler.processThisSideCollisionShape`, discards block shapes fully behind the portal plane and clips straddling shapes to the front half-space. |
| `fixes.ignoreBlockHitBehindPortal` | `true` | `AbstractArrow.tick` raycast (arrows, tridents) | Turns a `Level.clip` block hit into a miss when the segment crosses a portal before reaching the block behind it. |
| `fixes.triggerPortalTeleport` | `true` | Server teleport | Starts Immersive Portals' own teleport (`ServerTeleportationManager.startTeleportingRegularEntity`) as soon as a projectile crosses a portal, instead of waiting for IP's portal-tick eye-segment check, which can miss its one-tick window for fast projectiles. |
| `fixes.stopBeforePortalPlane` | `true` | `AbstractArrow.tick` final `setPos` | Truncates the projectile's end-of-tick position to just before the portal plane, so it does not end its step inside the block behind the portal while the teleport task runs. |
| `tacz.ignoreBlockHitBehindPortal` | `true` | TACZ bullets | Turns `EntityKineticBullet`'s own block raycast hit into a miss when the bullet segment crosses a portal first, so the wall behind the portal does not consume the bullet. |
| `tacz.teleportThroughPortal` | `true` | TACZ bullets | Teleports TACZ bullets through portals from this mod. Immersive Portals refuses them: a TACZ bullet moves ~12 blocks/tick (rifle) to ~29 (sniper), far above IP's ~4.5 blocks/tick entity teleport limit. |
| `tacz.refreshGunStateAfterTeleport` | `true` | Players with a TACZ gun | Re-runs TACZ's own gun-state refresh (`IGunOperator.initialData()`) when a player is added to a level, which is the only hook IP triggers when it teleports a player. Without it the gun fires client-side only after a crossing: animation and sound play, the server refuses the shot, and no ammo is spent. |
| `debug.debugLogging` | `false` | — | Logs every portal crossing handled by the mod. Also enabled by `-Dipvelocityfix.debug=true`. |

Turning a toggle off makes that patch a no-op for its path, which is the quickest way to isolate which
part of the patch is responsible for a remaining issue.

## Requirements

- Minecraft 1.21.1, NeoForge 21.1.x (developed against 21.1.268)
- [Immersive Portals Revamped](https://github.com/Alex-Guha/immersive-portals-revamped) `ip_aeronautics` **2.10.3 or newer**
- Java 21
- Optional: [TACZ](https://github.com/MUKSC/TACZ) `1.2.0` or newer, for the bullet patch only. Without it the mod loads fine and the `[tacz]` toggles do nothing.

Client and server: **both** sides need the mod (the mixins touch server-side teleportation).

## Building

The mod compiles against `ip_aeronautics`, which is **not** redistributed here. Download the jar and
drop it in `libs/`:

```
libs/ip_aeronautics-2.10.3.jar
```

Then:

```
./gradlew build
```

The jar lands in `build/libs/ip_velocity_fix-<version>.jar`.

## How it works

`PortalCollisionHandler.processThisSideCollisionShape` only drops this-side block shapes that are
**fully contained** in the portal's collision exclusion shape. A block behind the portal that sticks
out of that box — typically the wall the portal is mounted in — survives clipping and stops the moving
entity before it can cross, zeroing its velocity.

Arrows never go through `Entity.move`: `AbstractArrow.tick` raycasts `pos -> pos + velocity` with
`Level.clip`, hits the block behind the portal in the current dimension, and parks itself in it
(`inGround`, velocity zeroed). Immersive Portals then has nothing left to teleport with momentum.

The patch runs in three layers on that path: ignore the bogus block hit, stop just before the plane,
and start IP's teleport directly rather than relying on its one-tick eye-segment window.

### TACZ bullets

`EntityKineticBullet` does not use vanilla projectile movement at all. `onBulletTick` runs its own
block raycast (which hits the wall behind the portal and discards the bullet), then `tick` moves the
bullet with a blind `setPos(pos + velocity)` — a ~12 block jump for a rifle, straight past the portal.

Immersive Portals cannot take over here: `startTeleportingRegularEntity` silently drops entities that
moved more than ~4.5 blocks in a tick (`lastTickPos.distanceToSqr(pos) > 20`), which is every TACZ
bullet. So this mod performs the teleport itself using IP's public helpers: `transformPoint` for the
position and `transformLocalVec` for the velocity (no IP 15 blocks/tick cap, so sniper rounds keep
their speed). Same-dimension portals move the bullet in place; cross-dimension portals rebuild it
from TACZ's own spawn data so damage, pierce, speed and life survive — IP's own cross-dimension
recreation would reset every TACZ-specific field.

### TACZ gun state after a portal

TACZ keeps a `ShooterDataHolder` per living entity (gun binding, reload/bolt state, script failure
flag, cooldowns) and refreshes it when the entity changes dimension — from NeoForge's
`EntityTravelToDimensionEvent`, and from `ServerPlayer#restoreFrom` when a player entity is rebuilt.

Immersive Portals never goes through `Entity#changeDimension`: its `ServerTeleportationManager`
removes the player from the old level and adds it to the new one itself
(`ServerLevel#addDuringTeleport`). The travel event never fires, so the gun state is left behind and
the server refuses every shot after the crossing — while the client, whose state is fine, keeps
predicting the shot: fire animation and sound, no bullet, no ammo spent. Drawing the gun again by
switching hotbar slots fixes it until the next portal.

`EntityJoinLevelEvent` *is* fired by `addDuringTeleport`, so the patch runs TACZ's own
`initialData()` there (server side, only when TACZ is installed), which restores exactly what a
vanilla dimension change restores. This is the same bug TACZ fixes for vanilla portals in upstream
issue #355.

## Credits

- Immersive Portals by qouteall, Nick1st and contributors (Apache-2.0)
- Immersive Aeronautics by ItsSoBread (Apache-2.0)
- Immersive Portals Revamped by Alex Guha (Apache-2.0)

This mod only patches their behaviour at runtime and ships none of their code.

## License

MIT
