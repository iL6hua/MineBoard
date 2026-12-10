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
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * 全服挖掘数据存储。
 *
 * <p>数据以 UUID 字符串为键保存在 {@code config/mineboard/players.json}，仅在服务器主线程访问，
 * 因此内部使用普通 {@link LinkedHashMap} 即可。</p>
 */
final class MineBoardData {
    private static final int FORMAT_VERSION = 1;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Map<String, PlayerRecord> players = new LinkedHashMap<>();
    /** 可能在 IO 线程写入失败时被置回 {@code true}，因此声明为 volatile。 */
    private volatile boolean dirty;

    private MineBoardData() {
    }

    /**
     * 从磁盘加载挖掘数据；文件损坏时会自动备份成 {@code .corrupt-<时间戳>} 文件并重新开始。
     */
    public static MineBoardData load(Path path) {
        MineBoardData data = new MineBoardData();
        String json = null;
        try {
            json = MineBoardFiles.read(path);
        } catch (IOException exception) {
            MineBoard.LOGGER.error("读取挖掘数据失败: {}", exception.getMessage());
        }

        if (json == null || json.isBlank()) {
            return data;
        }

        try {
            Snapshot snapshot = GSON.fromJson(json, Snapshot.class);
            if (snapshot != null && snapshot.players != null) {
                snapshot.players.forEach((uuid, record) -> {
                    if (uuid == null || record == null) {
                        return;
                    }
                    if (!isValidUuid(uuid)) {
                        MineBoard.LOGGER.warn("忽略无效的玩家 UUID: {}", uuid);
                        return;
                    }
                    record.normalize();
                    data.players.put(uuid, record);
                });
            }
        } catch (JsonParseException | IllegalStateException exception) {
            MineBoard.LOGGER.error("挖掘数据文件损坏，已备份并重新开始统计: {}", exception.getMessage());
            data.backupCorruptFile(path);
        }

        return data;
    }

    /**
     * 更新玩家名称；不存在时创建一条空记录。
     */
    public PlayerRecord getOrCreate(UUID playerId, String playerName) {
        PlayerRecord record = players.computeIfAbsent(playerId.toString(), key -> new PlayerRecord());
        String name = playerName == null ? "" : playerName.trim();
        if (!name.isEmpty() && !name.equals(record.name)) {
            record.name = name;
            dirty = true;
        }
        return record;
    }

    /**
     * 记录一次挖掘。
     */
    public void addMine(UUID playerId, String playerName, String blockId, long now, boolean trackPerBlock) {
        PlayerRecord record = getOrCreate(playerId, playerName);
        record.total++;
        record.lastMined = now;
        if (trackPerBlock && blockId != null) {
            record.blocks.merge(blockId, 1L, Long::sum);
        }
        dirty = true;
    }

    /**
     * 按 UUID 查询玩家数据，不存在时返回 {@code null}。
     */
    public PlayerRecord get(UUID playerId) {
        return players.get(playerId.toString());
    }

    /**
     * 该玩家是否隐藏了侧边栏。
     */
    public boolean isSidebarHidden(UUID playerId) {
        PlayerRecord record = get(playerId);
        return record != null && record.sidebarHidden;
    }

    /**
     * 设置玩家的侧边栏显示偏好，玩家没有记录时返回 {@code false}。
     */
    public boolean setSidebarHidden(UUID playerId, boolean hidden) {
        PlayerRecord record = get(playerId);
        if (record == null) {
            return false;
        }
        if (record.sidebarHidden != hidden) {
            record.sidebarHidden = hidden;
            dirty = true;
        }
        return true;
    }

    /**
     * 按名称（不区分大小写）查询玩家数据，不存在时返回 {@code null}。
     */
    public Map.Entry<String, PlayerRecord> findByName(String playerName) {
        if (playerName == null) {
            return null;
        }
        for (Map.Entry<String, PlayerRecord> entry : players.entrySet()) {
            if (entry.getValue().name.equalsIgnoreCase(playerName)) {
                return entry;
            }
        }
        return null;
    }

    /**
     * 按挖掘数从高到低排序，只保留满足 {@code filter} 的玩家，返回前 {@code limit} 名。
     *
     * <p>过滤在截断之前进行，因此被忽略的玩家不会占用排行榜名额。</p>
     */
    public List<Map.Entry<String, PlayerRecord>> top(int limit, Predicate<PlayerRecord> filter) {
        Comparator<Map.Entry<String, PlayerRecord>> comparator = Comparator
                .comparingLong((Map.Entry<String, PlayerRecord> entry) -> entry.getValue().total)
                .reversed()
                .thenComparing(entry -> entry.getValue().name, String.CASE_INSENSITIVE_ORDER);

        return players.entrySet().stream()
                .filter(entry -> entry.getValue() != null && filter.test(entry.getValue()))
                .sorted(comparator)
                .limit(Math.max(0, limit))
                .toList();
    }

    /**
     * 查询玩家排名（从 1 开始），没有数据或被过滤掉时返回 {@code 0}。
     */
    public int rankOf(UUID playerId, Predicate<PlayerRecord> filter) {
        String key = playerId.toString();
        List<Map.Entry<String, PlayerRecord>> sorted = top(Integer.MAX_VALUE, filter);
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).getKey().equals(key)) {
                return i + 1;
            }
        }
        return 0;
    }

    /**
     * 全服累计挖掘数。
     */
    public long totalMined() {
        return totalMined(record -> true);
    }

    /**
     * 满足 {@code filter} 的玩家的累计挖掘数。
     */
    public long totalMined(Predicate<PlayerRecord> filter) {
        long total = 0L;
        for (PlayerRecord record : players.values()) {
            if (record != null && filter.test(record)) {
                total += record.total;
            }
        }
        return total;
    }

    /**
     * 已记录的玩家数量。
     */
    public int playerCount() {
        return players.size();
    }

    /**
     * 满足 {@code filter} 的玩家数量。
     */
    public int playerCount(Predicate<PlayerRecord> filter) {
        int count = 0;
        for (PlayerRecord record : players.values()) {
            if (record != null && filter.test(record)) {
                count++;
            }
        }
        return count;
    }

    /**
     * 满足 {@code filter} 的玩家的方块类型统计（按数量从高到低）。
     */
    public List<Map.Entry<String, Long>> topBlocks(int limit, Predicate<PlayerRecord> filter) {
        Map<String, Long> totals = new HashMap<>();
        for (PlayerRecord record : players.values()) {
            if (record != null && filter.test(record)) {
                record.blocks.forEach((blockId, count) -> totals.merge(blockId, count, Long::sum));
            }
        }

        return totals.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(Math.max(0, limit))
                .toList();
    }

    /**
     * 重置单个玩家的挖掘数据。
     */
    public boolean reset(UUID playerId) {
        boolean removed = players.remove(playerId.toString()) != null;
        if (removed) {
            dirty = true;
        }
        return removed;
    }

    /**
     * 清空所有玩家的挖掘数据。
     */
    public void resetAll() {
        players.clear();
        dirty = true;
    }

    public boolean isDirty() {
        return dirty;
    }

    public void markClean() {
        this.dirty = false;
    }

    public void markDirty() {
        this.dirty = true;
    }

    /**
     * 序列化为 JSON 字符串（在主线程调用，随后可安全地异步写盘）。
     */
    public String toJson() {
        Snapshot snapshot = new Snapshot();
        snapshot.version = FORMAT_VERSION;
        snapshot.players = new LinkedHashMap<>(players);
        return GSON.toJson(snapshot);
    }

    private void backupCorruptFile(Path path) {
        try {
            Path target = path.resolveSibling(path.getFileName() + ".corrupt-" + Instant.now().toEpochMilli());
            Files.move(path, target, StandardCopyOption.REPLACE_EXISTING);
            MineBoard.LOGGER.warn("损坏的数据已备份到 {}", target.getFileName());
        } catch (IOException exception) {
            MineBoard.LOGGER.error("备份损坏的数据文件失败: {}", exception.getMessage());
        }
    }

    private static boolean isValidUuid(String value) {
        try {
            UUID.fromString(value);
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static final class Snapshot {
        int version;
        Map<String, PlayerRecord> players;
    }
}
