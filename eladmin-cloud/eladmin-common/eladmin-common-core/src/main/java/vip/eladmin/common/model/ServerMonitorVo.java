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
package vip.eladmin.common.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import java.io.Serializable;
import java.util.List;

/**
 * 服务监控视图对象（宿主机 + JVM + 节点身份，供所有微服务及网关统一上报与聚合展示）
 *
 * @author Zheng Jie
 */
@Data
public class ServerMonitorVo implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 当前被采集微服务实例元数据 */
    private NodeInfo node;

    /** 系统基础信息 */
    private SysInfo sys;

    /** CPU 信息 */
    private CpuInfo cpu;

    /** 物理内存信息 */
    private MemoryInfo memory;

    /** 交换区信息 */
    private SwapInfo swap;

    /** 磁盘汇总信息 */
    private DiskInfo disk;

    /** 各磁盘分区明细 */
    private List<DiskPartition> disks;

    /** JVM 运行与内存/线程/GC 信息 */
    private JvmInfo jvm;

    /** 采样时间（HH:mm:ss） */
    private String time;

    /** 采样时间戳（毫秒） */
    private Long timestamp;

    @Data
    public static class NodeInfo implements Serializable {
        private static final long serialVersionUID = 1L;

        /** Nacos 注册服务名（如 eladmin-system） */
        private String serviceName;

        /** 服务中文显示名 */
        private String serviceLabel;

        /** 实例唯一标识（脱敏开启时为不可逆哈希标识，关闭时为 host:port） */
        private String instanceId;

        /** 前端展示用节点地址（脱敏模式下隐藏中间 IP 段） */
        private String displayAddr;

        /** 服务监听端口 */
        private Integer port;

        /** 是否为当前处理聚合请求的本地节点 */
        private Boolean current;
    }

    @Data
    public static class SysInfo implements Serializable {
        private static final long serialVersionUID = 1L;

        /** 操作系统名称及版本 */
        private String os;

        /** 系统架构 */
        private String arch;

        /** 服务器 IP */
        private String ip;

        /** 应用已运行时长 */
        private String day;

        /** 宿主机已运行时长 */
        private String osUptime;

        /** 应用启动时间 */
        private String startTime;
    }

    @Data
    public static class CpuInfo implements Serializable {
        private static final long serialVersionUID = 1L;

        /** 处理器型号 */
        private String name;

        /** 物理 CPU 数量描述 */
        @JsonProperty("package")
        private String physicalPackage;

        /** 物理核心描述 */
        private String core;

        /** 物理核心数 */
        private Integer coreNumber;

        /** 逻辑 CPU 描述 */
        private String logic;

        /** 逻辑核心数 */
        private Integer logicNumber;

        /** CPU 总使用率（%） */
        private Double used;

        /** 用户态占用（%） */
        private Double user;

        /** 系统内核态占用（%） */
        private Double sys;

        /** IO 等待占比（%） */
        private Double iowait;

        /** CPU 空闲率（%） */
        private Double idle;

        /** 1/5/15 分钟系统平均负载（不支持时元素为负数） */
        private double[] loadAverage;
    }

    @Data
    public static class MemoryInfo implements Serializable {
        private static final long serialVersionUID = 1L;

        /** 内存总量 */
        private String total;

        /** 已用内存 */
        private String used;

        /** 可用内存 */
        private String available;

        /** 内存总字节数 */
        private Long totalBytes;

        /** 已用字节数 */
        private Long usedBytes;

        /** 可用字节数 */
        private Long availableBytes;

        /** 内存使用率（%） */
        private Double usageRate;
    }

    @Data
    public static class SwapInfo implements Serializable {
        private static final long serialVersionUID = 1L;

        /** 交换区总量 */
        private String total;

        /** 交换区已用 */
        private String used;

        /** 交换区可用 */
        private String available;

        /** 交换区总字节数 */
        private Long totalBytes;

        /** 交换区已用字节数 */
        private Long usedBytes;

        /** 交换区可用字节数 */
        private Long availableBytes;

        /** 交换区使用率（%） */
        private Double usageRate;
    }

    @Data
    public static class DiskInfo implements Serializable {
        private static final long serialVersionUID = 1L;

        /** 磁盘总量 */
        private String total;

        /** 磁盘已用 */
        private String used;

        /** 磁盘可用 */
        private String available;

        /** 磁盘总字节数 */
        private Long totalBytes;

        /** 磁盘已用字节数 */
        private Long usedBytes;

        /** 磁盘可用字节数 */
        private Long availableBytes;

        /** 磁盘使用率（%） */
        private Double usageRate;
    }

    @Data
    public static class DiskPartition implements Serializable {
        private static final long serialVersionUID = 1L;

        /** 挂载路径 */
        private String mount;

        /** 文件系统类型 */
        private String type;

        /** 分区总量 */
        private String total;

        /** 分区已用 */
        private String used;

        /** 分区可用 */
        private String available;

        /** 分区总字节数 */
        private Long totalBytes;

        /** 分区已用字节数 */
        private Long usedBytes;

        /** 分区可用字节数 */
        private Long availableBytes;

        /** 分区使用率（%） */
        private Double usageRate;
    }

    @Data
    public static class JvmInfo implements Serializable {
        private static final long serialVersionUID = 1L;

        /** JVM 名称 */
        private String name;

        /** JDK 版本 */
        private String version;

        /** JDK 厂商 */
        private String vendor;

        /** JVM 启动时间 */
        private String startTime;

        /** JVM 运行时长 */
        private String uptime;

        /** 堆内存当前分配（committed） */
        private String heapTotal;

        /** 堆内存最大上限（-Xmx） */
        private String heapMax;

        /** 堆内存已用 */
        private String heapUsed;

        /** 堆内存剩余可用（相对上限） */
        private String heapFree;

        /** 堆内存使用率（%，相对最大上限） */
        private Double heapUsageRate;

        /** 非堆内存已用（含 Metaspace/CodeCache） */
        private String nonHeapUsed;

        /** 非堆内存已提交 */
        private String nonHeapCommitted;

        /** 非堆内存上限 */
        private String nonHeapMax;

        /** 当前活跃线程数 */
        private Integer threadCount;

        /** 守护线程数 */
        private Integer daemonThreadCount;

        /** 历史峰值线程数 */
        private Integer peakThreadCount;

        /** GC 总次数 */
        private Long gcCount;

        /** GC 累计耗时（毫秒） */
        private Long gcTimeMs;

        /** 各垃圾收集器明细 */
        private List<GcInfo> gcDetails;
    }

    @Data
    public static class GcInfo implements Serializable {
        private static final long serialVersionUID = 1L;

        /** 收集器名称 */
        private String name;

        /** 回收次数 */
        private Long count;

        /** 累计耗时（毫秒） */
        private Long timeMs;
    }
}
