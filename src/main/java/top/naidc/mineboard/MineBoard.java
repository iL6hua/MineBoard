package top.naidc.mineboard;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.naidc.mineboard.util.MineBoardFiles;
import top.naidc.mineboard.util.SystemMetrics;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * MineBoard 主入口。
 *
 * <p>负责：加载配置与数据、注册事件和命令、在服务器 tick 中节流刷新排行榜、定时保存数据。</p>
 *
 * <p>所有状态都只在服务器主线程读写，磁盘写入通过单线程 {@link ExecutorService} 异步完成，
 * 因此不会阻塞游戏主线程。</p>
 */
public final class MineBoard implements ModInitializer {
    static final String MOD_ID = "mineboard";
    static final String MOD_NAME = "MineBoard";
    static final Logger LOGGER = LoggerFactory.getLogger(MOD_NAME);

    /**
     * 由 Fabric Loader 实例化，不需要手动创建。
     */
    public MineBoard() {
    }

    private Path configDirectory;
    private MineBoardConfig config;
    private MineBoardData data;
    private LeaderboardManager leaderboard;
    private MinecraftServer server;
    private ExecutorService ioExecutor;

    private long lastSaveNanos;
    private long lastRefreshNanos;
    private long lastFooterNanos;

    private long tpsWindowStartNanos = System.nanoTime();
    private int tpsWindowTicks;
    private volatile double tps = 20.0;

    private volatile Stats footerStats = new Stats(20.0, 0.0, -1.0, -1.0);

    /** 数据代际号：{@code /mb reloaddata} 后递增，用来丢弃过期的异步写盘任务。 */
    private final AtomicLong dataGeneration = new AtomicLong();

    /**
     * 页脚展示的服务器状态快照（TPS / MSPT / CPU / 内存），按 {@code footerUpdateIntervalTicks} 更新。
     */
    record Stats(double tps, double mspt, double cpu, double mem) {
    }

    @Override
    public void onInitialize() {
        this.configDirectory = FabricLoader.getInstance().getConfigDir().resolve(MOD_ID);

        ensureIoExecutor();
        this.config = MineBoardConfig.load(configFile());
        this.data = MineBoardData.load(dataFile());

        MineBoardEvents.register(this);
        MineBoardCommands.register(this);

        printBanner();
        LOGGER.info("已载入 {} 名玩家的挖掘记录（累计 {} 个方块），数据目录: {}",
                this.data.playerCount(), this.data.totalMined(), this.configDirectory);
    }

    /**
     * 当前 Mod 版本，开发环境或读取失败时返回 {@code "dev"}。
     */
    private static String version() {
        return FabricLoader.getInstance()
                .getModContainer(MOD_ID)
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("dev");
    }

    // ------------------------------------------------------------------
    // 服务器生命周期
    // ------------------------------------------------------------------

    void onServerStarted(MinecraftServer server) {
        this.server = server;
        this.lastSaveNanos = System.nanoTime();
        this.lastRefreshNanos = this.lastSaveNanos;
        this.tps = 20.0;
        this.tpsWindowTicks = 0;
        this.tpsWindowStartNanos = System.nanoTime();
        this.lastFooterNanos = this.lastSaveNanos;
        this.footerStats = new Stats(this.tps, server.getCurrentSmoothedTickTime(),
                SystemMetrics.cpuPercent(), SystemMetrics.memoryPercent());
        ensureIoExecutor();

        this.leaderboard = new LeaderboardManager(server, this);
        this.leaderboard.init();
    }

    void onServerStopping(MinecraftServer server) {
        flushIo();
        boolean saved = saveNow();
        if (this.leaderboard != null) {
            this.leaderboard.shutdown();
            this.leaderboard = null;
        }
        if (saved) {
            LOGGER.info("挖掘数据已保存");
        } else {
            LOGGER.error("挖掘数据保存失败，请检查数据目录权限");
        }
    }

    void onServerStopped(MinecraftServer server) {
        this.server = null;
    }

    void onServerTick(MinecraftServer server) {
        if (this.config == null || this.data == null || this.leaderboard == null) {
            return;
        }

        updateTps();
        long now = System.nanoTime();

        // 刷新间隔按真实时间计算（以 20 tps 为基准），因此 /tick rate 改变 tick 速率时，
        // 页脚仍然按固定的“秒数”刷新，而不是跟着 tick 数一起变快或变慢。
        long footerIntervalNanos = Math.max(1, this.config.footerUpdateIntervalTicks) * 50_000_000L;
        if (now - this.lastFooterNanos >= footerIntervalNanos) {
            this.lastFooterNanos = now;
            this.footerStats = new Stats(this.tps, server.getCurrentSmoothedTickTime(),
                    SystemMetrics.cpuPercent(), SystemMetrics.memoryPercent());
            this.leaderboard.refresh();
        }

        if (this.config.saveIntervalSeconds > 0) {
            long saveIntervalNanos = (long) this.config.saveIntervalSeconds * 1_000_000_000L;
            if (now - this.lastSaveNanos >= saveIntervalNanos) {
                this.lastSaveNanos = now;
                saveAsync();
            }
        }

        long refreshIntervalNanos = Math.max(1, this.config.updateIntervalTicks) * 50_000_000L;
        if (now - this.lastRefreshNanos >= refreshIntervalNanos) {
            this.lastRefreshNanos = now;
            this.leaderboard.refresh();
        }
    }

    // ------------------------------------------------------------------
    // 挖掘与玩家事件
    // ------------------------------------------------------------------

    /**
     * 玩家成功破坏方块后调用。
     */
    void onBlockBroken(Level level, Player player, BlockPos pos, BlockState state, BlockEntity blockEntity) {
        if (this.leaderboard == null || !(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (this.config.isNameIgnored(serverPlayer.getScoreboardName())) {
            return;
        }
        if (serverPlayer.isSpectator() && !this.config.countSpectator) {
            return;
        }
        if (serverPlayer.isCreative() && !this.config.countCreative) {
            return;
        }

        String dimensionId = level.dimension().identifier().toString();
        if (!this.config.ignoredDimensions.isEmpty() && this.config.ignoredDimensions.contains(dimensionId)) {
            return;
        }

        String blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (!this.config.ignoredBlocks.isEmpty() && this.config.ignoredBlocks.contains(blockId)) {
            return;
        }

        this.data.addMine(serverPlayer.getUUID(), serverPlayer.getScoreboardName(), blockId,
                System.currentTimeMillis(), this.config.trackPerBlock);
    }

    /**
     * 玩家加入服务器：确保存在一条记录（挖掘数为 0）。
     */
    void onPlayerJoin(ServerPlayer player) {
        if (this.data == null || this.config.isNameIgnored(player.getScoreboardName())) {
            return;
        }
        this.data.getOrCreate(player.getUUID(), player.getScoreboardName());
        this.scheduleReapplyHidden(player);
    }

    /**
     * 玩家重生后，原版会重发侧边栏，这里重新应用一次个人隐藏设置。
     */
    void onPlayerRespawn(ServerPlayer player) {
        this.scheduleReapplyHidden(player);
    }

    /**
     * 玩家切换维度后同样重新应用个人隐藏设置。
     */
    void onPlayerChangeLevel(ServerPlayer player) {
        this.scheduleReapplyHidden(player);
    }

    private void scheduleReapplyHidden(ServerPlayer player) {
        MinecraftServer current = this.server;
        if (current == null) {
            return;
        }
        // 延后一 tick，确保在原版发送完计分板数据之后再覆盖
        current.execute(() -> {
            if (this.leaderboard != null && !player.hasDisconnected()) {
                this.leaderboard.reapplyHidden(player);
            }
        });
    }

    // ------------------------------------------------------------------
    // 供命令使用的操作
    // ------------------------------------------------------------------

    /**
     * 最近一次快照的服务器状态（页脚使用）。
     */
    Stats footerStats() {
        return this.footerStats;
    }

    private void updateTps() {
        this.tpsWindowTicks++;
        long now = System.nanoTime();
        long elapsed = now - this.tpsWindowStartNanos;
        if (elapsed >= 1_000_000_000L) {
            double measured = this.tpsWindowTicks * 1_000_000_000.0 / elapsed;
            // 不再限制在 20：使用 /tick rate 提速后，TPS 会如实显示（如 40.0、100.0）
            this.tps = Math.min(10_000.0, Math.max(0.0, measured));
            this.tpsWindowTicks = 0;
            this.tpsWindowStartNanos = now;
        }
    }

    /**
     * 重新从磁盘加载配置并刷新排行榜。
     */
    void reload() {
        this.config = MineBoardConfig.load(configFile());
        if (this.leaderboard != null) {
            this.leaderboard.reload();
        }
        LOGGER.info("已重新加载配置");
    }

    /**
     * 立即保存数据。
     *
     * <p>保存任务会被提交到单线程 IO 执行器并等待完成，保证与正在排队的异步保存串行执行，
     * 既不会并发写同一个文件，也不会出现旧快照覆盖新数据的顺序问题。</p>
     *
     * @return 是否写入成功
     */
    boolean saveNow() {
        if (this.data == null) {
            return false;
        }
        long generation = this.dataGeneration.get();
        String json = this.data.toJson();
        this.data.markClean();

        ExecutorService executor = this.ioExecutor;
        if (executor == null || executor.isShutdown()) {
            return writeDataIfCurrent(generation, json);
        }

        try {
            return Boolean.TRUE.equals(executor.submit(() -> writeDataIfCurrent(generation, json))
                    .get(10L, TimeUnit.SECONDS));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return writeDataIfCurrent(generation, json);
        } catch (ExecutionException | TimeoutException | RejectedExecutionException exception) {
            LOGGER.error("同步保存数据失败: {}", exception.toString());
            return writeDataIfCurrent(generation, json);
        }
    }

    /**
     * 重新从磁盘读取玩家挖掘数据（{@code players.json}）。
     *
     * <p>内存中尚未保存的改动会被丢弃；正在排队但还没写盘的旧快照也会被作废，
     * 不会反过来覆盖刚读进来的文件。</p>
     *
     * @return 读取到的玩家数量
     */
    int reloadData() {
        this.dataGeneration.incrementAndGet();
        this.data = MineBoardData.load(dataFile());
        this.lastSaveNanos = System.nanoTime();
        if (this.leaderboard != null) {
            this.leaderboard.forceRefresh();
        }
        LOGGER.info("已重新加载玩家数据文件：{} 名玩家", this.data.playerCount());
        return this.data.playerCount();
    }

    /**
     * 显示/隐藏侧边栏排行榜，并把开关写回配置。
     *
     * @return 切换后是否处于显示状态
     */
    boolean toggleLeaderboard() {
        this.config.enabled = !this.config.enabled;
        this.config.save(configFile());
        if (this.leaderboard != null) {
            this.leaderboard.reload();
        }
        return this.config.enabled;
    }

    /**
     * 该玩家是否隐藏了自己的侧边栏。
     */
    boolean isSidebarHidden(ServerPlayer player) {
        return this.data != null && this.data.isSidebarHidden(player.getUUID());
    }

    /**
     * 设置玩家的个人侧边栏显示偏好（只影响该玩家），并立即生效。
     *
     * @return 玩家没有记录时返回 {@code false}
     */
    boolean setSidebarHidden(ServerPlayer player, boolean hidden) {
        if (this.data == null || !this.data.setSidebarHidden(player.getUUID(), hidden)) {
            return false;
        }
        saveAsync();
        if (this.leaderboard != null) {
            this.leaderboard.applyVisibility(player);
        }
        return true;
    }

    /**
     * 重置单个玩家的挖掘数据。
     */
    void resetPlayer(UUID playerId) {
        this.data.reset(playerId);
        refreshLeaderboard();
        saveAsync();
    }

    /**
     * 清空所有玩家的挖掘数据。
     */
    void resetAllPlayers() {
        this.data.resetAll();
        refreshLeaderboard();
        saveAsync();
    }

    /**
     * 立即刷新排行榜（忽略刷新间隔）。
     */
    void refreshLeaderboard() {
        if (this.leaderboard != null) {
            this.leaderboard.forceRefresh();
        }
    }

    // ------------------------------------------------------------------
    // 文件路径与 IO
    // ------------------------------------------------------------------

    Path configFile() {
        return this.configDirectory.resolve("config.json");
    }

    Path dataFile() {
        return this.configDirectory.resolve("players.json");
    }

    Path dataBackupFile() {
        return this.configDirectory.resolve("players.json.bak");
    }

    private void saveAsync() {
        if (this.data == null || !this.data.isDirty()) {
            return;
        }
        long generation = this.dataGeneration.get();
        String json = this.data.toJson();
        this.data.markClean();

        ExecutorService executor = this.ioExecutor;
        if (executor == null || executor.isShutdown()) {
            writeDataIfCurrent(generation, json);
            return;
        }
        try {
            executor.execute(() -> writeDataIfCurrent(generation, json));
        } catch (RejectedExecutionException exception) {
            writeDataIfCurrent(generation, json);
        }
    }

    private boolean writeDataIfCurrent(long generation, String json) {
        if (generation != this.dataGeneration.get()) {
            // 期间执行过 /mb reloaddata，这份旧快照不能覆盖新读入的文件
            return true;
        }
        return writeData(json);
    }

    private boolean writeData(String json) {
        try {
            MineBoardFiles.writeWithBackup(dataFile(), dataBackupFile(), json);
            return true;
        } catch (IOException exception) {
            // 标记为脏数据，下次自动保存/关服时再试一次
            this.data.markDirty();
            LOGGER.error("保存挖掘数据失败: {}", exception.getMessage());
            return false;
        }
    }

    private void ensureIoExecutor() {
        ExecutorService executor = this.ioExecutor;
        if (executor != null && !executor.isShutdown()) {
            return;
        }
        this.ioExecutor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "MineBoard-IO");
            thread.setDaemon(true);
            return thread;
        });
    }

    private void flushIo() {
        ExecutorService executor = this.ioExecutor;
        if (executor == null) {
            return;
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5L, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
        this.ioExecutor = null;
    }

    // ------------------------------------------------------------------
    // 访问器
    // ------------------------------------------------------------------

    MineBoardConfig config() {
        return this.config;
    }

    MineBoardData data() {
        return this.data;
    }

    private void printBanner() {
        String version = version();
        LOGGER.info("  __  __ _            ____                      _");
        LOGGER.info(" |  \\/  (_)_ __   ___| __ )  ___   __ _ _ __ __| |");
        LOGGER.info(" | |\\/| | | '_ \\ / _ \\  _ \\ / _ \\ / _` | '__/ _` |");
        LOGGER.info(" | |  | | | | | |  __/ |_) | (_) | (_| | | | (_| |");
        LOGGER.info(" |_|  |_|_|_| |_|\\___|____/ \\___/ \\__,_|_|  \\__,_|");
        LOGGER.info(" {} v{} | Github: https://github.com/iL6hua/MineBoard", MOD_NAME, version);
    }
}
