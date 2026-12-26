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
package vip.eladmin.system.monitor.model.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import java.io.Serializable;
import java.util.List;

/**
 * 微服务集群监控总览视图对象（基于 Nacos 注册中心按服务与实例维度聚合）
 *
 * @author Zheng Jie
 */
@Data
@Schema(description = "集群服务监控总览")
public class MonitorClusterVo implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "已发现微服务总数")
    private Integer totalServices;

    @Schema(description = "已发现实例总数")
    private Integer totalInstances;

    @Schema(description = "采集可达的实例数")
    private Integer reachableInstances;

    @Schema(description = "按服务分组的实例列表")
    private List<ServiceGroup> services;

    @Schema(description = "全集群平铺实例健康汇总表")
    private List<InstanceSummary> instances;

    @Schema(description = "采集时间（HH:mm:ss）")
    private String time;

    @Schema(description = "采集时间戳（毫秒）")
    private Long timestamp;

    @Data
    public static class ServiceGroup implements Serializable {
        private static final long serialVersionUID = 1L;

        @Schema(description = "Nacos 注册服务名")
        private String serviceName;

        @Schema(description = "服务中文显示名")
        private String serviceLabel;

        @Schema(description = "实例总数")
        private Integer instanceCount;

        @Schema(description = "可达实例数")
        private Integer reachableCount;

        @Schema(description = "该服务下所有实例摘要")
        private List<InstanceSummary> instances;
    }

    @Data
    public static class InstanceSummary implements Serializable {
        private static final long serialVersionUID = 1L;

        @Schema(description = "Nacos 注册服务名")
        private String serviceName;

        @Schema(description = "服务中文显示名")
        private String serviceLabel;

        @Schema(description = "实例唯一标识（脱敏模式下为不可逆哈希标识）")
        private String instanceId;

        @Schema(description = "前端展示用节点地址")
        private String displayAddr;

        @Schema(description = "服务监听端口")
        private Integer port;

        @Schema(description = "是否为当前处理聚合请求的本地节点")
        private Boolean current;

        @Schema(description = "内部监控端点是否可达")
        private Boolean reachable;

        @Schema(description = "不可达原因简述")
        private String error;

        @Schema(description = "宿主机操作系统")
        private String os;

        @Schema(description = "宿主机 CPU 使用率（%）")
        private Double cpuUsage;

        @Schema(description = "宿主机物理内存使用率（%）")
        private Double memoryUsage;

        @Schema(description = "进程 JVM 堆内存使用率（%）")
        private Double jvmHeapUsage;

        @Schema(description = "进程 JVM 堆已用")
        private String jvmHeapUsed;

        @Schema(description = "进程 JVM 堆上限")
        private String jvmHeapMax;

        @Schema(description = "进程活跃线程数")
        private Integer threadCount;

        @Schema(description = "进程运行时长")
        private String uptime;

        @Schema(description = "节点采样时间")
        private String time;
    }
}
