package top.naidc.mineboard;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import top.naidc.mineboard.util.FormatUtil;
import top.naidc.mineboard.util.Text;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * {@code /mineboard}（别名 {@code /mb}）命令。
 *
 * <p>原版命令系统要求参数类型使用 {@link IntegerArgument} / {@link StringArgument} 等实现，
 * 权限通过 {@link CommandPermissionLevels} + {@link Commands#hasPermission} 判断。</p>
 */
final class MineBoardCommands {
    private static final int PAGE_SIZE = 10;

    private MineBoardCommands() {
    }

    public static void register(MineBoard mod) {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("mineboard")
                    .executes(context -> help(context.getSource()))
                    .then(Commands.literal("help")
                            .executes(context -> help(context.getSource())))
                    .then(Commands.literal("top")
                            .executes(context -> top(mod, context.getSource(), 1))
                            .then(Commands.argument("page", IntegerArgument.integer(1, 1000))
                                    .executes(context -> top(mod, context.getSource(),
                                            IntegerArgument.getInteger(context, "page")))))
                    .then(Commands.literal("me")
                            .executes(context -> me(mod, context.getSource())))
                    .then(Commands.literal("sidebar")
                            .executes(context -> toggleSidebar(mod, context.getSource())))
                    .then(Commands.literal("hide")
                            .executes(context -> setSidebar(mod, context.getSource(), true)))
                    .then(Commands.literal("show")
                            .executes(context -> setSidebar(mod, context.getSource(), false)))
                    .then(Commands.literal("stats")
                            .executes(context -> stats(mod, context.getSource(), null))
                            .then(Commands.argument("player", StringArgument.word())
                                    .executes(context -> stats(mod, context.getSource(),
                                            StringArgument.getString(context, "player")))))
                    .then(Commands.literal("blocks")
                            .executes(context -> blocks(mod, context.getSource(), 10))
                            .then(Commands.argument("limit", IntegerArgument.integer(1, 50))
                                    .executes(context -> blocks(mod, context.getSource(),
                                            IntegerArgument.getInteger(context, "limit")))))
                    .then(Commands.literal("save")
                            .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                            .executes(context -> save(mod, context.getSource())))
                    .then(Commands.literal("reload")
                            .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                            .executes(context -> reload(mod, context.getSource())))
                    .then(Commands.literal("reloaddata")
                            .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                            .executes(context -> reloadData(mod, context.getSource())))
                    .then(Commands.literal("toggle")
                            .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                            .executes(context -> toggle(mod, context.getSource())))
                    .then(Commands.literal("reset")
                            .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                            .then(Commands.argument("player", StringArgument.word())
                                    .executes(context -> reset(mod, context.getSource(),
                                            StringArgument.getString(context, "player")))))
                    .then(Commands.literal("resetall")
                            .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                            .executes(context -> resetAll(mod, context.getSource())));

            LiteralCommandNode<CommandSourceStack> node = dispatcher.register(root);
            dispatcher.register(Commands.literal("mb").redirect(node));
        });
    }

    // ------------------------------------------------------------------
    // 普通玩家命令
    // ------------------------------------------------------------------

    private static int help(CommandSourceStack source) {
        MutableComponent message = Text.parse("""
                §6§lMineBoard §7- 挖掘排行榜
                §e/mb top [页码] §7- 查看排行榜
                §e/mb me §7- 查看自己的排名
                §e/mb stats [玩家] §7- 查看玩家挖掘详情
                §e/mb blocks [数量] §7- 查看全服方块统计
                §e/mb sidebar §7- 显示/隐藏自己的侧边栏
                §e/mb hide §7- 隐藏自己的侧边栏
                §e/mb show §7- 显示自己的侧边栏
                §8---- 管理员命令 ----
                §e/mb save §7- 立即保存数据
                §e/mb reload §7- 重新加载配置文件
                §e/mb reloaddata §7- 重新加载玩家数据文件
                §e/mb toggle §7- 显示/隐藏侧边栏
                §e/mb reset <玩家> §7- 重置单个玩家的数据
                §e/mb resetall §7- 清空所有玩家的数据""");
        source.sendSuccess(() -> message, false);
        return 1;
    }

    private static int top(MineBoard mod, CommandSourceStack source, int page) {
        List<Map.Entry<String, PlayerRecord>> all = mod.data().top(Integer.MAX_VALUE,
                record -> !mod.config().isNameIgnored(record.name));
        if (all.isEmpty()) {
            return fail(source, "§7暂时还没有任何挖掘数据");
        }

        int pages = (all.size() + PAGE_SIZE - 1) / PAGE_SIZE;
        int current = Math.max(1, Math.min(page, pages));

        MutableComponent message = Component.empty();
        message.append(Text.parse("§6§l挖掘榜 §7(第 §e" + current + "§7/§e" + pages + "§7 页，共 §e"
                + all.size() + "§7 名玩家)"));
        for (int i = (current - 1) * PAGE_SIZE; i < Math.min(all.size(), current * PAGE_SIZE); i++) {
            PlayerRecord record = all.get(i).getValue();
            message.append(Text.parse("\n§7#" + (i + 1) + " §f" + record.name
                    + " §8- §a" + FormatUtil.number(record.total)));
        }
        source.sendSuccess(() -> message, false);
        return 1;
    }

    private static int toggleSidebar(MineBoard mod, CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return fail(source, "§c该命令只能由玩家执行");
        }
        return setSidebar(mod, source, !mod.isSidebarHidden(player));
    }

    private static int setSidebar(MineBoard mod, CommandSourceStack source, boolean hidden) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return fail(source, "§c该命令只能由玩家执行");
        }
        if (!mod.setSidebarHidden(player, hidden)) {
            return fail(source, "§7没有找到你的挖掘记录，无法保存显示设置");
        }
        if (!hidden && !mod.config().enabled) {
            return ok(source, "§a已记录你的显示偏好 §7（当前全局排行榜已关闭）");
        }
        return ok(source, hidden ? "§7已隐藏侧边栏（只对你生效）" : "§a已显示侧边栏");
    }

    private static int me(MineBoard mod, CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return fail(source, "§c该命令只能由玩家执行");
        }

        PlayerRecord record = mod.data().get(player.getUUID());
        if (record == null || record.total <= 0L) {
            return fail(source, "§7你还没有挖掘记录，先去挖点方块吧！");
        }

        int rank = mod.data().rankOf(player.getUUID(),
                candidate -> !mod.config().isNameIgnored(candidate.name));
        String rankText = rank > 0 ? "#" + rank : "未上榜";
        return ok(source, "§6你的挖掘排名: §e" + rankText + " §7| §a" + FormatUtil.number(record.total) + " §7个方块");
    }

    private static int stats(MineBoard mod, CommandSourceStack source, String playerName) {
        Map.Entry<String, PlayerRecord> entry;
        if (playerName == null) {
            ServerPlayer player = source.getPlayer();
            if (player == null) {
                return fail(source, "§c请在命令中指定玩家名");
            }
            PlayerRecord record = mod.data().get(player.getUUID());
            if (record == null) {
                return fail(source, "§7你还没有挖掘记录");
            }
            entry = Map.entry(player.getUUID().toString(), record);
        } else {
            entry = mod.data().findByName(playerName);
            if (entry == null) {
                return fail(source, "§c找不到玩家 §e" + playerName + " §c的挖掘记录");
            }
        }

        PlayerRecord record = entry.getValue();
        int rank = 0;
        List<Map.Entry<String, PlayerRecord>> all = mod.data().top(Integer.MAX_VALUE,
                candidate -> !mod.config().isNameIgnored(candidate.name));
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).getKey().equals(entry.getKey())) {
                rank = i + 1;
                break;
            }
        }
        String rankText = rank > 0 ? "#" + rank : "未上榜";

        MutableComponent message = Component.empty();
        message.append(Text.parse("§6§l" + record.name + " §7的挖掘数据"));
        message.append(Text.parse("\n§7排名: §e" + rankText));
        message.append(Text.parse("\n§7总挖掘: §a" + FormatUtil.number(record.total)));
        message.append(Text.parse("\n§7最近挖掘: §f" + FormatUtil.date(record.lastMined)));

        List<Map.Entry<String, Long>> blocks = record.blocks.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(5)
                .toList();
        if (blocks.isEmpty()) {
            message.append(Text.parse("\n§8（没有记录方块明细）"));
        } else {
            message.append(Text.parse("\n§7最常挖掘的方块:"));
            for (Map.Entry<String, Long> block : blocks) {
                message.append(Text.parse("\n§8 - §f" + FormatUtil.blockName(block.getKey())
                        + " §7x§a" + FormatUtil.number(block.getValue())));
            }
        }

        source.sendSuccess(() -> message, false);
        return 1;
    }

    private static int blocks(MineBoard mod, CommandSourceStack source, int limit) {
        if (!mod.config().trackPerBlock) {
            return fail(source, "§c配置中已关闭方块明细统计（trackPerBlock = false）");
        }

        List<Map.Entry<String, Long>> top = mod.data().topBlocks(limit,
                record -> !mod.config().isNameIgnored(record.name));
        if (top.isEmpty()) {
            return fail(source, "§7暂时还没有方块统计数据");
        }

        MutableComponent message = Component.empty();
        message.append(Text.parse("§6§l方块挖掘统计 §7(前 " + top.size() + " 名)"));
        int index = 1;
        for (Map.Entry<String, Long> entry : top) {
            message.append(Text.parse("\n§e#" + index + " §f" + FormatUtil.blockName(entry.getKey())
                    + " §7- §a" + FormatUtil.number(entry.getValue())));
            index++;
        }
        source.sendSuccess(() -> message, false);
        return 1;
    }

    // ------------------------------------------------------------------
    // 管理员命令
    // ------------------------------------------------------------------

    private static int save(MineBoard mod, CommandSourceStack source) {
        if (!mod.saveNow()) {
            return fail(source, "§c保存失败，请查看服务器日志");
        }
        return ok(source, "§a挖掘数据已保存");
    }

    private static int reload(MineBoard mod, CommandSourceStack source) {
        mod.reload();
        return ok(source, "§a配置已重新加载");
    }

    private static int reloadData(MineBoard mod, CommandSourceStack source) {
        int players = mod.reloadData();
        return ok(source, "§a已重新加载玩家数据文件，共 §e" + players + " §a名玩家 §7（未保存的内存改动已丢弃）");
    }

    private static int toggle(MineBoard mod, CommandSourceStack source) {
        boolean enabled = mod.toggleLeaderboard();
        return ok(source, enabled ? "§a侧边栏排行榜已显示" : "§7侧边栏排行榜已隐藏");
    }

    private static int reset(MineBoard mod, CommandSourceStack source, String playerName) {
        MinecraftServer server = source.getServer();
        ServerPlayer online = server.getPlayerList().getPlayerByName(playerName);
        Map.Entry<String, PlayerRecord> entry = mod.data().findByName(playerName);

        if (online == null && entry == null) {
            return fail(source, "§c找不到玩家 §e" + playerName);
        }

        UUID playerId = online != null ? online.getUUID() : UUID.fromString(entry.getKey());
        String name = online != null ? online.getScoreboardName() : entry.getValue().name;

        mod.resetPlayer(playerId);
        return ok(source, "§a已重置玩家 §e" + name + " §a的挖掘数据");
    }

    private static int resetAll(MineBoard mod, CommandSourceStack source) {
        mod.resetAllPlayers();
        return ok(source, "§c已清空所有玩家的挖掘数据 §7（旧数据已备份到 players.json.bak）");
    }

    // ------------------------------------------------------------------
    // 辅助方法
    // ------------------------------------------------------------------

    private static int ok(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Text.parse(text), false);
        return 1;
    }

    private static int fail(CommandSourceStack source, String text) {
        source.sendFailure(Text.parse(text));
        return 0;
    }
}
