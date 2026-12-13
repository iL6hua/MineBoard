package top.naidc.mineboard;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import top.naidc.mineboard.util.MineBoardFiles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * MineBoard 的可配置项，保存在 {@code config/mineboard/config.json}。
 *
 * <p>文本字段支持 {@code &} / {@code §} 颜色代码，标题、行格式与页脚都支持占位符：</p>
 * <ul>
 *   <li>标题 / 页脚：{@code {total}} 全服累计、{@code {players}} 已记录玩家数、{@code {top}} 第一名、
 *       {@code {online}} 在线人数、{@code {tps}} 当前 TPS、{@code {mspt}} 当前 MSPT、
 *       {@code {cpu}} 系统 CPU 占用、{@code {mem}} 系统内存占用</li>
 *   <li>行格式：{@code {rank}} 名次、{@code {player}} 玩家名、{@code {count}} 挖掘数</li>
 * </ul>
 */
final class MineBoardConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static final String DEFAULT_TITLE = "§6§l挖掘榜";
    private static final String DEFAULT_LINE_FORMAT = "§f{player}";

    /** 是否在侧边栏显示排行榜。 */
    public boolean enabled = true;

    /** 排行榜标题。 */
    public String title = DEFAULT_TITLE;

    /** 排行榜每一行的格式。 */
    public String lineFormat = DEFAULT_LINE_FORMAT;

    /** 侧边栏显示的行数（1-15）；有页脚时玩家行数会自动让位给页脚。 */
    public int lines = 10;

    /**
     * 固定在侧边栏底部的信息行，按顺序显示为负分（-1、-2、-3…），
     * 支持 {@code {players}}、{@code {online}}、{@code {total}}、{@code {tps}}、{@code {mspt}}、
     * {@code {cpu}}、{@code {mem}} 占位符。
     * 设为空数组即可关闭页脚。
     */
    public List<String> footerLines = new ArrayList<>(List.of(
            "§a在线 §f{online} §7| §a记录 §f{players}",
            "§aTPS: §f{tps} §7| §aMSPT: §f{mspt}",
            "§aCPU: §f{cpu}% §7| §aMEM: §f{mem}%"));

    /** 排行榜刷新间隔：{@code 20} 表示 1 秒（按 20 tps 换算成真实时间，不随 {@code /tick rate} 变化）。 */
    public int updateIntervalTicks = 40;

    /**
     * 页脚（TPS / CPU / MEM）的刷新间隔，同样按真实时间换算：{@code 20} = 1 秒，默认 40（2 秒）。
     * 想更实时可调到 20，想减少计分板发包可调大。
     */
    public int footerUpdateIntervalTicks = 40;

    /** 自动保存间隔（秒），设为 0 表示只在关服时保存。 */
    public int saveIntervalSeconds = 300;

    /** 是否统计创造模式下的挖掘。 */
    public boolean countCreative = false;

    /** 是否统计旁观者模式下的挖掘（一般不需要开启）。 */
    public boolean countSpectator = false;

    /** 是否记录每种方块类型的明细（用于 {@code /mb stats} 与 {@code /mb blocks}）。 */
    public boolean trackPerBlock = true;

    /** 不统计的维度 ID 列表，例如 {@code minecraft:the_end}。 */
    public List<String> ignoredDimensions = new ArrayList<>();

    /** 不统计的方块 ID 列表，例如 {@code minecraft:bedrock}。 */
    public List<String> ignoredBlocks = new ArrayList<>();

    /**
     * 不统计的玩家名正则（{@link java.util.regex.Pattern} 的 find 语义，匹配到即忽略）。
     * 空字符串表示不启用；例如 {@code "^bot_|^Test"} 会忽略所有以 bot_ 或 Test 开头的玩家名。
     */
    public String ignoredNameRegex = "";

    /** 预编译的正则，避免每次挖方块都重新编译；{@code null} 表示未启用。 */
    private transient Pattern ignoredNamePattern;

    private MineBoardConfig() {
    }

    /**
     * 从磁盘加载配置；文件不存在时创建默认配置，解析失败时备份损坏文件并回退到默认值。
     */
    public static MineBoardConfig load(Path path) {
        MineBoardConfig config = new MineBoardConfig();
        String json = null;
        try {
            json = MineBoardFiles.read(path);
        } catch (IOException exception) {
            MineBoard.LOGGER.error("读取配置文件失败: {}", exception.getMessage());
        }

        if (json != null && !json.isBlank()) {
            try {
                MineBoardConfig parsed = GSON.fromJson(json, MineBoardConfig.class);
                if (parsed != null) {
                    config = parsed;
                }
            } catch (JsonParseException | IllegalStateException exception) {
                MineBoard.LOGGER.error("配置文件解析失败，已备份并回退到默认配置: {}", exception.getMessage());
                backupCorruptFile(path);
            }
        }

        config.normalize();

        if (!Files.exists(path)) {
            config.save(path);
        }
        return config;
    }

    /**
     * 保存配置到磁盘。
     */
    public void save(Path path) {
        try {
            MineBoardFiles.writeAtomic(path, GSON.toJson(this));
        } catch (IOException exception) {
            MineBoard.LOGGER.error("保存配置文件失败: {}", exception.getMessage());
        }
    }

    /**
     * 把数值修正到合法范围，并清理列表中的空项。
     */
    public void normalize() {
        if (title == null || title.isBlank()) {
            title = DEFAULT_TITLE;
        }
        if (lineFormat == null || lineFormat.isBlank()) {
            lineFormat = DEFAULT_LINE_FORMAT;
        }
        lines = clamp(lines, 1, 15);
        if (updateIntervalTicks < 1) {
            updateIntervalTicks = 40;
        }
        if (footerUpdateIntervalTicks < 1) {
            footerUpdateIntervalTicks = 40;
        }
        if (saveIntervalSeconds < 0) {
            saveIntervalSeconds = 0;
        }
        ignoredDimensions = clean(ignoredDimensions);
        ignoredBlocks = clean(ignoredBlocks);
        footerLines = clean(footerLines);
        if (footerLines.size() > 15) {
            footerLines = new ArrayList<>(footerLines.subList(0, 15));
        }
        this.ignoredNamePattern = compileNamePattern();
    }

    /**
     * 玩家名是否命中 {@code ignoredNameRegex}，命中则完全不统计（不计数、不进排行榜）。
     */
    public boolean isNameIgnored(String playerName) {
        Pattern pattern = this.ignoredNamePattern;
        return pattern != null && playerName != null && !playerName.isEmpty()
                && pattern.matcher(playerName).find();
    }

    private Pattern compileNamePattern() {
        String raw = this.ignoredNameRegex == null ? "" : this.ignoredNameRegex.trim();
        if (raw.isEmpty()) {
            return null;
        }
        try {
            return Pattern.compile(raw);
        } catch (PatternSyntaxException exception) {
            MineBoard.LOGGER.warn("ignoredNameRegex 不是合法正则，已忽略该配置: {}", exception.getDescription());
            return null;
        }
    }

    private static void backupCorruptFile(Path path) {
        try {
            Path target = path.resolveSibling(path.getFileName() + ".corrupt-" + Instant.now().toEpochMilli());
            Files.move(path, target, StandardCopyOption.REPLACE_EXISTING);
            MineBoard.LOGGER.warn("损坏的配置文件已备份到 {}", target.getFileName());
        } catch (IOException exception) {
            MineBoard.LOGGER.error("备份损坏的配置文件失败: {}", exception.getMessage());
        }
    }

    private static List<String> clean(List<String> values) {
        List<String> result = new ArrayList<>();
        if (values != null) {
            for (String value : values) {
                if (value != null && !value.isBlank()) {
                    result.add(value.trim());
                }
            }
        }
        return result;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
