-- 仅适用于已有 Quartz 库。先停调度节点，再在目标库执行，保留任务、触发器及历史状态。
-- 表名不区分大小写或未初始化 Quartz 时无需改名。已有同名目标表时 RENAME TABLE 整体失败，不覆盖数据。
SET @old_tables = (
    SELECT COUNT(*) FROM information_schema.tables
    WHERE table_schema = DATABASE() AND BINARY table_name IN ('qrtz_job_details', 'qrtz_triggers', 'qrtz_simple_triggers', 'qrtz_cron_triggers', 'qrtz_simprop_triggers', 'qrtz_blob_triggers', 'qrtz_calendars', 'qrtz_paused_trigger_grps', 'qrtz_fired_triggers', 'qrtz_scheduler_state', 'qrtz_locks')
);
SET @rename_sql = CASE
    WHEN @@lower_case_table_names <> 0 OR @old_tables = 0 THEN 'SELECT ''无需改名'' AS result'
    WHEN @old_tables = 11 THEN 'RENAME TABLE
  qrtz_job_details TO QRTZ_JOB_DETAILS,
  qrtz_triggers TO QRTZ_TRIGGERS,
  qrtz_simple_triggers TO QRTZ_SIMPLE_TRIGGERS,
  qrtz_cron_triggers TO QRTZ_CRON_TRIGGERS,
  qrtz_simprop_triggers TO QRTZ_SIMPROP_TRIGGERS,
  qrtz_blob_triggers TO QRTZ_BLOB_TRIGGERS,
  qrtz_calendars TO QRTZ_CALENDARS,
  qrtz_paused_trigger_grps TO QRTZ_PAUSED_TRIGGER_GRPS,
  qrtz_fired_triggers TO QRTZ_FIRED_TRIGGERS,
  qrtz_scheduler_state TO QRTZ_SCHEDULER_STATE,
  qrtz_locks TO QRTZ_LOCKS'
    ELSE 'SELECT ''旧表不完整，请核查后再启动集群'' AS result'
END;
PREPARE rename_quartz FROM @rename_sql;
EXECUTE rename_quartz;
DEALLOCATE PREPARE rename_quartz;
