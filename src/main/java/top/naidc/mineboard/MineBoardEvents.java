package top.naidc.mineboard;

import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

/**
 * 事件注册。
 *
 * <p>只使用 Fabric API 的事件，不需要任何 Mixin，因此对客户端完全透明（纯服务端 Mod）。</p>
 */
final class MineBoardEvents {
    private MineBoardEvents() {
    }

    public static void register(MineBoard mod) {
        ServerLifecycleEvents.SERVER_STARTED.register(mod::onServerStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(mod::onServerStopping);
        ServerLifecycleEvents.SERVER_STOPPED.register(mod::onServerStopped);
        ServerTickEvents.END_SERVER_TICK.register(mod::onServerTick);

        // 玩家成功破坏方块后触发（同时覆盖生存与创造，具体由配置决定是否统计）
        PlayerBlockBreakEvents.AFTER.register(mod::onBlockBroken);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> mod.onPlayerJoin(handler.getPlayer()));

        // 重生 / 换维度后原版会重发计分板，需要重新应用“个人隐藏”设置
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> mod.onPlayerRespawn(newPlayer));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register(
                (player, origin, destination) -> mod.onPlayerChangeLevel(player));
    }
}
