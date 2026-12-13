package top.naidc.mineboard;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.ScoreAccess;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import top.naidc.mineboard.util.FormatUtil;
import top.naidc.mineboard.util.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 侧边栏排行榜。
 *
 * <p>使用一个名为 {@code mineboard} 的 {@code dummy} 计分项：每名上榜玩家对应一条正分记录，
 * 记录名使用 {@code "mb_名次 玩家名"} 作为兜底显示文本（不能以 {@code #} 开头，否则会被原版隐藏），
 * 真正的彩色文本通过 {@link ScoreAccess#display(Component)} 设置。</p>
 *
 * <p>配置里的 {@code footerLines} 会作为页脚固定在最底部：它们使用负分（-1、-2、-3…），
 * 因此永远排在玩家数据下面，右侧会显示 -1、-2、-3，和常见的服务器效果一致。</p>
 *
 * <p>每次刷新都会先计算“标题 + 每行文本 + 每行分数”的签名，内容没有变化时不会重新写入计分板，
 * 避免无意义地向所有客户端发包。</p>
 */
final class LeaderboardManager {
    private static final String OBJECTIVE_NAME = "mineboard";

    /** 侧边栏最多显示 15 行。 */
    private static final int MAX_LINES = 15;

    private final MinecraftServer server;
    private final MineBoard mod;

    private Objective objective;
    private Objective displayedObjective;
    private List<String> lastSignature = List.of();

    public LeaderboardManager(MinecraftServer server, MineBoard mod) {
        this.server = server;
        this.mod = mod;
    }

    /**
     * 创建（或复用）计分项并首次渲染。
     */
    public void init() {
        Scoreboard scoreboard = this.server.getScoreboard();
        this.objective = scoreboard.getObjective(OBJECTIVE_NAME);
        if (this.objective == null) {
            this.objective = scoreboard.addObjective(
                    OBJECTIVE_NAME,
                    ObjectiveCriteria.DUMMY,
                    Component.literal(MineBoard.MOD_NAME),
                    ObjectiveCriteria.RenderType.INTEGER,
                    false,
                    null);
        }
        forceRefresh();
    }

    /**
     * 配置变化后重新应用标题、行数与显示状态。
     */
    public void reload() {
        forceRefresh();
    }

    /**
     * 立即应用某个玩家的显示偏好：隐藏/显示他自己的侧边栏。
     *
     * <p>侧边栏本身是全局计分项，这里通过只给该玩家发送计分板包实现“仅自己可见/不可见”。</p>
     */
    public void applyVisibility(ServerPlayer player) {
        if (this.objective == null || player.hasDisconnected()) {
            return;
        }
        boolean hidden = !this.mod.config().enabled || this.mod.data().isSidebarHidden(player.getUUID());
        if (hidden) {
            hideFor(player);
        } else {
            showFor(player);
        }
    }

    /**
     * 只在需要隐藏时重新发送隐藏包（用于玩家加入 / 重生 / 换维度后覆盖原版的重发）。
     */
    public void reapplyHidden(ServerPlayer player) {
        if (this.objective == null || player.hasDisconnected()) {
            return;
        }
        if (!this.mod.config().enabled || this.mod.data().isSidebarHidden(player.getUUID())) {
            hideFor(player);
        }
    }

    private void hideFor(ServerPlayer player) {
        player.connection.send(new ClientboundSetObjectivePacket(this.objective, ClientboundSetObjectivePacket.METHOD_REMOVE));
        player.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR, null));
    }

    private void showFor(ServerPlayer player) {
        player.connection.send(new ClientboundSetObjectivePacket(this.objective, ClientboundSetObjectivePacket.METHOD_ADD));
        player.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR, this.objective));
        for (PlayerScoreEntry entry : this.server.getScoreboard().listPlayerScores(this.objective)) {
            player.connection.send(new ClientboundSetScorePacket(
                    entry.owner(),
                    this.objective.getName(),
                    entry.value(),
                    Optional.ofNullable(entry.display()),
                    Optional.ofNullable(entry.numberFormatOverride())));
        }
    }

    /**
     * 丢弃缓存并立即刷新。
     */
    public void forceRefresh() {
        this.lastSignature = List.of();
        refresh();
    }

    /**
     * 按当前数据刷新排行榜，内容未变化时直接返回。
     */
    public void refresh() {
        if (this.objective == null) {
            return;
        }

        MineBoardConfig config = this.mod.config();
        Scoreboard scoreboard = this.server.getScoreboard();

        int footerCount = config.footerLines.size();
        int playerLines = Math.min(config.lines, Math.max(0, MAX_LINES - footerCount));
        List<Map.Entry<String, PlayerRecord>> top = this.mod.data().top(playerLines,
                record -> !config.isNameIgnored(record.name));

        String title = fillTitle(config.title, top);

        List<String> texts = new ArrayList<>(top.size() + footerCount);
        List<Integer> scores = new ArrayList<>(top.size() + footerCount);
        for (int i = 0; i < top.size(); i++) {
            PlayerRecord record = top.get(i).getValue();
            texts.add(fillLine(config.lineFormat, i + 1, record));
            scores.add((int) Math.min((long) Integer.MAX_VALUE, Math.max(0L, record.total)));
        }
        for (int i = 0; i < footerCount; i++) {
            texts.add(fillFooter(config.footerLines.get(i)));
            scores.add(-(i + 1));
        }

        boolean visible = config.enabled;
        Objective target = visible ? this.objective : null;
        if (this.displayedObjective != target) {
            scoreboard.setDisplayObjective(DisplaySlot.SIDEBAR, target);
            this.displayedObjective = target;
            // 显示状态变化后强制重建条目，避免隐藏期间数据变化导致的陈旧显示
            this.lastSignature = List.of();
        }

        List<String> signature = new ArrayList<>(texts.size() + 1);
        signature.add(title);
        for (int i = 0; i < texts.size(); i++) {
            signature.add(scores.get(i) + "\u0000" + texts.get(i));
        }
        if (signature.equals(this.lastSignature)) {
            return;
        }
        this.lastSignature = List.copyOf(signature);

        this.objective.setDisplayName(Text.parse(title));

        if (!visible) {
            return;
        }

        // 清空上一轮的所有条目，避免残留
        for (PlayerScoreEntry entry : new ArrayList<>(scoreboard.listPlayerScores(this.objective))) {
            scoreboard.resetSinglePlayerScore(ScoreHolder.forNameOnly(entry.owner()), this.objective);
        }

        for (int i = 0; i < top.size(); i++) {
            PlayerRecord record = top.get(i).getValue();
            // 注意：Minecraft 会把以 "#" 开头的计分项当作隐藏项（PlayerScoreEntry#isHidden），
            // 所以这里用 "mb_" 作为前缀，避免玩家行在被 display 覆盖前被隐藏。
            String holderName = "mb_" + (i + 1) + " " + record.name;
            ScoreAccess access = scoreboard.getOrCreatePlayerScore(ScoreHolder.forNameOnly(holderName), this.objective);
            access.set(scores.get(i));
            access.display(Text.parse(texts.get(i)));
        }

        for (int i = 0; i < footerCount; i++) {
            int index = top.size() + i;
            ScoreAccess access = scoreboard.getOrCreatePlayerScore(
                    ScoreHolder.forNameOnly("mb_footer_" + (i + 1)), this.objective);
            access.set(scores.get(index));
            access.display(Text.parse(texts.get(index)));
        }
    }

    /**
     * 移除计分项与侧边栏显示，避免排行榜数据被写进世界存档。
     */
    public void shutdown() {
        if (this.objective == null) {
            return;
        }
        Scoreboard scoreboard = this.server.getScoreboard();
        scoreboard.setDisplayObjective(DisplaySlot.SIDEBAR, null);
        scoreboard.removeObjective(this.objective);
        this.objective = null;
        this.displayedObjective = null;
        this.lastSignature = List.of();
    }

    private int trackedPlayers() {
        return this.mod.data().playerCount(record -> !this.mod.config().isNameIgnored(record.name));
    }

    private long trackedTotal() {
        return this.mod.data().totalMined(record -> !this.mod.config().isNameIgnored(record.name));
    }

    private String fillTitle(String template, List<Map.Entry<String, PlayerRecord>> top) {
        MineBoard.Stats stats = this.mod.footerStats();
        String topName = top.isEmpty() ? this.firstPlayerName() : top.get(0).getValue().name;
        return template
                .replace("{total}", FormatUtil.number(trackedTotal()))
                .replace("{players}", Integer.toString(trackedPlayers()))
                .replace("{online}", Integer.toString(this.server.getPlayerList().getPlayerCount()))
                .replace("{top}", topName)
                .replace("{tps}", FormatUtil.tps(stats.tps()))
                .replace("{mspt}", FormatUtil.mspt(stats.mspt()))
                .replace("{cpu}", FormatUtil.percent(stats.cpu()))
                .replace("{mem}", FormatUtil.percent(stats.mem()));
    }

    /**
     * 排行榜行数为 0（页脚占满 15 行）时，标题里的 {@code {top}} 仍然要能显示第一名。
     */
    private String firstPlayerName() {
        List<Map.Entry<String, PlayerRecord>> first = this.mod.data().top(1,
                record -> !this.mod.config().isNameIgnored(record.name));
        return first.isEmpty() ? "-" : first.get(0).getValue().name;
    }

    private static String fillLine(String template, int rank, PlayerRecord record) {
        return template
                .replace("{rank}", Integer.toString(rank))
                .replace("{player}", record.name)
                .replace("{count}", FormatUtil.number(record.total));
    }

    private String fillFooter(String template) {
        MineBoard.Stats stats = this.mod.footerStats();
        return template
                .replace("{players}", Integer.toString(trackedPlayers()))
                .replace("{online}", Integer.toString(this.server.getPlayerList().getPlayerCount()))
                .replace("{total}", FormatUtil.number(trackedTotal()))
                .replace("{tps}", FormatUtil.tps(stats.tps()))
                .replace("{mspt}", FormatUtil.mspt(stats.mspt()))
                .replace("{cpu}", FormatUtil.percent(stats.cpu()))
                .replace("{mem}", FormatUtil.percent(stats.mem()));
    }
}
