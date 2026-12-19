# MineBoard · Mining Leaderboard

[简体中文](README.md) | **English**

MineBoard is a server-side mod for **Minecraft: Java Edition + Fabric**. It counts how many blocks each player has mined, renders a live leaderboard on the sidebar scoreboard, and provides a set of `/mb` commands for querying and maintaining the data.

> No client installation required — pure server-side logic with no mixins, so vanilla clients can join as usual.

---

## Preview

![MineBoard sidebar preview](docs/demo-en_US.png)

The sidebar shows the mining leaderboard, with online/recorded players, TPS / MSPT and CPU / MEM usage pinned to the bottom.

---

## Features

- **Automatic tracking**: listens to `PlayerBlockBreakEvents.AFTER`; every successfully broken block counts as 1.
- **Live sidebar**: sorted by total blocks mined, showing the top N players (default 10 rows, 1–15 configurable). Supports `&`/`§` color codes and hex colors (`&#RRGGBB`).
- **Footer stats**: a fixed footer showing online/recorded player counts, TPS / MSPT and CPU/MEM usage. Footer rows are implemented as negative scores (-1/-2/-3), so rows, text and colors are fully configurable. TPS and MSPT are both live values.
- **Title placeholders**: `{total}`, `{players}`, `{top}`, `{online}`, with automatic thousands separators.
- **Line placeholders**: `{rank}`, `{player}`, `{count}` for custom formatting.
- **Per-block statistics**: optionally records counts per block type; see `/mb stats <player>` and `/mb blocks`.
- **Per-player visibility**: each player can hide/show the sidebar for themselves with `/mb hide`, `/mb show`, `/mb sidebar`; the preference is stored in the data file and survives restarts, respawns and dimension changes.
- **Filters**: disable creative/spectator counting, exclude dimensions (e.g. the End) or blocks (e.g. bedrock), or ignore player names by regex.
- **Safe persistence**: data is written to `config/mineboard/players.json` using atomic replaces, `.bak` backups and automatic quarantine of corrupted files; periodic saves run asynchronously and never block the main thread.
- **Complete command set**: paging, self lookup, player lookup, block stats, save, reload, show/hide, single reset, global reset.
- **Console friendly**: SLF4J logging with a startup banner.

---

## Requirements

| Item | Requirement |
| --- | --- |
| Minecraft | Java Edition; the exact version depends on the build you download |
| Fabric Loader | At least the version declared by `depends.fabricloader` in `fabric.mod.json` |
| Fabric API | Required; must match the game version (see release notes) |
| Java | A JDK matching the target game version; see `options.release` in `build.gradle` |

> Version numbers live only in build configuration: `gradle.properties` (game, loader, loom, Fabric API), `fabric.mod.json` (runtime dependencies) and `build.gradle` (Java target). Bumping the game version only requires editing those files.

> Modern Minecraft is no longer obfuscated, and the Fabric toolchain uses official (Mojang) names directly; this project is developed against the official mappings and does **not** need Yarn mappings.

---

## Supported versions

| Minecraft | MineBoard |
| --- | --- |
| 26.4.1 | v1.0.2+26.4.1 |
| 26.4 | v1.0.1+26.4 |

> The table only lists versions that are actually released/maintained; add a row when a new game version is supported. Build artifacts are named `mineboard-v<mod_version>+<minecraft_version>.jar`, e.g. `mineboard-v1.0.2+26.4.1.jar`.

---

## Installation

1. Install [Fabric Loader](https://fabricmc.net/use/server/) on the server (at least the version required by the mod metadata).
2. Put a **Fabric API matching the server's game version** and the MineBoard jar into `mods/`.
3. Start the server; `config/mineboard/config.json` and `players.json` are generated on first start.

> If the game, Fabric Loader or Fabric API version does not match, Fabric reports the missing dependency in the startup log — switch to a matching version accordingly.

---

## Commands

Main command `/mineboard`, alias `/mb`.

| Command | Permission | Description |
| --- | --- | --- |
| `/mb` or `/mb help` | Everyone | Show command help |
| `/mb top [page]` | Everyone | Browse the leaderboard (10 players per page) |
| `/mb me` | Player | Show your own rank and total |
| `/mb sidebar` | Player | Toggle your own sidebar visibility |
| `/mb hide` | Player | Hide your own sidebar |
| `/mb show` | Player | Show your own sidebar |
| `/mb stats [player]` | Everyone | Player details: rank, total, last mined, top 5 block types |
| `/mb blocks [limit]` | Everyone | Server-wide block type stats (top 10 by default) |
| `/mb save` | Admin | Write in-memory data to disk immediately |
| `/mb reload` | Admin | Reload `config.json` and apply it immediately |
| `/mb reloaddata` | Admin | Reload `players.json` (discards unsaved in-memory changes) |
| `/mb toggle` | Admin | Show/hide the sidebar leaderboard (persisted to config) |
| `/mb reset <player>` | Admin | Reset one player's data (offline players supported) |
| `/mb resetall` | Admin | Immediately clear every player's data; old data is backed up to `players.json.bak` |

> Admin permission: `LEVEL_GAMEMASTERS` (vanilla OP level 2).

---

## Configuration

Path: `config/mineboard/config.json`

| Field | Default | Description |
| --- | --- | --- |
| `enabled` | `true` | Whether the sidebar leaderboard is shown |
| `title` | `"§6§l挖掘榜"` | Title; supports placeholders and color codes |
| `lineFormat` | `"§f{player}"` | Format of each player row; by default only the name (the red number on the right is the total) |
| `lines` | `10` | Number of player rows (1–15); footer rows share the 15-row limit |
| `footerLines` | see below | Rows pinned to the bottom, implemented as negative scores (-1, -2, -3…); set to `[]` to disable |
| `updateIntervalTicks` | `40` | Leaderboard refresh interval in real time: `20` = 1 second (based on 20 tps, unaffected by `/tick rate`); refreshes even when nobody is mining |
| `footerUpdateIntervalTicks` | `40` | Footer TPS/MSPT/CPU/MEM refresh interval, also real-time: `20` = 1 second; smaller is more responsive, larger saves bandwidth |
| `saveIntervalSeconds` | `300` | Auto-save interval in seconds; `0` saves only on shutdown |
| `countCreative` | `false` | Count mining in creative mode |
| `countSpectator` | `false` | Count mining in spectator mode |
| `trackPerBlock` | `true` | Record per-block-type details (disabling empties the block lists in `/mb blocks` and `/mb stats`) |
| `ignoredDimensions` | `[]` | Dimension IDs not to count, e.g. `["minecraft:the_end"]` |
| `ignoredBlocks` | `[]` | Block IDs not to count, e.g. `["minecraft:bedrock"]` |
| `ignoredNameRegex` | `""` | Regex of player names to ignore (`find` semantics); empty disables it, e.g. `"^bot_|^Test"` |

Placeholders:

- Title / footer: `{total}` server total, `{players}` recorded players, `{online}` online players, `{top}` first place, `{tps}` current TPS, `{mspt}` current MSPT, `{cpu}` system CPU usage, `{mem}` system memory usage
- Line format: `{rank}`, `{player}`, `{count}`

Example (default look: player name + red total + three footer rows; the Chinese strings are the shipped defaults and can be replaced with anything):

```json
{
  "enabled": true,
  "title": "§6§l挖掘榜",
  "lineFormat": "§f{player}",
  "lines": 12,
  "footerLines": [
    "§a在线 §f{online} §7| §a记录 §f{players}",
    "§aTPS: §f{tps} §7| §aMSPT: §f{mspt}",
    "§aCPU: §f{cpu}% §7| §aMEM: §f{mem}%"
  ],
  "updateIntervalTicks": 40,
  "footerUpdateIntervalTicks": 40,
  "saveIntervalSeconds": 300,
  "countCreative": false,
  "countSpectator": false,
  "trackPerBlock": true,
  "ignoredDimensions": [],
  "ignoredBlocks": [],
  "ignoredNameRegex": ""
}
```

Apply changes with `/mb reload` (or restart the server).

---

## Data files

Path: `config/mineboard/`

| File | Contents |
| --- | --- |
| `config.json` | Configuration |
| `players.json` | Player mining data, keyed by UUID |
| `players.json.bak` | Backup of the previous save |
| `players.json.corrupt-<timestamp>` | Created only if the data file is corrupted; the original is moved here |
| `config.json.corrupt-<timestamp>` | Created only if the config file is corrupted; the original is moved here |

`players.json` structure:

```json
{
  "version": 1,
  "players": {
    "069a79f4-44e9-4726-a5be-fca90e38aaf5": {
      "name": "Notch",
      "total": 12345,
      "lastMined": 1765000000000,
      "sidebarHidden": false,
      "blocks": {
        "minecraft:stone": 10000,
        "minecraft:dirt": 2345
      }
    }
  }
}
```

- Data is keyed by **UUID**, so renaming does not lose progress; the display name is updated on the next join.
- To migrate servers, copy the whole `config/mineboard/` directory.

---

## Building from source

You need a **JDK matching the target Minecraft version** (the exact target is set by `options.release` in `build.gradle`) and network access to `maven.fabricmc.net`.

```bash
# Windows
set JAVA_HOME=E:\path\to\jdk
gradlew.bat build

# Linux / macOS
export JAVA_HOME=/path/to/jdk
./gradlew build
```

Output: `build/libs/mineboard-v1.0.2+26.4.1.jar` (plus `-sources.jar`). The file name pattern is `mineboard-v<mod_version>+<minecraft_version>.jar`, and both versions come from `gradle.properties`.

> If downloading Gradle from `services.gradle.org` is slow or the connection resets, replace `distributionUrl` in `gradle/wrapper/gradle-wrapper.properties` with a mirror URL for the **same Gradle version**, e.g.
> `distributionUrl=https\://mirrors.cloud.tencent.com/gradle/gradle-<version>-bin.zip`.

Development:

```bash
gradlew.bat runServer     # start a dev server
gradlew.bat runClient     # start a dev client
```

---

## Project layout

```
src/main/java/top/naidc/mineboard/
├── MineBoard.java            # entry point: config/data loading, lifecycle, refresh and save
├── MineBoardConfig.java      # config.json read/write, defaults and validation
├── MineBoardData.java        # players.json read/write, sorting, stats, reset
├── PlayerRecord.java         # per-player data model
├── LeaderboardManager.java   # sidebar objective creation, rendering and cleanup
├── MineBoardEvents.java      # Fabric event registration
├── MineBoardCommands.java    # /mineboard and /mb commands
└── util/
    ├── Text.java             # & / § / &#RRGGBB color code parser
    ├── FormatUtil.java       # number, time and block-name formatting
    └── MineBoardFiles.java   # atomic writes and backups
```

### Key design

- **Server-thread state**: all data is read and written only on the server thread to avoid races; disk writes run asynchronously on a single-thread executor.
- **Throttled refresh**: refreshes are scheduled in real time (`updateIntervalTicks` / `footerUpdateIntervalTicks`, converted to seconds based on 20 tps) and compared against a signature of "title + every row's text + every row's score", so unchanged content is never pushed to the scoreboard.
- **Scoreboard is not persisted**: the objective is removed on shutdown; JSON is the only source of truth and the world save is not polluted.
- **Events only**: uses only public Fabric API events (`PlayerBlockBreakEvents`, `ServerLifecycleEvents`, `ServerTickEvents`, `ServerPlayConnectionEvents`, `CommandRegistrationCallback` and the player lifecycle events), with no mixins or internal APIs.

---

## FAQ

**The sidebar is not showing.**
Check that `enabled` is `true` and that no other plugin/mod occupies the sidebar slot; run `/mb toggle` to restore it.

**Mining does not count.**
Check creative mode (not counted by default), ignored dimensions/blocks, or the `ignoredNameRegex` filter.

**Can it count blocks placed?**
No, only mining is tracked.

**Does it work in singleplayer (integrated server)?**
Yes. `environment` is `*`, so singleplayer worlds record data as well; the files live in the client's `.minecraft/config/mineboard/`.

---

## License

This project is licensed under the GNU Lesser General Public License v3.0 (LGPL-3.0):

- [LICENSE](LICENSE) — LGPL-3.0 text
- [LICENSE.GPL-3.0](LICENSE.GPL-3.0) — GPLv3 text referenced by LGPL-3.0

> LGPL-3.0 is a weak copyleft license: closed-source programs or modpacks may link against this mod; however, if you modify the mod itself and distribute it, your changes must also be released under LGPL-3.0, and users must be able to replace the library with another version.
