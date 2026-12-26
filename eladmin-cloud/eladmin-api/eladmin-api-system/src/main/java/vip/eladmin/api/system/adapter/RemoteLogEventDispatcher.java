package vip.eladmin.api.system.adapter;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import vip.eladmin.api.system.client.SystemInternalClient;
import vip.eladmin.common.api.LogEventDispatcher;
import vip.eladmin.common.model.LogRecordEvent;

/**
 * 远程操作日志异步上报适配器（不阻塞业务主流程）
 */
@Slf4j
@RequiredArgsConstructor
public class RemoteLogEventDispatcher implements LogEventDispatcher {

    private final SystemInternalClient systemInternalClient;

    @Async
    @Override
    public void dispatch(LogRecordEvent event) {
        if (event == null) {
            return;
        }
        try {
            systemInternalClient.saveOperationLog(event);
        } catch (Exception e) {
            log.warn("异步上报操作日志到 eladmin-system 失败: {}", e.getMessage());
        }
    }
}
