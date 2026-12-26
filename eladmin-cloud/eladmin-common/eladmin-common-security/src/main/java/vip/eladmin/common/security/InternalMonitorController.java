package vip.eladmin.common.security;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vip.eladmin.common.annotation.InnerAuth;
import vip.eladmin.common.model.ServerMonitorVo;
import vip.eladmin.common.monitor.NodeMonitorCollector;

/**
 * 业务微服务内部节点监控采集端点（受 {@link InnerAuth} 与网关 /internal/ 拦截双重保护，供 eladmin-system 定点拉取）
 */
@InnerAuth
@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/monitor")
public class InternalMonitorController {

    private final NodeMonitorCollector nodeMonitorCollector;

    @GetMapping("/node")
    public ServerMonitorVo collectNodeSnapshot() {
        return nodeMonitorCollector.collect();
    }
}
