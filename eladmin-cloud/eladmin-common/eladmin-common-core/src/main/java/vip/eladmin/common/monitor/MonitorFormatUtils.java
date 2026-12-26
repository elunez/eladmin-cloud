/*
 *  Copyright 2019-2025 Zheng Jie
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package vip.eladmin.common.monitor;

import cn.hutool.core.date.BetweenFormatter.Level;
import cn.hutool.core.date.DateUtil;
import java.util.Locale;

/**
 * 监控指标格式化、百分比计算与 IP 脱敏公共工具（供节点采集与缓存监控复用）
 *
 * @author Zheng Jie
 */
public final class MonitorFormatUtils {

    private MonitorFormatUtils() {
    }

    public static String maskIp(String ip) {
        if (ip == null || ip.trim().isEmpty()) {
            return "-";
        }
        String trimmed = ip.trim();
        String[] ipv4Parts = trimmed.split("\\.");
        if (ipv4Parts.length == 4) {
            return ipv4Parts[0] + ".*.*." + ipv4Parts[3];
        }
        if (trimmed.contains(":")) {
            int firstColon = trimmed.indexOf(':');
            int lastColon = trimmed.lastIndexOf(':');
            if (firstColon > 0 && lastColon > firstColon) {
                return trimmed.substring(0, firstColon) + ":*:" + trimmed.substring(lastColon + 1);
            }
            return "*:*:*";
        }
        return "***";
    }

    public static String formatDuration(long durationMs) {
        if (durationMs < 60_000L) {
            return "不足1分钟";
        }
        return DateUtil.formatBetween(durationMs, Level.MINUTE);
    }

    public static double calcUsageRate(long used, long total) {
        if (total <= 0L || used <= 0L) {
            return 0D;
        }
        return round2(clampPercent(used * 100D / total));
    }

    public static double clampPercent(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0D;
        }
        return Math.max(0D, Math.min(100D, value));
    }

    public static double round2(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0D;
        }
        return Math.round(value * 100D) / 100D;
    }

    /**
     * 统一按 1024 进制格式化字节大小，消除内存/磁盘/JVM 单位混用
     */
    public static String formatBytes(long bytes) {
        if (bytes < 0L) {
            return "未限制";
        }
        if (bytes < 1024L) {
            return bytes + " B";
        }
        String[] units = {"KB", "MB", "GB", "TB", "PB"};
        double value = bytes;
        int unitIdx = -1;
        while (value >= 1024D && unitIdx < units.length - 1) {
            value /= 1024D;
            unitIdx++;
        }
        return String.format(Locale.ROOT, "%.2f %s", value, units[unitIdx]);
    }
}
