package top.naidc.mineboard.util;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * 数字与时间的展示格式。
 */
public final class FormatUtil {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private FormatUtil() {
    }

    /**
     * 使用千分位格式化数字，例如 {@code 1234567 -> "1,234,567"}。
     *
     * @param value 要格式化的数字
     * @return 千分位格式的字符串
     */
    public static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    /**
     * 格式化时间戳，{@code 0} 或负数显示为 {@code "-"}。
     *
     * @param epochMillis 毫秒时间戳
     * @return 本地时区的 {@code yyyy-MM-dd HH:mm} 字符串
     */
    public static String date(long epochMillis) {
        return epochMillis <= 0L ? "-" : DATE_TIME.format(Instant.ofEpochMilli(epochMillis));
    }

    /**
     * 保留一位小数，例如 {@code 20.04 -> "20.0"}。
     *
     * @param value 要格式化的数字
     * @return 保留一位小数的字符串
     */
    public static String decimal1(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    /**
     * 百分比（0-100）保留一位小数；{@code -1} 之类的未知值显示为 {@code "N/A"}。
     *
     * @param value 百分比数值
     * @return 格式化后的百分比（不含 {@code %}）
     */
    public static String percent(double value) {
        if (!Double.isFinite(value) || value < 0.0) {
            return "N/A";
        }
        return decimal1(Math.min(100.0, value));
    }

    /**
     * TPS 保留一位小数，显示实际 tick 速率（常规 20，使用 {@code /tick rate} 提速后可超过 20）。
     *
     * @param value TPS 数值
     * @return 保留一位小数的 TPS
     */
    public static String tps(double value) {
        if (!Double.isFinite(value)) {
            return "N/A";
        }
        return decimal1(Math.max(0.0, Math.min(10_000.0, value)));
    }

    /**
     * MSPT（每 tick 平均毫秒数）保留一位小数。
     *
     * @param value MSPT 数值
     * @return 保留一位小数的 MSPT
     */
    public static String mspt(double value) {
        if (!Double.isFinite(value) || value < 0.0) {
            return "N/A";
        }
        return decimal1(Math.min(10_000.0, value));
    }

    /**
     * 把方块 ID（{@code minecraft:stone}）转换成可读名称（{@code stone}）。
     *
     * @param blockId 方块 ID
     * @return 去掉命名空间后的名称
     */
    public static String blockName(String blockId) {
        if (blockId == null || blockId.isEmpty()) {
            return "-";
        }
        int separator = blockId.indexOf(':');
        return separator >= 0 ? blockId.substring(separator + 1) : blockId;
    }
}
