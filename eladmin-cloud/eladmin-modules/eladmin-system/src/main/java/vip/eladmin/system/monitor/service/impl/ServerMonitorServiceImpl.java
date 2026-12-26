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
import cn.hutool.crypto.digest.DigestUtil;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import vip.eladmin.common.config.InternalRestClientFactory;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.model.ServerMonitorVo;
import vip.eladmin.common.monitor.MonitorFormatUtils;
import vip.eladmin.common.monitor.NodeMonitorCollector;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.system.monitor.model.resp.MonitorClusterVo;
import vip.eladmin.system.monitor.service.ServerMonitorService;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 服务监控聚合实现：基于 Nacos DiscoveryClient 发现全集群服务与实例，按注册表白名单定点直连拉取节点指标（防 SSRF）。
 * 节点侧已具备 1.5s 防抖缓存，本类仅对集群扇出总览做 3s 聚合缓存，避免多层缓存叠加造成刷新滞后。
 *
 * @author Zheng Jie
 */
@Slf4j
@Service
public class ServerMonitorServiceImpl implements ServerMonitorService {

    /** 集群总览扇出采集缓存时长（毫秒） */
    private static final long OVERVIEW_CACHE_TTL_MS = 3000L;

    /** 跨实例直连超时配置（毫秒） */
    private static final int CONNECT_TIMEOUT_MS = 1500;
    private static final int READ_TIMEOUT_MS = 3000;

    /** 内置微服务展示排序与中文名称映射 */
    private static final List<String> BUILTIN_SERVICE_ORDER = Collections.unmodifiableList(Arrays.asList(
            "eladmin-gateway",
            "eladmin-auth",
            "eladmin-system",
            "eladmin-storage",
            "eladmin-quartz",
            "eladmin-gen"
    ));

    private static final Map<String, String> SERVICE_LABELS;

    static {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("eladmin-gateway", "统一网关服务");
        labels.put("eladmin-auth", "认证授权服务");
        labels.put("eladmin-system", "系统核心服务");
        labels.put("eladmin-storage", "对象存储服务");
        labels.put("eladmin-quartz", "定时任务服务");
        labels.put("eladmin-gen", "代码生成服务");
        SERVICE_LABELS = Collections.unmodifiableMap(labels);
    }

    private final NodeMonitorCollector nodeMonitorCollector;
    private final ObjectProvider<DiscoveryClient> discoveryClientProvider;
    private final RestClient directMonitorRestClient;
    private final ExecutorService monitorExecutor;
    private final Set<String> localHostSet;

    /** 是否对 IP 与非根挂载路径做脱敏（公网演示环境建议开启） */
    @Value("${monitor.mask-sensitive:true}")
    private boolean maskSensitive;

    private final Object overviewLock = new Object();
    private volatile MonitorClusterVo cachedOverview;
    private volatile long lastOverviewTimeMs = 0L;

    public ServerMonitorServiceImpl(NodeMonitorCollector nodeMonitorCollector,
                                    ObjectProvider<DiscoveryClient> discoveryClientProvider,
                                    InternalRestClientFactory internalRestClientFactory) {
        this.nodeMonitorCollector = nodeMonitorCollector;
        this.discoveryClientProvider = discoveryClientProvider;
        this.localHostSet = resolveLocalHostSet();
        this.directMonitorRestClient = internalRestClientFactory.create(
                null, null, CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS);

        AtomicInteger threadIndex = new AtomicInteger(1);
        this.monitorExecutor = Executors.newFixedThreadPool(8, runnable -> {
            Thread thread = new Thread(runnable, "eladmin-monitor-" + threadIndex.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        });
    }

    @PreDestroy
    public void destroy() {
        monitorExecutor.shutdownNow();
    }

    @Override
    public ServerMonitorVo getServers(String service, String instanceId) {
        if (StringUtils.isBlank(service) && StringUtils.isBlank(instanceId)) {
            return buildLocalSnapshot();
        }
        String targetService = StringUtils.isNotBlank(service) ? service.trim() : nodeMonitorCollector.getServiceName();
        ServiceInstance matched = findRegisteredInstance(targetService, instanceId);
        if (matched == null) {
            if (isSelfById(targetService, instanceId)) {
                return buildLocalSnapshot();
            }
            throw new BadRequestException("目标服务实例不在线或已下线，请刷新实例列表");
        }
        if (isSelfInstance(matched)) {
            return attachNodeMeta(nodeMonitorCollector.collect(), matched, true);
        }
        return fetchRemoteNodeSnapshot(matched);
    }

    @Override
    public MonitorClusterVo getClusterOverview() {
        long now = System.currentTimeMillis();
        if (cachedOverview != null && (now - lastOverviewTimeMs) < OVERVIEW_CACHE_TTL_MS) {
            return cachedOverview;
        }
        synchronized (overviewLock) {
            now = System.currentTimeMillis();
            if (cachedOverview != null && (now - lastOverviewTimeMs) < OVERVIEW_CACHE_TTL_MS) {
                return cachedOverview;
            }
            MonitorClusterVo overview = collectClusterOverview();
            cachedOverview = overview;
            lastOverviewTimeMs = System.currentTimeMillis();
            return overview;
        }
    }

    private MonitorClusterVo collectClusterOverview() {
        List<String> serviceNames = discoverOrderedServices();
        Map<String, List<ServiceInstance>> serviceInstanceMap = new LinkedHashMap<>();
        DiscoveryClient discoveryClient = discoveryClientProvider.getIfAvailable();

        if (discoveryClient != null) {
            for (String serviceName : serviceNames) {
                try {
                    List<ServiceInstance> instances = discoveryClient.getInstances(serviceName);
                    if (instances != null && !instances.isEmpty()) {
                        List<ServiceInstance> sorted = new ArrayList<>(instances);
                        sorted.sort(Comparator.comparing(ServiceInstance::getHost, Comparator.nullsLast(String::compareTo))
                                .thenComparingInt(ServiceInstance::getPort));
                        serviceInstanceMap.put(serviceName, sorted);
                    }
                } catch (Exception e) {
                    log.warn("从注册中心查询服务 [{}] 实例列表失败: {}", serviceName, e.getMessage());
                }
            }
        }

        List<MonitorClusterVo.ServiceGroup> groups = new ArrayList<>();
        List<MonitorClusterVo.InstanceSummary> allSummaries = new ArrayList<>();

        if (serviceInstanceMap.isEmpty()) {
            ServerMonitorVo local = buildLocalSnapshot();
            MonitorClusterVo.InstanceSummary localSummary = toInstanceSummary(
                    local.getNode().getServiceName(),
                    local.getNode().getInstanceId(),
                    local.getNode().getDisplayAddr(),
                    local.getNode().getPort(),
                    true,
                    local,
                    null
            );
            allSummaries.add(localSummary);
            groups.add(buildServiceGroup(localSummary.getServiceName(), Collections.singletonList(localSummary)));
        } else {
            Map<String, List<CompletableFuture<MonitorClusterVo.InstanceSummary>>> futureGroups = new LinkedHashMap<>();
            for (Map.Entry<String, List<ServiceInstance>> entry : serviceInstanceMap.entrySet()) {
                String serviceName = entry.getKey();
                List<CompletableFuture<MonitorClusterVo.InstanceSummary>> futures = new ArrayList<>();
                for (ServiceInstance instance : entry.getValue()) {
                    futures.add(CompletableFuture.supplyAsync(() -> probeInstanceSummary(serviceName, instance), monitorExecutor));
                }
                futureGroups.put(serviceName, futures);
            }

            long waitTimeoutMs = CONNECT_TIMEOUT_MS + READ_TIMEOUT_MS + 500L;
            for (Map.Entry<String, List<CompletableFuture<MonitorClusterVo.InstanceSummary>>> entry : futureGroups.entrySet()) {
                String serviceName = entry.getKey();
                List<ServiceInstance> rawInstances = serviceInstanceMap.get(serviceName);
                List<CompletableFuture<MonitorClusterVo.InstanceSummary>> futures = entry.getValue();
                List<MonitorClusterVo.InstanceSummary> groupSummaries = new ArrayList<>(futures.size());
                for (int i = 0; i < futures.size(); i++) {
                    ServiceInstance rawInstance = rawInstances.get(i);
                    MonitorClusterVo.InstanceSummary summary;
                    try {
                        summary = futures.get(i).get(waitTimeoutMs, TimeUnit.MILLISECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        summary = failedSummary(serviceName, rawInstance, "采集被中断");
                    } catch (Exception e) {
                        summary = failedSummary(serviceName, rawInstance, "采集超时");
                    }
                    groupSummaries.add(summary);
                    allSummaries.add(summary);
                }
                groups.add(buildServiceGroup(serviceName, groupSummaries));
            }
        }

        int reachableCount = 0;
        for (MonitorClusterVo.InstanceSummary item : allSummaries) {
            if (Boolean.TRUE.equals(item.getReachable())) {
                reachableCount++;
            }
        }

        Date now = new Date();
        MonitorClusterVo vo = new MonitorClusterVo();
        vo.setTotalServices(groups.size());
        vo.setTotalInstances(allSummaries.size());
        vo.setReachableInstances(reachableCount);
        vo.setServices(groups);
        vo.setInstances(allSummaries);
        vo.setTime(DateUtil.format(now, "HH:mm:ss"));
        vo.setTimestamp(now.getTime());
        return vo;
    }

    private MonitorClusterVo.InstanceSummary failedSummary(String serviceName, ServiceInstance instance, String error) {
        String id = buildInstanceId(serviceName, instance.getHost(), instance.getPort());
        String addr = formatDisplayAddr(instance.getHost(), instance.getPort());
        return toInstanceSummary(serviceName, id, addr, instance.getPort(), isSelfInstance(instance), null, error);
    }

    private MonitorClusterVo.InstanceSummary probeInstanceSummary(String serviceName, ServiceInstance instance) {
        String id = buildInstanceId(serviceName, instance.getHost(), instance.getPort());
        String displayAddr = formatDisplayAddr(instance.getHost(), instance.getPort());
        boolean self = isSelfInstance(instance);
        try {
            ServerMonitorVo snapshot = self
                    ? attachNodeMeta(nodeMonitorCollector.collect(), instance, true)
                    : fetchRemoteNodeSnapshot(instance);
            return toInstanceSummary(serviceName, id, displayAddr, instance.getPort(), self, snapshot, null);
        } catch (Exception e) {
            log.warn("探测服务实例 [{} @ {}:{}] 监控指标失败: {}",
                    serviceName, instance.getHost(), instance.getPort(), e.getMessage());
            return toInstanceSummary(serviceName, id, displayAddr, instance.getPort(), self, null, "节点暂不可达");
        }
    }

    private ServerMonitorVo fetchRemoteNodeSnapshot(ServiceInstance instance) {
        URI baseUri = instance.getUri();
        if (baseUri == null) {
            throw new BadRequestException("目标服务实例地址无效");
        }
        String targetUrl = baseUri.toString();
        while (targetUrl.endsWith("/")) {
            targetUrl = targetUrl.substring(0, targetUrl.length() - 1);
        }
        targetUrl = targetUrl + "/internal/monitor/node";

        ServerMonitorVo remote;
        try {
            remote = directMonitorRestClient.get()
                    .uri(targetUrl)
                    .retrieve()
                    .body(ServerMonitorVo.class);
        } catch (Exception e) {
            log.warn("直连采集节点监控失败 [{}]: {}", targetUrl, e.getMessage());
            throw new BadRequestException("目标实例暂不可达，请确认该节点已更新并正常运行");
        }
        if (remote == null || remote.getSys() == null) {
            throw new BadRequestException("目标实例未返回有效监控数据");
        }
        return attachNodeMeta(remote, instance, false);
    }

    private ServerMonitorVo buildLocalSnapshot() {
        String serviceName = nodeMonitorCollector.getServiceName();
        String localIp = StringUtils.getLocalIp();
        int port = nodeMonitorCollector.getServerPort();
        ServerMonitorVo.NodeInfo node = new ServerMonitorVo.NodeInfo();
        node.setServiceName(serviceName);
        node.setServiceLabel(resolveServiceLabel(serviceName));
        node.setInstanceId(buildInstanceId(serviceName, localIp, port));
        node.setDisplayAddr(formatDisplayAddr(localIp, port));
        node.setPort(port);
        node.setCurrent(true);
        return shallowCopyWithNode(nodeMonitorCollector.collect(), node);
    }

    private ServerMonitorVo attachNodeMeta(ServerMonitorVo source, ServiceInstance instance, boolean current) {
        String serviceName = instance.getServiceId();
        ServerMonitorVo.NodeInfo node = new ServerMonitorVo.NodeInfo();
        node.setServiceName(serviceName);
        node.setServiceLabel(resolveServiceLabel(serviceName));
        node.setInstanceId(buildInstanceId(serviceName, instance.getHost(), instance.getPort()));
        node.setDisplayAddr(formatDisplayAddr(instance.getHost(), instance.getPort()));
        node.setPort(instance.getPort());
        node.setCurrent(current);
        return shallowCopyWithNode(source, node);
    }

    private ServerMonitorVo shallowCopyWithNode(ServerMonitorVo source, ServerMonitorVo.NodeInfo node) {
        ServerMonitorVo copy = new ServerMonitorVo();
        copy.setNode(node);
        copy.setSys(source.getSys());
        copy.setCpu(source.getCpu());
        copy.setMemory(source.getMemory());
        copy.setSwap(source.getSwap());
        copy.setDisk(source.getDisk());
        copy.setDisks(source.getDisks());
        copy.setJvm(source.getJvm());
        copy.setTime(source.getTime());
        copy.setTimestamp(source.getTimestamp());
        return copy;
    }

    private MonitorClusterVo.ServiceGroup buildServiceGroup(String serviceName,
                                                            List<MonitorClusterVo.InstanceSummary> instances) {
        int reachable = 0;
        for (MonitorClusterVo.InstanceSummary item : instances) {
            if (Boolean.TRUE.equals(item.getReachable())) {
                reachable++;
            }
        }
        MonitorClusterVo.ServiceGroup group = new MonitorClusterVo.ServiceGroup();
        group.setServiceName(serviceName);
        group.setServiceLabel(resolveServiceLabel(serviceName));
        group.setInstanceCount(instances.size());
        group.setReachableCount(reachable);
        group.setInstances(instances);
        return group;
    }

    private MonitorClusterVo.InstanceSummary toInstanceSummary(String serviceName,
                                                               String instanceId,
                                                               String displayAddr,
                                                               Integer port,
                                                               boolean current,
                                                               ServerMonitorVo snapshot,
                                                               String error) {
        MonitorClusterVo.InstanceSummary summary = new MonitorClusterVo.InstanceSummary();
        summary.setServiceName(serviceName);
        summary.setServiceLabel(resolveServiceLabel(serviceName));
        summary.setInstanceId(instanceId);
        summary.setDisplayAddr(displayAddr);
        summary.setPort(port);
        summary.setCurrent(current);
        if (snapshot != null) {
            summary.setReachable(true);
            summary.setOs(snapshot.getSys() != null ? snapshot.getSys().getOs() : null);
            summary.setCpuUsage(snapshot.getCpu() != null ? snapshot.getCpu().getUsed() : null);
            summary.setMemoryUsage(snapshot.getMemory() != null ? snapshot.getMemory().getUsageRate() : null);
            if (snapshot.getJvm() != null) {
                summary.setJvmHeapUsage(snapshot.getJvm().getHeapUsageRate());
                summary.setJvmHeapUsed(snapshot.getJvm().getHeapUsed());
                summary.setJvmHeapMax(snapshot.getJvm().getHeapMax());
                summary.setThreadCount(snapshot.getJvm().getThreadCount());
                summary.setUptime(snapshot.getJvm().getUptime());
            } else if (snapshot.getSys() != null) {
                summary.setUptime(snapshot.getSys().getDay());
            }
            summary.setTime(snapshot.getTime());
        } else {
            summary.setReachable(false);
            summary.setError(error);
        }
        return summary;
    }

    private List<String> discoverOrderedServices() {
        DiscoveryClient discoveryClient = discoveryClientProvider.getIfAvailable();
        if (discoveryClient == null) {
            return Collections.emptyList();
        }
        List<String> services;
        try {
            services = discoveryClient.getServices();
        } catch (Exception e) {
            log.warn("从注册中心获取服务列表失败: {}", e.getMessage());
            return Collections.emptyList();
        }
        if (services == null || services.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> ordered = new ArrayList<>(services);
        ordered.sort((a, b) -> {
            int idxA = BUILTIN_SERVICE_ORDER.indexOf(a);
            int idxB = BUILTIN_SERVICE_ORDER.indexOf(b);
            if (idxA >= 0 && idxB >= 0) {
                return Integer.compare(idxA, idxB);
            }
            if (idxA >= 0) {
                return -1;
            }
            if (idxB >= 0) {
                return 1;
            }
            return a.compareTo(b);
        });
        return ordered;
    }

    private ServiceInstance findRegisteredInstance(String serviceName, String instanceId) {
        DiscoveryClient discoveryClient = discoveryClientProvider.getIfAvailable();
        if (discoveryClient == null || StringUtils.isBlank(serviceName)) {
            return null;
        }
        List<ServiceInstance> instances;
        try {
            instances = discoveryClient.getInstances(serviceName);
        } catch (Exception e) {
            log.warn("从注册中心查询服务 [{}] 实例失败: {}", serviceName, e.getMessage());
            return null;
        }
        if (instances == null || instances.isEmpty()) {
            return null;
        }
        if (StringUtils.isBlank(instanceId)) {
            for (ServiceInstance instance : instances) {
                if (isSelfInstance(instance)) {
                    return instance;
                }
            }
            return instances.get(0);
        }
        String expected = instanceId.trim();
        for (ServiceInstance instance : instances) {
            String candidate = buildInstanceId(serviceName, instance.getHost(), instance.getPort());
            if (expected.equals(candidate)) {
                return instance;
            }
        }
        return null;
    }

    private boolean isSelfInstance(ServiceInstance instance) {
        if (instance == null) {
            return false;
        }
        if (!nodeMonitorCollector.getServiceName().equalsIgnoreCase(instance.getServiceId())) {
            return false;
        }
        if (nodeMonitorCollector.getServerPort() != instance.getPort()) {
            return false;
        }
        String host = instance.getHost();
        return host != null && localHostSet.contains(host.trim().toLowerCase(Locale.ROOT));
    }

    private boolean isSelfById(String serviceName, String instanceId) {
        if (!nodeMonitorCollector.getServiceName().equalsIgnoreCase(serviceName)) {
            return false;
        }
        if (StringUtils.isBlank(instanceId)) {
            return true;
        }
        String localId = buildInstanceId(serviceName, StringUtils.getLocalIp(), nodeMonitorCollector.getServerPort());
        return localId.equals(instanceId.trim());
    }

    private String buildInstanceId(String serviceName, String host, int port) {
        String normalizedHost = host == null ? "" : host.trim();
        if (maskSensitive) {
            return DigestUtil.sha256Hex(serviceName + "|" + normalizedHost + ":" + port).substring(0, 12);
        }
        return normalizedHost + ":" + port;
    }

    private String formatDisplayAddr(String host, int port) {
        String normalizedHost = host == null ? "-" : host.trim();
        return (maskSensitive ? MonitorFormatUtils.maskIp(normalizedHost) : normalizedHost) + ":" + port;
    }

    private String resolveServiceLabel(String serviceName) {
        if (StringUtils.isBlank(serviceName)) {
            return "未知服务";
        }
        return SERVICE_LABELS.getOrDefault(serviceName, serviceName);
    }

    private Set<String> resolveLocalHostSet() {
        Set<String> hosts = new HashSet<>();
        hosts.add("127.0.0.1");
        hosts.add("localhost");
        String detected = StringUtils.getLocalIp();
        if (StringUtils.isNotBlank(detected)) {
            hosts.add(detected.trim().toLowerCase(Locale.ROOT));
        }
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface nic = interfaces.nextElement();
                Enumeration<InetAddress> addresses = nic.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress addr = addresses.nextElement();
                    if (addr.getHostAddress() != null) {
                        hosts.add(addr.getHostAddress().trim().toLowerCase(Locale.ROOT));
                    }
                }
            }
        } catch (Exception ignored) {
            // 忽略网卡枚举异常
        }
        return hosts;
    }
}
