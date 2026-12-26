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
package vip.eladmin.system.monitor.service.impl;

import cn.hutool.core.date.DateUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import vip.eladmin.common.monitor.MonitorFormatUtils;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.system.monitor.model.resp.RedisMonitorVo;
import vip.eladmin.system.monitor.service.RedisMonitorService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Redis 缓存监控实现（仅执行只读命令 INFO / INFO commandstats / DBSIZE，支持单机、主从与哨兵模式）
 *
 * @author Zheng Jie
 */
@Service
@RequiredArgsConstructor
public class RedisMonitorServiceImpl implements RedisMonitorService {

    /** 缓存监控防抖时长（毫秒） */
    private static final long CACHE_TTL_MS = 1500L;

    /** 高频命令统计最多展示前 N 条 */
    private static final int MAX_COMMAND_STATS = 10;

    /** 匹配 Redis INFO 中的 db0、db1... 逻辑库键名 */
    private static final Pattern DB_KEY_PATTERN = Pattern.compile("^db(\\d+)$");

    /** 匹配 Redis INFO replication 中的 slave0、slave1... 键名 */
    private static final Pattern SLAVE_KEY_PATTERN = Pattern.compile("^slave(\\d+)$");

    private final RedisTemplate<Object, Object> redisTemplate;

    /** 是否对 Redis 端口与从节点真实地址做脱敏（公网演示环境建议开启） */
    @Value("${monitor.mask-sensitive:true}")
    private boolean maskSensitive;

    private final Object sampleLock = new Object();
    private volatile RedisMonitorVo cachedSnapshot;
    private volatile long lastSampleTimeMs = 0L;

    @Override
    public RedisMonitorVo getRedisInfo() {
        long now = System.currentTimeMillis();
        if (cachedSnapshot != null && (now - lastSampleTimeMs) < CACHE_TTL_MS) {
            return cachedSnapshot;
        }
        synchronized (sampleLock) {
            now = System.currentTimeMillis();
            if (cachedSnapshot != null && (now - lastSampleTimeMs) < CACHE_TTL_MS) {
                return cachedSnapshot;
            }
            RedisMonitorVo vo = collectRedisSnapshot();
            cachedSnapshot = vo;
            lastSampleTimeMs = System.currentTimeMillis();
            return vo;
        }
    }

    private RedisMonitorVo collectRedisSnapshot() {
        return redisTemplate.execute((RedisCallback<RedisMonitorVo>) connection -> {
            Properties info = connection.serverCommands().info();
            Properties commandStatsProps = connection.serverCommands().info("commandstats");
            Long dbSize = connection.serverCommands().dbSize();
            return buildRedisVo(info, commandStatsProps, dbSize);
        });
    }

    private RedisMonitorVo buildRedisVo(Properties info, Properties commandStatsProps, Long dbSize) {
        Properties safeInfo = info == null ? new Properties() : info;

        RedisMonitorVo vo = new RedisMonitorVo();
        vo.setServer(buildServerInfo(safeInfo));
        vo.setMemory(buildMemoryInfo(safeInfo));
        vo.setStats(buildStatsInfo(safeInfo, dbSize == null ? 0L : dbSize));
        vo.setKeyspaces(buildKeyspaces(safeInfo));
        vo.setCommandStats(buildCommandStats(commandStatsProps));
        List<RedisMonitorVo.ReplicaInfo> replicas = buildReplicas(safeInfo);
        if (!replicas.isEmpty()) {
            vo.setReplicas(replicas);
        }

        Date now = new Date();
        vo.setTime(DateUtil.format(now, "HH:mm:ss"));
        vo.setTimestamp(now.getTime());
        return vo;
    }

    private RedisMonitorVo.ServerInfo buildServerInfo(Properties info) {
        RedisMonitorVo.ServerInfo server = new RedisMonitorVo.ServerInfo();
        server.setVersion(info.getProperty("redis_version", ""));
        server.setMode(info.getProperty("redis_mode", "standalone"));
        server.setPort(maskSensitive ? null : info.getProperty("tcp_port", ""));
        server.setRole(info.getProperty("role", "master"));
        long uptimeSec = parseLong(info.getProperty("uptime_in_seconds"), 0L);
        server.setUptime(MonitorFormatUtils.formatDuration(Math.max(uptimeSec, 0L) * 1000L));
        server.setAofEnabled("1".equals(info.getProperty("aof_enabled")));
        server.setRdbLastStatus(info.getProperty("rdb_last_bgsave_status", "-"));
        return server;
    }

    private RedisMonitorVo.MemoryInfo buildMemoryInfo(Properties info) {
        long usedBytes = parseLong(info.getProperty("used_memory"), 0L);
        long peakBytes = parseLong(info.getProperty("used_memory_peak"), usedBytes);
        long rssBytes = parseLong(info.getProperty("used_memory_rss"), 0L);
        long maxBytes = parseLong(info.getProperty("maxmemory"), 0L);
        long totalSysBytes = parseLong(info.getProperty("total_system_memory"), 0L);

        RedisMonitorVo.MemoryInfo mem = new RedisMonitorVo.MemoryInfo();
        mem.setUsed(MonitorFormatUtils.formatBytes(usedBytes));
        mem.setUsedBytes(usedBytes);
        mem.setUsedMb(MonitorFormatUtils.round2(usedBytes / (1024D * 1024D)));
        mem.setPeak(MonitorFormatUtils.formatBytes(peakBytes));
        mem.setRss(MonitorFormatUtils.formatBytes(rssBytes));
        mem.setMaxBytes(maxBytes);
        mem.setMax(maxBytes > 0L ? MonitorFormatUtils.formatBytes(maxBytes) : "未限制");
        if (maxBytes > 0L) {
            mem.setUsageRate(MonitorFormatUtils.calcUsageRate(usedBytes, maxBytes));
            mem.setUsageRateBasis("maxmemory");
        } else if (totalSysBytes > 0L) {
            mem.setUsageRate(MonitorFormatUtils.calcUsageRate(usedBytes, totalSysBytes));
            mem.setUsageRateBasis("system");
        } else {
            mem.setUsageRate(0D);
            mem.setUsageRateBasis("none");
        }
        mem.setFragmentationRatio(MonitorFormatUtils.round2(parseDouble(info.getProperty("mem_fragmentation_ratio"), 0D)));
        mem.setPolicy(info.getProperty("maxmemory_policy", "noeviction"));
        return mem;
    }

    private RedisMonitorVo.StatsInfo buildStatsInfo(Properties info, long dbSize) {
        long hits = parseLong(info.getProperty("keyspace_hits"), 0L);
        long misses = parseLong(info.getProperty("keyspace_misses"), 0L);
        long totalLookups = hits + misses;

        RedisMonitorVo.StatsInfo stats = new RedisMonitorVo.StatsInfo();
        stats.setDbSize(dbSize);
        stats.setConnectedClients((int) parseLong(info.getProperty("connected_clients"), 0L));
        stats.setBlockedClients((int) parseLong(info.getProperty("blocked_clients"), 0L));
        stats.setMaxClients((int) parseLong(info.getProperty("maxclients"), 0L));
        stats.setInstantaneousOpsPerSec(parseLong(info.getProperty("instantaneous_ops_per_sec"), 0L));
        stats.setInputKbps(MonitorFormatUtils.round2(parseDouble(info.getProperty("instantaneous_input_kbps"), 0D)));
        stats.setOutputKbps(MonitorFormatUtils.round2(parseDouble(info.getProperty("instantaneous_output_kbps"), 0D)));
        stats.setKeyspaceHits(hits);
        stats.setKeyspaceMisses(misses);
        stats.setHitRate(totalLookups > 0L
                ? MonitorFormatUtils.round2(MonitorFormatUtils.clampPercent(hits * 100D / totalLookups))
                : 0D);
        stats.setExpiredKeys(parseLong(info.getProperty("expired_keys"), 0L));
        stats.setEvictedKeys(parseLong(info.getProperty("evicted_keys"), 0L));
        stats.setTotalCommandsProcessed(parseLong(info.getProperty("total_commands_processed"), 0L));
        stats.setTotalConnectionsReceived(parseLong(info.getProperty("total_connections_received"), 0L));
        return stats;
    }

    private List<RedisMonitorVo.KeyspaceInfo> buildKeyspaces(Properties info) {
        List<RedisMonitorVo.KeyspaceInfo> list = new ArrayList<>();
        for (String key : info.stringPropertyNames()) {
            Matcher matcher = DB_KEY_PATTERN.matcher(key);
            if (!matcher.matches()) {
                continue;
            }
            String value = info.getProperty(key, "");
            long keys = 0L;
            long expires = 0L;
            long avgTtl = 0L;
            for (String pair : value.split(",")) {
                String[] kv = pair.split("=");
                if (kv.length != 2) {
                    continue;
                }
                if ("keys".equals(kv[0])) {
                    keys = parseLong(kv[1], 0L);
                } else if ("expires".equals(kv[0])) {
                    expires = parseLong(kv[1], 0L);
                } else if ("avg_ttl".equals(kv[0])) {
                    avgTtl = parseLong(kv[1], 0L);
                }
            }
            RedisMonitorVo.KeyspaceInfo ks = new RedisMonitorVo.KeyspaceInfo();
            ks.setDb(key);
            ks.setKeys(keys);
            ks.setExpires(expires);
            ks.setAvgTtlMs(avgTtl);
            list.add(ks);
        }
        list.sort(Comparator.comparingInt(item -> parseIntSafe(item.getDb().substring(2))));
        return list;
    }

    private List<RedisMonitorVo.CommandStat> buildCommandStats(Properties props) {
        if (props == null || props.isEmpty()) {
            return Collections.emptyList();
        }
        List<RedisMonitorVo.CommandStat> list = new ArrayList<>();
        for (String key : props.stringPropertyNames()) {
            if (!key.startsWith("cmdstat_")) {
                continue;
            }
            String cmdName = key.substring("cmdstat_".length());
            String value = props.getProperty(key, "");
            long calls = 0L;
            long usec = 0L;
            double usecPerCall = 0D;
            for (String pair : value.split(",")) {
                String[] kv = pair.split("=");
                if (kv.length != 2) {
                    continue;
                }
                if ("calls".equals(kv[0])) {
                    calls = parseLong(kv[1], 0L);
                } else if ("usec".equals(kv[0])) {
                    usec = parseLong(kv[1], 0L);
                } else if ("usec_per_call".equals(kv[0])) {
                    usecPerCall = parseDouble(kv[1], 0D);
                }
            }
            if (calls <= 0L) {
                continue;
            }
            RedisMonitorVo.CommandStat stat = new RedisMonitorVo.CommandStat();
            stat.setName(cmdName);
            stat.setCalls(calls);
            stat.setUsec(usec);
            stat.setUsecPerCall(MonitorFormatUtils.round2(usecPerCall));
            list.add(stat);
        }
        list.sort((a, b) -> Long.compare(b.getCalls(), a.getCalls()));
        if (list.size() > MAX_COMMAND_STATS) {
            return new ArrayList<>(list.subList(0, MAX_COMMAND_STATS));
        }
        return list;
    }

    private List<RedisMonitorVo.ReplicaInfo> buildReplicas(Properties info) {
        List<Map.Entry<Integer, String>> rawReplicas = new ArrayList<>();
        for (String key : info.stringPropertyNames()) {
            Matcher matcher = SLAVE_KEY_PATTERN.matcher(key);
            if (matcher.matches()) {
                rawReplicas.add(Map.entry(parseIntSafe(matcher.group(1)), info.getProperty(key, "")));
            }
        }
        if (rawReplicas.isEmpty()) {
            return Collections.emptyList();
        }
        rawReplicas.sort(Comparator.comparingInt(Map.Entry::getKey));

        List<RedisMonitorVo.ReplicaInfo> list = new ArrayList<>(rawReplicas.size());
        for (Map.Entry<Integer, String> entry : rawReplicas) {
            String ip = "";
            String port = "";
            String state = "-";
            long offset = 0L;
            long lag = 0L;
            for (String pair : entry.getValue().split(",")) {
                String[] kv = pair.split("=");
                if (kv.length != 2) {
                    continue;
                }
                switch (kv[0]) {
                    case "ip":
                        ip = kv[1];
                        break;
                    case "port":
                        port = kv[1];
                        break;
                    case "state":
                        state = kv[1];
                        break;
                    case "offset":
                        offset = parseLong(kv[1], 0L);
                        break;
                    case "lag":
                        lag = parseLong(kv[1], 0L);
                        break;
                    default:
                        break;
                }
            }
            RedisMonitorVo.ReplicaInfo replica = new RedisMonitorVo.ReplicaInfo();
            replica.setDisplayAddr(maskSensitive
                    ? "从节点 #" + (entry.getKey() + 1) + " (" + MonitorFormatUtils.maskIp(ip) + ")"
                    : ip + (StringUtils.isNotBlank(port) ? ":" + port : ""));
            replica.setState(state);
            replica.setLag(lag);
            replica.setOffset(offset);
            list.add(replica);
        }
        return list;
    }

    private long parseLong(String value, long defaultValue) {
        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private int parseIntSafe(String value) {
        return (int) parseLong(value, 0L);
    }

    private double parseDouble(String value, double defaultValue) {
        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
