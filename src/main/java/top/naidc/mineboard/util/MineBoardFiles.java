package top.naidc.mineboard.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 简单的文件读写辅助：先写临时文件再原子替换，避免服务器崩溃时留下半个 JSON 文件。
 *
 * <p>写入方法是 {@code synchronized} 的：同步保存（{@code /mb save}、关服）与异步保存可能来自
 * 不同线程，必须串行化，否则两个线程同时写同一个文件会写出损坏的 JSON。</p>
 */
public final class MineBoardFiles {
    private MineBoardFiles() {
    }

    /**
     * 读取 UTF-8 文本，文件不存在时返回 {@code null}。
     *
     * @param path 文件路径
     * @return 文件内容；文件不存在时为 {@code null}
     * @throws IOException 读取失败
     */
    public static String read(Path path) throws IOException {
        return Files.exists(path) ? Files.readString(path, StandardCharsets.UTF_8) : null;
    }

    /**
     * 原子写入文本文件（先写唯一的临时文件，再替换目标文件）。
     *
     * @param target  目标文件
     * @param content 要写入的内容
     * @throws IOException 写入或替换失败
     */
    public static synchronized void writeAtomic(Path target, String content) throws IOException {
        Path parent = target.getParent();
        if (parent == null) {
            parent = Path.of(".");
        }
        Files.createDirectories(parent);

        Path temp = Files.createTempFile(parent, target.getFileName().toString() + "-", ".tmp");
        try {
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /**
     * 写入前先把旧文件备份一份，再原子覆盖目标文件。
     *
     * @param target  目标文件
     * @param backup  备份文件
     * @param content 要写入的内容
     * @throws IOException 写入或替换失败
     */
    public static synchronized void writeWithBackup(Path target, Path backup, String content) throws IOException {
        if (Files.exists(target)) {
            try {
                Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // 备份失败不应阻止真正的数据写入。
            }
        }
        writeAtomic(target, content);
    }
}
