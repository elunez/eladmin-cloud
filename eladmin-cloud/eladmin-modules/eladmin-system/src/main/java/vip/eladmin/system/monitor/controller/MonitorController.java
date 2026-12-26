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
package vip.eladmin.system.monitor.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vip.eladmin.common.annotation.Limit;
import vip.eladmin.common.enums.LimitType;
import vip.eladmin.common.model.ServerMonitorVo;
import vip.eladmin.system.monitor.model.resp.MonitorClusterVo;
import vip.eladmin.system.monitor.model.resp.RedisMonitorVo;
import vip.eladmin.system.monitor.service.RedisMonitorService;
import vip.eladmin.system.monitor.service.ServerMonitorService;

/**
 * 服务监控与缓存监控接口（支持 Nacos 多服务多实例定点采集与单机/主从/哨兵缓存监控）
 *
 * @author Zheng Jie
 * @date 2020-05-02
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "系统-服务监控管理")
@RequestMapping("/system/monitor")
public class MonitorController {

    private final ServerMonitorService serverMonitorService;
    private final RedisMonitorService redisMonitorService;

    @GetMapping
    @Operation(summary = "查询指定实例或本机的服务监控")
    @PreAuthorize("@el.check('monitor:list')")
    @Limit(key = "monitor", period = 60, count = 60, name = "查询服务监控", prefix = "limit", limitType = LimitType.IP)
    public ResponseEntity<ServerMonitorVo> queryMonitor(
            @RequestParam(value = "service", required = false) String service,
            @RequestParam(value = "instanceId", required = false) String instanceId) {
        return new ResponseEntity<>(serverMonitorService.getServers(service, instanceId), HttpStatus.OK);
    }

    @GetMapping("/instances")
    @Operation(summary = "查询全集群微服务实例列表与健康总览")
    @PreAuthorize("@el.check('monitor:list')")
    @Limit(key = "monitor_instances", period = 60, count = 60, name = "查询集群监控总览", prefix = "limit", limitType = LimitType.IP)
    public ResponseEntity<MonitorClusterVo> queryClusterOverview() {
        return new ResponseEntity<>(serverMonitorService.getClusterOverview(), HttpStatus.OK);
    }

    @GetMapping("/redis")
    @Operation(summary = "查询缓存监控（支持单机、主从与哨兵）")
    @PreAuthorize("@el.check('cache:list')")
    @Limit(key = "monitor_redis", period = 60, count = 60, name = "查询缓存监控", prefix = "limit", limitType = LimitType.IP)
    public ResponseEntity<RedisMonitorVo> queryRedisMonitor() {
        return new ResponseEntity<>(redisMonitorService.getRedisInfo(), HttpStatus.OK);
    }
}
