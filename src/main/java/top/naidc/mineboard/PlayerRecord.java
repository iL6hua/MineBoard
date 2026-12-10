package top.naidc.mineboard;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 单个玩家的挖掘数据。
 *
 * <p>字段为 {@code public} 且可被 Gson 直接序列化，JSON 结构如下：</p>
 *
 * <pre>{@code
 * "a1b2...": {
 *   "name": "Steve",
 *   "total": 12345,
 *   "lastMined": 1765000000000,
 *   "sidebarHidden": false,
 *   "blocks": { "minecraft:stone": 10000, "minecraft:dirt": 2345 }
 * }
 * }</pre>
 */
final class PlayerRecord {
    /** 最近一次记录的玩家名称。 */
    public String name = "";
    /** 累计挖掘方块数。 */
    public long total;
    /** 最近一次挖掘的时间戳（毫秒），0 表示从未挖掘。 */
    public long lastMined;
    /** 该玩家是否隐藏了自己的侧边栏（个人显示偏好）。 */
    public boolean sidebarHidden;
    /** 各方块类型的累计挖掘数，仅在 {@code trackPerBlock} 开启时记录。 */
    public Map<String, Long> blocks = new LinkedHashMap<>();

    /**
     * 修正反序列化后可能出现的 {@code null} 字段。
     */
    void normalize() {
        if (name == null) {
            name = "";
        }
        if (blocks == null) {
            blocks = new LinkedHashMap<>();
        }
        blocks.entrySet().removeIf(entry -> entry.getKey() == null || entry.getValue() == null);
    }
}
