package cn.gson.oasys.ai.config;

import javax.annotation.PostConstruct;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Applies additive schema changes that CREATE TABLE IF NOT EXISTS cannot cover
 * for databases created by earlier versions.
 */
@Component
public class SchemaMigration {

    private static final Logger logger = LoggerFactory.getLogger(SchemaMigration.class);

    @Autowired
    private JdbcTemplate jdbc;

    @PostConstruct
    public void migrate() {
        addColumnIfMissing("ai_llm_usage", "provider", "VARCHAR(60) DEFAULT NULL");
        addColumnIfMissing("ai_llm_usage", "cost", "DECIMAL(12,6) DEFAULT 0");
        addColumnIfMissing("ai_knowledge_doc", "role_id", "BIGINT DEFAULT NULL");
        addColumnIfMissing("ai_process_template", "workflow_json", "MEDIUMTEXT");
        addColumnIfMissing("ai_process_template", "field_permissions_json", "MEDIUMTEXT");
        addColumnIfMissing("ai_workflow_instance", "template_version", "INT DEFAULT NULL");
        addColumnIfMissing("ai_workflow_instance", "parent_instance_id", "BIGINT DEFAULT NULL");
        addColumnIfMissing("ai_workflow_instance", "parent_node_id", "VARCHAR(60) DEFAULT NULL");
        addColumnIfMissing("ai_workflow_task", "reviewed_id", "BIGINT DEFAULT NULL");
        addColumnIfMissing("ai_workflow_task", "due_at", "DATETIME DEFAULT NULL");
        addColumnIfMissing("ai_workflow_task", "sla_level", "INT NOT NULL DEFAULT 0");
        makeColumnNullable("ai_workflow_task", "assignee_id", "BIGINT NULL");
        createMessageStateTable();
        createApiTokenTable();
        createOperationLogTable();
        createUserMemoryTable();
        createAnnouncementTable();
        createWeeklyReportTable();
        createTaskCollabTables();
        createAttendanceFixTable();
        createProcessCommentTable();
        widenNoticeContent();
        ensureIndexes();
    }

    private void ensureIndexes() {
        ensureIndex("aoa_notice_user_relation", "idx_notice_rel_user_notice", "relatin_user_id, relatin_notice_id");
        ensureIndex("aoa_notice_user_relation", "idx_notice_rel_user_read", "relatin_user_id, is_read");
        ensureIndex("aoa_notice_list", "idx_notice_time", "notice_time");
        ensureIndex("aoa_reviewed", "idx_reviewed_user_status", "user_id, status_id, del");
        ensureIndex("aoa_reviewed", "idx_reviewed_pro_user", "pro_id, user_id");
        ensureIndex("aoa_process_list", "idx_process_user_status", "process_user_id, status_id");
        ensureIndex("aoa_task_list", "idx_task_list_push_status", "task_push_user_id, status_id");
        ensureIndex("aoa_task_user", "idx_task_user_user_status", "task_recive_user_id, status_id");
        ensureIndex("aoa_schedule_list", "idx_schedule_user_time", "user_id, start_time");
        ensureIndex("aoa_schedule_user", "idx_schedule_user_rcid", "user_id, rcid");
        ensureIndex("aoa_user_login_record", "idx_login_record_user_time", "user_id, login_time");
        ensureIndex("aoa_mail_reciver", "idx_mail_reciver_user_del", "mail_reciver_id, is_del");
        ensureIndex("ai_tool_audit", "idx_ai_tool_audit_created", "created_at");
        ensureIndex("ai_message", "idx_ai_message_conv_id", "conversation_id, id");
        ensureIndex("ai_workflow_instance", "idx_ai_wf_instance_process_status", "process_id, status");
    }

    private void ensureIndex(String table, String indexName, String columns) {
        try {
            Integer exists = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = ? AND index_name = ?",
                    Integer.class, table, indexName);
            if (exists != null && exists > 0) {
                return;
            }
            Integer tableExists = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = ?",
                    Integer.class, table);
            if (tableExists == null || tableExists == 0) {
                return;
            }
            jdbc.execute("CREATE INDEX " + indexName + " ON " + table + " (" + columns + ")");
            logger.info("Schema migration: created index {} on {} ({})", indexName, table, columns);
        } catch (Exception e) {
            logger.warn("Schema migration failed to create index {} on {}: {}", indexName, table, e.getMessage());
        }
    }

    private void createMessageStateTable() {
        try {
            jdbc.execute("CREATE TABLE IF NOT EXISTS ai_message_state ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT, "
                    + "user_id BIGINT NOT NULL, "
                    + "notice_id BIGINT NOT NULL, "
                    + "starred TINYINT NOT NULL DEFAULT 0, "
                    + "archived TINYINT NOT NULL DEFAULT 0, "
                    + "deleted TINYINT NOT NULL DEFAULT 0, "
                    + "updated_at DATETIME NOT NULL, "
                    + "PRIMARY KEY (id), "
                    + "UNIQUE KEY uk_ai_message_state (user_id, notice_id)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        } catch (Exception e) {
            logger.warn("Schema migration failed to create ai_message_state: {}", e.getMessage());
        }
    }

    private void createApiTokenTable() {
        try {
            jdbc.execute("CREATE TABLE IF NOT EXISTS ai_api_token ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT, "
                    + "user_id BIGINT NOT NULL, "
                    + "name VARCHAR(80) NOT NULL, "
                    + "token_prefix VARCHAR(24) NOT NULL, "
                    + "token_hash VARCHAR(128) NOT NULL, "
                    + "scopes VARCHAR(120) NOT NULL DEFAULT 'read', "
                    + "expires_at DATETIME NULL, "
                    + "last_used_at DATETIME NULL, "
                    + "revoked_at DATETIME NULL, "
                    + "created_at DATETIME NOT NULL, "
                    + "PRIMARY KEY (id), "
                    + "UNIQUE KEY uk_ai_api_token_hash (token_hash), "
                    + "KEY idx_ai_api_token_user (user_id)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        } catch (Exception e) {
            logger.warn("Schema migration failed to create ai_api_token: {}", e.getMessage());
        }
    }

    private void createOperationLogTable() {
        try {
            jdbc.execute("CREATE TABLE IF NOT EXISTS ai_operation_log ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT, "
                    + "user_id BIGINT NULL, "
                    + "user_name VARCHAR(80) NULL, "
                    + "module VARCHAR(40) NOT NULL, "
                    + "action VARCHAR(40) NOT NULL, "
                    + "target VARCHAR(200) NULL, "
                    + "detail VARCHAR(500) NULL, "
                    + "ip VARCHAR(64) NULL, "
                    + "created_at DATETIME NOT NULL, "
                    + "PRIMARY KEY (id), "
                    + "KEY idx_ai_operation_log_time (created_at), "
                    + "KEY idx_ai_operation_log_module (module)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        } catch (Exception e) {
            logger.warn("Schema migration failed to create ai_operation_log: {}", e.getMessage());
        }
    }

    private void createUserMemoryTable() {
        try {
            jdbc.execute("CREATE TABLE IF NOT EXISTS ai_user_memory ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT, "
                    + "user_id BIGINT NOT NULL, "
                    + "content VARCHAR(500) NOT NULL, "
                    + "source VARCHAR(20) NOT NULL DEFAULT 'manual', "
                    + "created_at DATETIME NOT NULL, "
                    + "updated_at DATETIME NOT NULL, "
                    + "PRIMARY KEY (id), "
                    + "KEY idx_ai_user_memory_user (user_id), "
                    + "KEY idx_ai_user_memory_updated (user_id, updated_at)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        } catch (Exception e) {
            logger.warn("Schema migration failed to create ai_user_memory: {}", e.getMessage());
        }
    }

    private void createAnnouncementTable() {
        try {
            jdbc.execute("CREATE TABLE IF NOT EXISTS ai_announcement ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT, "
                    + "notice_id BIGINT NOT NULL, "
                    + "publisher_id BIGINT NOT NULL, "
                    + "target_type VARCHAR(20) NOT NULL DEFAULT 'all', "
                    + "target_desc VARCHAR(255) NOT NULL DEFAULT '', "
                    + "priority VARCHAR(20) NOT NULL DEFAULT 'normal', "
                    + "created_at DATETIME NOT NULL, "
                    + "PRIMARY KEY (id), "
                    + "KEY idx_ai_announcement_notice (notice_id), "
                    + "KEY idx_ai_announcement_publisher (publisher_id)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        } catch (Exception e) {
            logger.warn("Schema migration failed to create ai_announcement: {}", e.getMessage());
        }
    }

    private void createWeeklyReportTable() {
        try {
            jdbc.execute("CREATE TABLE IF NOT EXISTS ai_weekly_report ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT, "
                    + "user_id BIGINT NOT NULL, "
                    + "week_start DATE NOT NULL, "
                    + "week_end DATE NOT NULL, "
                    + "title VARCHAR(200) NOT NULL DEFAULT '', "
                    + "summary VARCHAR(500) NOT NULL DEFAULT '', "
                    + "content MEDIUMTEXT, "
                    + "stats_json TEXT, "
                    + "generated_by VARCHAR(20) NOT NULL DEFAULT 'rule', "
                    + "created_at DATETIME NOT NULL, "
                    + "PRIMARY KEY (id), "
                    + "KEY idx_ai_weekly_report_user_week (user_id, week_start)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        } catch (Exception e) {
            logger.warn("Schema migration failed to create ai_weekly_report: {}", e.getMessage());
        }
    }

    private void createTaskCollabTables() {
        try {
            jdbc.execute("CREATE TABLE IF NOT EXISTS ai_task_subtask ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT, "
                    + "task_id BIGINT NOT NULL, "
                    + "title VARCHAR(200) NOT NULL, "
                    + "done TINYINT NOT NULL DEFAULT 0, "
                    + "sort_order INT NOT NULL DEFAULT 0, "
                    + "created_by BIGINT DEFAULT NULL, "
                    + "created_at DATETIME NOT NULL, "
                    + "done_at DATETIME DEFAULT NULL, "
                    + "PRIMARY KEY (id), "
                    + "KEY idx_ai_task_subtask_task (task_id)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
            jdbc.execute("CREATE TABLE IF NOT EXISTS ai_task_comment ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT, "
                    + "task_id BIGINT NOT NULL, "
                    + "user_id BIGINT NOT NULL, "
                    + "content VARCHAR(1000) NOT NULL, "
                    + "created_at DATETIME NOT NULL, "
                    + "PRIMARY KEY (id), "
                    + "KEY idx_ai_task_comment_task (task_id)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        } catch (Exception e) {
            logger.warn("Schema migration failed to create task collaboration tables: {}", e.getMessage());
        }
    }

    private void createAttendanceFixTable() {
        try {
            jdbc.execute("CREATE TABLE IF NOT EXISTS ai_attendance_fix ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT, "
                    + "user_id BIGINT NOT NULL, "
                    + "fix_date DATE NOT NULL, "
                    + "fix_time VARCHAR(5) NOT NULL, "
                    + "fix_type VARCHAR(10) NOT NULL DEFAULT '上班', "
                    + "reason VARCHAR(500) NOT NULL, "
                    + "status VARCHAR(20) NOT NULL DEFAULT 'pending', "
                    + "approver_id BIGINT DEFAULT NULL, "
                    + "approver_name VARCHAR(60) DEFAULT NULL, "
                    + "approve_comment VARCHAR(255) DEFAULT NULL, "
                    + "approved_at DATETIME DEFAULT NULL, "
                    + "created_at DATETIME NOT NULL, "
                    + "PRIMARY KEY (id), "
                    + "KEY idx_ai_attendance_fix_user (user_id, fix_date), "
                    + "KEY idx_ai_attendance_fix_status (status)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        } catch (Exception e) {
            logger.warn("Schema migration failed to create ai_attendance_fix: {}", e.getMessage());
        }
    }

    private void createProcessCommentTable() {
        try {
            jdbc.execute("CREATE TABLE IF NOT EXISTS ai_process_comment ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT, "
                    + "process_id BIGINT NOT NULL, "
                    + "user_id BIGINT NOT NULL, "
                    + "content VARCHAR(1000) NOT NULL, "
                    + "created_at DATETIME NOT NULL, "
                    + "PRIMARY KEY (id), "
                    + "KEY idx_ai_process_comment_process (process_id)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        } catch (Exception e) {
            logger.warn("Schema migration failed to create ai_process_comment: {}", e.getMessage());
        }
    }

    private void widenNoticeContent() {
        try {
            String type = jdbc.queryForObject(
                    "SELECT DATA_TYPE FROM information_schema.columns WHERE table_schema = DATABASE() "
                            + "AND table_name = 'aoa_notice_list' AND column_name = 'content'",
                    String.class);
            if (type != null && !"mediumtext".equalsIgnoreCase(type) && !"text".equalsIgnoreCase(type)) {
                jdbc.execute("ALTER TABLE aoa_notice_list MODIFY COLUMN content MEDIUMTEXT");
                logger.info("Schema migration: widened aoa_notice_list.content to MEDIUMTEXT");
            }
        } catch (Exception e) {
            logger.warn("Schema migration failed to widen aoa_notice_list.content: {}", e.getMessage());
        }
    }

    private void makeColumnNullable(String table, String column, String definition) {
        try {
            String nullable = jdbc.queryForObject(
                    "SELECT IS_NULLABLE FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?",
                    String.class, table, column);
            if ("NO".equalsIgnoreCase(nullable)) {
                jdbc.execute("ALTER TABLE " + table + " MODIFY COLUMN " + column + " " + definition);
                logger.info("Schema migration: made column {}.{} nullable", table, column);
            }
        } catch (Exception e) {
            logger.warn("Schema migration failed to alter {}.{}: {}", table, column, e.getMessage());
        }
    }

    private void addColumnIfMissing(String table, String column, String definition) {
        try {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?",
                    Integer.class, table, column);
            if (count == null || count == 0) {
                jdbc.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
                logger.info("Schema migration: added column {}.{}", table, column);
            }
        } catch (Exception e) {
            logger.warn("Schema migration failed for {}.{}: {}", table, column, e.getMessage());
        }
    }
}
