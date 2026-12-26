package vip.eladmin.system.listener;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vip.eladmin.common.api.LogEventDispatcher;
import vip.eladmin.common.model.LogRecordEvent;

/**
 * 系统服务本地操作日志分发器：直接委派给异步监听器落库，避免 HTTP 自环
 */
@Component
@RequiredArgsConstructor
public class LocalLogEventDispatcher implements LogEventDispatcher {

    private final LogRecordListener logRecordListener;

    @Override
    public void dispatch(LogRecordEvent event) {
        logRecordListener.onLogRecord(event);
    }
}
