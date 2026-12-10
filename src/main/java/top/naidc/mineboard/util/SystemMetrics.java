package top.naidc.mineboard.util;

import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.lang.reflect.Method;

/**
 * 服务器 CPU / 内存占用读取。
 *
 * <p>CPU 默认取整个系统的占用（任务管理器里看到的那个数），读不到时再退回服务器进程占用，
 * 最后退回系统负载；内存同样优先取整机内存占用，读不到才退回堆内存。</p>
 *
 * <p>实现上通过反射调用 HotSpot 的 {@code com.sun.management.OperatingSystemMXBean}
 * （{@code getCpuLoad}、{@code getProcessCpuLoad}、{@code getTotalMemorySize}、{@code getFreeMemorySize}），
 * 这样不会把编译目标绑定到特定 JVM 实现。全都读不到时返回 {@code -1}（界面显示为 {@code N/A}）。</p>
 */
public final class SystemMetrics {
    private static final OperatingSystemMXBean OS_BEAN = ManagementFactory.getOperatingSystemMXBean();
    private static final Method SYSTEM_CPU_LOAD = findMethod("getCpuLoad");
    private static final Method PROCESS_CPU_LOAD = findMethod("getProcessCpuLoad");
    private static final Method TOTAL_MEMORY = findMethod("getTotalMemorySize");
    private static final Method FREE_MEMORY = findMethod("getFreeMemorySize");

    private SystemMetrics() {
    }

    /**
     * 系统整体 CPU 占用百分比（0-100）。
     *
     * <p>优先 {@code getCpuLoad()}（整机），失败时退回 {@code getProcessCpuLoad()}（本进程），
     * 最后退回系统负载均值；全部不可用时返回 {@code -1}。</p>
     *
     * @return CPU 占用百分比（0-100），未知时为 {@code -1}
     */
    public static double cpuPercent() {
        Double system = readPercent(SYSTEM_CPU_LOAD);
        if (system != null) {
            return system;
        }

        Double process = readPercent(PROCESS_CPU_LOAD);
        if (process != null) {
            return process;
        }

        double loadAverage = OS_BEAN.getSystemLoadAverage();
        if (loadAverage >= 0.0) {
            int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
            return Math.min(100.0, loadAverage / cores * 100.0);
        }
        return -1.0;
    }

    /**
     * 系统内存占用百分比（0-100），未知时回退到堆内存占用，再未知则返回 {@code -1}。
     *
     * @return 内存占用百分比（0-100），未知时为 {@code -1}
     */
    public static double memoryPercent() {
        if (TOTAL_MEMORY != null && FREE_MEMORY != null) {
            try {
                Object total = TOTAL_MEMORY.invoke(OS_BEAN);
                Object free = FREE_MEMORY.invoke(OS_BEAN);
                if (total instanceof Number totalNumber && free instanceof Number freeNumber
                        && totalNumber.longValue() > 0L) {
                    long totalBytes = totalNumber.longValue();
                    long freeBytes = freeNumber.longValue();
                    return Math.min(100.0, Math.max(0.0, (totalBytes - freeBytes) * 100.0 / totalBytes));
                }
            } catch (ReflectiveOperationException ignored) {
                // 继续尝试堆内存回退
            }
        }

        Runtime runtime = Runtime.getRuntime();
        long max = runtime.maxMemory();
        if (max <= 0L) {
            return -1.0;
        }
        long used = runtime.totalMemory() - runtime.freeMemory();
        return Math.min(100.0, Math.max(0.0, used * 100.0 / max));
    }

    private static Double readPercent(Method method) {
        if (method == null) {
            return null;
        }
        try {
            Object value = method.invoke(OS_BEAN);
            if (value instanceof Number number) {
                double load = number.doubleValue();
                if (Double.isFinite(load) && load >= 0.0) {
                    return Math.min(100.0, load * 100.0);
                }
            }
        } catch (ReflectiveOperationException ignored) {
            // 返回 null 让调用方尝试下一个来源
        }
        return null;
    }

    private static Method findMethod(String name) {
        try {
            Class<?> clazz = Class.forName("com.sun.management.OperatingSystemMXBean");
            if (!clazz.isInstance(OS_BEAN)) {
                return null;
            }
            return clazz.getMethod(name);
        } catch (ReflectiveOperationException | LinkageError exception) {
            return null;
        }
    }
}
