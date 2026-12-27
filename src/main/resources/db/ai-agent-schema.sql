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

CREATE TABLE IF NOT EXISTS ai_meeting_room (
  id BIGINT NOT NULL AUTO_INCREMENT,
  name VARCHAR(100) NOT NULL,
  location VARCHAR(120) DEFAULT NULL,
  capacity INT DEFAULT NULL,
  equipment VARCHAR(200) DEFAULT NULL,
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_meeting (
  id BIGINT NOT NULL AUTO_INCREMENT,
  title VARCHAR(200) NOT NULL,
  room_id BIGINT DEFAULT NULL,
  organizer_id BIGINT NOT NULL,
  start_time DATETIME NOT NULL,
  end_time DATETIME NOT NULL,
  attendees VARCHAR(500) DEFAULT NULL,
  agenda TEXT,
  status VARCHAR(20) NOT NULL DEFAULT 'scheduled',
  minutes MEDIUMTEXT,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_meeting_room (room_id),
  KEY idx_ai_meeting_time (start_time, end_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT IGNORE INTO ai_meeting_room (id, name, location, capacity, equipment, enabled, created_at) VALUES
  (1, '三楼会议室', '三楼 301', 12, '投影仪、白板、视频会议', 1, NOW()),
  (2, '五楼大会议室', '五楼 501', 30, '投影仪、音响、视频会议', 1, NOW()),
  (3, '洽谈室', '二楼 205', 6, '电视、白板', 1, NOW());

CREATE TABLE IF NOT EXISTS ai_sensitive_word (
  id BIGINT NOT NULL AUTO_INCREMENT,
  word VARCHAR(60) NOT NULL,
  category VARCHAR(40) DEFAULT NULL,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai_sensitive_word (word)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT IGNORE INTO ai_sensitive_word (word, category, created_at) VALUES
  ('绝密', '涉密', NOW()),
  ('机密', '涉密', NOW()),
  ('秘密', '涉密', NOW()),
  ('内部资料', '涉密', NOW()),
  ('个人隐私', '合规', NOW()),
  ('身份证号', '合规', NOW()),
  ('银行卡号', '合规', NOW()),
  ('违法', '不当表述', NOW()),
  ('违规', '不当表述', NOW()),
  ('腐败', '不当表述', NOW()),
  ('上访', '不当表述', NOW()),
  ('群体事件', '不当表述', NOW()),
  ('谣言', '不当表述', NOW()),
  ('泄露', '不当表述', NOW()),
  ('绝对', '绝对化用语', NOW()),
  ('第一', '绝对化用语', NOW()),
  ('最佳', '绝对化用语', NOW()),
  ('唯一', '绝对化用语', NOW()),
  ('100%', '绝对化用语', NOW());

CREATE TABLE IF NOT EXISTS ai_process_template (
  id BIGINT NOT NULL AUTO_INCREMENT,
  name VARCHAR(120) NOT NULL,
  category VARCHAR(60) DEFAULT NULL,
  description VARCHAR(255) DEFAULT NULL,
  form_fields MEDIUMTEXT,
  approvers VARCHAR(500) DEFAULT NULL,
  field_permissions_json MEDIUMTEXT,
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  created_by BIGINT DEFAULT NULL,
  created_at DATETIME NOT NULL,
  updated_at DATETIME NOT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_process_form_data (
  id BIGINT NOT NULL AUTO_INCREMENT,
  process_id BIGINT NOT NULL,
  template_id BIGINT DEFAULT NULL,
  values_json MEDIUMTEXT,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_form_process (process_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_approval_rule (
  id BIGINT NOT NULL AUTO_INCREMENT,
  name VARCHAR(120) NOT NULL,
  type_name VARCHAR(60) DEFAULT NULL,
  condition_field VARCHAR(40) NOT NULL,
  operator VARCHAR(10) NOT NULL,
  condition_value VARCHAR(120) NOT NULL,
  action VARCHAR(20) NOT NULL DEFAULT 'auto_approve',
  advice VARCHAR(200) DEFAULT NULL,
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_evidence_chain (
  id BIGINT NOT NULL AUTO_INCREMENT,
  biz_type VARCHAR(40) NOT NULL,
  biz_id BIGINT NOT NULL,
  title VARCHAR(200) DEFAULT NULL,
  content_hash CHAR(64) NOT NULL,
  prev_hash CHAR(64) NOT NULL,
  chain_hash CHAR(64) NOT NULL,
  created_by BIGINT DEFAULT NULL,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_evidence_biz (biz_type, biz_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT IGNORE INTO ai_process_template (id, name, category, description, form_fields, approvers, enabled, created_by, created_at, updated_at) VALUES
  (1, '用车申请', '行政流程', '因公用车申请，填写用车事由、时间与目的地',
   '[{"key":"reason","label":"用车事由","type":"textarea","required":true},{"key":"use_time","label":"用车时间","type":"text","required":true},{"key":"destination","label":"目的地","type":"text","required":true},{"key":"passengers","label":"乘车人数","type":"number","required":false},{"key":"remark","label":"备注","type":"textarea","required":false}]',
   '["soli"]', 1, NULL, NOW(), NOW());

CREATE TABLE IF NOT EXISTS ai_seal (
  id BIGINT NOT NULL AUTO_INCREMENT,
  name VARCHAR(100) NOT NULL,
  type VARCHAR(40) NOT NULL DEFAULT '公章',
  owner_id BIGINT DEFAULT NULL,
  color VARCHAR(20) NOT NULL DEFAULT '#c0392b',
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT IGNORE INTO ai_seal (id, name, type, owner_id, color, enabled, created_at) VALUES
  (1, '公司公章', '公章', NULL, '#c0392b', 1, NOW()),
  (2, '合同专用章', '合同章', NULL, '#c0392b', 1, NOW()),
  (3, '财务专用章', '财务章', NULL, '#c0392b', 1, NOW());

CREATE TABLE IF NOT EXISTS ai_esign_record (
  id BIGINT NOT NULL AUTO_INCREMENT,
  title VARCHAR(200) NOT NULL,
  doc_type VARCHAR(40) NOT NULL DEFAULT 'document',
  biz_id BIGINT DEFAULT NULL,
  content MEDIUMTEXT NOT NULL,
  content_hash CHAR(64) NOT NULL,
  seal_id BIGINT DEFAULT NULL,
  seal_name VARCHAR(100) DEFAULT NULL,
  signer_id BIGINT NOT NULL,
  signer_name VARCHAR(100) DEFAULT NULL,
  signature CHAR(64) NOT NULL,
  verify_code VARCHAR(20) NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'signed',
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_esign_signer (signer_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_invoice (
  id BIGINT NOT NULL AUTO_INCREMENT,
  invoice_no VARCHAR(60) NOT NULL,
  invoice_code VARCHAR(40) DEFAULT NULL,
  amount DOUBLE NOT NULL DEFAULT 0,
  invoice_date VARCHAR(30) DEFAULT NULL,
  seller VARCHAR(200) DEFAULT NULL,
  buyer VARCHAR(200) DEFAULT NULL,
  category VARCHAR(60) DEFAULT NULL,
  user_id BIGINT DEFAULT NULL,
  process_id BIGINT DEFAULT NULL,
  source VARCHAR(20) DEFAULT 'manual',
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_invoice_no (invoice_no),
  KEY idx_ai_invoice_process (process_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_expense_policy (
  id BIGINT NOT NULL AUTO_INCREMENT,
  name VARCHAR(120) NOT NULL,
  category VARCHAR(60) DEFAULT NULL,
  limit_amount DOUBLE NOT NULL,
  period VARCHAR(20) NOT NULL DEFAULT 'single',
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT IGNORE INTO ai_expense_policy (id, name, category, limit_amount, period, enabled, created_at) VALUES
  (1, '单笔报销上限', NULL, 5000, 'single', 1, NOW()),
  (2, '业务招待费单笔上限', '业务招待', 2000, 'single', 1, NOW()),
  (3, '差旅住宿每晚上限', '差旅住宿', 600, 'single', 1, NOW()),
  (4, '部门月度报销预算', NULL, 50000, 'monthly', 1, NOW());

CREATE TABLE IF NOT EXISTS ai_collect_source (
  id BIGINT NOT NULL AUTO_INCREMENT,
  name VARCHAR(120) NOT NULL,
  url VARCHAR(500) NOT NULL,
  category VARCHAR(60) DEFAULT NULL,
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  last_fetch_at DATETIME DEFAULT NULL,
  last_status VARCHAR(200) DEFAULT NULL,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_collect_item (
  id BIGINT NOT NULL AUTO_INCREMENT,
  source_id BIGINT NOT NULL,
  title VARCHAR(300) NOT NULL,
  link VARCHAR(500) DEFAULT NULL,
  summary VARCHAR(1000) DEFAULT NULL,
  published_at VARCHAR(60) DEFAULT NULL,
  pushed TINYINT(1) NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_collect_source (source_id),
  UNIQUE KEY uk_ai_collect_link (link)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_prompt_template (
  id BIGINT NOT NULL AUTO_INCREMENT,
  prompt_key VARCHAR(60) NOT NULL,
  name VARCHAR(120) NOT NULL,
  version INT NOT NULL DEFAULT 1,
  content MEDIUMTEXT NOT NULL,
  weight INT NOT NULL DEFAULT 50,
  enabled TINYINT(1) NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL,
  updated_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_prompt_key (prompt_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_prompt_usage (
  id BIGINT NOT NULL AUTO_INCREMENT,
  prompt_key VARCHAR(60) NOT NULL,
  version INT NOT NULL,
  user_id BIGINT DEFAULT NULL,
  success TINYINT(1) NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_prompt_usage_key (prompt_key, version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_workflow_instance (
  id BIGINT NOT NULL AUTO_INCREMENT,
  process_id BIGINT NOT NULL,
  template_id BIGINT NOT NULL,
  template_version INT DEFAULT NULL,
  workflow_json MEDIUMTEXT NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'running',
  current_node_ids VARCHAR(255) DEFAULT NULL,
  parent_instance_id BIGINT DEFAULT NULL,
  parent_node_id VARCHAR(60) DEFAULT NULL,
  created_at DATETIME NOT NULL,
  finished_at DATETIME DEFAULT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_wf_instance_process (process_id),
  KEY idx_ai_wf_instance_parent (parent_instance_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_workflow_task (
  id BIGINT NOT NULL AUTO_INCREMENT,
  instance_id BIGINT NOT NULL,
  process_id BIGINT NOT NULL,
  node_id VARCHAR(60) NOT NULL,
  node_name VARCHAR(120) NOT NULL,
  node_type VARCHAR(20) NOT NULL,
  assignee_id BIGINT NULL,
  reviewed_id BIGINT DEFAULT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'pending',
  advice VARCHAR(500) DEFAULT NULL,
  due_at DATETIME DEFAULT NULL,
  sla_level INT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL,
  acted_at DATETIME DEFAULT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_wf_task_instance (instance_id),
  KEY idx_ai_wf_task_assignee (assignee_id, status),
  KEY idx_ai_wf_task_due (status, due_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_workflow_log (
  id BIGINT NOT NULL AUTO_INCREMENT,
  instance_id BIGINT NOT NULL,
  process_id BIGINT NOT NULL,
  node_id VARCHAR(60) DEFAULT NULL,
  node_name VARCHAR(120) DEFAULT NULL,
  action VARCHAR(40) NOT NULL,
  detail VARCHAR(500) DEFAULT NULL,
  operator_id BIGINT DEFAULT NULL,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  KEY idx_ai_wf_log_instance (instance_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_workflow_join (
  id BIGINT NOT NULL AUTO_INCREMENT,
  instance_id BIGINT NOT NULL,
  node_id VARCHAR(60) NOT NULL,
  branch_key VARCHAR(120) NOT NULL,
  created_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai_wf_join (instance_id, node_id, branch_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_process_template_version (
  id BIGINT NOT NULL AUTO_INCREMENT,
  template_id BIGINT NOT NULL,
  version INT NOT NULL,
  workflow_json MEDIUMTEXT NOT NULL,
  form_fields MEDIUMTEXT,
  approvers VARCHAR(500) DEFAULT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'published',
  gray_percent INT NOT NULL DEFAULT 100,
  created_by BIGINT DEFAULT NULL,
  created_at DATETIME NOT NULL,
  published_at DATETIME DEFAULT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai_tpl_version (template_id, version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ai_message_state (
  id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  notice_id BIGINT NOT NULL,
  starred TINYINT NOT NULL DEFAULT 0,
  archived TINYINT NOT NULL DEFAULT 0,
  deleted TINYINT NOT NULL DEFAULT 0,
  updated_at DATETIME NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai_message_state (user_id, notice_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
