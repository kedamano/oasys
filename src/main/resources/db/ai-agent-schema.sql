-- AI Agent Core schema (idempotent, executed on startup via spring.sql.init)
CREATE TABLE IF NOT EXISTS ai_conversation (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  title VARCHAR(200) DEFAULT NULL,
  created_at DATETIME NOT NULL,
  updated_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_conversation_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_message (
  id BIGINT NOT NULL AUTO_INCREMENT,
  conversation_id BIGINT NOT NULL,
  role VARCHAR(20) NOT NULL,
  content MEDIUMTEXT,
  tool_calls_json MEDIUMTEXT,
  tool_call_id VARCHAR(120) DEFAULT NULL,
  tool_name VARCHAR(120) DEFAULT NULL,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_message_conversation (conversation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_pending_action (
  id BIGINT NOT NULL AUTO_INCREMENT,
  conversation_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  tool_name VARCHAR(120) NOT NULL,
  tool_call_id VARCHAR(120) DEFAULT NULL,
  arguments_json MEDIUMTEXT,
  summary VARCHAR(1000) DEFAULT NULL,
  status VARCHAR(20) NOT NULL,
  result_json MEDIUMTEXT,
  created_at DATETIME NOT NULL,
  resolved_at DATETIME DEFAULT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_pending_user (user_id),
  KEY idx_ai_pending_conversation (conversation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_tool_audit (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  conversation_id BIGINT DEFAULT NULL,
  tool_name VARCHAR(120) NOT NULL,
  arguments_json MEDIUMTEXT,
  result_summary MEDIUMTEXT,
  success TINYINT(1) NOT NULL DEFAULT 0,
  duration_ms INT DEFAULT NULL,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_tool_audit_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_knowledge_doc (
  id BIGINT NOT NULL AUTO_INCREMENT,
  title VARCHAR(200) NOT NULL,
  category VARCHAR(80) DEFAULT NULL,
  content MEDIUMTEXT NOT NULL,
  source VARCHAR(200) DEFAULT NULL,
  updated_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_knowledge_category (category)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_llm_usage (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT DEFAULT NULL,
  provider VARCHAR(60) DEFAULT NULL,
  model VARCHAR(80) DEFAULT NULL,
  prompt_tokens INT DEFAULT 0,
  completion_tokens INT DEFAULT 0,
  total_tokens INT DEFAULT 0,
  duration_ms INT DEFAULT NULL,
  success TINYINT(1) NOT NULL DEFAULT 0,
  error VARCHAR(500) DEFAULT NULL,
  cost DECIMAL(12,6) DEFAULT 0,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_llm_usage_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_subscription (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  type VARCHAR(40) NOT NULL,
  keyword VARCHAR(120) NOT NULL,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_subscription_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_conversation_pin (
  conversation_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  pinned_at DATETIME NOT NULL,
  PRIMARY KEY (conversation_id),
  KEY idx_ai_conversation_pin_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_push_log (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  type VARCHAR(20) NOT NULL,
  channel VARCHAR(20) NOT NULL,
  title VARCHAR(255) DEFAULT NULL,
  content MEDIUMTEXT,
  status VARCHAR(20) NOT NULL,
  error VARCHAR(500) DEFAULT NULL,
  push_date DATE NOT NULL,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_push_log_user (user_id),
  KEY idx_ai_push_log_date (push_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_push_setting (
  user_id BIGINT NOT NULL,
  inbox TINYINT(1) NOT NULL DEFAULT 1,
  mail TINYINT(1) NOT NULL DEFAULT 1,
  webhook TINYINT(1) NOT NULL DEFAULT 0,
  briefing TINYINT(1) NOT NULL DEFAULT 1,
  reminder TINYINT(1) NOT NULL DEFAULT 1,
  updated_at DATETIME DEFAULT NULL,
  PRIMARY KEY (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_role_tool (
  role_id BIGINT NOT NULL,
  tool_name VARCHAR(120) NOT NULL,
  allowed TINYINT(1) NOT NULL DEFAULT 1,
  updated_at DATETIME DEFAULT NULL,
  PRIMARY KEY (role_id, tool_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_message_feedback (
  message_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  rating TINYINT NOT NULL,
  comment VARCHAR(500) DEFAULT NULL,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (message_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_copilot_log (
  id BIGINT NOT NULL AUTO_INCREMENT,
  process_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  risk_level VARCHAR(20) DEFAULT NULL,
  recommendation VARCHAR(120) DEFAULT NULL,
  created_at DATETIME NOT NULL,
  decided TINYINT(1) NOT NULL DEFAULT 0,
  adopted TINYINT(1) NOT NULL DEFAULT 0,
  decided_at DATETIME DEFAULT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_copilot_process (process_id),
  KEY idx_ai_copilot_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_briefing_cache (
  user_id BIGINT NOT NULL,
  brief_date DATE NOT NULL,
  summary MEDIUMTEXT,
  generated_by VARCHAR(20) DEFAULT NULL,
  data_json MEDIUMTEXT,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (user_id, brief_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_approval_delegation (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  delegate_user_id BIGINT NOT NULL,
  start_time DATETIME NOT NULL,
  end_time DATETIME NOT NULL,
  type_name VARCHAR(60) DEFAULT NULL,
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_delegation_user (user_id),
  KEY idx_ai_delegation_delegate (delegate_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_approval_urge (
  id BIGINT NOT NULL AUTO_INCREMENT,
  process_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_urge_process (process_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT IGNORE INTO aoa_status_list (status_id, status_color, status_model, status_name, sort_value) VALUES
  (30, 'label-default', 'aoa_process_list', '已撤回', 4),
  (31, 'label-info', 'aoa_process_list', '已转办', 5),
  (32, 'label-default', 'aoa_process_list', '已关闭', 6);
