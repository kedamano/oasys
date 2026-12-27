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
