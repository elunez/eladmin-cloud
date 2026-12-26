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

import cn.hutool.core.date.DateUtil;
import org.springframework.beans.factory.annotation.Value;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.GlobalMemory;
import oshi.hardware.HardwareAbstractionLayer;
import oshi.hardware.VirtualMemory;
import oshi.software.os.FileSystem;
import oshi.software.os.OSFileStore;
import oshi.software.os.OperatingSystem;
import oshi.util.Util;
import vip.eladmin.common.constant.ElConstant;
import vip.eladmin.common.model.ServerMonitorVo;
import vip.eladmin.common.utils.StringUtils;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.lang.management.RuntimeMXBean;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 公共单节点宿主机与 JVM 指标采集器（单例复用 OSHI + 无阻塞 CPU Tick 差值 + 1.5s 短时防抖缓存 + 敏感信息脱敏）。
 * 零 Servlet 强依赖，供全部微服务及 WebFlux 网关共享。
 *
 * @author Zheng Jie
 */
public class NodeMonitorCollector {

    /** 并发查看监控页时复用的节点快照缓存时长（毫秒） */
    private static final long CACHE_TTL_MS = 1500L;

    /** 常见虚拟/伪文件系统类型，不计入物理磁盘统计 */
    private static final Set<String> VIRTUAL_FS_TYPES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "tmpfs", "devtmpfs", "devfs", "proc", "sysfs", "cgroup", "cgroup2",
            "squashfs", "autofs", "devpts", "mqueue", "hugetlbfs", "pstore",
            "securityfs", "debugfs", "tracefs", "fusectl", "configfs", "ramfs",
            "nsfs", "efivarfs", "bpf", "binfmt_misc", "nullfs", "rpc_pipefs"
    )));

    /** Linux/Docker 常见的虚拟或单文件绑定挂载前缀 */
    private static final List<String> IGNORED_MOUNT_PREFIXES = Collections.unmodifiableList(Arrays.asList(
            "/proc", "/sys", "/dev", "/run", "/snap", "/etc/hosts", "/etc/hostname", "/etc/resolv.conf"
    ));

    @Value("${spring.application.name:eladmin-service}")
    private String serviceName;

    @Value("${server.port:8080}")
    private int serverPort;

    /** 是否对 IP 与非根挂载路径做脱敏（公网演示环境建议开启） */
    @Value("${monitor.mask-sensitive:true}")
    private boolean maskSensitive;

    /** OSHI 官方推荐全局单例复用，避免每次请求重复初始化原生句柄 */
    private final SystemInfo systemInfo = new SystemInfo();
    private final Object sampleLock = new Object();

    private volatile long[] prevCpuTicks;
    private volatile ServerMonitorVo cachedSnapshot;
    private volatile long lastSampleTimeMs = 0L;

    /**
     * 采集当前节点宿主机与 JVM 快照（带 1.5s 并发防抖缓存）
     */
    public ServerMonitorVo collect() {
        long now = System.currentTimeMillis();
        if (cachedSnapshot != null && (now - lastSampleTimeMs) < CACHE_TTL_MS) {
            return cachedSnapshot;
        }
        synchronized (sampleLock) {
            now = System.currentTimeMillis();
            if (cachedSnapshot != null && (now - lastSampleTimeMs) < CACHE_TTL_MS) {
                return cachedSnapshot;
            }
            ServerMonitorVo vo = collectSnapshot();
            cachedSnapshot = vo;
            lastSampleTimeMs = System.currentTimeMillis();
            return vo;
        }
    }

    public String getServiceName() {
        return serviceName;
    }

    public int getServerPort() {
        return serverPort;
    }

    public boolean isMaskSensitive() {
        return maskSensitive;
    }

    private ServerMonitorVo collectSnapshot() {
        OperatingSystem os = systemInfo.getOperatingSystem();
        HardwareAbstractionLayer hal = systemInfo.getHardware();

        ServerMonitorVo vo = new ServerMonitorVo();
        ServerMonitorVo.NodeInfo node = new ServerMonitorVo.NodeInfo();
        node.setServiceName(serviceName);
        node.setPort(serverPort);
        String localIp = StringUtils.getLocalIp();
        node.setDisplayAddr((maskSensitive ? MonitorFormatUtils.maskIp(localIp) : localIp) + ":" + serverPort);
        vo.setNode(node);

        vo.setSys(getSystemInfo(os, localIp));
        vo.setCpu(getCpuInfo(hal.getProcessor()));
        vo.setMemory(getMemoryInfo(hal.getMemory()));
        vo.setSwap(getSwapInfo(hal.getMemory()));

        List<ServerMonitorVo.DiskPartition> partitions = getDiskPartitions(os);
        ServerMonitorVo.DiskInfo diskSummary = buildDiskSummary(partitions);
        vo.setDisk(diskSummary);
        vo.setDisks(maskSensitive ? buildMaskedDiskPartitions(diskSummary) : partitions);
        vo.setJvm(getJvmInfo());

        Date now = new Date();
        vo.setTime(DateUtil.format(now, "HH:mm:ss"));
        vo.setTimestamp(now.getTime());
        return vo;
    }

    /**
     * 获取宿主机与进程基础信息（不返回主机名和 PID 等敏感标识）
     */
    private ServerMonitorVo.SysInfo getSystemInfo(OperatingSystem os, String localIp) {
        RuntimeMXBean runtimeMXBean = ManagementFactory.getRuntimeMXBean();
        Date startDate = new Date(runtimeMXBean.getStartTime());
        long appUptimeMs = Math.max(System.currentTimeMillis() - runtimeMXBean.getStartTime(), 0L);

        ServerMonitorVo.SysInfo info = new ServerMonitorVo.SysInfo();
        info.setOs(os.toString());
        info.setArch(System.getProperty("os.arch", ""));
        info.setIp(maskSensitive ? MonitorFormatUtils.maskIp(localIp) : localIp);
        info.setDay(MonitorFormatUtils.formatDuration(appUptimeMs));
        info.setOsUptime(MonitorFormatUtils.formatDuration(Math.max(os.getSystemUptime(), 0L) * 1000L));
        info.setStartTime(DateUtil.formatDateTime(startDate));
        return info;
    }

    /**
     * 获取 CPU 使用率与系统负载（基于上次 tick 差值，仅首次采样短等待）
     */
    private ServerMonitorVo.CpuInfo getCpuInfo(CentralProcessor processor) {
        ServerMonitorVo.CpuInfo cpuInfo = new ServerMonitorVo.CpuInfo();
        cpuInfo.setName(processor.getProcessorIdentifier().getName());
        cpuInfo.setPhysicalPackage(processor.getPhysicalPackageCount() + "个物理CPU");
        cpuInfo.setCore(processor.getPhysicalProcessorCount() + "个物理核心");
        cpuInfo.setCoreNumber(processor.getPhysicalProcessorCount());
        cpuInfo.setLogic(processor.getLogicalProcessorCount() + "个逻辑CPU");
        cpuInfo.setLogicNumber(processor.getLogicalProcessorCount());

        long[] prev = this.prevCpuTicks;
        if (prev == null) {
            prev = processor.getSystemCpuLoadTicks();
            Util.sleep(200);
        }
        long[] ticks = processor.getSystemCpuLoadTicks();

        long user = Math.max(ticks[CentralProcessor.TickType.USER.getIndex()] - prev[CentralProcessor.TickType.USER.getIndex()], 0L);
        long nice = Math.max(ticks[CentralProcessor.TickType.NICE.getIndex()] - prev[CentralProcessor.TickType.NICE.getIndex()], 0L);
        long sys = Math.max(ticks[CentralProcessor.TickType.SYSTEM.getIndex()] - prev[CentralProcessor.TickType.SYSTEM.getIndex()], 0L);
        long idle = Math.max(ticks[CentralProcessor.TickType.IDLE.getIndex()] - prev[CentralProcessor.TickType.IDLE.getIndex()], 0L);
        long iowait = Math.max(ticks[CentralProcessor.TickType.IOWAIT.getIndex()] - prev[CentralProcessor.TickType.IOWAIT.getIndex()], 0L);
        long irq = Math.max(ticks[CentralProcessor.TickType.IRQ.getIndex()] - prev[CentralProcessor.TickType.IRQ.getIndex()], 0L);
        long softirq = Math.max(ticks[CentralProcessor.TickType.SOFTIRQ.getIndex()] - prev[CentralProcessor.TickType.SOFTIRQ.getIndex()], 0L);
        long steal = Math.max(ticks[CentralProcessor.TickType.STEAL.getIndex()] - prev[CentralProcessor.TickType.STEAL.getIndex()], 0L);
        long totalCpu = user + nice + sys + idle + iowait + irq + softirq + steal;

        if (totalCpu > 0L) {
            double userRate = MonitorFormatUtils.clampPercent(100D * (user + nice) / totalCpu);
            double sysRate = MonitorFormatUtils.clampPercent(100D * (sys + irq + softirq + steal) / totalCpu);
            double iowaitRate = MonitorFormatUtils.clampPercent(100D * iowait / totalCpu);
            double idleRate = MonitorFormatUtils.clampPercent(100D * idle / totalCpu);
            double usedRate = MonitorFormatUtils.clampPercent(100D - idleRate);

            cpuInfo.setUser(MonitorFormatUtils.round2(userRate));
            cpuInfo.setSys(MonitorFormatUtils.round2(sysRate));
            cpuInfo.setIowait(MonitorFormatUtils.round2(iowaitRate));
            cpuInfo.setIdle(MonitorFormatUtils.round2(idleRate));
            cpuInfo.setUsed(MonitorFormatUtils.round2(usedRate));
            this.prevCpuTicks = ticks;
        } else if (cachedSnapshot != null && cachedSnapshot.getCpu() != null) {
            ServerMonitorVo.CpuInfo lastCpu = cachedSnapshot.getCpu();
            cpuInfo.setUser(lastCpu.getUser());
            cpuInfo.setSys(lastCpu.getSys());
            cpuInfo.setIowait(lastCpu.getIowait());
            cpuInfo.setIdle(lastCpu.getIdle());
            cpuInfo.setUsed(lastCpu.getUsed());
        } else {
            cpuInfo.setUser(0D);
            cpuInfo.setSys(0D);
            cpuInfo.setIowait(0D);
            cpuInfo.setIdle(100D);
            cpuInfo.setUsed(0D);
            this.prevCpuTicks = ticks;
        }

        double[] rawLoad = processor.getSystemLoadAverage(3);
        double[] load = new double[rawLoad.length];
        for (int i = 0; i < rawLoad.length; i++) {
            load[i] = rawLoad[i] < 0 ? -1D : MonitorFormatUtils.round2(rawLoad[i]);
        }
        cpuInfo.setLoadAverage(load);
        return cpuInfo;
    }

    private ServerMonitorVo.MemoryInfo getMemoryInfo(GlobalMemory memory) {
        long total = Math.max(memory.getTotal(), 0L);
        long available = Math.max(Math.min(memory.getAvailable(), total), 0L);
        long used = Math.max(total - available, 0L);

        ServerMonitorVo.MemoryInfo info = new ServerMonitorVo.MemoryInfo();
        info.setTotal(MonitorFormatUtils.formatBytes(total));
        info.setAvailable(MonitorFormatUtils.formatBytes(available));
        info.setUsed(MonitorFormatUtils.formatBytes(used));
        info.setTotalBytes(total);
        info.setAvailableBytes(available);
        info.setUsedBytes(used);
        info.setUsageRate(MonitorFormatUtils.calcUsageRate(used, total));
        return info;
    }

    private ServerMonitorVo.SwapInfo getSwapInfo(GlobalMemory memory) {
        VirtualMemory vm = memory.getVirtualMemory();
        long total = Math.max(vm.getSwapTotal(), 0L);
        long used = Math.max(Math.min(vm.getSwapUsed(), total), 0L);
        long available = Math.max(total - used, 0L);

        ServerMonitorVo.SwapInfo info = new ServerMonitorVo.SwapInfo();
        info.setTotal(MonitorFormatUtils.formatBytes(total));
        info.setUsed(MonitorFormatUtils.formatBytes(used));
        info.setAvailable(MonitorFormatUtils.formatBytes(available));
        info.setTotalBytes(total);
        info.setUsedBytes(used);
        info.setAvailableBytes(available);
        info.setUsageRate(MonitorFormatUtils.calcUsageRate(used, total));
        return info;
    }

    private List<ServerMonitorVo.DiskPartition> getDiskPartitions(OperatingSystem os) {
        FileSystem fileSystem = os.getFileSystem();
        List<OSFileStore> stores = fileSystem.getFileStores();
        if (stores == null || stores.isEmpty()) {
            return Collections.emptyList();
        }

        String osName = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        boolean isWindows = osName.startsWith(ElConstant.WIN);
        boolean isMac = osName.contains("mac");

        List<ServerMonitorVo.DiskPartition> partitions = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();

        for (OSFileStore fs : stores) {
            long total = fs.getTotalSpace();
            if (total <= 0L) {
                continue;
            }
            String type = fs.getType() == null ? "" : fs.getType().trim();
            if (VIRTUAL_FS_TYPES.contains(type.toLowerCase(Locale.ROOT))) {
                continue;
            }

            String mount = fs.getMount() == null ? "" : fs.getMount().trim();
            if (!isWindows && isIgnoredUnixMount(mount, isMac)) {
                continue;
            }

            String dedupKey = buildDiskDedupKey(fs, mount, isWindows, isMac);
            if (!seenKeys.add(dedupKey)) {
                continue;
            }

            partitions.add(toDiskPartition(fs, mount, type));
        }

        if (partitions.isEmpty()) {
            for (OSFileStore fs : stores) {
                if (fs.getTotalSpace() > 0L) {
                    String mount = fs.getMount() == null ? "/" : fs.getMount().trim();
                    String type = fs.getType() == null ? "" : fs.getType().trim();
                    partitions.add(toDiskPartition(fs, mount, type));
                    break;
                }
            }
        }
        return partitions;
    }

    private List<ServerMonitorVo.DiskPartition> buildMaskedDiskPartitions(ServerMonitorVo.DiskInfo summary) {
        if (summary == null || summary.getTotalBytes() == null || summary.getTotalBytes() <= 0L) {
            return Collections.emptyList();
        }
        ServerMonitorVo.DiskPartition root = new ServerMonitorVo.DiskPartition();
        root.setMount("/");
        root.setType("-");
        root.setTotal(summary.getTotal());
        root.setUsed(summary.getUsed());
        root.setAvailable(summary.getAvailable());
        root.setTotalBytes(summary.getTotalBytes());
        root.setUsedBytes(summary.getUsedBytes());
        root.setAvailableBytes(summary.getAvailableBytes());
        root.setUsageRate(summary.getUsageRate());
        return Collections.singletonList(root);
    }

    private boolean isIgnoredUnixMount(String mount, boolean isMac) {
        if (mount.isEmpty()) {
            return true;
        }
        if (isMac) {
            if (mount.startsWith("/System/Volumes/") || mount.startsWith("/private/var/vm")) {
                return true;
            }
        }
        for (String prefix : IGNORED_MOUNT_PREFIXES) {
            if (mount.equals(prefix) || mount.startsWith(prefix + "/")) {
                return true;
            }
        }
        return false;
    }

    private String buildDiskDedupKey(OSFileStore fs, String mount, boolean isWindows, boolean isMac) {
        if (isWindows) {
            return mount.toUpperCase(Locale.ROOT);
        }
        if (isMac && "apfs".equalsIgnoreCase(fs.getType())) {
            return "apfs:" + fs.getTotalSpace() + ":" + fs.getUsableSpace();
        }
        String volume = fs.getVolume();
        if (volume != null && !volume.trim().isEmpty() && volume.startsWith("/")) {
            return volume.trim();
        }
        return mount;
    }

    private ServerMonitorVo.DiskPartition toDiskPartition(OSFileStore fs, String mount, String type) {
        long total = Math.max(fs.getTotalSpace(), 0L);
        long available = Math.max(Math.min(fs.getUsableSpace(), total), 0L);
        long used = Math.max(total - available, 0L);

        ServerMonitorVo.DiskPartition partition = new ServerMonitorVo.DiskPartition();
        partition.setMount(mount.isEmpty() ? "/" : mount);
        partition.setType(type.isEmpty() ? "-" : type);
        partition.setTotal(MonitorFormatUtils.formatBytes(total));
        partition.setAvailable(MonitorFormatUtils.formatBytes(available));
        partition.setUsed(MonitorFormatUtils.formatBytes(used));
        partition.setTotalBytes(total);
        partition.setAvailableBytes(available);
        partition.setUsedBytes(used);
        partition.setUsageRate(MonitorFormatUtils.calcUsageRate(used, total));
        return partition;
    }

    private ServerMonitorVo.DiskInfo buildDiskSummary(List<ServerMonitorVo.DiskPartition> partitions) {
        long total = 0L;
        long available = 0L;
        for (ServerMonitorVo.DiskPartition partition : partitions) {
            total += partition.getTotalBytes();
            available += partition.getAvailableBytes();
        }
        long used = Math.max(total - available, 0L);

        ServerMonitorVo.DiskInfo summary = new ServerMonitorVo.DiskInfo();
        summary.setTotal(total > 0L ? MonitorFormatUtils.formatBytes(total) : "0 B");
        summary.setAvailable(MonitorFormatUtils.formatBytes(available));
        summary.setUsed(MonitorFormatUtils.formatBytes(used));
        summary.setTotalBytes(total);
        summary.setAvailableBytes(available);
        summary.setUsedBytes(used);
        summary.setUsageRate(MonitorFormatUtils.calcUsageRate(used, total));
        return summary;
    }

    /**
     * 获取 JVM 内存、线程与 GC 监控信息（不返回绝对路径，也不触发 findDeadlockedThreads STW）
     */
    private ServerMonitorVo.JvmInfo getJvmInfo() {
        RuntimeMXBean runtimeMXBean = ManagementFactory.getRuntimeMXBean();
        MemoryMXBean memoryMXBean = ManagementFactory.getMemoryMXBean();
        ThreadMXBean threadMXBean = ManagementFactory.getThreadMXBean();

        MemoryUsage heap = memoryMXBean.getHeapMemoryUsage();
        long heapUsed = Math.max(heap.getUsed(), 0L);
        long heapCommitted = Math.max(heap.getCommitted(), 0L);
        long heapMax = heap.getMax() > 0L ? heap.getMax() : heapCommitted;
        long heapFree = Math.max(heapMax - heapUsed, 0L);

        MemoryUsage nonHeap = memoryMXBean.getNonHeapMemoryUsage();
        long nonHeapUsed = Math.max(nonHeap.getUsed(), 0L);
        long nonHeapCommitted = Math.max(nonHeap.getCommitted(), 0L);
        long nonHeapMax = nonHeap.getMax();

        ServerMonitorVo.JvmInfo jvm = new ServerMonitorVo.JvmInfo();
        jvm.setName(runtimeMXBean.getVmName());
        jvm.setVersion(System.getProperty("java.version", ""));
        jvm.setVendor(System.getProperty("java.vendor", ""));

        Date startDate = new Date(runtimeMXBean.getStartTime());
        long uptimeMs = Math.max(System.currentTimeMillis() - runtimeMXBean.getStartTime(), 0L);
        jvm.setStartTime(DateUtil.formatDateTime(startDate));
        jvm.setUptime(MonitorFormatUtils.formatDuration(uptimeMs));

        jvm.setHeapTotal(MonitorFormatUtils.formatBytes(heapCommitted));
        jvm.setHeapMax(MonitorFormatUtils.formatBytes(heapMax));
        jvm.setHeapUsed(MonitorFormatUtils.formatBytes(heapUsed));
        jvm.setHeapFree(MonitorFormatUtils.formatBytes(heapFree));
        jvm.setHeapUsageRate(MonitorFormatUtils.calcUsageRate(heapUsed, heapMax));

        jvm.setNonHeapUsed(MonitorFormatUtils.formatBytes(nonHeapUsed));
        jvm.setNonHeapCommitted(MonitorFormatUtils.formatBytes(nonHeapCommitted));
        jvm.setNonHeapMax(nonHeapMax > 0L ? MonitorFormatUtils.formatBytes(nonHeapMax) : "未限制");

        jvm.setThreadCount(threadMXBean.getThreadCount());
        jvm.setDaemonThreadCount(threadMXBean.getDaemonThreadCount());
        jvm.setPeakThreadCount(threadMXBean.getPeakThreadCount());

        long totalGcCount = 0L;
        long totalGcTime = 0L;
        List<ServerMonitorVo.GcInfo> gcDetails = new ArrayList<>();
        for (GarbageCollectorMXBean gcBean : ManagementFactory.getGarbageCollectorMXBeans()) {
            long count = Math.max(gcBean.getCollectionCount(), 0L);
            long timeMs = Math.max(gcBean.getCollectionTime(), 0L);
            totalGcCount += count;
            totalGcTime += timeMs;

            ServerMonitorVo.GcInfo gcInfo = new ServerMonitorVo.GcInfo();
            gcInfo.setName(gcBean.getName());
            gcInfo.setCount(count);
            gcInfo.setTimeMs(timeMs);
            gcDetails.add(gcInfo);
        }
        jvm.setGcCount(totalGcCount);
        jvm.setGcTimeMs(totalGcTime);
        jvm.setGcDetails(gcDetails);
        return jvm;
    }
}
