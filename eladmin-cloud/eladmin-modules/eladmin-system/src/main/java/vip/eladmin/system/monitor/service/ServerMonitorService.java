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
package vip.eladmin.system.monitor.service;

import vip.eladmin.common.model.ServerMonitorVo;
import vip.eladmin.system.monitor.model.resp.MonitorClusterVo;

/**
 * 服务监控聚合服务接口（基于 Nacos 发现全集群微服务实例并定点采集）
 *
 * @author Zheng Jie
 */
public interface ServerMonitorService {

    /**
     * 查询指定微服务实例的宿主机与 JVM 运行指标；未传参数时返回当前本地节点
     *
     * @param service    Nacos 注册服务名（可选）
     * @param instanceId 实例唯一标识（可选，脱敏模式下为不可逆哈希）
     * @return ServerMonitorVo
     */
    ServerMonitorVo getServers(String service, String instanceId);

    /**
     * 查询 Nacos 全集群微服务实例列表与核心健康指标总览
     *
     * @return MonitorClusterVo
     */
    MonitorClusterVo getClusterOverview();
}
