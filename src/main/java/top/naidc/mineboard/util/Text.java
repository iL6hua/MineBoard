package top.naidc.mineboard.util;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/**
 * 文本工具：把 {@code &} / {@code §} 颜色代码（含 {@code &#RRGGBB} 十六进制颜色）解析成
 * Minecraft 的 {@link Component}。
 *
 * <p>支持 {@code 0-9 a-f k-o r} 这些原版颜色/样式代码。配置文件和命令提示都使用同一套解析，
 * 因此服务器管理员在 JSON 里写 {@code "§6§l挖掘榜"} 或 {@code "&6&l挖掘榜"} 效果完全一致。</p>
 */
public final class Text {
    private static final char SECTION_SIGN = '\u00a7';

    private Text() {
    }

    /**
     * 解析带颜色代码的字符串。
     *
     * @param raw 原始字符串，允许为 {@code null}
     * @return 解析后的文本组件，绝不会是 {@code null}
     */
    public static MutableComponent parse(String raw) {
        MutableComponent result = Component.empty();
        if (raw == null || raw.isEmpty()) {
            return result;
        }

        Style style = Style.EMPTY;
        StringBuilder buffer = new StringBuilder(raw.length());
        int index = 0;
        int length = raw.length();

        while (index < length) {
            char current = raw.charAt(index);
            if ((current == '&' || current == SECTION_SIGN) && index + 1 < length) {
                char code = Character.toLowerCase(raw.charAt(index + 1));

                if (code == '#' && index + 7 < length) {
                    Integer rgb = parseHex(raw.substring(index + 2, index + 8));
                    if (rgb != null) {
                        flush(result, buffer, style);
                        style = style.withColor(TextColor.fromRgb(rgb));
                        index += 8;
                        continue;
                    }
                }

                ChatFormatting formatting = ChatFormatting.getByCode(code);
                if (formatting != null) {
                    flush(result, buffer, style);
                    style = apply(style, formatting, isColorCode(code));
                    index += 2;
                    continue;
                }
            }

            buffer.append(current);
            index++;
        }

        flush(result, buffer, style);
        return result;
    }

    private static void flush(MutableComponent root, StringBuilder buffer, Style style) {
        if (buffer.isEmpty()) {
            return;
        }
        String piece = buffer.toString();
        buffer.setLength(0);
        root.append(Component.literal(piece).withStyle(style));
    }

    private static Style apply(Style style, ChatFormatting formatting, boolean color) {
        if (formatting == ChatFormatting.RESET) {
            return Style.EMPTY;
        }
        if (color) {
            return style.withColor(formatting);
        }
        return switch (formatting) {
            case BOLD -> style.withBold(true);
            case ITALIC -> style.withItalic(true);
            case UNDERLINE -> style.withUnderlined(true);
            case STRIKETHROUGH -> style.withStrikethrough(true);
            case OBFUSCATED -> style.withObfuscated(true);
            default -> style;
        };
    }

    private static boolean isColorCode(char code) {
        return (code >= '0' && code <= '9') || (code >= 'a' && code <= 'f');
    }

    private static Integer parseHex(String hex) {
        if (hex.length() != 6) {
            return null;
        }
        for (int i = 0; i < hex.length(); i++) {
            if (Character.digit(hex.charAt(i), 16) < 0) {
                return null;
            }
        }
        return Integer.parseInt(hex, 16);
    }
}
