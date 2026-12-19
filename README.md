# MineBoard · 我的世界挖掘榜

**简体中文** | [English](README.en-US.md)

MineBoard 是一个面向 **Minecraft: Java Edition + Fabric** 的服务端 Mod。它统计每名玩家挖掉了多少方块，并把实时排行榜显示在右侧计分板（sidebar）上，同时提供 `/mb` 系列命令查询、导出与维护数据。

> 本 Mod **不需要安装到客户端**，纯服务端逻辑，不加任何 Mixin，服务器装好即可生效；原版客户端可以直接进服。

---

## 预览

![MineBoard 侧边栏效果](docs/demo.png)

侧边栏显示挖掘排行榜，底部固定展示在线/记录人数、TPS / MSPT 与 CPU / 内存占用。

---

## 功能特性

- **自动统计**：监听 `PlayerBlockBreakEvents.AFTER`，玩家每成功挖掉一个方块就记 1 个。
- **实时侧边栏**：按累计挖掘数排序，显示前 N 名（默认 10 行，可配 1–15 行），支持 `&`/`§` 颜色代码与十六进制颜色（`&#RRGGBB`）。
- **页脚信息**：底部固定显示「在线 / 记录玩家数」、TPS / MSPT、CPU/MEM 占用；页脚用 -1/-2/-3 负分实现，行数、文案、颜色都能在配置里自由增删。TPS 与 MSPT 均为实时值。
- **标题占位符**：`{total}` 全服累计、`{players}` 上榜人数、`{top}` 第一名、`{online}` 在线人数，数字自动千分位。
- **行格式占位符**：`{rank}`、`{player}`、`{count}`，可自由定制样式。
- **明细统计**：可选记录每种方块的挖掘数，支持 `/mb stats <玩家>` 与 `/mb blocks`。
- **个人显示开关**：每个玩家可以用 `/mb hide`、`/mb show`、`/mb sidebar` 单独控制自己看不看侧边栏，偏好会保存在数据文件里，重启/重生/换维度后依然生效。
- **过滤规则**：可关闭创造/旁观统计，可按维度（如末地）或方块（如基岩）排除。
- **安全持久化**：数据写入 `config/mineboard/players.json`，原子替换 + `.bak` 备份 + 损坏自动挪走；定时异步保存，不卡主线程。
- **完整命令**：排行榜翻页、查自己、查他人、方块统计、保存、重载、显示/隐藏、单人重置、全服清空。
- **控制台友好**：使用 SLF4J 输出，启动 Banner 与关键操作都有日志。

---

## 环境要求

| 项目 | 要求 |
| --- | --- |
| Minecraft | Java 版，具体版本以你下载的 Mod 构建所适配的版本为准 |
| Fabric Loader | 不低于 `fabric.mod.json` 中 `depends.fabricloader` 声明的最低版本 |
| Fabric API | 必需依赖，版本需与游戏版本匹配（见发布说明） |
| Java | 与目标游戏版本匹配的 JDK，编译目标见 `build.gradle` 的 `options.release` |

> 具体版本号只保留在构建配置中：`gradle.properties`（游戏、Loader、Loom、Fabric API）、`fabric.mod.json`（运行时依赖）、`build.gradle`（Java 编译目标）。升级游戏版本时改这里即可，无需同步修改本文档。

> 新版 Minecraft 的游戏本体已不再混淆，Fabric 工具链直接使用官方（Mojang）名字；本项目按官方映射开发，构建时**不需要 Yarn 映射**。

---

## 版本支持

| Minecraft | MineBoard |
| --- | --- |
| 26.4.1 | v1.0.2+26.4.1 |
| 26.4 | v1.0.1+26.4 |

> 上表只列出实际发布/维护的适配版本，适配新游戏版本后在此追加一行。构建产物的文件名就是 `mineboard-v<mod_version>+<minecraft_version>.jar`，例如 `mineboard-v1.0.2+26.4.1.jar`。

---

## 安装

1. 服务器安装 [Fabric Loader](https://fabricmc.net/use/server/)，版本不低于 Mod 元数据要求。
2. 把**与服务器游戏版本匹配**的 Fabric API 和本 Mod 的 jar 一起放进 `mods/`。
3. 启动服务器，首次启动会自动生成 `config/mineboard/config.json` 与 `players.json`。

> 游戏版本、Fabric Loader 或 Fabric API 版本不匹配时，Fabric 会在启动日志中明确提示缺失依赖，按提示换用对应版本即可。

---

## 命令

主命令 `/mineboard`，别名 `/mb`。

| 命令 | 权限 | 说明 |
| --- | --- | --- |
| `/mb` 或 `/mb help` | 所有人 | 查看命令帮助 |
| `/mb top [页码]` | 所有人 | 分页查看排行榜（每页 10 人） |
| `/mb me` | 玩家 | 查看自己的排名与累计挖掘数 |
| `/mb sidebar` | 玩家 | 切换自己的侧边栏显示（只影响自己） |
| `/mb hide` | 玩家 | 隐藏自己的侧边栏 |
| `/mb show` | 玩家 | 显示自己的侧边栏 |
| `/mb stats [玩家]` | 所有人 | 查看玩家详情：排名、总数、最近挖掘、最常挖的 5 种方块 |
| `/mb blocks [数量]` | 所有人 | 全服方块类型统计（默认前 10） |
| `/mb save` | 管理员 | 立即把内存数据写入磁盘 |
| `/mb reload` | 管理员 | 重新加载配置文件 `config.json` 并立即生效 |
| `/mb reloaddata` | 管理员 | 重新加载玩家数据文件 `players.json`（会丢弃内存中未保存的改动） |
| `/mb toggle` | 管理员 | 显示 / 隐藏侧边栏排行榜（会写回配置） |
| `/mb reset <玩家>` | 管理员 | 重置单个玩家的挖掘数据（支持离线玩家） |
| `/mb resetall` | 管理员 | 立即清空所有玩家的数据；执行前会把旧数据备份到 `players.json.bak` |

> 管理员权限：`LEVEL_GAMEMASTERS`（对应原版 OP 等级 2）。

---

## 配置文件

路径：`config/mineboard/config.json`

| 字段 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `true` | 是否显示侧边栏排行榜 |
| `title` | `"§6§l挖掘榜"` | 标题，支持占位符与颜色代码 |
| `lineFormat` | `"§f{player}"` | 每条记录的显示格式；默认只显示玩家名，右侧红色数字就是挖掘数 |
| `lines` | `10` | 玩家行数（1–15）；加上页脚后总行数不会超过 15 |
| `footerLines` | 见下方默认值 | 固定在侧边栏底部的信息行，用负分（-1、-2、-3…）实现；设为 `[]` 关闭 |
| `updateIntervalTicks` | `40` | 排行榜刷新间隔，按真实时间计：`20` = 1 秒（以 20 tps 为基准，不随 `/tick rate` 变化）；即使没人挖方块也会定时刷新 |
| `footerUpdateIntervalTicks` | `40` | 页脚 TPS / MSPT / CPU / MEM 的刷新间隔，同样按真实时间计：`20` = 1 秒；调小更实时，调大更省带宽 |
| `saveIntervalSeconds` | `300` | 自动保存间隔（秒），`0` 表示只在关服时保存 |
| `countCreative` | `false` | 是否统计创造模式挖掘 |
| `countSpectator` | `false` | 是否统计旁观者模式 |
| `trackPerBlock` | `true` | 是否记录每种方块的明细（关闭后 `/mb blocks`、`/mb stats` 的方块列表为空） |
| `ignoredDimensions` | `[]` | 不统计的维度 ID，如 `["minecraft:the_end"]` |
| `ignoredBlocks` | `[]` | 不统计的方块 ID，如 `["minecraft:bedrock"]` |
| `ignoredNameRegex` | `""` | 不统计的玩家名正则，匹配到即忽略（`find` 语义）；空字符串表示关闭，例如 `"^bot_|^Test"` |

占位符：

- 标题 / 页脚：`{total}` 全服累计、`{players}` 已记录玩家数、`{online}` 在线人数、`{top}` 第一名、`{tps}` 当前 TPS、`{mspt}` 当前 MSPT、`{cpu}` 系统 CPU 占用、`{mem}` 系统内存占用
- 行格式：`{rank}` 名次、`{player}` 玩家名、`{count}` 挖掘数

示例（默认外观：玩家名 + 右侧红色挖掘数 + 底部三行信息）：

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

改完执行 `/mb reload` 即可（或重启服务器）。

---

## 数据文件

路径：`config/mineboard/`

| 文件 | 内容 |
| --- | --- |
| `config.json` | 配置文件 |
| `players.json` | 玩家挖掘数据（UUID 为键） |
| `players.json.bak` | 上一次保存的备份 |
| `players.json.corrupt-<时间戳>` | 仅当数据文件损坏时生成，原文件会被移到这里 |
| `config.json.corrupt-<时间戳>` | 仅当配置文件损坏时生成，原文件会被移到这里 |

`players.json` 结构：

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

- 数据按 **UUID** 存储，改名不会丢数据；玩家再次进服时会自动更新显示名。
- 迁移服务器时，把整个 `config/mineboard/` 目录复制过去即可。

---

## 从源码构建

需要**与目标 Minecraft 版本匹配的 JDK**（具体编译目标由 `build.gradle` 中的 `options.release` 指定），以及能访问 `maven.fabricmc.net` 的网络。

```bash
# Windows
set JAVA_HOME=E:\path\to\jdk
gradlew.bat build

# Linux / macOS
export JAVA_HOME=/path/to/jdk
./gradlew build
```

产物：`build/libs/mineboard-v1.0.2+26.4.1.jar`（以及 `-sources.jar`），文件名格式为 `mineboard-v<mod_version>+<minecraft_version>.jar`，两个版本号都来自 `gradle.properties`。

> 如果 `services.gradle.org` 下载 Gradle 很慢或连接被重置，可以把 `gradle/wrapper/gradle-wrapper.properties` 里的
> `distributionUrl` 换成镜像中**同一 Gradle 版本**的地址，例如
> `distributionUrl=https\://mirrors.cloud.tencent.com/gradle/gradle-<版本>-bin.zip`。

开发调试：

```bash
gradlew.bat runServer     # 启动开发服务器
gradlew.bat runClient     # 启动开发客户端
```

---

## 项目结构

```
src/main/java/top/naidc/mineboard/
├── MineBoard.java            # Mod 入口：配置/数据加载、生命周期、定时刷新与保存
├── MineBoardConfig.java      # config.json 的读写、默认值与合法性校验
├── MineBoardData.java        # players.json 的读写、排序、统计、重置
├── PlayerRecord.java         # 单个玩家的数据模型
├── LeaderboardManager.java   # 侧边栏计分项的创建、渲染与清理
├── MineBoardEvents.java      # Fabric 事件注册
├── MineBoardCommands.java    # /mineboard 与 /mb 命令
└── util/
    ├── Text.java             # & / § / &#RRGGBB 颜色代码解析
    ├── FormatUtil.java       # 千分位数字、时间、方块名格式化
    └── MineBoardFiles.java   # 原子写入与备份
```

### 关键设计

- **主线程独占状态**：所有数据只在服务器主线程读写，避免并发问题；磁盘写入用单线程异步执行。
- **节流刷新**：刷新按真实时间定时执行（`updateIntervalTicks` / `footerUpdateIntervalTicks`，以 20 tps 为基准换算成秒），并对比“标题 + 每行文本 + 每行分数”的签名，内容不变就不写计分板。
- **计分板不落盘**：关服时移除自建的 objective，排行榜数据只以 JSON 为准，不会污染世界存档。
- **纯事件实现**：只用 Fabric API 公开事件（`PlayerBlockBreakEvents`、`ServerLifecycleEvents`、`ServerTickEvents`、`ServerPlayConnectionEvents`、`CommandRegistrationCallback`），不依赖 Mixin 或内部实现。

---

## 常见问题

**Q：侧边栏没显示？**
确认 `enabled` 为 `true`，并且服务器没有其它插件/Mod 占用 sidebar；可以执行 `/mb toggle` 重新显示。

**Q：玩家挖方块不计数？**
检查是否在创造模式（默认不统计）、维度/方块是否被排除、`ignoredNameRegex` 是否命中了该玩家名，或 `trackPerBlock` 被关闭（只影响明细，不影响总数）。

**Q：能统计放置的数量吗？**
不能，本 Mod 只统计“挖掘”。

**Q：集成服务器（单人游戏）能用吗？**
可以，`environment` 为 `*`，单人世界同样会记录；数据位于客户端 `.minecraft/config/mineboard/`。

---

## 许可证

本项目采用 GNU Lesser General Public License v3.0（LGPL-3.0）授权：

- [LICENSE](LICENSE) —— LGPL-3.0 正文
- [LICENSE.GPL-3.0](LICENSE.GPL-3.0) —— LGPL-3.0 所引用的 GPLv3 正文

> LGPL-3.0 是弱 copyleft：允许闭源程序或整合包以链接方式使用本 Mod；但如果你修改了本 Mod 本身并分发，修改部分仍需以 LGPL-3.0 开源，并且需要保证使用者能够替换成其他版本的库。
