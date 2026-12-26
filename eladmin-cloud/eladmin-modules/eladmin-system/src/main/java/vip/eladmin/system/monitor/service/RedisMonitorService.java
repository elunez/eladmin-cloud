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

import vip.eladmin.system.monitor.model.resp.RedisMonitorVo;

/**
 * Redis 缓存监控服务接口（支持单机、主从与哨兵模式）
 *
 * @author Zheng Jie
 */
public interface RedisMonitorService {

    /**
     * 查询 Redis 缓存监控指标（含内存、吞吐、命中率、高频命令、Keyspace 与从节点复制状态）
     *
     * @return RedisMonitorVo
     */
    RedisMonitorVo getRedisInfo();
}
