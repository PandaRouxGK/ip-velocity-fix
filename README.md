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
| `tacz.keepReloadThroughTeleport` | `true` | TACZ players | Keeps a reload (or bolt action, or melee wind-up) alive across the gun-state refresh. `initialData()` wipes `reloadTimestamp`/`reloadStateType`, which TACZ ticks its reload from, so crossing a portal mid-reload used to cancel the reload on the server only: no ammo transferred, gun unusable until drawn again. |
| `crossPortal.lineOfSight` | `false` (**NOT STABLE**, disabled by default) | `LivingEntity.hasLineOfSight` | Vanilla returns false across levels, so a mob (or an enderman, via `EnderMan.isLookingAtMe`) can never see a player on the other side of a cross-dimension portal. This allows the check when a portal links the two levels, the viewer can see the portal, and the transformed sight line is clear in the destination level. **Disabled by default: True Immersion is re-activated and covers this natively — keep it off unless you remove True Immersion.** |
| `crossPortal.mobTarget` | `true` | `TargetingConditions.test`, `Mob.isWithinMeleeAttackRange`, `Mob.serverAiStep` | Range and melee reach are measured with raw coordinates, so a mob and a player brought together by a portal are hundreds of blocks apart numerically. Measuring through the portal is not enough on its own: `NearestAttackableTargetGoal` searches a box around the mob in its own level, so a player in another level is never a candidate. A hostile mob therefore acquires a player seen through a nearby portal itself (follow range and sight line measured through it), and is walked to that portal after its own AI ran, where IP's entity teleport carries it across. |
| `crossPortal.entityAttack` | `false` (**NOT STABLE**, disabled by default) | `GameRenderer.pick`, `Minecraft.startAttack` / `startUseItem` / `continueAttack` (client), `ServerGamePacketListenerImpl.handleInteract` (server) | Vanilla picks entities in the player's level only (IP clears `crosshairPickEntity` through a portal), and IP then replaces `hitResult` with the block behind the portal before `startAttack`, so a click would mine that block. This raycasts the world behind the portal for entities, keeps the pick out of reach of that swap, and sends the attack / use for it; the server resolves the entity id in the other levels and performs the action there when the portal brings the player within reach. Covers both the crosshair visual pick (`GameRendererEntityPickMixin` + `CrossPortalEntityTarget`) and the actual player attack/interact through the portal. **Disabled by default: True Immersion is re-activated and covers this natively — keep it off unless you remove True Immersion.** |
| `debug.debugLogging` | `false` | — | Logs every portal crossing handled by the mod. Also enabled by `-Dipvelocityfix.debug=true`. |

Turning a toggle off makes that patch a no-op for its path, which is the quickest way to isolate which
part of the patch is responsible for a remaining issue.


### Compatibility with True Immersion

[Immersive Portals: True Immersion](https://modrinth.com/mod/immersive-portals-true-immersion) (addon Astrologic) is a much larger addon that makes Immersive Portals behave as true world connections (portal-aware combat, AI, projectiles, particles, sounds, block interaction, fluids, and mod-compat). On my instance it is **re-activated** alongside this mod.

Because the two mods overlap on perception/combat, the following toggles are **NOT STABLE and disabled by default** -- let True Immersion handle them:

- `crossPortal.lineOfSight` -- **not stable**, default `false` (vision mob -> player through a portal)
- `crossPortal.entityAttack` -- **not stable**, default `false` (visual crosshair pick + player attacks/interacts a mob seen through a portal, both are the same toggle)

Only enable them again when True Immersion is removed. Everything else (projectile velocity preservation, TACZ bullets + gun state, `mobTarget` navigation, `remoteProjectionClip`) stays active.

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

### Cross-portal behaviour

Immersive Portals deliberately removes the wall between two places, so a lot of vanilla logic that was
harmless when a portal was just a picture now reaches across one. Each of these has its own toggle:

Block interaction, container access and particles through a portal are Immersive Portals' own
features and are left to it: the pick in `BlockManipulationClient.updatePointedBlock` records the hit
behind the portal in `remotePointedDim` / `remoteHitResult`, `isPointingToPortal()` makes the client
redirect the break and use packets to `BlockManipulationServer.RemoteCallables`, and those replay them
in the destination world (`doProcessPlayerAction`, `doProcessUseItemOn`). Nothing here blocks that.
What IP does *not* do, and this mod adds, is the perception and entity side of a cross-dimension
portal:

- **Sight through a portal.** `LivingEntity.hasLineOfSight` returns false for any pair in different
  levels, and clips the raw segment otherwise. Every `TargetGoal` asks that check through
  `Mob.getSensing()`, and so does `EnderMan.isLookingAtMe`. This allows the check when a portal links
  the two levels, the viewer can see the portal, and the transformed sight line is clear on the
  destination side.
- **Range and melee through a portal.** `TargetingConditions.test` compares raw coordinates, so a mob
  in the Nether and a player in the Overworld are ~200 blocks apart even when the portal puts them
  side by side, and `Mob.isWithinMeleeAttackRange` intersects raw boxes. Both are measured through
  the portal instead. A mob whose target lives in another level is then walked to the portal
  (`Mob.customServerAiStep`), where IP's own entity teleport carries it to the player's side and
  normal same-level AI takes over.
- **Attacking entities through a portal.** Vanilla `GameRenderer.pick` raycasts entities in the
  player's own level, and IP clears `crosshairPickEntity` when the crosshair goes through a portal, so
  a mob behind a portal could never be targeted. The client now raycasts the entities of the world
  behind the portal along the transformed view ray, and `ServerGamePacketListenerImpl.handleInteract`
  resolves the entity id in the other levels when it is not in the player's, performing the attack or
  interaction there when the portal brings the player within entity-interaction reach.

## Credits

- Immersive Portals by qouteall, Nick1st and contributors (Apache-2.0)
- Immersive Aeronautics by ItsSoBread (Apache-2.0)
- Immersive Portals Revamped by Alex Guha (Apache-2.0)

This mod only patches their behaviour at runtime and ships none of their code.

## License

MIT
