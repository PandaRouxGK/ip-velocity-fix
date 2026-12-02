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
| `debug.debugLogging` | `false` | — | Logs every portal crossing handled by the mod. Also enabled by `-Dipvelocityfix.debug=true`. |

Turning a toggle off makes that patch a no-op for its path, which is the quickest way to isolate which
part of the patch is responsible for a remaining issue.

## Requirements

- Minecraft 1.21.1, NeoForge 21.1.x (developed against 21.1.268)
- [Immersive Portals Revamped](https://github.com/Alex-Guha/immersive-portals-revamped) `ip_aeronautics` **2.10.3 or newer**
- Java 21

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

## Credits

- Immersive Portals by qouteall, Nick1st and contributors (Apache-2.0)
- Immersive Aeronautics by ItsSoBread (Apache-2.0)
- Immersive Portals Revamped by Alex Guha (Apache-2.0)

This mod only patches their behaviour at runtime and ships none of their code.

## License

MIT
