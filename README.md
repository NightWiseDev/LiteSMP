# LiteSMP

Lightweight teleport requests, homes and random teleport for survival (SMP) servers.
One small plugin instead of a big all-in-one: no database, no dependencies, no per-tick tasks.

- **Requires:** Paper (or a fork) 1.21 or newer, Java 21+
- **Dependencies:** none (the SQLite and MySQL drivers are built into Paper)

## Features

**Teleport requests**
- `/tpa <player>`, `/tpaccept`, `/tpdeny`, `/tpcancel`
- Clickable **[Accept]** / **[Deny]** buttons in chat
- Requests expire (default 30 s), can be used once, and are removed when a player leaves
- Hidden (vanished) players are treated as offline

**Homes**
- `/sethome [name]`, `/home [name]`, `/delhome <name>`, `/homes` (clickable list)
- Home limit per permission: `litesmp.homes.<number>` or `litesmp.homes.unlimited`
- Choose your storage: **SQLite** (default, one local file, zero setup) or **MySQL** (shared between servers)
- All database work runs off the main thread; if MySQL is unreachable the plugin falls back to SQLite and warns
**Random teleport**
- `/rtp` finds a safe spot: solid harmless ground, room to stand, not in oceans or rivers
- Chunks load asynchronously, so the server does not freeze
- Configurable centre (spawn, world border or fixed coordinates), min/max radius, allowed worlds

**Quality of life**
- Warm-up countdown that cancels on movement or damage
- Per-feature cooldowns
- Every message is editable in `messages.yml` (hex colours, gradients, MiniMessage, click and hover)
- A sound for every message, set in `config.yml`
- Tab completion everywhere, `/litesmp reload`

## Commands

| Command | Description | Permission |
|---|---|---|
| `/tpa <player>` | Ask to teleport to a player | `litesmp.tpa` |
| `/tpaccept` | Accept a request | `litesmp.tpa` |
| `/tpdeny` (alias `/tpadeny`) | Deny a request | `litesmp.tpa` |
| `/tpcancel` | Cancel your own request | `litesmp.tpa` |
| `/rtp` (alias `/randomtp`) | Random safe teleport | `litesmp.rtp` |
| `/sethome [name]` | Save a home | `litesmp.home` |
| `/home [name]` | Go to a home | `litesmp.home` |
| `/delhome <name>` | Delete a home | `litesmp.home` |
| `/homes` | List your homes | `litesmp.home` |
| `/litesmp reload` | Reload config and messages | `litesmp.admin` |

## Permissions

| Permission | Default | Description |
|---|---|---|
| `litesmp.tpa`, `litesmp.home`, `litesmp.rtp` | everyone | Use the feature |
| `litesmp.homes.<number>` | none | Home limit, e.g. `litesmp.homes.10` |
| `litesmp.homes.unlimited` | op | No home limit |
| `litesmp.bypass.cooldown` | op | Ignore cooldowns |
| `litesmp.bypass.warmup` | op | Teleport instantly |
| `litesmp.admin` | op | `/litesmp reload` |

## Using it together with EssentialsX

EssentialsX has its own `/tpa`, `/tpaccept`, `/home` and more. Only one plugin can own a command name.
Either disable the Essentials versions in `plugins/Essentials/config.yml`:

```yaml
disabled-commands:
  - tpa
  - tpaccept
  - tpdeny
  - tpahere
  - home
  - sethome
  - delhome
  - homes
  - rtp
```

or run LiteSMP commands with the prefix, for example `/litesmp:tpa`.
Clickable chat buttons use the short command names, so disabling the Essentials ones is recommended.

## Building

```
gradle build
```

Needs JDK 25 (Gradle toolchain) and Gradle 9.7+. The jar is created in `build/libs`; `gradle runServer` starts a test Paper server with the plugin.

## Notes

Not Folia-compatible (uses the standard Bukkit scheduler).
