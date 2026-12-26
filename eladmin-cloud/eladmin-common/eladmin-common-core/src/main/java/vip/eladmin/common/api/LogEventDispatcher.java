package vip.eladmin.common.api;

import vip.eladmin.common.model.LogRecordEvent;

/**
 * 操作日志跨服务分发 SPI：system 本地直接落库，其他服务由 eladmin-api-system 异步上报
 */
public interface LogEventDispatcher {

    /**
     * 分发单条操作日志事件
     *
     * @param event 操作日志载荷
     */
    void dispatch(LogRecordEvent event);
}
