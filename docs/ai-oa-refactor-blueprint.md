# OASYS AI 时代重构蓝图

> 目标：把「带一个聊天框的传统 OA」升级为「Agent 驱动、数据可执行、主动服务」的 AI 原生 OA。
> 本文包含：现状审计、对标分析、目标架构、本次已落地的 Phase 1、后续路线图与治理方案。

---

## 1. 现状审计

### 1.1 技术栈与规模

| 维度 | 现状 |
|------|------|
| 后端 | Spring Boot 2.7.18 / Java 17 / JPA + MyBatis 混用 |
| 前端 | FreeMarker 服务端模板 + Bootstrap + jQuery，153 个 `.ftl` 模板 |
| 数据库 | MySQL 8，56 张表（`aoa_*` 业务表 + 新增 `ai_*` 表） |
| 代码规模 | 273 个 Java 文件、44 个 Controller 文件、57 个 Repository、32 个 JS、27 个 CSS |
| 业务数据 | 29 个用户、22 条流程、27 个任务、23 条通知、9 条日程、33 条考勤 |
| AI | 智谱 GLM-4-Flash，仅有一个悬浮聊天框 |

### 1.2 业务模块

用户/部门/角色/菜单/日志、考勤、流程审批（请假、费用报销、出差、加班、转正、离职）、任务、日程、邮件、通知公告、通讯录、文件、讨论/投票、便签、计划。

### 1.3 核心问题（按优先级）

1. **AI 只是「会说话的帮助文档」**：原 `ZhipuAIService` 只把用户消息发给模型，没有工具调用、不能读写 OA 数据、不能发起流程；会话存在 `ConcurrentHashMap` 内存里，重启即丢；无流式输出、无审计、无确认机制。
2. **密钥硬编码并进入 Git 历史**：`application.properties` 中直接写了智谱 API Key 默认值。本次已从工作区移除，但 **Git 历史里仍然存在，必须立即到智谱开放平台轮换该 Key**。
3. **Controller 过重、领域层缺失**：`ProcedureController` 963 行、`MailController` 878 行、`NoteController` 725 行，业务规则、权限判断、DAO 调用、视图拼装混在一起，无法被 AI 安全复用。
4. **数据访问不统一**：JPA 与 MyBatis 混用；`NoticeMapper.xml` 使用 `${baseKey}` 字符串拼接，存在 SQL 注入风险。
5. **权限模型粗粒度**：只有菜单级权限，没有数据级权限、字段级脱敏、操作审计。
6. **安全基线薄弱**：密码明文存储与比对、无 CSRF 防护、文件路径硬编码为 Windows 绝对路径。
7. **工程化缺失**：原有测试是 JUnit 4 且无法编译；无 CI、无 API 文档、无监控、无 AI 评测集。
8. **交互范式落后**：所有操作都要「找菜单 → 填表单 → 提交」，没有自然语言入口、没有主动提醒、没有跨模块上下文。

---

## 2. 对标：AI 时代 OA 的能力模型

对标钉钉 AI 助理、飞书智能伙伴、企业微信智能机器人、Microsoft 365 Copilot、Notion AI：

| 能力维度 | 传统 OA | AI 时代 OA | OASYS 目标 |
|----------|---------|------------|------------|
| 交互入口 | 菜单 + 表单 | 自然语言 + 嵌入式 Copilot + 主动推送 | 悬浮助理 + 页面内 Copilot + 每日简报 |
| 执行方式 | 人工点击 | Agent 调用工具，写操作人工确认 | 工具注册表 + 两阶段确认 + 审计 |
| 数据访问 | 页面查询 | 权限范围内的结构化查询 | 15 个领域工具，全部以当前用户身份执行 |
| 知识获取 | 翻公告/文档 | RAG 企业知识库 + 引用溯源 | Phase 2 落地 |
| 流程审批 | 固定审批流 | AI 预审、智能填单、风险提示、智能路由 | Phase 2 审批 Copilot |
| 主动智能 | 无 | 每日简报、异常检测、到期提醒 | 已落地简报，Phase 2 扩展订阅与提醒 |
| 集成开放 | 单系统 | 开放 API / IM / 日历 / 邮件 | Phase 3 |
| 治理 | 账号权限 | 工具级权限 + 审计 + 可解释 + 人工兜底 | 已落地确认 + 审计表，Phase 2 完善 |

**结论**：AI 时代 OA 的分水岭不是「有没有聊天框」，而是 **AI 能否在权限边界内安全地读写业务数据、能否把多步操作串成闭环、能否主动发现问题**。本次重构围绕这三点展开。

---

## 3. 目标架构

```mermaid
flowchart TB
    subgraph Experience[体验层]
        A1[Web 工作台]
        A2[悬浮 AI 助理 / 页面内 Copilot]
        A3[IM 机器人 / 移动端]
        A4[每日简报 / 主动提醒]
    end

    subgraph Agent[Agent 运行时]
        B1[会话与记忆]
        B2[规划循环 Planner]
        B3[工具注册表 Tool Registry]
        B4[确认与审批 Guardrail]
        B5[审计与评测]
    end

    subgraph Domain[领域能力层]
        C1[任务]
        C2[日程]
        C3[考勤]
        C4[流程审批]
        C5[通知公告]
        C6[通讯录]
        C7[文件与知识]
    end

    subgraph Context[上下文与知识层]
        D1[用户画像 / 组织图谱]
        D2[权限模型]
        D3[RAG 知识库]
        D4[历史审批与行为]
    end

    subgraph Platform[平台底座]
        E1[模型网关 多模型/降级/限流/成本]
        E2[MySQL / 缓存 / 对象存储]
        E3[可观测性 日志/指标/链路]
        E4[安全合规 密钥/脱敏/审计]
    end

    Experience --> Agent
    Agent --> Domain
    Agent --> Context
    Domain --> Platform
    Context --> Platform
```

### 3.1 分层职责

- **体验层**：聊天只是入口之一，最终形态是「工作台 + 嵌入式 Copilot + 主动推送 + IM 机器人」。
- **Agent 运行时**：负责理解意图、规划步骤、调用工具、处理确认、维护记忆、记录审计。模型可替换，工具与业务解耦。
- **领域能力层**：把原本散落在 Controller 里的业务规则沉淀为可复用的领域服务 / Tool API，供页面、API、Agent 共同调用。
- **上下文与知识层**：用户画像、组织关系、权限、RAG 知识库，决定 Agent「知道什么、能做什么」。
- **平台底座**：模型网关、存储、可观测、安全合规。

### 3.2 关键设计原则

1. **工具即契约**：每个工具声明名称、描述、JSON Schema、是否需要确认；Agent 只能通过工具访问业务数据。
2. **最小权限**：工具始终以当前登录用户身份执行，不提供跨用户查询；审批只能处理分配给自己的待办。
3. **写操作两阶段**：模型提出动作 → 系统生成待确认记录 → 用户确认 → 真正执行 → 结果回填对话。
4. **可审计**：每次工具调用记录用户、会话、参数、结果摘要、耗时、成功与否。
5. **可降级**：模型不可用时，简报等能力退回规则版；对话给出明确错误提示。
6. **模型无关**：使用 OpenAI 兼容协议，后续可切换 GLM / DeepSeek / Qwen / 私有化模型。

---

## 4. 本次已落地：Phase 1 — AI Agent Core

### 4.1 新增代码结构

```
src/main/java/cn/gson/oasys/ai/
├── agent/AiAgentService.java          # 规划循环、SSE 事件、确认、简报、会话
├── agent/AgentEventSink.java          # 事件输出抽象
├── llm/LlmClient.java                 # 模型客户端接口
├── llm/ZhipuLlmClient.java            # OpenAI 兼容流式客户端（GLM）
├── llm/LlmResponse.java / LlmToolCall.java / LlmException.java
├── tool/AiTool.java                   # 工具契约
├── tool/AiToolRegistry.java           # 注册、OpenAI 工具定义、执行与审计
├── tool/OaToolSupport.java            # 日期/状态/类型/Schema 公共能力
├── tool/*Tool.java                    # 15 个领域工具
├── service/BriefingService.java       # 今日工作上下文聚合
├── entity/AiConversation.java / AiMessage.java / AiPendingAction.java / AiToolAudit.java
├── dao/*Repository.java
└── dto/AiChatRequest.java / AiConfirmRequest.java

src/main/java/cn/gson/oasys/controller/ai/AIAssistantController.java  # 重写
src/main/resources/db/ai-agent-schema.sql                             # 4 张新表
src/main/resources/static/js/ai-assistant.js                          # 重写
src/main/resources/static/css/ai-assistant.css                        # 增强
```

### 4.2 工具清单（15 个）

| 工具 | 类型 | 说明 | 需确认 |
|------|------|------|--------|
| `get_my_profile` | 读 | 个人档案、部门、职位、直属上级、假期余额 | 否 |
| `get_my_tasks` | 读 | 我负责/我发布的任务，支持状态筛选、逾期判断 | 否 |
| `get_my_schedule` | 读 | 指定日期范围内的日程（含共享日程） | 否 |
| `get_my_attendance` | 读 | 考勤记录与统计（正常/迟到/早退/请假/出差） | 否 |
| `get_my_processes` | 读 | 我发起的流程申请及状态 | 否 |
| `get_pending_approvals` | 读 | 待我审批的申请 | 否 |
| `search_contacts` | 读 | 按姓名/部门/职位/电话搜索通讯录 | 否 |
| `search_notices` | 读 | 查询发给我的通知公告，支持关键词 | 否 |
| `get_today_briefing` | 读 | 汇总今日任务/审批/日程/通知/考勤 | 否 |
| `search_knowledge` | 读 | 检索制度知识库与通知公告，回答带来源 | 否 |
| `create_leave_request` | 写 | 发起请假申请（7 种假期，自动校验天数上限） | 是 |
| `create_expense_request` | 写 | 发起费用报销 | 是 |
| `create_task` | 写 | 创建并派发任务 | 是 |
| `create_schedule` | 写 | 创建日程 | 是 |
| `approve_process` | 写 | 批准/驳回待我审批的申请 | 是 |

### 4.3 Agent 运行时

- **流式对话**：`POST /ai/chat/stream` 返回 SSE，事件包括 `meta`、`status`、`tool_call`、`tool_result`、`confirmation`、`delta`、`message`、`error`、`done`。
- **真实 token 流式**：`ZhipuLlmClient` 使用 `stream: true` 解析 SSE，模型输出的每个 token 实时推送到前端。
- **多步工具循环**：最多 6 步；模型返回 `tool_calls` 时执行工具并把结果作为 `tool` 消息回填，再让模型继续推理。
- **写操作确认**：需要确认的工具不会立即执行，而是写入 `ai_pending_action`，前端展示确认卡片；用户确认后 `POST /ai/confirm` 执行工具、回填结果、继续对话生成最终回复；取消则标记 `CANCELLED` 并让模型礼貌收尾。
- **会话持久化**：`ai_conversation` / `ai_message` 保存完整上下文（含 `tool_calls` 与 `tool` 消息），支持刷新恢复、历史查询、删除。
- **审计**：`ai_tool_audit` 记录每次工具调用的用户、会话、参数、结果摘要、耗时、成功与否。
- **今日简报**：`GET /ai/briefing` 聚合任务、审批、日程、通知、考勤，调用模型生成可执行简报；模型不可用时自动降级为规则版。
- **配置安全**：`zhipu.api.key=${ZHIPU_API_KEY:}`，不再在仓库中保存密钥；启动时通过 `spring.sql.init` 幂等创建 4 张 AI 表。

### 4.4 接口清单

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/ai/chat` | 同步对话（兼容旧接口） |
| POST | `/ai/chat/stream` | SSE 流式对话（前端使用） |
| POST | `/ai/confirm` | 确认/取消待执行写操作 |
| GET | `/ai/briefing` | 今日工作简报 |
| GET | `/ai/conversations` | 我的会话列表 |
| GET | `/ai/conversations/{id}/messages` | 会话消息 |
| DELETE | `/ai/conversations/{id}` | 删除会话 |
| POST | `/ai/clear` | 兼容旧清除接口 |
| GET | `/ai/status` | AI 服务配置状态 |
| GET | `/ai/tools` | 工具清单（透明化） |

### 4.5 前端体验

- 悬浮按钮打开「AI 办公助理」，欢迎页提供「今日简报 / 我的待办 / 待我审批 / 请假申请 / 本月考勤」快捷入口。
- 对话中实时展示：思考状态、工具调用时间线（执行中 → 等待确认 → 成功/失败/已取消）、流式 Markdown 回复。
- 写操作展示黄色确认卡片，包含人类可读的操作摘要与「确认执行 / 取消」按钮；执行后卡片变为结果状态。
- 会话 ID 存入 `sessionStorage`，刷新页面自动恢复最近对话；支持「新对话」一键清空。
- AI 未配置时顶部展示提示条，不阻塞规则版简报。

### 4.6 验证结果

- **单元测试**：新增 14 个测试（`AiToolRegistryTest`、`OaToolSupportTest`、`AiAgentServiceTest`），全部通过。
  - 覆盖：工具注册与 OpenAI 定义、执行与审计、异常处理、日期解析、读工具循环、写工具暂停确认、确认执行、取消、越权拒绝、简报降级。
- **真实环境端到端**（本机 MySQL + 智谱 GLM-4-Flash）：
  1. 登录 `soli` 后打开 AI 助理，提问「我有哪些待办任务？」→ 模型调用 `get_my_tasks` → 返回 4 条任务并生成中文总结。
  2. 点击「今日简报」→ 模型聚合任务/审批/日程/通知/考勤 → 生成带优先建议的简报。
  3. 输入「帮我请明天上午的假，事由是个人事务」→ 模型调用 `create_leave_request` → 弹出确认卡片 → 点击「确认执行」→ 数据库新增流程 #26、请假记录、待办审批，状态为「未处理」，AI 回复审批人与状态。
  4. 确认 `ai_pending_action` 状态变为 `EXECUTED`，`ai_tool_audit` 记录调用。
- **说明**：验证过程中创建的测试流程 #26 及测试会话已在验证后清理，不污染业务数据。

### 4.7 已知边界

- 审批工具对请假、费用报销、出差会同步更新子表意见；加班、转正、离职目前只更新主流程状态与审批记录。
- 尚未接入 RAG 知识库、IM 机器人、多模型网关、评测集。
- 会话历史 UI 仅恢复最近一次会话，尚无侧边栏历史列表（接口已提供）。

### 4.8 Phase 2 已落地（本次追加）

- **AI 原生工作台 SPA**：React 19 + TypeScript + Vite 8，构建产物输出到 `src/main/resources/static/app/`；登录后默认进入 `/workspace`（旧版页面已在后续迭代全部下线，见 4.10）。
- **设计系统**：参考 GitHub Primer / Linear / Vercel / Ant Design / Notion AI，落地 Light/Dark 双主题、CSS Tokens、组件库、响应式布局。
- **页面**：工作台（AI 简报 + 统计 + 提醒 + 日程 + 快捷操作）、AI 助理（历史会话 + 流式 + 工具时间线 + 确认卡片）、任务、审批（AI 预审抽屉）、日程、考勤、通知、通讯录、更多应用、AI 审计。
- **知识库 RAG-lite**：新增 `ai_knowledge_doc` 表 + 6 篇制度种子数据；`KnowledgeService` 对制度文档与用户通知做关键词/二元组检索；新增 `search_knowledge` 工具（第 15 个工具）；回答要求引用来源标题。
- **审批 Copilot**：`ApprovalCopilotService` 汇总申请信息、申请人历史、风险信号与制度依据，调用模型输出结构化预审结果（摘要/风险等级/风险点/制度依据/建议/意见草稿）；模型不可用时规则降级。
- **主动提醒**：`ReminderService` 基于工作上下文生成逾期任务、待审批、未读通知、今日日程、未签到提醒；顶栏铃铛与工作台「需要关注」展示。
- **工作台 API**：`/api/workspace/*` 复用 15 个领域工具，保证 UI 与 AI 数据一致；新增 `WorkspacePageController` 做 SPA fallback；未登录 API 返回 401 JSON。
- **验证**：后端 21 个单元测试全部通过；真实环境验证工作台、AI 助理（含制度问答与请假确认/取消）、审批 AI 预审、任务、日程、考勤、通知、通讯录、更多应用、AI 审计、命令面板、暗色模式、移动端布局。
- **产品/UX 方案**：见 [docs/ai-oa-ux-refactor.md](ai-oa-ux-refactor.md)。

### 4.9 Phase 2.5 / Phase 3 首批已落地（本次追加）

- **AI 数据洞察**：新增 `InsightsService` 与「数据洞察」页面（`/workspace/insights`），对流程、报销、任务、考勤、部门人数做确定性 SQL 聚合，支持自然语言问数（如「本月各部门报销金额排行」）并生成图表与 AI 结论；新增第 16 个工具 `query_insights`，AI 助理回答统计/排行/趋势类问题时会调用真实数据。
- **智能填单**：新增 `SmartFormService` 与审批页「智能填单」弹窗，粘贴一段话/发票/邮件内容即可自动提取报销、请假、任务、日程字段；支持 LLM 结构化提取与规则降级，确认后提交。
- **模型网关与用量统计**：新增 `LlmGateway`（`@Primary`），支持多模型顺序路由与失败自动降级（`ai.llm.models`、`ai.llm.fallback-enabled`），记录每次调用的模型、Token、耗时、成功状态到 `ai_llm_usage`；「AI 审计」页新增调用次数、成功率、Token 总量、平均耗时与按模型用量。
- **会话历史增强**：对话搜索、重命名、置顶（`ai_conversation_pin` 表），置顶会话优先展示。
- **主动提醒增强**：审批等待超过 24 小时提醒；新增订阅提醒（`ai_subscription` 表），支持按审批类型、任务关键词、通知关键词订阅，命中时出现在工作台「需要关注」与顶栏提醒。
- **验证**：后端 35 个单元测试全部通过（新增 `InsightsServiceTest` 4、`SmartFormServiceTest` 6、`LlmGatewayTest` 4）；真实环境验证数据洞察问数、智能填单、AI 用量、会话搜索/重命名/置顶、订阅提醒。

### 4.10 全模块迁移与旧版页面下线（本次追加）

- **旧版页面全部删除**：删除 `src/main/resources/templates/` 下全部 153 个 FreeMarker 模板，删除 27 个旧页面控制器（`IndexController`、`TaskController`、`MailController`、`FileController`、`NoteController`、`ChatManageController`、`PlanController`、`ProcedureController`、`UserController`、`DeptController`、`RoleController`、`MenuSysController`、`StatusSysController`、`TypeSysController`、`AddrController`、`AttendceController`、`InformController`、`InformManageController`、`ReplyController`、`DaymanageController`、`FileAjaxController`、`PossionController`、`UserLogController`、`UserpanelController`、`ValidatorController`、`LoginController` 等），`spring.freemarker.enabled=false`。
- **新登录页**：`static/app/login.html` 全新设计（品牌渐变面板 + 登录卡片 + 验证码 + 错误提示 + 演示账号），`LoginsController` 重写：`GET /logins` → 登录页（已登录 → `/workspace`），`POST /logins` 成功 → `/workspace`、失败 → 登录页带错误提示，`/loginout` 失效会话后回登录页，保留 `/captcha`。
- **全模块新 SPA 页面**：新增 `Mail`、`Files`、`Notes`、`Discuss`、`Plans`、`Flows`、`Profile`、`Admin` 页面；`Contacts` 增加「地址簿」tab；`Apps` 全部指向新 SPA 路由；`Layout` 新增「应用」分组（邮件/文件/便签/讨论/计划/流程管理）与「更多」分组（数据洞察/个人中心/系统管理/更多应用/AI 审计）。
- **全模块 JSON API**：新增 `ModulesController`（`/api/workspace/mail*`、`/files*`、`/notes*`、`/discuss*`、`/plans*`、`/flows*`，含文件上传/下载）与 `AdminController`（`/api/workspace/profile*`、`/admin/*`、`/address*`；管理后台权限 `role_id <= 4`）。
- **旧路由兼容重定向**：新增 `LegacyRedirectController`，`/`、`/index`、`/task`、`/mail`、`/filemanage`、`/noteview`、`/chatmanage`、`/planview`、`/flowmanage`、`/usermanage`、`/addrmanage`、`/userpanel` 等旧路由 302 到对应新 SPA 路由。
- **验证**：后端 35 个单元测试全部通过；浏览器验证新登录页登录、`/workspace/mail`（收件箱 3 封/2 未读）、`/files`（上传/下载/新建文件夹/删除）、`/notes`、`/discuss`（23 话题）、`/plans`（9 条）、`/flows`（22 条 + KPI）、`/profile`、`/admin`（29 用户）、`/contacts` 地址簿均加载真实数据；API 创建/更新/删除与文件上传下载均验证通过，测试数据已清理。

### 4.11 Phase 3 增强：主动推送、多模型网关、工具级权限（本次追加）

- **主动推送**：新增 `PushService` 与 `ai_push_log`、`ai_push_setting` 表；`@EnableScheduling` 定时任务每天 08:00 生成每日简报、09:00 / 14:00 / 18:00 检查待办提醒；按用户开关推送到站内信（`aoa_notice_list` + `aoa_notice_user_relation`）、站内邮件（`aoa_in_mail_list` + `aoa_mail_reciver`）与 IM Webhook（钉钉 / 企业微信 / 飞书 / 通用 JSON，`ai.push.webhook-url`、`ai.push.webhook-type`）；支持当日去重与推送日志；新增 `/api/workspace/push/settings`、`/push/run`、`/push/logs` 接口与 AI 审计页「主动推送」面板。
- **多模型网关增强**：`LlmGateway` 支持 `ai.llm.providers` 多供应商配置（智谱 GLM / DeepSeek / 通义千问 / 私有化 OpenAI 兼容端点），按 `priority` 顺序路由与失败降级；每供应商支持 `rpm` 滑动窗口限流、`daily-token-budget` 每日 Token 预算、`cost-per-1k-input/output` 成本核算；`ai_llm_usage` 新增 `provider`、`cost` 列（`SchemaMigration` 自动迁移），AI 审计页展示供应商状态卡、今日 Token/预算进度、成本与按模型用量。
- **工具级权限**：新增 `ToolPermissionService` 与 `ai_role_tool` 表；`AiToolRegistry.definitions(roleId)` 按角色过滤暴露给模型的工具，`execute` 对越权调用返回明确错误并写入审计；`ToolContext` 增加 `roleId`；系统管理新增「工具权限」tab（角色 × 工具矩阵，保存/恢复全部权限）；审计接口支持 `roleId` / `scope=all` 按角色筛选，审计行展示用户与角色。
- **验证**：后端 36 个单元测试全部通过（新增 `ToolPermissionTest`）；真实环境验证推送简报/提醒到站内信与邮件成功、推送日志与去重、供应商状态（智谱 GLM 正常、限流 60 次/分钟、预算 2,000,000）、AI 对话经多供应商网关正常调用工具、工具权限保存/恢复、审计按角色筛选。

### 4.12 体验与质量优化：审批增强、AI 评测、PWA 与性能（本次追加）

- **审批增强**：新增 `POST /api/workspace/approvals/batch-decision` 批量审批接口（逐条调用 `approve_process` 并汇总成功/失败结果）；审批页支持多选、全选与批量批准/驳回；新增 `FlowTimeline` 组件在流程详情与「我发起的」抽屉中展示审批进度时间线（提交 → 审批节点 → 结果）。
- **AI 评测体系**：新增 `ai_message_feedback`、`ai_copilot_log` 表；AI 助理回答支持 👍/👎 反馈（`POST /ai/messages/{id}/feedback`）；审批 Copilot 预审记录与决策采纳自动关联；新增 `GET /api/workspace/ai-metrics` 输出工具调用成功率、AI 预审采纳率、任务闭环率、用户满意度、会话/消息量与工具调用排行；AI 审计页新增「AI 质量评测」卡片。
- **移动端 PWA**：新增 `manifest.webmanifest`、应用图标与 `static/sw.js`（离线壳 + 静态资源缓存），`index.html` 增加 manifest / apple-touch-icon / 主题色，生产环境自动注册 Service Worker。
- **性能与稳定性**：前端路由级懒加载（`React.lazy` + `Suspense`），主包从约 550KB 降至约 300KB；删除旧版静态资源（bootstrap / easyui / css / js / images / plugins，约 10MB）并简化拦截器（移除旧菜单权限查询与调试日志）；修复验证码接口在写入图片后才创建会话导致偶发丢失 JSESSIONID 的问题；今日简报生成失败自动重试一次。
- **验证**：后端 36 个单元测试全部通过；真实环境验证批量审批（非法 ID 返回失败明细）、Copilot 预审日志与指标、消息反馈与满意度、AI 质量评测指标（工具成功率 100%、任务闭环率 48.1%、满意度 100%）、PWA 资源（`/sw.js`、`/app/manifest.webmanifest`、图标）均 200，审批/流程时间线/审计页 UI 截图验证通过。

### 4.13 第三批优化：全局搜索、简报缓存、通知已读、登录限流、健康检查与工程化（本次追加）

- **全局搜索**：`WorkspaceController` 新增 `GET /api/workspace/search?q=`，跨任务、审批、通知、联系人、邮件、便签、讨论、计划、文件 9 类数据检索，按模块分组返回 `{groups:[{type,label,route,items:[{id,title,subtitle}]}]}`；`CommandPalette` 重写为 220ms 防抖实时搜索，分组展示业务结果（含「问 AI」与页面命令），支持键盘上下/回车导航与点击跳转。
- **简报缓存**：新增 `ai_briefing_cache` 表（`user_id` + `brief_date` 主键）；`AiAgentService.briefing(userId, refresh)` 先查当日缓存命中即返回 `cached:true`，未命中生成后 upsert；`GET /ai/briefing?refresh=true` 强制重新生成；工作台简报展示「今日缓存」标识。
- **通知已读**：新增 `POST /api/workspace/notices/{id}/read` 与 `POST /api/workspace/notices/read-all`；通知页点击条目或「标为已读」即时更新状态与未读计数，并刷新侧边栏角标。
- **登录失败限流**：`LoginsController` 按 `userName|remoteAddr` 统计密码错误次数，连续 5 次锁定 10 分钟并提示「登录失败次数过多，请 N 分钟后再试」，成功登录清零（内存实现，重启清零）。
- **健康检查**：新增 `HealthController` 提供 `GET /api/health`（`status` / `db` / `aiConfigured` / `time`），拦截器放行，便于容器与监控探活。
- **工程化**：新增多阶段 `Dockerfile`（Node 构建前端 → Maven 打包 → JRE 运行）、`docker-compose.yml`（MySQL 8.0 + 应用 + 数据卷）、`.dockerignore` 与 `.github/workflows/ci.yml`（后端测试 + 前端 typecheck/build）。
- **验证**：后端 36 个单元测试全部通过；真实环境验证 `/api/health` 返回 UP、搜索「报销」返回审批/通知/邮件分组、简报首次 `cached:false` 二次 `cached:true`、通知单条/全部已读与角标同步、连续 5 次错误密码后第 6 次正确密码被锁定提示；浏览器验证 ⌘K 搜索结果分组与通知已读交互并截图。

### 4.14 对标头部 OA 差距落地：审批流程闭环、流程效率分析与 AI 写作（本次追加）

> 调研详见 [docs/oa-vendor-research.md](oa-vendor-research.md)（泛微 e-cology 10 / Xiaoe.AI、蓝凌 EKP V17 / 蓝博士 LanBots 产品拆解、真实痛点与差距矩阵）。

- **审批撤回**：`POST /api/workspace/approvals/{id}/withdraw`，申请人可撤回未处理申请（状态 → 30 已撤回），审批人待办同步关闭，流程时间线保留撤回记录。
- **审批转办**：`POST /api/workspace/approvals/{id}/transfer`，审批人将待审批申请转给他人，原审批记录标记「已转办」（31），新审批人进入待办，`shenuser` 同步更新。
- **审批加签**：`POST /api/workspace/approvals/{id}/add-approver`，审批人添加协办审批人，任一人处理即完成流程。
- **审批催办**：`POST /api/workspace/approvals/{id}/urge`，申请人一键催办，给当前审批人发站内通知；`ai_approval_urge` 表记录催办，同一申请 1 小时内限催一次。
- **审批委托**：新增 `ai_approval_delegation` 表与 `/api/workspace/approval-delegations`（GET/POST/DELETE）；委托生效时间段内代理人可在待办中看到并处理，审批意见自动标注「代 XX 审批」；`PendingApprovalTool` 与 `ApproveProcessTool` 均支持委托校验。
- **待办自动关闭**：任一审批人批准/驳回后，同一流程其余待办自动置为「已关闭」（32），修复「一人处理完其他人待办仍挂着」的问题；`PendingApprovalTool` 过滤已结束流程的残留待办。
- **流程效率分析**：新增 `GET /api/workspace/approval-analytics`，输出总量与状态分布、平均审批时长、超 24 小时积压、按流程类型/审批人统计、近 7 天趋势与瓶颈清单；审批页新增「效率分析」标签页。
- **AI 写作助手**：新增 `AiWritingService` 与 `POST /api/workspace/ai/write`，支持审批意见、邮件、通知公告、工作总结、会议纪要、发言稿 6 类场景，LLM 生成 + 规则模板降级；审批意见弹窗与邮件撰写弹窗新增「AI 起草」按钮。
- **验证**：后端 36 个单元测试全部通过；真实环境验证转办（李明收到待办、原审批记录标记已转办）、加签（小红进入待办）、催办（通知送达 + 1 小时限流）、撤回（状态 30、待办关闭）、委托（李明待办出现「代 小罗 审批」并成功代批，意见带前缀、协办待办自动关闭）、效率分析接口与页面、AI 写作（审批意见与邮件均 `generatedBy: ai`）；浏览器验证审批页新按钮、效率分析、审批委托弹窗、AI 起草交互并截图。

### 4.15 路线图第二批：会议管理、知识库文档管理与公文/合同助手（本次追加）

- **会议管理**：新增 `ai_meeting_room`、`ai_meeting` 表与 `MeetingController`（`/api/workspace/meetings`、`/meetings/rooms`、`/meetings/{id}/cancel`、`/meetings/{id}/minutes`）；预定会议自动检测会议室时间冲突并给出冲突会议信息；参会人解析后发送站内会议邀请/取消通知；会议纪要由 `AiWritingService` 生成（主题/时间/地点/组织者/参会人/讨论要点/决议/待办），支持一键调用 `create_task` 生成待办任务；新增「会议」页面（即将开始/我的会议/全部会议/会议室）。
- **知识库文档管理**：新增 `KnowledgeController`（`/knowledge/docs`、`/knowledge/{id}`、`/knowledge/search`、`/knowledge/roles`）；支持文档增删改查、分类/来源管理、按角色设置可见范围（`ai_knowledge_doc.role_id`，`SchemaMigration` 自动加列）；`KnowledgeService.search` 按用户角色过滤检索结果；新增「知识库」页面（文档列表、编辑弹窗、AI 检索测试）。
- **公文与合同助手**：`AiWritingService` 新增 `official` 公文场景（15 种国标文种、公文格式提示词与模板降级）、`sensitiveCheck`（内置 19 个 + 自定义敏感词库，返回分类、次数与上下文）、`reviewContract`（LLM 抽取合同要素与风险点，规则降级覆盖违约金/单方解除/免责/自动续约/最终解释权/争议解决/保密）；新增 `DocAssistantController`（`/ai/sensitive-check`、`/ai/sensitive-words`、`/ai/contract-review`）与「公文与合同」页面（公文拟稿、合同审查、敏感词库）。
- **修复**：`spring.sql.init.encoding=UTF-8`，修复 Windows 下 SQL 初始化脚本按平台默认编码读取导致种子数据乱码的问题（知识库种子、会议室、敏感词库均已重新正确写入）。
- **验证**：后端 36 个单元测试全部通过；真实环境验证会议预定与冲突检测（同会议室同时间段被拦截并返回占用会议）、参会人解析与通知、AI 纪要生成与待办创建（任务 #49）、会议取消通知；知识库文档增删改查、角色可见范围（部门经理可见文档对职员角色不可见）、AI 检索命中种子制度；敏感词检测命中 5 个词、合同审查抽取 6 项要素并识别 2 项风险、公文拟稿 `generatedBy: ai`；浏览器验证会议/知识库/公文与合同页面与合同审查交互并截图。

### 4.16 路线图第三批：低代码流程设计器、自动审批规则与数据存证链（本次追加）

- **低代码流程模板**：新增 `ai_process_template`、`ai_process_form_data` 表与 `ProcessDesignerController`（`/process-templates` CRUD、`/process-templates/{id}/submit`）；模板支持名称、分类、说明、表单字段（文本/多行/数字/日期/下拉 + 必填 + 下拉选项）与审批人链；按模板发起时校验必填项、生成流程与审批待办、保存表单数据、通知审批人；`/flows/{id}` 返回 `templateName` 与 `formData`；新增「流程设计」页面（模板列表、模板编辑器、动态表单发起弹窗）。
- **自动审批规则**：新增 `ai_approval_rule` 表与 `ApprovalRuleService`；规则按流程类型 + 条件字段（amount / days / title / type）+ 运算符（<=、<、>=、>、=、contains）+ 条件值匹配；命中规则时通过 `approve_process` 工具自动批准（考勤、意见字段、关闭其他待办等副作用保持一致）；`create_leave_request`、`create_expense_request` 与模板提交均接入规则评估；提供 `/approval-rules` CRUD 与 `/approval-rules/run` 批量执行。
- **数据存证链**：新增 `ai_evidence_chain` 表与 `EvidenceService`；审批决定与撤回自动写入存证（`content_hash = SHA-256(payload)`，`chain_hash = SHA-256(prev_hash + "|" + content_hash)`）；提供 `/evidence` 列表与 `/evidence/verify` 全链校验；「流程设计」页新增「数据存证链」标签展示链状态与最近记录。
- **验证**：后端 36 个单元测试全部通过；真实环境验证模板创建与按模板发起（流程 #30、表单数据回显、待办与通知）、自动审批规则（200 元报销命中「小额报销自动批准」自动批准）、批量执行规则（检查 15 条待处理、自动批准 2 条）、存证链校验（有效）与篡改检测（修改 content_hash 后校验失败并定位到记录）；浏览器验证流程设计三个标签与动态表单发起弹窗并截图；测试数据已清理并恢复演示数据。

### 4.17 路线图第四批（P4）：电子签章、发票识别与费控闭环、智能采集、信创适配（本次追加）

- **电子签章**：新增 `ai_seal`（组织印章/个人签名，含名称、类型、颜色、归属）与 `ai_esign_record`（标题、文档类型、关联流程、正文、内容哈希、印章、签署人、签名、验签码）表；`EsignService` 实现签署（`contentHash = SHA-256(content)`，`signature = SHA-256(contentHash|sealId|signerId|createdAt)`，8 位验签码，写入数据存证链 `biz_type=esign`）与验签（重算内容哈希与签名，篡改即失败）；`EsignController` 提供 `/esign/seals`（GET/POST/DELETE）、`/esign/sign`、`/esign/records`、`/esign/records/{id}`、`/esign/verify`；新增「电子签章」页面（发起签署、印章管理、签署记录、签署文档预览与打印、验签）。
- **发票识别与费控闭环**：新增 `ai_invoice`（发票号、代码、金额、日期、购销方、类别、登记人、关联流程、来源）与 `ai_expense_policy`（单笔限额/月度预算，按类别生效，种子含单笔 5000、业务招待 2000、差旅住宿 600、部门月度预算 50000）表；`ExpenseControlService` 实现发票文本解析（发票号/代码/金额/日期/购买方/销售方/类别）、费控校验（单笔限额、类别限额、部门月度预算、重复发票、连号发票、大额整数发票，输出风险等级与明细）、发票台账登记与月度统计（按类别/部门、预算使用率、风险发票数）；`ExpenseControlController` 提供 `/expense/ocr`、`/expense/policies`、`/expense/invoices`、`/expense/check`、`/expense/stats`；`create_expense_request` 工具新增 `category` 与 `invoice_nos` 参数，提交时自动费控校验、登记发票台账，高风险时跳过自动审批规则；`ApprovalCopilotService` 在费用报销预审中加入费控风险信号，且规则判定为高风险时不允许被模型降级；新增「费控中心」页面（发票识别、发票台账、费控规则、费用统计）。
- **智能采集**：新增 `ai_collect_source`（名称、RSS/Atom 地址、分类、启用、上次采集时间与状态）与 `ai_collect_item`（标题、链接、摘要、发布时间、是否已推送，链接唯一）表；`CollectService` 使用 `HttpURLConnection` 抓取 RSS/Atom（正则解析 `<item>`/`<entry>`，清理 CDATA/HTML/实体，`INSERT IGNORE` 去重），支持单源采集与全部采集、每日 08:30 定时采集（`ai.collect.cron` 可配置）、条目一键推送到全部用户站内通知；`CollectController` 提供 `/collect/sources`（GET/POST/DELETE）、`/collect/fetch`、`/collect/items`、`/collect/items/{id}/push`；新增「智能采集」页面（采集源管理、立即采集、资讯列表与推送）。
- **信创适配**：新增 [docs/xinchuang-adaptation.md](xinchuang-adaptation.md)，覆盖国产 CPU/OS/JDK、达梦/金仓数据库适配点、TongWeb/宝兰德外置容器、国产浏览器与前端离线化、离线部署、等保 2.0 对照、生态合作对接点（CA/OCR/私有化模型/统一认证）与验证清单。
- **验证**：后端 42 个单元测试全部通过（新增 `ExpenseControlServiceTest` 6 个用例）；真实环境验证电子签章签署/验签/篡改检测（修改正文后验签失败，恢复后通过）、发票文本识别、费控校验（6000 元触发单笔上限 + 大额整数、重复发票拦截）、发票台账与月度统计、审批 Copilot 费控信号（6000 元报销出现「费控：超过单笔报销上限」信号）、智能采集（少数派 RSS 抓取 10 条、去重、推送 29 位用户通知）；浏览器验证三个新页面并截图；测试数据已清理并恢复演示数据。

### 4.18 路线图第五批（P5）：提示词版本管理与 A/B 评测、敏感字段脱敏、会话导出、自然语言生成审批规则（本次追加）

- **提示词版本管理与 A/B 评测**：新增 `ai_prompt_template`（场景 key、名称、版本号、内容、权重、启用状态）与 `ai_prompt_usage`（场景、版本、用户、成功标记）表；`PromptService` 按权重随机选择启用版本，无配置时回退内置默认提示词，并记录每次调用的版本与成功状态；已接入 AI 助理系统提示词（`agent`）、AI 写作（`writing`，支持 `{label}`/`{tone}` 占位符）、合同审查（`contract`）、审批 Copilot（`copilot`）、数据洞察（`insights`）、智能填单（`smart_form`）与审批规则生成（`rule_gen`）；`PromptController` 提供 `/prompts` 列表、新增版本、更新（内容/权重/启停）、删除；AI 审计页新增「提示词版本与 A/B 评测」卡片展示各场景版本、权重、调用次数与成功率，支持新增/编辑/启停/删除。
- **敏感字段脱敏**：新增 `SensitiveMasker`，支持身份证号（保留前 6 后 4）、银行卡号（保留后 4）、手机号（保留前 3 后 4）、薪资/密码（`***`）以及任意文本中的敏感数字识别与递归 Map/List 脱敏；已接入 AI 助理工具结果（写入会话与模型上下文前）、确认执行结果、工具审计参数与摘要、`get_my_profile` 手机号字段。
- **会话导出**：`AiAgentService.exportConversation` 支持 Markdown 与 JSON 导出；`GET /ai/conversations/{id}/export?format=md|json` 返回附件下载（校验会话归属）；AI 助理页顶部新增「导出」按钮。
- **自然语言生成审批规则**：`ApprovalRuleService.suggestRule` 使用 LLM 将一句话需求解析为规则 JSON（名称、流程类型、条件字段、运算符、条件值、审批意见），模型不可用时按关键词 + 数字/单位规则降级解析；`POST /api/workspace/approval-rules/ai-generate` 返回规则草稿；新增写工具 `create_approval_rule`（需确认）可直接创建规则；「流程设计 → 自动审批规则」新增「用一句话生成规则」输入框，生成结果自动填入规则表单。
- **验证**：后端 52 个单元测试全部通过（新增 `SensitiveMaskerTest` 5 个、`ApprovalRuleServiceTest` 5 个）；真实环境验证提示词版本创建与 A/B 调用统计（writing v1 调用 2 次、成功率 100%）、AI 写作使用自定义提示词、规则生成接口（LLM 返回「费用报销 金额 <= 500」）、AI 助理工具调用创建规则（`create_approval_rule` 确认后写入规则表）、会话导出 Markdown（含标题、导出时间、对话内容）、敏感字段脱敏（AI 助理回答手机号为 `181****8976`，未出现完整号码）；浏览器验证 AI 审计提示词卡片、AI 助理导出按钮、流程设计 AI 生成规则并截图；测试数据已清理并恢复演示数据。

### 4.19 可视化工作流引擎：拖拽式流程设计器与多节点流转执行（本次追加）

- **数据模型**：新增 `ai_workflow_instance`（流程实例：流程 ID、模板 ID、流程图快照、状态 running/approved/rejected/cancelled、当前节点、开始/结束时间）、`ai_workflow_task`（节点任务：实例、节点、节点类型、审批人、状态 pending/approved/rejected/skipped、意见、处理时间）、`ai_workflow_log`（流转日志：节点、动作 start/enter/approve/reject/condition/message/cc/cancel/end、详情、操作人）三张表；`ai_process_template` 新增 `workflow_json` 字段保存流程图定义（`SchemaMigration` 自动补列）。
- **流程图定义与校验**：`WorkflowService.normalize` 支持 7 类节点——开始（唯一）、审批（单人/或签）、会审（会签 all / 或签 any）、条件分支（字段 + 运算符 + 比较值 → 目标节点 + 默认分支）、消息、抄送、结束（至少一个）；校验节点类型、ID 唯一、开始节点唯一、结束节点存在、审批人非空、条件目标存在、非结束节点必须有出线、所有节点从开始可达、无循环连线；规范化后输出 `workflowJson` 与派生审批人列表。
- **运行时执行**：`WorkflowService.start` 创建实例并从开始节点推进；`advance` 按节点类型执行——审批/会审节点按审批人创建 `ai_workflow_task` 与 `aoa_reviewed` 待办并发送站内待办通知；会签（all）等待全部审批人通过，或签/单人任一通过后跳过其余待办并关闭对应 `aoa_reviewed`；条件分支按表单值 + 内置字段（amount/days/title/type/applicant）求值（`<=`、`<`、`>=`、`>`、`=`、`!=`、`contains`），未命中走默认分支；消息/抄送节点按 `applicant`/`leader`/账号解析收件人并渲染 `{applicant}`、`{title}`、`{type}`、`{amount}` 等占位符后发送站内通知；结束节点将流程置为已批准并通知申请人；驳回立即终止流程、跳过其余待办、关闭待办并通知申请人；撤回将实例置为 cancelled 并跳过待办；每个动作写入流转日志与数据存证链。
- **审批集成**：`ProcessDesignerController` 的模板创建/更新接受 `workflow`（或 `workflowJson`）并校验保存，模板详情返回解析后的 `workflow`；按模板提交时若存在流程图则走 `WorkflowService.start`（跳过旧的顺序待办创建），仍保留自动审批规则评估；新增 `GET /api/workspace/processes/{processId}/workflow` 返回实例状态、节点状态（done/active/rejected/pending）、节点任务与流转日志；`ApproveProcessTool` 在解析待办后优先调用 `WorkflowService.handleDecision`，工作流流程跳过旧的单步终结逻辑；`ApprovalFlowController` 的撤回支持处理中的工作流实例并调用 `cancel`，转办同步更新待办任务的审批人，加签为当前节点追加任务。
- **前端设计器**：新增 `WorkflowDesigner` 全屏画布组件——左侧组件库（开始/审批/会审/条件分支/消息/抄送/结束）支持 HTML5 拖拽到画布；画布为网格背景 + SVG 贝塞尔连线与箭头，节点可拖动定位、从右侧圆点拖到目标节点连线、点击节点/连线选中、Delete 删除；右侧属性面板按节点类型展示名称、审批人与审批模式、条件分支列表（字段/运算符/比较值/目标节点）与默认分支、收件人与消息模板；支持自动布局、客户端校验、服务端校验保存；条件分支以橙色虚线标注分支条件与默认分支。流程设计页模板列表新增「流程设计」入口与「可视化流程 N 节点」标记，模板编辑弹窗新增「可视化流程设计」区块；审批页流程进度抽屉新增「工作流节点」（节点状态与审批人意见）与「流转日志」卡片。
- **验证**：后端 63 个单元测试全部通过（新增 `WorkflowServiceTest` 11 个用例：合法流程规范化与审批人派生、缺开始/多开始/缺结束/未连通/循环/缺审批人/条件目标不存在/条件无分支/节点无出线、条件求值）；真实环境端到端验证：创建含开始→审批→会审(all)→条件分支(amount>5000)→总经理审批→抄送→结束 / 默认→消息→结束 的模板；大额（8000）路径依次经部门审批、两人会审（第一人通过后等待其余 1 人）、条件命中总经理审批、抄送与审批通过通知，流程状态 25；小额（300）路径走默认分支发送消息通知；会审驳回路径流程状态 26、其余待办跳过并通知申请人；处理中撤回路径实例 cancelled、流程状态 30；`/processes/{id}/workflow` 返回节点状态与 11 条流转日志；浏览器验证拖拽新增节点、节点拖动、端口连线、属性面板编辑、服务端校验拦截（未连通节点提示）与保存持久化（9 节点 8 连线）并截图；测试数据已清理并恢复演示数据。

### 4.20 工作流引擎增强：并行网关、子流程、超时边界、版本灰度、字段权限、模拟回放与实例监控（本次追加）

- **并行网关与汇聚**：新增 `parallel`（并行分支）与 `join`（汇聚）节点；执行引擎改为令牌（token）模型，实例 `current_node_ids` 记录所有活跃等待节点，`ai_workflow_join` 记录各分支到达情况（按入边 / 条件分支键去重）；并行分支同时创建各自待办，汇聚节点等待全部入边到达后才继续流转；校验要求并行节点至少两条出线、汇聚节点至少两条入线。
- **子流程嵌套**：新增 `subprocess` 节点（选择子流程模板），`ai_workflow_instance` 增加 `parent_instance_id` / `parent_node_id`；运行时创建子实例执行子流程，子流程完成后自动回到主流程子流程节点继续流转，子流程被驳回则主流程一并驳回；支持最多 5 层嵌套并防止模板自引用；审批待办、通知、流转日志与存证链在父子实例间保持一致。
- **定时边界事件与超时升级**：审批/会审节点支持配置 `timeoutHours`（超时小时数）、`timeoutAction`（提醒 notify / 升级 escalate / 自动批准 approve / 自动驳回 reject）与 `timeoutUser`（升级审批人）；`ai_workflow_task` 增加 `due_at` 与 `reviewed_id`；`WorkflowService` 定时扫描（`ai.workflow.timeout-scan-ms`，默认 60 秒）处理超时任务——提醒审批人、改派待办与 `aoa_reviewed` 给升级审批人并通知、或复用审批逻辑自动批准/驳回，同时写入 `timeout` 流转日志；提供 `POST /api/workspace/workflow/timeouts/run` 手动触发。
- **流程版本发布与灰度**：新增 `ai_process_template_version` 表（版本号、流程图快照、状态 published/archived、灰度比例、发布人/时间）；`ai_workflow_instance` 增加 `template_version`；`WorkflowService.resolveVersion` 按灰度比例在最新发布版本与上一个稳定版本间分流（0% 走旧版、100% 全量、中间值按比例随机），无发布版本时回退当前草稿；提供版本列表、发布（`/process-templates/{id}/versions/publish`，支持 `grayPercent`）、回滚（`/versions/{version}/rollback`）接口；「流程设计」页新增「版本」管理弹窗。
- **表单字段级权限矩阵**：`ai_process_template` 增加 `field_permissions_json`，按「申请人提交」与各审批/会审节点配置字段权限（可编辑 editable / 只读 readonly / 隐藏 hidden / 必填 required）；提交时隐藏字段不落库、必填字段强校验；新增 `GET/POST /api/workspace/processes/{id}/form` 按当前用户所在节点返回字段权限并允许修改可编辑字段（记录 `form_edit` 日志）；模板编辑弹窗新增字段权限矩阵表格。
- **流程模拟与回放**：`WorkflowService.simulate` 在不产生真实待办与通知的前提下按流程图推演完整路径（支持并行、汇聚、条件分支、子流程、审批/驳回决定），`POST /api/workspace/process-templates/{id}/simulate` 返回步骤、涉及审批人与结果；`GET /api/workspace/processes/{id}/replay` 返回真实流转步骤与流程图；新增 `WorkflowReplay` 图形回放组件（只读流程图 + 步骤列表 + 上一步/播放/下一步控制，按步骤高亮节点与已完成连线），设计器「模拟运行」与审批页「回放流程」、实例监控「回放」均复用该组件。
- **实例批量监控看板**：`GET /api/workspace/workflow/monitor` 返回实例列表（模板、版本、状态、当前节点、待处理/超时任务数、耗时、申请人）与统计（各状态数量、待处理/超时任务、平均耗时、按模板统计、节点积压瓶颈）；`POST /api/workspace/workflow/urge` 对超时任务一键催办（通知审批人、延长 1 小时、写入 `urge` 日志）；「流程设计」页新增「实例监控」标签展示统计卡片、瓶颈、按模板统计与实例列表。
- **验证**：后端 70 个单元测试全部通过（`WorkflowServiceTest` 扩展至 18 个用例：并行/汇聚校验与模拟、条件分支与驳回模拟、字段权限规范化、灰度版本选择）；真实环境端到端验证：并行分支（财务审批 + 法务审批）分别处理后汇聚完成、子流程（部门复核子流程）完成后回到主流程审批并最终通过、超时升级（改派给 soli 并通知）与超时自动批准、字段权限（提交隐藏字段不落库、审批节点仅可编辑授权字段并记录日志）、版本灰度（v1 全量 → v2 0% 回退 v1 → v3 全量 → 回滚 v1）、模拟运行与图形回放、实例监控统计与超时催办；浏览器验证并行流程设计器、模拟运行、图形回放、实例监控、版本管理、字段权限矩阵与审批表单字段并截图；测试数据已清理并恢复演示数据。

### 4.21 对标补齐：动态审批人、信号与边界事件、组合表达式、多级 SLA、影响分析与迁移、流程挖掘、批量操作（本次追加）

- **动态审批人解析**：`WorkflowService.resolveNodeApprovers` / `resolveApproverToken` 支持 `applicant`/`initiator`、`leader`/`leader:N`（沿 `father_id` 上溯 N 级）、`role:<ID|名称>`（`aoa_role_`）、`dept:<ID|名称>`（`aoa_dept`）、`deptleader:<ID|名称>`（`aoa_dept.deptmanager`）、`field:<字段key>`（取流程上下文值解析用户）以及普通账号/姓名；排除 `is_lock=1` 的冻结账号，解析为空回退申请人直属上级；审批/会审节点在 `advanceFrom` 时动态解析，审批模式（单人/或签/会签）继续生效。
- **信号事件与边界事件**：新增 `signal` 节点类型（`signalName`），运行时记录 `signal_wait` 日志并加入活跃等待集合；审批/会审节点支持 `boundarySignal` + `boundaryTarget`（保存时校验目标存在并纳入可达性与环检测）；`WorkflowService.signal(processId, signalName, operatorId)` 先处理活跃审批节点的边界信号（跳过待办、关闭 `aoa_reviewed` 为 32、写 `boundary` 日志、从目标节点继续），再处理活跃信号节点（写 `signal` 日志并沿出线继续），无匹配返回「没有等待该信号的节点」；`POST /api/workspace/processes/{processId}/signal` 投递信号。
- **组合条件表达式**：`evaluateExpression(expression, ctx)` 与内置 `ExprParser` 支持 `||`、`&&`、`!`、`>= <= == != > <`、括号、数字/字符串字面量、字段标识符与 `contains`/`startsWith`/`endsWith`/`len`/`in` 函数；条件分支新增 `expression` + `expressionTarget`，保存时以空上下文校验语法，运行时优先求值表达式，命中走 `expressionTarget`，否则走条件列表与默认分支；`simulate` 同步支持表达式与信号节点。
- **多级 SLA 升级策略**：`ai_workflow_task` 增加 `sla_level`（`SchemaMigration` 自动补列）；审批/会审节点 `slaLevels` 为逐级递增的 `{afterHours, action, user}` 数组（兼容旧 `timeoutHours/timeoutAction/timeoutUser` 并回填首级）；`processTimeouts` 按任务当前 `sla_level` 取对应级别执行 notify/escalate/approve/reject，非终态调用 `scheduleNextSlaLevel` 按相邻级别时间差安排下一次到期，最后一级执行后清空 `due_at`，日志标注「第 N 级」。
- **流程变更影响分析与实例迁移**：`analyzeImpact(oldWorkflowJson, newWorkflowJson)` 输出新增/删除/修改节点（名称、类型、审批人、审批模式、分支条件、SLA、边界信号变更）与新增/删除连线；`runningInstanceCount(templateId)` 统计运行中根实例；`migrateInstances(templateId, newWorkflowJson, operatorId)` 将运行中根实例按节点 ID 或「名称|类型」映射到新流程图，全部可映射才迁移并写 `migrate` 日志，否则跳过并返回 `unmappedNodes`；`updateTemplate` 保存时返回 `impact`（含运行中实例数），新增 `POST /process-templates/{id}/impact` 与 `POST /process-templates/{id}/migrate`（仅管理员）。
- **流程挖掘**：`mining(templateId, days)` 基于 `ai_workflow_log` 与实例时间输出路径变体 top10（次数、平均耗时、通过数）、节点到达/平均等待/最大等待/驳回统计、偏差实例（reject/skip/timeout/boundary/cancel/terminate/urge）与每日吞吐趋势；`GET /api/workspace/workflow/mining`。
- **实例批量转办与终止**：`batchTerminate(processIds, operatorId)` 终止运行中实例（实例 cancelled、待办 skipped、清理汇聚记录、关闭待办 `aoa_reviewed` 为 32、流程状态 30、通知申请人、写 `terminate` 日志）；`batchTransfer(processIds, targetKey, advice, operatorId)` 将待办与 `aoa_reviewed` 改派给目标用户、通知并写 `transfer` 日志；`POST /workflow/instances/batch-terminate` 与 `/batch-transfer` 仅管理员（`aoa_user.role_id <= 4`）可调用。
- **前端**：`WorkflowDesigner` 组件库新增「信号捕获」节点，审批/会审属性面板改为多级 SLA 编辑器（逐级小时数、动作、升级审批人）与边界信号/跳转目标配置，条件分支新增组合表达式与表达式目标，节点摘要展示 SLA 级数、边界信号、表达式与信号名，画布以粉色虚线绘制边界信号跳转；`ProcessDesigner` 实例监控新增流程挖掘卡片（路径变体、节点耗时、偏差实例、吞吐趋势）与实例勾选、批量转办/终止弹窗，版本弹窗新增「运行中实例迁移」卡片，设计器保存后提示变更影响与运行中实例数；`Approvals` 流程进度抽屉在流程等待信号时展示「等待信号」卡片并可直接发送信号。
- **验证**：后端 77 个单元测试全部通过（`WorkflowServiceTest` 扩展至 25 个用例：表达式运算符/函数/语法错误、信号节点与多级 SLA 规范化、边界信号目标校验、表达式规范化与错误拦截、变更影响分析）；真实环境端到端验证 28 项检查全部通过——`role:4` 或签解析出 4 位审批人、soli 批准后表达式命中进入 `deptleader:2`（李明）、表达式未命中走默认分支到信号节点等待并由 `goods_received` 推进完成、`cancel_order` 边界信号中断审批节点并结束流程、多级 SLA 第 1 级提醒 4 个任务并推进到第 2 级升级给 soli（最后一级清空到期时间）、保存返回变更影响（新增 a3、修改 a2、运行中实例 2）、迁移 2 个运行中实例到新流程图、流程挖掘返回路径变体/节点统计/偏差/吞吐、批量转办与批量终止生效、非管理员（role 5）调用批量终止/转办/迁移被拒绝；浏览器验证设计器信号节点与 SLA/边界信号/表达式属性面板、监控页流程挖掘卡片与批量转办弹窗、版本弹窗迁移卡片、审批抽屉发送信号推进流程并截图；测试数据已清理并恢复演示数据。

### 4.22 流程设计器组件全面升级：React Flow 自定义节点与连线组件（本次追加）

- **组件库升级**：引入 GitHub 高星开源节点编辑器 `@xyflow/react`（React Flow 12）重写 `WorkflowDesigner`——`WorkflowNodeCard` 自定义节点、`WorkflowEdge` 自定义连线、`Background` 点阵背景、`Controls` 缩放/适应、`MiniMap` 可拖拽小地图、`ReactFlowProvider` 上下文；支持拖拽/点击添加节点、节点拖动、连接点拖拽连线、Delete 删除、框选、滚轮平移缩放、面板收起/展开、自动布局与适应画布；`WorkflowReplay` 同步支持新节点类型与表达式/边界连线。
- **节点组件升级**：卡片顶部渐变类型色条、渐变图标块、类型标签、名称、审批人头像圈（按动态审批人令牌生成首字头像，最多 4 个 + 余量）、摘要与 SLA/信号/条件/模式徽标；并行分支与汇聚改为菱形网关（旋转菱形 + 图标 + 底部名称胶囊）；开始/结束改为渐变描边胶囊 + 圆形图标；节点悬浮或选中时在卡片上方显示悬浮工具条（复制 / 删除）；连接点悬停放大并显示「+」提示。
- **连线组件升级**：`getSmoothStepPath` 平滑折线 + 箭头；条件/表达式分支为琥珀色虚线并带图标标签胶囊，边界信号为粉色虚线并带信号标签胶囊；连线悬停或选中时在中点显示操作胶囊（「+」在连线中插入审批节点并自动拆分原连线、「×」删除连线），选中连线叠加流动虚线动画；标签与操作胶囊通过 `useStore` 读取当前缩放并反向补偿，低缩放时仍保持可读与可点击。
- **画布高级交互**：撤销/重做（工具栏按钮 + Ctrl+Z / Ctrl+Shift+Z / Ctrl+Y，最多 60 步，拖拽节点、连线、属性修改、插入/删除节点与连线均入历史）、Ctrl+D 复制节点、10px 网格吸附（`snapToGrid`）、工具栏实时缩放百分比、连接校验（`isValidConnection` 禁止结束节点出线、条件节点直连、连入开始节点、自连与重复连线）、连线中点插入审批节点、节点悬浮工具条复制/删除；移除场景模板，专注节点与连线组件的拖拽自定义。
- **审批节点扩展（后端）**：`NODE_TYPES` 新增 `auto`、`timer`；`joint` 支持 `mode=seq`（依次审批：`advanceFrom` 仅创建首位审批人任务，`handleDecision` 按审批顺序为下一位创建任务并通知，全部通过后继续流转）；`auto` 节点支持 `autoAction`（approve/reject）与可选 `expression`（为空或为真执行动作，为假继续流转；自动驳回复用统一驳回逻辑并修正 `runFrom`/`resumeAfterNode` 的完成状态）；`timer` 节点支持 `delayHours`，到达时创建系统等待任务（`assignee_id` 允许为空，`SchemaMigration` 自动迁移），`processTimeouts` 到期后自动继续流转并更新流程状态；监控统计、催办、批量转办排除等待任务；`simulate` 同步支持依次审批、自动审批与等待延迟。
- **前端属性面板**：审批/会审节点新增动态审批人令牌快捷插入、审批模式（单人/或签/会签/依次审批）、多级 SLA 与边界信号；自动审批节点新增自动动作与触发条件表达式；等待延迟节点新增等待时长；节点摘要与徽标同步展示新配置；属性面板标题栏新增复制节点按钮。
- **验证**：后端 79 个单元测试全部通过（`WorkflowServiceTest` 27 个用例覆盖依次审批/自动审批/等待延迟规范化与默认值、自动审批表达式语法校验、依次审批/自动审批/等待延迟模拟）；真实环境端到端 18 项检查全部通过（依次审批逐人建待办、自动审批表达式命中/未命中、等待延迟系统任务与超时扫描继续、自动驳回终止流程状态 26）；浏览器验证 React Flow 设计器渲染、节点选中与悬浮工具条复制/删除、Ctrl+D 复制节点、节点拖拽与 Ctrl+Z 撤销恢复原位、连线选中与中点「+」插入审批节点（8→9 节点、原连线拆分为两条）、连线删除与撤销、Ctrl+Shift+Z 重做、连接点拖拽新建连线与重复连线拦截、并行分支菱形网关、缩放百分比与网格吸附、属性面板编辑与校验保存并截图；测试数据已清理并恢复演示数据。

### 4.23 统一消息中心、待办工作台与已办查询（对标金蝶云星空信息中心 / 用友 BPM，本次追加）

- **对标差距**：金蝶云星空「信息中心」把待处理任务、已处理任务、消息、归档与废件箱集中在一个入口，支持分类筛选、批量标记与详情查看；用友 BPM 提供待办、已办、我发起的与消息中心，待办按到期时间与紧急程度排序并可直接审批。此前系统的通知公告、待审批、任务、日程与会议分散在不同页面，缺少统一收件箱与已办查询。
- **后端服务**：新增 `MessageCenterService` 与 `MessageCenterController`（`/api/workspace/message-center/*`、`/api/workspace/tasks/{id}/accept|complete`）：
  - 消息：`classifyNotice` 按标题前缀/关键词与 `type_id` 归类为会议/抄送/系统/审批/任务/公告；列表支持文件夹（收件箱/星标/归档/废件箱）、类型、已读状态、关键词、时间范围、分页与各文件夹/类型计数；详情自动标已读；支持单条已读/未读、按类型全部已读、批量已读/未读/星标/取消星标/归档/取消归档/删除/恢复；星标/归档/删除状态持久化到新表 `ai_message_state`（`SchemaMigration` 自动建表，`UNIQUE(user_id, notice_id)`）。
  - 待办：聚合待我审批（复用 `PendingApprovalTool` 并补充 `ai_workflow_task` 节点名、SLA 级别、到期时间、委托来源、已等待小时与逾期标记）、待办任务（复用 `TaskQueryTool`）、今日日程（`aoa_schedule_list` + `aoa_schedule_user`）与未来 7 天会议（`ai_meeting`）；按逾期优先再到期时间排序；统计返回待我审批/待办任务/今日日程/即将会议/逾期紧急与可操作数。
  - 已办：我审批的（`aoa_reviewed` status 25/26 且未删除，关联 `ai_workflow_task` 取节点名）、我发起的（`aoa_process_list.process_user_id`）、已完成任务（`TaskQueryTool`）；支持类型、状态、关键词（标题/申请人/审批意见）、时间范围与分页。
  - 任务流转：`acceptTask`（状态 4 已接收，写 `aoa_task_list`/`aoa_task_user`/`aoa_task_logger`）、`completeTask`（状态 7 已完成，写日志并通知发布人「【任务完成】」）。
  - 工作台计数：`WorkspaceController.me` 新增 `unreadMessages` 与 `pendingTodo`（待办任务 + 待审批），供侧边栏角标使用。
- **前端页面**：新增 `MessageCenter.tsx`，按路由 `/messages`、`/todo`、`/done` 渲染三个 Tab（消息/待办/已办）：
  - 消息 Tab：收件箱/星标/归档/废件箱切换、类型 chips、搜索、已读筛选、全选与批量操作条、按天分组列表、未读高亮、行内星标/归档/删除/恢复、详情 Drawer（星标/归档/删除/恢复/前往处理）、加载更多、全部已读。
  - 待办 Tab：6 个统计卡（含「待批补卡」）、类型 chips（含「补卡审批」）、仅看逾期、排序（按到期/按时间）、搜索、审批勾选批量批准/驳回、单条批准/驳回意见弹窗、任务接收/完成、补卡通过/驳回、去处理跳转；会议/日程直接展示时间区间，不显示冗余「截止」。
  - 已办 Tab：4 个统计卡、类型 chips、状态筛选、日期范围、搜索、查看跳转。
  - 侧边栏「通知」替换为「消息中心」（未读角标），新增「待办」（待办角标）与「已办」；顶栏铃铛改为消息/提醒双 Tab 弹层（未读消息前 6 条、全部已读、查看全部、提醒列表）；命令面板新增三个入口；`/notices` 重定向到 `/messages`。
  - 深链：`Approvals` 支持 `?focus=<processId>`（待审批直接打开批准弹窗、我发起的打开流程进度抽屉、否则打开流程进度），`Tasks` 支持 `?focus=<taskId>` 高亮并滚动到任务。
- **验证**：后端新增 `MessageCenterServiceTest` 13 个用例（消息分类、文件夹与计数、详情自动已读、批量操作、待办聚合与排序、已办查询、任务接收/完成与通知），全量 92 个单元测试通过；真实环境 API 与浏览器端到端验证消息列表/分组/未读高亮/详情自动已读与角标刷新、星标/归档/删除/恢复、待办统计卡与列表、单条与批量批准弹窗、已办统计/搜索/类型筛选、顶栏铃铛消息/提醒弹层、`/approvals?focus=19` 与 `/tasks?focus=50` 深链、浅色主题显示；测试数据已清理并恢复演示数据基线。

### 4.24 生产级安全与稳定性加固（本次追加）

- **密码安全**：新增 `PasswordHasher`（PBKDF2-HMAC-SHA256，120,000 次迭代、16 字节随机盐、256 位密钥，格式 `pbkdf2$iterations$salt$hash`，常量时间比较）；`LoginsController` 改为按账号查询后应用层校验密码，历史明文密码在首次成功登录时自动透明迁移为哈希；`AdminController` 修改密码与创建用户统一写入哈希；登录记录改用真实客户端 IP（支持 `X-Forwarded-For` / `X-Real-IP`）。
- **安全响应头与缓存**：新增 `SecurityHeadersFilter`（最高优先级）为所有响应附加 `Content-Security-Policy`（`script-src 'self'`，登录页脚本外置为 `/app/login.js` 并移除内联事件）、`X-Content-Type-Options`、`X-Frame-Options`、`Referrer-Policy`、`Permissions-Policy`；为 `/app/assets/*` 设置一年 `immutable` 缓存，HTML、SPA 路由与 `/sw.js` 设置 `no-cache`；生成或透传 `X-Request-Id` 并写入日志 MDC。
- **统一异常处理**：新增 `ApiExceptionHandler`（`@RestControllerAdvice` 覆盖 `controller.ai`），将参数错误、方法不支持、媒体类型不支持、上传超限与未预期异常统一为 `{success:false,message,status,path}` JSON，未预期异常记录带请求 ID 的错误日志且不返回堆栈。
- **会话与稳定性**：`application.properties` 增加优雅停机（20 秒）、会话 8 小时超时、Cookie `HttpOnly` + `SameSite=Lax`、上传限制收紧为 100MB/120MB、错误响应不包含堆栈与消息、数据库连接支持 `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` 环境变量覆盖；`recordInterceptor` 在旧会话检查前提前返回，避免每请求多次 Bean 查找，并移除 `InetAddress.getLocalHost()` 调用。
- **数据库索引**：`SchemaMigration` 新增幂等 `ensureIndex`，启动时补齐 15 个复合索引（`aoa_notice_user_relation`、`aoa_notice_list`、`aoa_reviewed`、`aoa_process_list`、`aoa_task_list`、`aoa_task_user`、`aoa_schedule_list`、`aoa_schedule_user`、`aoa_user_login_record`、`aoa_mail_reciver`、`ai_tool_audit`、`ai_message`、`ai_workflow_instance`）。
- **日志与健康检查**：新增 `logback-spring.xml`（控制台 + `logs/oasys.log` 按天/10MB 滚动，保留 7 天，总量 200MB，日志行含请求 ID）；`/api/health` 增加 `version` 与 `uptimeSeconds` 并返回 `Cache-Control: no-store`；Dockerfile 安装 curl、增加 `HEALTHCHECK` 与 `JAVA_OPTS`，docker-compose 为 app 服务增加健康检查。
- **前端容错**：新增 `ErrorBoundary` 包裹路由，捕获渲染异常与发版后的懒加载失败，展示刷新页面与返回工作台入口；登录页脚本外置为 `login.js` 以兼容严格 CSP。
- **验证**：新增 `PasswordHasherTest`（6 个用例：格式、随机盐、错误密码、历史明文兼容、升级判定、篡改/畸形哈希）与 `SecurityHeadersFilterTest`（4 个用例：安全头与请求 ID、请求 ID 透传与非法值拒绝、缓存策略、MDC 清理），全量 102 个单元测试通过；真实环境验证登录页外置脚本与 CSP 生效（内联脚本被拦截并触发 `securitypolicyviolation`）、安全响应头与缓存头、健康检查新字段、15 个索引创建、日志文件滚动、明文密码首次登录自动迁移为哈希、修改密码（哈希校验 + 新密码哈希）、管理员创建用户写入哈希并可正常登录、API 400/401 统一 JSON；测试用户与登录记录已清理。

### 4.25 前端字段交互全面体检与优化（本次追加）

- **体检结论**：各业务表单普遍存在「仅 toast 提示、无行内错误」「必填项无标识」「日期时间用纯文本输入」「日期范围不校验先后」「搜索/弹窗缺少键盘交互」「接收人/参会人需手输账号」等问题，影响真实业务场景下的填写效率与容错。
- **统一基础设施**：新增 `utils/validate.ts`（邮箱、手机号、URL、日期时间转换、时间先后判断、小时顺延、今日日期）与 `Field` 组件（必填星标、行内错误、提示文案、错误态样式）；`Modal` 与 `Drawer` 支持 Esc 关闭；新增 `.field-required`、`.field-error`、`.field-hint`、`.is-invalid`、`.quick-advice` 样式。
- **业务表单落地**：
  - 任务：标题/接收人必填与长度校验、截止日期不早于今天、接收人通讯录 datalist 联想、自动聚焦、Enter 提交。
  - 日程：标题/开始/结束必填、结束必须晚于开始、修改开始时间自动顺延结束时间 1 小时、Enter 提交。
  - 会议：开始/结束改为 `datetime-local` 选择器、主题/时间必填与先后校验、参会人通讯录联想、会议室名称与容纳人数校验。
  - 邮件：收件人/主题/正文必填（草稿至少主题或正文）、自动聚焦、主题长度限制。
  - 审批：智能填单按类型校验必填与数值/时间先后（请假与日程时间改用 `datetime-local`）、工作流表单必填字段保存前校验、审批意见与批量审批新增常用意见快捷短语、转办/加签对象必填、审批委托代理人/时间必填与先后校验。
  - 个人中心：姓名必填、邮箱与手机号格式校验、确认密码错误态样式。
  - 系统管理：账号格式与必填、姓名必填、初始密码至少 6 位、邮箱/手机号格式、部门/职位/角色名称必填、职位等级校验。
  - 通讯录、费控（发票号码/金额/开票日期、规则名称/限额）、电子签章（标题/正文/印章、印章名称）、知识库（标题/内容）、采集源（名称与 http(s) 地址）、公文助手（主题要点、合同文本至少 20 字）、便签、计划（标题、结束日期不早于开始）、讨论（标题/内容/回复）均改为行内校验。
  - 消息中心已办：日期范围校验开始不晚于结束，非法范围直接提示并清空结果。
- **验证**：前端 typecheck/build 通过；浏览器逐页验证任务、日程、会议、邮件、审批（智能填单/快捷意见/委托）、个人中心、系统管理、通讯录、费控、电子签章、知识库、采集源、公文助手、便签、计划、讨论与已办日期范围的行内校验与交互，Esc 关闭弹窗、日程结束时间自动顺延、通讯录 datalist 联想均正常；测试数据已清理并恢复演示数据基线。

---

### 4.26 AI 一句话生成审批流、AI 邮件助手与全局搜索扩展（本次追加）

1. **AI 一句话生成审批流**（`WorkflowGenerationService` + `POST /api/workspace/process-templates/ai-generate`）
   - 在「流程设计 → 新建流程模板」输入一句话需求，自动生成流程名称、分类、说明、动态表单字段、审批人与可视化流程图（`start / approve / joint / condition / auto / cc / message / end`），直接回填模板编辑器并可打开设计器继续拖拽调整。
   - LLM 路径：提示词 `workflow_gen`（可在提示词版本管理中 A/B 评测）要求输出结构化 JSON，并附带完整示例；生成结果经 `sanitizeWorkflow` 修复后交给 `WorkflowService.normalize` 校验——节点类型别名归一化（approval→approve、decision→condition 等）、审批人令牌归一化（`deptleader:部门名称`→`leader`、`role:财务经理`→`deptleader:财务部` 等）、按节点名称解析 target/defaultTarget/expressionTarget、补全缺失的开始/结束节点与悬空连线、剔除不支持的节点类型并旁路其连线、条件分支缺少条件时回退。
   - 语义校验：条件分支必须包含条件或表达式、流程至少包含一个审批/自动节点，否则判定草稿无效并降级。
   - 规则降级：中文规则解析支持阈值（超过/以上/以下/不超过/低于…）、区间（1000 到 5000 元）、否则/其余默认分支、加/再/并 追加审批（如「3 天以上部门经理，超过 5 天加总经理」）、会签/或签/依次审批、抄送/通知、具体审批人与角色/部门令牌，生成后同样经过 `normalize` 校验。
2. **AI 邮件助手**（`MailAssistantService` + `POST /api/workspace/mail/{id}/ai-assist`）
   - 邮件详情抽屉一键生成摘要、待办事项（含截止日期识别）与建议回复；每条待办可一键创建为任务（带入截止日期、指派当前用户），建议回复可一键填入回复邮件。
   - LLM 路径提示词 `mail_assist` 输出 `{summary, todos, reply}`；不可用时降级为规则提取（动作关键词识别、日期解析：`yyyy-MM-dd`、`M月D日`、今天/明天/后天、本周/下周X、N 天内）。
3. **全局搜索扩展**（`GET /api/workspace/search`）
   - 在任务、审批、通知、联系人、邮件、便签、讨论、计划、文件之外，新增知识库（按角色过滤）、会议、日程、流程模板四组结果，⌘K 命令面板同步展示。
4. **测试**：新增 `WorkflowGenerationServiceTest`（11 个用例：请假追加阈值、采购区间分支、否则默认分支、依次审批与抄送、具体审批人、LLM 草稿采用、别名与名称目标修复、不支持节点旁路、悬空审批节点修复、无效草稿降级、空描述拒绝）与 `MailAssistantServiceTest`（5 个用例：规则摘要与待办/截止日期、无待办邮件、LLM 分析、LLM 失败降级、邮件不存在），后端单测总数 118。

### 4.27 开放 API、个人访问令牌与操作审计日志（本次追加）

1. **开放 API（`/api/open/v1/**`）**（`OpenApiController` + `ApiTokenService`）
   - 个人访问令牌：`ai_api_token` 表（用户、名称、前缀、SHA-256 哈希、权限范围、过期时间、最近使用、吊销时间）；令牌格式 `oasys_pat_` + 32 字节随机数 Base64URL，明文只在创建时返回一次；权限范围 `read` / `write` / `approve`（勾选写入或审批自动包含读取），有效期 30 / 90 / 365 天或永不过期。
   - 认证：`Authorization: Bearer <token>`；缺失、格式错误、无效、已吊销、已过期、账号冻结返回 401；权限不足返回 403；每次成功认证更新 `last_used_at`。
   - 接口：`GET /openapi.json`（OpenAPI 3.0 文档）、`GET /me`、`GET /tasks`、`POST /tasks`、`GET /approvals/pending`、`GET /approvals/mine`、`POST /approvals/{id}/approve`、`GET /notices`、`GET /schedules`、`POST /schedules`、`GET /contacts`；全部委托给 AI 助理同款领域工具（`get_my_profile`、`get_my_tasks`、`create_task`、`get_pending_approvals`、`get_my_processes`、`approve_process`、`search_notices`、`get_my_schedule`、`create_schedule`、`search_contacts`），保证业务规则、权限与副作用一致。
   - 会话拦截器排除 `/api/open/**`，开放接口不依赖浏览器会话；令牌创建/吊销入口在「个人中心 → 个人访问令牌（开放 API）」，文档见 `docs/open-api.md`。
2. **操作审计日志**（`OperationLogService` + `ai_operation_log` 表）
   - 记录字段：操作人（ID 与姓名）、模块、动作、对象、详情、IP（支持 `X-Forwarded-For` / `X-Real-IP`）、时间；字段超长自动截断，记录失败不影响业务。
   - 覆盖范围：用户管理（创建/更新/冻结/解冻/删除）、部门管理、职位管理、角色管理、工具权限（保存/重置）、流程模板（创建/更新/删除/发布版本/回滚版本/迁移实例）、流程实例（批量终止/批量转办）、提示词版本（创建/更新/删除）、API 令牌（创建/吊销）。
   - 查询：`GET /api/workspace/admin/operation-logs`（仅管理员），支持模块筛选、关键词搜索（操作人/动作/对象/详情）与分页；前端「系统管理 → 操作审计」页签展示。
3. **顺带修复**：角色创建/更新时 `role_value` 按整数解析，避免非数字输入触发 500。
4. **测试**：新增 `ApiTokenServiceTest`（8 个用例：创建与权限归一化、默认只读与未命名、认证与最近使用、缺失/无效令牌、吊销、过期、冻结账号、列表状态）与 `OperationLogServiceTest`（4 个用例：记录与操作人、超长截断、数据库异常容错、筛选分页与模块列表），后端单测总数 130。

### 4.28 实时通知推送（SSE）、CSV 导出与日历 ICS 订阅（本次追加）

1. **实时通知推送**（`NotificationStreamService` + `NotificationStreamController` + `GET /api/workspace/events`）
   - `SseEmitter` 注册表按用户维护连接（30 分钟超时，`EventSource` 到期自动重连）；订阅时立即推送 `connected` 事件与完整快照。
   - `@Scheduled(fixedDelayString = "${ai.stream.poll-ms:5000}")` 定时比较每用户快照指纹（未读通知数、待办任务数、待审批数、逾期任务数、最新通知 ID），仅在变化时推送 `update` 事件；空闲连接每 25 秒发送 `ping` 心跳，发送失败自动摘除连接并清理用户状态。
   - 快照复用 `BriefingService.collect` 与顶栏 `me()` 相同的统计口径（未读通知、待办任务、待审批、逾期任务），并附带最新通知标题与时间，保证实时角标与 `me()` 完全一致。
   - 前端 `Layout` 在登录后建立 `EventSource('/api/workspace/events')`：收到 `connected`/`update` 调用 `refreshMe()` 刷新侧边栏与铃铛角标；当 `latestNoticeId` 比上次更大时弹出「新通知：<标题>」toast；铃铛右下角以绿色呼吸圆点表示实时连接状态（`title` 提示「实时通知已连接」）。
2. **CSV 导出**（`ExportService` + `ExportController` + `CsvUtil`）
   - 接口：`GET /api/workspace/export/tasks?status=`、`GET /api/workspace/export/approvals?scope=pending|mine&status=`、`GET /api/workspace/export/done?type=&status=&keyword=&from=&to=`。
   - 输出 RFC 4180 转义（逗号、分号、引号、换行自动加引号并双写引号）、UTF-8 BOM 与 CRLF 行尾（Excel / WPS 直接打开不乱码），并对以 `=` `+` `-` `@` 开头的单元格做公式注入中和（前置 `'`）。
   - 任务导出与 `get_my_tasks` 同口径（我发布的 + 我负责的，支持全部/未完成/各状态筛选）；审批导出区分「待我审批」（`aoa_reviewed` 待审 + 流程开启）与「我发起的」；已办导出复用消息中心 `done()` 分页聚合（我审批的 / 我发起的 / 已完成任务），自动翻页拉全量。
   - 响应带 `Content-Disposition: attachment; filename="tasks.csv"; filename*=UTF-8''...`；前端在任务、审批、已办三处页面头部/筛选行提供「导出 CSV」按钮，导出参数与当前筛选保持一致。
3. **日历 ICS 订阅**（`ExportService.calendarIcs` + `CalendarFeedController`）
   - `GET /api/workspace/calendar.ics?download=1`（会话）：输出个人日程、共享日程（`aoa_schedule_user`）与本人组织/参会的会议（`ai_meeting`），遵循 RFC 5545：UTC 时间、`UID`/`DTSTAMP`/`SUMMARY`/`DESCRIPTION`/`LOCATION`、文本转义、75 字节折行、`REFRESH-INTERVAL:PT1H`。
   - `POST /api/workspace/calendar/subscription`（会话）：轮换名为「日历订阅」的只读个人访问令牌（365 天有效，旧令牌自动吊销），返回 `/api/calendar/feed.ics?token=oasys_pat_...` 订阅地址，并写入操作审计。
   - `GET /api/calendar/feed.ics?token=...`（无需会话，拦截器排除 `/api/calendar/**`）：校验令牌有效性与 `read` 权限，失效返回 401 JSON 提示；供 Outlook / Apple 日历 / Google 日历定时拉取。
   - 前端「日程」页头部新增「订阅日历」按钮，弹窗内提供「下载 .ics 文件」与「生成订阅地址 → 复制订阅地址（含有效期提示）」。
4. **测试**：新增 `ExportServiceTest`（8 个用例：CSV 转义、公式中和、BOM 与 CRLF、任务导出筛选与转义、待审批/我发起的审批导出、已办分页聚合、ICS 内容与折行、任务状态筛选语义）与 `NotificationStreamServiceTest`（6 个用例：订阅推送初始快照、仅变化时推送 update、新通知触发 update、发送失败摘除连接、统计失败降级、指纹仅随业务字段变化），后端单测总数 144。

### 4.29 AI 个人长期记忆与系统监控（本次追加）

1. **AI 个人长期记忆**（`MemoryService` + `MemoryController` + `ListMemoriesTool` / `SaveMemoryTool`）
   - 表 `ai_user_memory`（`SchemaMigration` 幂等创建）：用户、内容、来源（`manual` / `assistant`）、创建/更新时间，按 `(user_id, updated_at)` 建索引；每人最多 50 条、单条 200 字，空白压缩、重复内容自动去重并刷新时间，所有读写按 `user_id` 归属校验。
   - 工具：只读 `list_my_memories`（查看长期记忆）与写工具 `save_memory`（需用户确认，`describeAction` 生成「保存长期记忆：<内容>」确认摘要）；写入时来源标记为「AI 助理」。
   - 提示词注入：`AiAgentService.runLoop` 每轮对话把最近 10 条记忆（总长 ≤ 1000 字）作为「用户长期记忆」区块追加到系统提示词末尾，要求模型自然参考且不得编造；无记忆或数据库异常时静默跳过。
   - 接口：`GET /api/workspace/memories`、`POST /api/workspace/memories`、`DELETE /api/workspace/memories/{id}`、`DELETE /api/workspace/memories`；前端「个人中心 → AI 记忆」卡片支持新增（回车提交、必填与 200 字校验）、列表（内容 / 来源徽标 / 更新时间）、单条删除与清空全部。
2. **系统监控与可观测性**（`SystemMonitorService` + `SystemMonitorController` + `JobRuns` + `LogBuffer` + `LogBufferAppender`）
   - `GET /api/workspace/admin/system-status`（仅 `role_id <= 4` 管理员）：应用信息（运行时长、启动时间、版本、Java/OS、CPU 核数、线程数、堆内存已用/最大/占比）、数据库（`SELECT 1` 连通性、查询延迟、用户/流程/任务/通知/AI 会话/工具调用数据量）、实时连接（`NotificationStreamService` 在线用户数与 SSE 连接数）、AI 今日用量（调用次数、Token、成功率、成本、最近调用时间与累计调用）、定时任务列表与最近告警日志。
   - 定时任务可观测：`JobRuns` 内存注册表记录每个任务最近运行时间、成功/失败、结果摘要与耗时；`PushService`（每日简报推送、待办提醒推送）、`CollectService`（智能采集）、`WorkflowService`（工作流超时扫描）与 `NotificationStreamService`（实时通知轮询）均已埋点，未运行的任务显示「尚未执行」。
   - 告警日志缓冲：`LogBuffer` 环形缓冲保留最近 50 条 WARN/ERROR 日志（时间、级别、短类名、截断消息），Logback `LogBufferAppender` 挂在 root 上采集，应用内异常写入不影响日志系统。
   - 前端「系统管理 → 系统监控」页签：顶部状态徽标（运行中/版本/OS/Java/核数与线程/采集时间）、四张统计卡（堆内存含进度条、数据库延迟、实时连接、AI 今日用量）、关键数据量徽标、定时任务表格（任务/调度/最近运行/状态/结果/耗时）与最近告警日志表格，空态说明保留条数。
3. **测试**：新增 `MemoryServiceTest`（9 个用例：空值与超长校验、空白压缩与默认来源、去重、50 条上限、归属校验删除与清空、列表来源标签与时间格式、提示词块为空/格式化、最多 10 条、数据库异常降级）、`SystemMonitorServiceTest`（5 个用例：全部分区字段、任务运行记录展示、数据库故障降级、告警日志展示、运行时长文案）、`LogBufferTest`（4 个用例：级别过滤、倒序与短类名、容量与条数上限、消息截断与换行归一）与 `JobRunsTest`（3 个用例：记录与未知任务、覆盖与截断、空名称忽略），后端单测总数 165。

### 4.30 通知公告中心（发布、实时推送与已读统计）（本次追加）

1. **数据模型**：`SchemaMigration` 幂等创建 `ai_announcement`（`notice_id`、`publisher_id`、`target_type`（all/dept/users）、`target_desc`、`priority`（normal/important/urgent）、`created_at`）并将 `aoa_notice_list.content` 升级为 `MEDIUMTEXT`（原 `VARCHAR(255)` 无法容纳长公告）；公告正文复用 `aoa_notice_list`，接收人复用 `aoa_notice_user_relation`，因此公告天然进入消息中心、顶栏角标与 SSE 实时推送。
2. **发布与权限**（`AnnouncementService.publish` + `AnnouncementController`）
   - 仅管理员（`role_id <= 4`）可发布、查询推送对象；标题必填且 ≤100 字、正文必填且 ≤2000 字；重要程度映射 `aoa_notice_list.status_id`（一般 14 / 重要 15 / 紧急 16），`type_id = 10`（公告），支持置顶 `is_top`。
   - 推送范围：`all` 解析全部未冻结用户；`dept` 按部门 ID 解析成员并校验部门存在，`target_desc` 记录部门名称；`users` 校验成员存在且未冻结，`target_desc` 记录姓名或人数；接收人去重后批量写入 `aoa_notice_user_relation`（未读）；发布成功写入操作审计（模块「通知公告」，动作「发布公告」）。
   - 推送对象接口 `GET /api/workspace/announcements/targets` 返回部门（含人数）与在职成员（姓名/部门/职位），供前端选择器使用。
3. **公告列表、已读统计与删除**
   - `GET /api/workspace/announcements?keyword=`：管理员可见全部公告及 `targetCount` / `readCount` / `readRate`，普通成员仅见推送给自己且带个人已读状态；每条公告返回 `recipient` 标记（当前用户是否为接收人），非接收人不显示未读标记也不触发已读请求；`canManage = 管理员或发布人`。
   - `GET /api/workspace/announcements/{id}`：仅管理员或发布人可查看，返回已读率、已读成员列表与未读成员列表（含部门）；`DELETE /api/workspace/announcements/{id}`：仅管理员或发布人可删除，级联删除 `aoa_notice_user_relation`、`aoa_notice_list` 与 `ai_announcement` 并写入操作审计。
   - 已读状态复用现有 `POST /api/workspace/notices/{id}/read`，阅读后同步刷新顶栏角标与列表已读率。
4. **前端「通知公告」页面**（`/announcements`，侧边栏「工作」分组）：公告卡片列表（置顶/重要程度/未读徽标、发布人、时间、推送范围、正文预览与展开、管理员已读率进度条）；「发布公告」弹窗（标题、正文含字数统计、重要程度、置顶、推送范围单选 + 部门/成员复选选择器，成员支持按姓名/部门/职位搜索）；「已读统计」弹窗（已读率进度条、未读/已读双页签人员列表）；删除二次确认。发布后在线成员在 5 秒内经 SSE 收到角标更新与「新通知：<标题>」toast。
5. **测试**：新增 `AnnouncementServiceTest`（9 个用例：非管理员与非法输入校验、全员发布写入公告/接收关系/公告元数据、按部门推送与部门不存在校验、指定成员跳过冻结用户与范围描述、重要程度与置顶映射、管理员/成员列表权限与已读率、已读统计明细与权限、删除权限与级联清理、推送对象列表），后端单测总数 174；顺带修复 `MailAssistantServiceTest` 中「12月31日」推断当前年份导致的跨年日期脆弱断言。

### 4.31 任务看板（Kanban）与任务状态流转（本次追加）

1. **后端状态流转接口**（`MessageCenterService.changeTaskStatus` + `MessageCenterController`）
   - 新增 `POST /api/workspace/tasks/{id}/status`，请求体接受 `{ "status": "进行中" }` 或 `{ "statusId": 5 }`；状态名支持 新任务 / 已接收 / 进行中 / 已提交 / 已完成，数字对应 `aoa_status_list` 3–7，非法值返回「不支持的任务状态，可选：新任务 / 已接收 / 进行中 / 已提交 / 已完成」。
   - 复用 `updateTaskStatus` 做归属与状态校验：仅任务接收人（或发布人/管理员按原规则）可流转，已完成任务不可重开（「已完成的任务不能重新打开」）；流转成功后写 `aoa_task_logger`（「状态变更为「X」」）并更新 `aoa_task_list.modify_time`，完成时沿用原有逻辑通知发布人；返回 `statusId` / `status` / `message`（「任务状态已更新为「X」」）。
   - `GET /api/workspace/tasks` 支持 `status` 与 `limit` 参数（前端看板按需拉取 50 条）。
2. **前端任务看板**（`Tasks.tsx` + `styles.css`）
   - 工具栏右侧「列表 / 看板」视图切换，选择结果写入 `localStorage.oasys_tasks_view`；看板保留顶部状态页签、搜索与「导出 CSV / 新建任务」。
   - 五列看板：新任务（待接收）/ 已接收（已确认）/ 进行中（处理中）/ 已提交（待验收）/ 已完成（已交付），列头显示彩色徽标、说明与任务计数；空列显示虚线拖放区「拖动任务到此列」；存在「已取消」任务时自动追加不可拖拽的第六列。
   - HTML5 拖拽：`dragstart` 记录任务与来源列，`dragover` 高亮目标列（`.kanban-col.drag-over`），`drop` 先做乐观更新再调用状态接口，成功后静默刷新列表并 toast 提示，失败则回滚并 toast 报错；已完成列卡片不可拖出。
   - 卡片展示标题、任务类型、逾期徽标、负责人与截止时间，列宽 `flex: 1 0 208px`，1600px 桌面宽度下五列完整可见，窄屏横向滚动。
3. **测试与验证**
   - `MessageCenterServiceTest` 新增 5 个用例（不支持状态与 null/越界状态 ID、按名称流转并写日志、数字状态 ID 流转、已完成不可重开、非接收人无权操作），后端单测总数 179。
   - API 实测：任务 33 按 新任务 → 进行中 → 已提交 → 新任务 流转成功，非法状态与已完成任务被拒；浏览器实测看板五列渲染、合成 `DragEvent` 拖拽「新任务 → 进行中」出现列高亮与 toast「任务状态已更新为「进行中」」并同步列计数，再拖回「新任务」成功；验证后已恢复演示任务状态、`modify_time` 并清理测试日志与登录记录。

### 4.32 AI 周报（工作复盘）与周数据聚合（本次追加）

1. **数据模型**：`SchemaMigration` 幂等创建 `ai_weekly_report`（`id`、`user_id`、`week_start` DATE、`week_end` DATE、`title`、`summary`、`content` MEDIUMTEXT、`stats_json`、`generated_by`（ai/rule）、`created_at`，索引 `(user_id, week_start)`）；同一用户同一自然周只保留最新一份（重新生成先删后插）。
2. **周数据聚合**（`WeeklyReportService.collect`）：以自然周（周一 00:00 至下周一 00:00，按 Asia/Shanghai）为窗口，直接查询真实业务表：
   - 完成任务（`aoa_task_list.status_id = 7` 且 `modify_time` 落在窗口内、接收人为当前用户，附发布人与截止时间）；
   - 待办任务（`aoa_task_user` 关联、`status_id IN (3,4,5,6)`，计算是否逾期并统计逾期数）；
   - 我发布的任务（`task_push_user_id` 且 `publish_time` 在窗口内的计数）；
   - 处理审批（`aoa_reviewed` 关联 `aoa_process_list`，`status_id IN (25,26)` 且 `reviewed_time` 在窗口内，区分批准/驳回与审批意见）；
   - 我发起的申请（`aoa_process_list.process_user_id` 且 `apply_time` 在窗口内，映射状态名）；
   - 会议（`ai_meeting` 中我组织或参会且 `start_time` 在窗口内）与日程（`aoa_schedule_list` 本人或共享且 `start_time` 在窗口内）。
   - 汇总为 `stats`（10 项计数）与 `sections`（6 组明细），单条查询失败只记录告警并降级为空列表。
3. **周报生成与降级**（`generate`）：按 `weekStart`（任意属于目标周的日期，缺省本周，格式非法返回「周起始日期格式应为 yyyy-MM-dd」）归一化到周一；模型已配置时经 `PromptService.choose("weekly", 默认提示词)` 取系统提示词（新增「AI 周报」场景，可版本化与 A/B 评测）并调用 `LlmClient.chat` 生成固定三节 Markdown（本周成果 / 进行中与风险 / 下周计划），失败或未配置时由规则模板根据真实数据拼装（含逾期优先、流转中申请跟进等建议），`summary` 为确定性统计摘要；落库并返回 `report`（含 id、标题、摘要、正文、统计、generatedBy、createdAt）。
4. **接口**（`WeeklyReportController`，`/api/workspace/weekly-reports`）
   - `GET /preview?weekStart=`：返回周期、`current` 标记、`stats`、`sections` 以及该周已保存的 `report`（没有则为 null），前端无需生成即可看到统计与明细；
   - `POST`（body `{weekStart}`）：生成并保存周报，返回与 preview 同构的结果（`report` 为新报告）；
   - `GET ?limit=`：历史周报列表（周期、标题、摘要、generatedBy、createdAt），`GET /{id}`：查看本人周报详情（含统计），`DELETE /{id}`：仅本人可删除。
5. **AI 助理工具**：新增 `generate_weekly_report`（只读生成类，无需确认），参数 `weekStart`，调用同一 `generate` 方法，工具总数 19 → 20；工具权限矩阵自动包含该工具。
6. **前端「AI 周报」页面**（`/weekly-report`，侧边栏「工作」分组、⌘K 命令面板）：顶部「本周 / 上周 / 日期选择 + 周期文案」、4 个统计卡（完成任务含我发布数、待办任务含逾期数、审批处理含批准/驳回、会议与日程）、周报卡片（标题、AI 撰写/规则模板徽标与时间、摘要高亮、Markdown 正文渲染、复制与下载 Markdown、未生成时显示空态与「生成周报」按钮）、已完成任务 / 待办与逾期 / 审批处理 / 会议与日程 / 我发起的申请明细卡片、右侧历史周报列表（当前周高亮、点击切换、删除二次确认）。
7. **测试与验证**：新增 `WeeklyReportServiceTest`（6 个用例：周数据聚合与逾期识别、模型未配置时规则模板落库与回读、模型配置时 AI 撰写与提示词记录、非法日期校验、空周仍产出可用周报、历史列表/详情/删除归属校验），后端单测总数 179 → 185。真实环境验证：`/api/health` UP 后 `ai_weekly_report` 自动建表；preview 返回本周 2 项逾期待办；POST 生成（`generatedBy: ai`，标题「工作周报（2026-12-28 ~ 2027-01-03）」）与浏览器「重新生成周报」按钮均成功并覆盖同周记录；非法 `weekStart` 返回格式提示；工具权限接口返回 20 个工具且包含 `generate_weekly_report`；验证后已清理测试周报、测试登录记录与测试模型调用记录。

### 4.33 任务协作：子任务、评论、流转日志与 AI 拆解（本次追加）

1. **数据模型**：`SchemaMigration` 幂等创建 `ai_task_subtask`（`id`、`task_id`、`title`、`done`、`sort_order`、`created_by`、`created_at`、`done_at`，索引 `task_id`）与 `ai_task_comment`（`id`、`task_id`、`user_id`、`content`、`created_at`，索引 `task_id`）。
2. **服务**（`TaskCollabService` + `TaskCollabController`，`/api/workspace/tasks/{id}/...`）
   - 权限：任务接收人（`aoa_task_user`）、发布人（`task_push_user_id`）与管理员（`role_id <= 4`）可查看详情、操作子任务与评论；任务不存在返回「任务不存在」，越权返回「无权查看该任务 / 无权操作该任务 / 无权评论该任务」。
   - `GET /{id}/detail`：一次返回任务信息（状态名、类型名、发布人、负责人、截止、描述）、子任务列表（含创建人与完成时间）、进度 `{total, done}`、评论列表（含作者与时间，最多 100 条）、流转日志（`aoa_task_logger` 最近 30 条）与 `isAdmin`。
   - 子任务：`POST /{id}/subtasks`（标题必填 ≤100 字，单任务上限 20 个，自动递增 `sort_order`）、`POST /{id}/subtasks/{subtaskId}/toggle`（可显式传 `done` 或自动取反，写 `done_at`）、`DELETE /{id}/subtasks/{subtaskId}`，均返回最新子任务与进度。
   - AI 拆解：`POST /{id}/subtasks/ai` 以任务标题、描述、截止时间构造提示词（新增 `task_breakdown` 场景，可版本化评测），要求模型输出 3–5 个可执行子任务 JSON 数组并解析去重；模型未配置或失败时降级规则模板（按描述换行/分号/句号切分，最多 4 条；描述为空时生成「梳理需求与交付标准 / 收集资料与数据 / 执行并产出初稿 / 自查后提交成果」四步）；跳过与已有子任务重名的条目并遵守 20 个上限，返回 `generatedBy`（ai/rule）。
   - 评论：`POST /{id}/comments`（必填 ≤500 字）、`DELETE /{id}/comments/{commentId}`（仅作者本人或管理员，否则「只能删除自己的评论」）。
3. **前端**（`TaskDetailDrawer` 组件 + `Tasks.tsx` 集成）
   - 列表行新增「详情」按钮，看板卡片标题可点击打开详情抽屉（`Drawer` 新增 `wide` 属性，宽度 560px）。
   - 抽屉内容：任务标题与状态/类型徽标、发布人/负责人/截止元信息、描述块；子任务区（完成数 `done/total`、渐变进度条、勾选动画、完成时间、删除、「AI 拆解」按钮、回车快速添加输入框）；评论区（文本域 + 发布按钮、头像首字、作者与时间、本人或管理员可见删除）；流转日志时间线。
4. **测试与验证**：新增 `TaskCollabServiceTest`（7 个用例：任务不存在与越权校验、详情聚合子任务/评论/日志/进度、子任务校验与 20 个上限、勾选与删除、AI 拆解 JSON 去重与提示词记录、模型不可用时规则降级（描述拆解与通用四步）、评论校验与删除归属），后端单测总数 185 → 192。真实环境验证：重启后自动建表；`GET /tasks/33/detail` 返回任务与空清单；浏览器在「哈哈哈」任务抽屉中添加子任务、点击「AI 拆解」生成 5 个子任务（模型返回，共 7 个）、勾选 2 个子任务进度条 29%、发布评论、删除评论与子任务均成功并 toast 提示；验证后已清理测试子任务、评论、模型调用记录与登录记录。

### 4.34 日程月历与日程维护（本次追加）

1. **服务与接口**（`ScheduleService` + `ScheduleController`，`/api/workspace/schedules`）
   - `GET /month?month=yyyy-MM`（缺省当前月，按 Asia/Shanghai；格式非法返回「月份格式应为 yyyy-MM」）：以当月 1 日 00:00 至下月 1 日 00:00 为窗口，查询本人日程与共享给本人的日程（`aoa_schedule_list` 左连 `aoa_schedule_user`、`aoa_status_list`、`aoa_user`），返回 `month`、`monthLabel`（如 2027年1月）、`firstDay`、`lastDay`、`today` 与日程数组；每条含 `id`、`title`、`startTime`、`endTime`、`description`、`priority`（一般/重要/紧急，缺省按状态 ID 27/28/29 映射）、`owner`、`ownerId`、`shared`（非本人发布）、`editable`（本人发布）、`remind`。
   - `PUT /{id}`：仅日程所有者可修改（否则「只能修改自己的日程」/「日程不存在」）；校验标题必填 ≤100 字、开始时间必填、结束时间晚于开始时间、描述 ≤255 字、优先级只能是一般/重要/紧急（通过 `aoa_status_list` 解析状态 ID，失败回退内置映射），支持同时更新 `is_remind`；返回「日程已更新」与最新日程。
   - `DELETE /{id}`：仅所有者可删除（否则「只能删除自己的日程」/「日程不存在」），删除日程后同步清理 `aoa_schedule_user` 中的共享关系。
2. **前端日程页升级**（`Schedule.tsx`）
   - 新增「列表 / 日历」视图切换（偏好存 `localStorage.oasys_schedule_view`，默认日历）；页头描述在日历视图显示「月历：2027年1月，共 N 项日程（含共享日程）」。
   - 月历：顶部「上个月 / 下个月 / 今天」导航与优先级图例（一般蓝 / 重要黄 / 紧急红）；周一开头的 7 列网格（按当月首日偏移补齐前后月日期，整行属于下月时裁剪为 5 行），今天以蓝色圆形高亮，选中日期蓝色描边；每格最多显示 3 条日程色条（按优先级着色、共享日程左侧虚线）与「+N 更多」，点击相邻月份日期自动切换月份并加载。
   - 当日面板：显示「选中日期 周几 · N 项日程」与「在此日新建」按钮，列出该日全部日程（时间段、标题、优先级徽标、共享来源徽标、提醒徽标、起止时间与描述）；本人日程提供编辑（铅笔）与删除（垃圾桶，二次确认）按钮，跨多日日程在覆盖的每一天都会显示。
   - 新建与编辑共用同一弹窗：编辑时回填标题、起止时间、描述、优先级、提醒并调用 `PUT`，保存后若日期跨月自动切换到目标月份；新建支持从选中日期预填 09:00–10:00。
3. **测试与验证**：新增 `ScheduleServiceTest`（5 个用例：月视图本人与共享日程映射、默认当前月与非法月份格式、编辑归属与字段校验、删除归属与共享关系清理、空月份处理），后端单测总数 192 → 197。真实环境验证：`GET /month?month=2027-01` 返回空列表且非法格式报错；为李明创建 4 条 2027 年 1 月日程后浏览器打开日程页默认月历，4 条日程按优先级显示色条与计数；点击 1 月 8 日打开当日面板，点击铅笔修改标题为「客户需求评审（终版）」并保存（toast「日程已更新」，日历色条与当日面板同步更新）；删除「部门周例会」（toast「日程已删除」，日历与页头计数降为 3 项）；验证后已删除测试日程并恢复登录记录基线。

### 4.35 考勤补卡申请与审批（本次追加）

1. **数据模型**：`SchemaMigration` 幂等创建 `ai_attendance_fix`（`id`、`user_id`、`fix_date` DATE、`fix_time` VARCHAR(5)、`fix_type`（上班/下班）、`reason` VARCHAR(500)、`status`（pending/approved/rejected）、`approver_id`、`approver_name`、`approve_comment` VARCHAR(255)、`approved_at`、`created_at`，索引 `(user_id, fix_date)` 与 `status`）。
2. **服务与接口**（`AttendanceFixService` + `AttendanceFixController`，`/api/workspace/attendance-fixes`）
   - `POST`：校验补卡日期（必填、`yyyy-MM-dd`、不晚于今天、限最近 30 天）、补卡时间（`HH:mm`）、补卡类型（上班/下班，缺省上班）、补卡原因（必填 ≤500 字）；同一用户同一日期同一类型已有待审批或已通过申请时拦截（「该日期已存在待审批或已通过的补卡申请」）；写入 `pending` 并返回「补卡申请已提交」与申请详情。
   - `GET`：返回我的补卡申请（按日期倒序，最多 50 条）、`pendingCount`、`canApprove`（`role_id <= 4`）；管理员额外返回 `pendingApprovals`（全部待审批，按提交时间升序，附申请人、部门）与 `processedApprovals`（最近 20 条已处理）。
   - `POST /{id}/approve`（body `{approve, comment}`）：仅管理员可审批（「仅管理员可审批补卡申请」）；申请不存在/已处理分别提示；禁止审批自己的申请（「不能审批自己的补卡申请」）；审批意见 ≤255 字；更新状态、审批人姓名与时间并返回「已通过补卡申请 / 已驳回补卡申请」。
   - `DELETE /{id}`：仅申请人可撤回且仅限待审批（「补卡申请不存在或无权撤回」「只能撤回待审批的补卡申请」），撤回即删除记录并返回「补卡申请已撤回」。
3. **AI 助理工具**：新增 `request_attendance_fix`（写工具，需用户确认），参数 `fix_date`、`fix_time`、`fix_type`、`reason`，复用 `submit` 校验与落库，返回「已提交补卡申请：日期 时间（类型）」，工具总数 20 → 21（13 只读 + 8 写）。
4. **前端考勤页升级**（`Attendance.tsx`）：页头新增「刷新」与「补卡申请」主按钮（弹窗含日期、时间、类型、原因与行内校验）；「我的补卡申请」卡片展示状态徽标（待审批黄 / 已通过绿 / 已驳回红）、原因、提交时间、审批人与意见，待审批可撤回；管理员额外展示「待我审批的补卡」卡片（申请人、部门、类型与时间、原因、提交时间，通过/驳回按钮打开审批意见弹窗）与「最近已处理」列表。
5. **测试与验证**：新增 `AttendanceFixServiceTest`（6 个用例：字段与日期校验、提交与重复拦截、我的列表与管理员审批队列、管理员权限与本人回避、通过与驳回状态更新、撤回权限与状态限制），后端单测总数 197 → 203。真实环境验证：重启后自动建表；无双（role 5）提交 2 条补卡、未来日期与错误时间格式被拒、重复申请被拦截，浏览器弹窗提交第 3 条后 toast「补卡申请已提交」并撤回（toast「补卡申请已撤回」）；李明（role 4）考勤页出现「待我审批的补卡」队列，弹窗填写意见通过（toast「已通过补卡申请」），再次审批提示「该申请已处理」，无双尝试审批提示「仅管理员可审批补卡申请」；验证后已清理测试补卡与登录记录。

### 4.36 审批讨论：流程评论与参与人通知（本次追加）

1. **数据模型**：`SchemaMigration` 幂等创建 `ai_process_comment`（`id`、`process_id`、`user_id`、`content` VARCHAR(1000)、`created_at`，索引 `process_id`）。
2. **服务与接口**（`ProcessCommentService` + `ProcessCommentController`，`/api/workspace/processes/{processId}/comments`）
   - 访问控制：流程申请人（`process_user_id`）、审批人（`aoa_reviewed` 中未删除记录）、工作流处理人（`ai_workflow_task.assignee_id`）与管理员（`role_id <= 4`）可查看与评论；流程不存在返回「流程不存在」，越权返回「无权查看该流程讨论 / 无权评论该流程」。
   - `GET`：返回评论列表（按时间正序，含作者姓名与时间，最多 200 条）、总数与 `canManage`（是否管理员）。
   - `POST`：评论必填且 ≤500 字；写入后向其他参与人（申请人 + 去重后的全部审批人，排除评论者本人）推送站内通知：写入 `aoa_notice_list`（标题「【审批讨论】<流程名>」，正文「<评论人> 在「<流程名>」下评论：<内容前 80 字>」，`type_id = 15`）并为每位接收人写入 `aoa_notice_user_relation`（未读），自动进入消息中心、顶栏角标与 SSE 实时推送；通知失败不影响评论落库。
   - `DELETE /{commentId}`：仅评论作者或管理员可删除（否则「只能删除自己的评论」），评论不存在返回「评论不存在」。
3. **前端**（`Approvals.tsx` 流程进度抽屉）：打开「流程进度」时并行加载评论；在审批进度时间线下方新增「讨论」卡片（标题 + 评论数徽标、文本域 + 「发布」按钮、评论列表复用任务协作的头像/作者/时间/内容样式、本人或管理员可见删除图标并二次确认）；发布与删除均以返回列表刷新并 toast 提示。
4. **测试与验证**：新增 `ProcessCommentServiceTest`（5 个用例：流程不存在与访问权限校验、评论校验与其他参与人通知（排除评论者）、越权评论拦截、评论列表与管理员标记、删除归属与管理员越权删除），后端单测总数 203 → 208。真实环境验证：重启后自动建表；无双（role 5）在「我发起的」中打开「试试」流程进度抽屉，讨论区发布评论（toast「评论已发布」），数据库写入评论 1 条并生成站内通知「【审批讨论】试试」推送给 2 位参与人（评论者本人未收到）；点击删除图标（toast「评论已删除」）后评论清零；验证后已清理测试通知、接收关系与登录记录。

### 4.37 AI 助理任务状态流转与日程改期/取消工具（本次追加）

1. **`update_task_status`（写工具，需确认）**：参数 `status`（必填，枚举 新任务/已接收/进行中/已提交/已完成）、`task_id`、`title`（标题关键词）。已知任务 ID 时直接调用 `MessageCenterService.changeTaskStatus`；否则复用 `TaskQueryTool` 查询当前用户相关任务并按标题关键词匹配唯一任务——无匹配返回「没有找到匹配的任务，请提供任务标题或任务 ID」，多个匹配返回候选标题列表提示提供更精确关键词或 ID；状态非法返回「任务状态只能是：…」；服务端失败（如已完成不可重开、无权操作）原样透传为工具错误；成功返回「<状态消息>：任务 #ID 或「标题」」。
2. **`reschedule_schedule`（写工具，需确认）**：参数 `schedule_id` / `title`（定位本人日程）、`start_time`、`end_time`、`description`、`priority`。`ScheduleService.resolveOwnSchedule` 统一解析：按 ID 校验存在与归属（「只能操作自己的日程」），按标题在本人日程中模糊匹配，唯一则返回摘要，多个列出候选，无匹配返回提示；改期时若只传 `start_time` 则按原日程时长推算新的 `end_time`（默认 60 分钟），时间格式错误提示「开始时间格式应为 yyyy-MM-dd HH:mm」，优先级仅允许 一般/重要/紧急，最终复用 `ScheduleService.update` 落库与校验。
3. **`cancel_schedule`（写工具，需确认）**：同样通过 `resolveOwnSchedule` 定位本人日程后调用 `ScheduleService.delete`（含共享关系清理），成功返回「已取消日程：「标题」（开始时间）」。
4. **注册与审计**：三个工具均声明 `requiresConfirmation = true`，由 Agent 运行时以确认卡片展示参数，用户点击「确认执行」后才真正执行并写入 `ai_tool_audit`；工具总数 21 → 24（13 只读 + 11 写），工具权限矩阵自动包含新工具。
5. **测试与验证**：新增 `AssistantActionToolsTest`（7 个用例：按 ID 更新任务状态、按标题唯一匹配、参数与歧义校验、服务端失败透传、只传开始时间保持原时长、按标题改期校验、取消日程与越权错误），后端单测总数 208 → 215。真实环境验证：重启后工具权限接口返回 24 个工具且包含三个新工具；在 AI 助理页面以李明身份输入「把任务「哈哈哈」的状态改为进行中」，模型调用 `update_task_status`（参数 `{"title":"哈哈哈","status":"进行中"}`）并弹出确认卡片，点击「确认执行」后卡片显示「任务状态已更新为「进行中」：「哈哈哈」」，数据库 `aoa_task_list.status_id` 变为 5、`aoa_task_logger` 新增「状态变更为「进行中」」记录、`ai_tool_audit` 新增 `update_task_status` 调用记录；验证后已恢复任务状态与日志、清理测试会话与模型用量记录。

### 4.38 待办工作台聚合补卡审批与补卡站内通知（本次追加）

1. **待办聚合补卡**：`MessageCenterService.todo` 新增 `todoAttendanceFixes(userId)` 聚合来源——仅管理员（`role_id <= 4`）可见，查询 `ai_attendance_fix` 中 `status = 'pending'` 且 `user_id <> 当前用户` 的申请（本人回避，按提交时间升序，最多 100 条），联表 `aoa_user` / `aoa_dept` 生成 `attendance:<id>` 待办项：标题「补卡申请 · 申请人」、副标题「补卡日期 时间 类型 · 部门」、原因、`fixId`、`waitedHours` 与超过 24 小时的逾期标记，路由 `/attendance`；`counts` 新增 `attendance`，`actionable = approval + task + attendance`，`normalizeTodoType` 支持 `attendance`。
2. **补卡站内通知**：`AttendanceFixService` 在提交成功后向所有管理员（`role_id <= 4`，排除申请人）写入站内通知「【补卡申请】<申请人> 提交了补卡申请」（内容含补卡日期时间、类型与原因）；审批通过/驳回后向申请人写入「【补卡审批】补卡申请已通过 / 被驳回」（含审批人与审批意见）；通知写入复用 `aoa_notice_list` + `aoa_notice_user_relation`（`type_id = 15`），异常只记日志不影响主流程。
3. **消息分类**：`MessageCenterService.classifyNotice` 增加「【补卡」前缀归类为 `attendance`（先于「申请/审批」关键字规则），`categoryLabel("attendance") = 补卡`、`routeForCategory("attendance") = /attendance`、`normalizeType` 与消息计数新增 `attendance`，补卡消息自动进入消息中心「补卡」筛选并跳转考勤页。
4. **前端**：待办工作台新增「待批补卡」统计卡与「补卡审批」筛选芯片，补卡待办项展示申请人、补卡日期时间类型、部门、原因与已等待小时，操作区提供「通过 / 驳回」按钮（确认后调用 `POST /api/workspace/attendance-fixes/{id}/approve` 并写入默认审批意见，成功后刷新待办与角标）；消息中心新增「补卡」类型筛选与分类图标。
5. **测试与验证**：`MessageCenterServiceTest` 新增 3 个用例（管理员待办补卡字段与逾期判定、非管理员/无角色不聚合、`todo` 聚合后计数与 `actionable` 包含补卡），`AttendanceFixServiceTest` 新增 2 个用例（提交通知全部管理员且排除申请人、审批后通知申请人含审批人与意见），后端单测总数 215 → 220。真实环境验证：花红提交补卡后数据库生成 7 条「【补卡申请】」通知（推送给全部 `role_id <= 4` 管理员），李明登录后 `/api/workspace/message-center/summary` 的 `todo.attendance = 1`、`pendingTodo` 由 6 升至 7，`/workspace/todo` 页面显示「待批补卡 1」与「补卡审批」待办项，点击「通过」后申请变为 `approved`（审批人李明、意见「同意。」），待办回到 6 且花红收到「【补卡审批】补卡申请已通过」消息（分类「补卡」、路由 `/attendance`）；验证后已清理补卡记录、通知与关系、登录记录，数据库回到基线。

### 4.39 AI 助理会议查询 / 预定 / 取消工具（本次追加）

1. **`MeetingService` 领域抽取**：将原先散落在 `MeetingController` 的会议预定与取消逻辑抽为 `ai.service.MeetingService`，提供 `listMine(userId, startDate, endDate, keyword, limit)`、`book(userId, body)`、`cancel(userId, meetingId)` 与 `resolveOwnMeeting(userId, meetingId, titleKeyword)`；`MeetingController.createMeeting` 与 `cancel` 直接委托同一实现，会议页与 AI 助理共享会议室解析（名称 / ID / 模糊匹配）、停用拦截、时间冲突检测（同会议室 `scheduled` 且时间重叠时返回占用会议标题、组织者与时间段）、参会人姓名或用户名解析（精确 + 模糊，未知姓名汇总报错）、默认 1 小时时长、`【会议邀请】` / `【会议取消】` 站内通知（写入 `aoa_notice_list` + 关系表）。
2. **`get_my_meetings`（只读）**：参数 `start_date`、`end_date`、`keyword`、`limit`；默认今天起 7 天，日期格式非法或结束早于开始返回明确错误；查询当前用户组织或参加的会议（`organizer_id = ? OR attendees LIKE ?`），按时间升序返回会议室、地点、组织者、参会人、议题、状态与是否有纪要，摘要格式「共 N 场会议：时间「主题」 @会议室」。
3. **`book_meeting`（写，需确认）**：参数 `title`（必填）、`start_time`（必填，yyyy-MM-dd HH:mm）、`end_time`（可选，默认开始后 1 小时）、`room`（会议室名称或 ID）、`attendees`（逗号分隔姓名/用户名）、`agenda`；校验主题、时间格式与先后关系、会议室存在且启用、冲突、参会人存在；成功后返回 `meetingId` 与会议摘要，并向除组织者外的参会人推送会议邀请。
4. **`cancel_meeting`（写，需确认）**：参数 `meeting_id` 或 `title`；按 ID 校验存在与组织者归属，按标题在本人组织的未取消会议中匹配唯一会议（无匹配/多个匹配分别提示，多个时列出候选与时间），成功后置为 `cancelled` 并通知参会人。
5. **测试与验证**：新增 `MeetingToolsTest`（7 个用例：未来 7 天会议查询与摘要、日期范围校验与关键词过滤、预定参数校验（主题/时间/倒置/会议室不存在/停用/参会人不存在）、会议室冲突检测、预定成功落库与参会人通知、按标题取消并通知、取消的歧义/越权/不存在/ID 格式校验），后端单测总数 220 → 227。真实环境验证：重启后 `/ai/tools` 返回 27 个工具并包含三个新工具；在 AI 助理页面以李明身份输入「查一下我接下来的会议」调用 `get_my_meetings` 返回「所选时间范围内没有会议」；输入「帮我预定明天下午 3 点在「三楼会议室」开项目周会，参会人小罗，议题：进度同步」生成确认卡片（`start_time=2027-01-02 15:00`、`end_time=2027-01-02 16:00`、`room=三楼会议室`），点击「确认执行」后 `ai_meeting` 新增记录（会议室 1、参会人小罗、议题进度同步）、`aoa_notice_list` 生成「【会议邀请】项目周会」通知给参会人；输入「把刚才预定的项目周会取消」确认后会议状态变为 `cancelled` 并生成「【会议取消】项目周会」通知；验证后已清理会议、通知与关系、会话与消息、工具审计、模型用量与登录记录，数据库回到基线。

### 4.40 邮件转发、知识库文件导入与简报/提醒补卡聚合（本次追加）

1. **邮件转发**：邮件详情操作区在「回复」旁新增「转发」——主题生成「转发：<原主题>」（截断 120 字）、清空收件人、正文自动引用原邮件头与正文（发件人、时间、收件人、主题 + 分隔线与原文），关闭详情抽屉并打开写邮件弹窗，可补充说明后「发送」或「存草稿」；复用现有写邮件校验与发送接口，无需后端改动。
2. **知识库文件导入**：新增 / 编辑知识文档弹窗在正文上方提供「从文件导入」按钮（隐藏 `<input type="file">`，`accept` 限定 `.txt/.md/.markdown/.csv`）；前端校验扩展名与 100KB 大小限制，使用 `FileReader.readAsText` 读取 UTF-8 文本、统一换行并去除首尾空白，空文件提示错误；导入成功后标题为空时自动填入去掉扩展名的文件名、来源为空时填入文件名、正文填入文件内容，并 toast「已导入「<文件名>」，确认内容后点击保存文档」，用户可继续编辑后保存。
3. **每日简报聚合待审批补卡**：`BriefingService.collect` 新增 `pendingAttendanceFixes`——先校验当前用户是否管理员（`role_id <= 4`），非管理员返回 `{count: 0, items: []}`；管理员查询 `ai_attendance_fix` 中 `status = 'pending'` 且 `user_id <> 当前用户` 的申请（按提交时间升序，最多 20 条，预览前 5 条），字段含 `id`、申请人、部门、补卡日期（`yyyy-MM-dd`）、时间、类型、原因与提交时间（`yyyy-MM-dd HH:mm`，兼容 `LocalDateTime` / `Timestamp` / `java.sql.Date` 等驱动返回类型）。
4. **提醒与 SSE 快照**：`ReminderService.collect` 在 `pendingAttendanceFixes.count > 0` 时新增提醒「待你审批的补卡」（level `warning`，描述「有 N 条补卡申请等待你处理，可在待办工作台直接通过或驳回」，路由 `/todo`）；`NotificationStreamService.snapshot` 读取 `pendingAttendanceFixes.count`，快照新增 `pendingAttendanceFixes` 字段并把 `pendingTodo` 调整为 `pendingTasks + pendingApprovals + pendingAttendanceFixes`，指纹同步纳入该计数，使顶栏角标与待办工作台一致。
5. **测试与验证**：新增 `BriefingServiceTest`（2 个用例：管理员队列字段与 `LocalDateTime` 时间格式化、非管理员与空用户不返回且预览截断到 5 条）、`ReminderServiceTest`（2 个用例：有待审批补卡时生成提醒字段、无待审批补卡时不生成），`NotificationStreamServiceTest` 新增 1 个用例（快照 `pendingTodo` 计入待审批补卡），后端单测总数 227 → 232。真实环境验证：花红提交补卡后李明 `/ai/briefing` 返回 `pendingAttendanceFixes.count = 1`（含申请人花红、部门研发部、日期 2026-12-31、时间 09:12、类型上班、原因、提交时间 `2027-01-01 16:04`），`/api/workspace/reminders` 返回 `attendance_fix` 提醒「待你审批的补卡」；花红本人简报 `pendingAttendanceFixes.count = 0` 且无该提醒；邮件页打开邮件点击「转发」后写邮件弹窗主题为「转发：【AI 助理】待办提醒 · 2027-01-01」、收件人为空、正文引用原邮件头与正文；知识库新增文档弹窗导入 `差旅报销标准.md` 后标题自动为「差旅报销标准」、来源为「差旅报销标准.md」、正文为文件内容并提示已导入；验证后已清理补卡记录、7 条通知及关系、模型用量、登录记录与当日简报缓存，数据库回到基线。

### 4.41 AI 助理会议纪要工具（本次追加）

1. **`MeetingService` 扩展**：注入 `AiWritingService`，新增 `resolveMeeting(userId, meetingId, titleKeyword)`（按 ID 直接校验存在；按标题在本人组织或参加且未取消的会议中匹配，多个时列出候选标题与时间，无匹配提示「没有找到标题包含「…」的会议」）与 `generateMinutes(userId, meetingId, notes)`（校验会议存在与要点非空，拼装会议主题 / 时间 / 地点 / 组织者 / 参会人上下文，调用 `writingService.write("minutes", notes, "正式", context)`，将生成纪写入 `ai_meeting.minutes`，返回 `meetingId`、`title`、`minutes`、`generatedBy` 等）；`MeetingController.minutes` 改为调用同一 `generateMinutes` 后再处理「创建落实任务」，保证 AI 与会议页纪要生成逻辑一致。
2. **`generate_meeting_minutes`（写工具，需确认）**：参数 `notes`（必填，会议记录或讨论要点）、`meeting_id`（可选）、`title`（可选关键词）；执行后返回摘要「已为会议「标题」生成会议纪要（N 字）」与完整纪要数据，纪要同时出现在会议详情与后续「一键创建落实任务」。
3. **测试与验证**：`MeetingToolsTest` 新增 2 个用例（会议与要点校验：会议不存在 / 空要点 / ID 格式 / 标题无匹配 / 多匹配；纪要生成落库与摘要字数、`generatedBy` 透传），后端单测总数 232 → 234。真实环境验证：重启后 `/ai/tools` 返回 28 个工具并包含 `generate_meeting_minutes`；在 AI 助理页面以李明身份先预定「项目周会」，再输入「帮我给项目周会写会议纪要：确认了进度同步方案，小罗下周三前输出排期，李明跟进客户反馈」→ 确认卡片参数 `{"notes":"…","title":"项目周会"}` → 点击「确认执行」后卡片显示「已为会议「项目周会」生成会议纪要（354 字）」，助理输出包含会议主题 / 时间 / 地点 / 组织者 / 参会人 / 内容 / 总结 / 后续行动的结构化纪要，`ai_meeting.minutes` 落库 918 字节，`ai_tool_audit` 新增 `generate_meeting_minutes` 记录；验证后已清理会议、通知与关系、会话与消息、工具审计、模型用量与登录记录，数据库回到基线。

### 4.42 AI 助理邮件发送工具（本次追加）

1. **`MailService` 领域抽取**：将 `ModulesController.sendMail` 的发送逻辑抽为 `ai.service.MailService.send(userId, body)`——校验主题必填、非草稿时收件人必填；把收件人按分号 / 逗号 / 空白拆分去重后逐个按 `user_name` 或 `real_name` 精确匹配、失败再模糊匹配，未知收件人汇总返回「未找到收件人：X，请核对账号或姓名」且不落库；写入 `aoa_in_mail_list`（`mail_push = 1` 发送 / `0` 草稿，`in_receiver` 保留原始收件人文本），非草稿时按匹配到的用户逐一写入 `aoa_mail_reciver` 投递行（`is_read = 0`）；返回 `success`、`id`、`title`、`recipients`（匹配到的姓名列表）与 `message`（已保存草稿 / 邮件已发送）。`ModulesController.sendMail` 直接委托该实现，邮件页与 AI 助理行为一致。
2. **`send_mail`（写工具，需确认）**：参数 `receiver`（必填，账号或姓名，多个用分号或逗号分隔）、`title`（必填）、`content`（必填）、`draft`（可选布尔，默认直接发送）；成功摘要为「已向 N 位收件人发送邮件「主题」：收件人1、收件人2」或「已保存邮件草稿「主题」」。
3. **测试与验证**：新增 `MailToolsTest`（3 个用例：主题 / 收件人 / 未知收件人校验且不落库、按姓名与账号匹配并写入投递行与摘要、草稿跳过收件人校验与投递），后端单测总数 234 → 237。真实环境验证：重启后 `/ai/tools` 返回 29 个工具并包含 `send_mail`；在 AI 助理页面以李明身份输入「帮我给小罗发邮件，主题：项目周会安排，内容：明天下午 3 点在「三楼会议室」开项目周会，请准时参加」→ 确认卡片参数 `{"receiver":"小罗","title":"项目周会安排","content":"…"}` → 点击「确认执行」后卡片显示「已向 1 位收件人发送邮件「项目周会安排」：小罗」，`aoa_in_mail_list` 新增 `mail_id = 377`（`mail_push = 1`、`in_receiver = 小罗`），`aoa_mail_reciver` 新增小罗（用户 5）投递行，`ai_tool_audit` 新增 `send_mail` 记录；以小罗身份查询 `/api/workspace/mail?folder=inbox` 收件箱首条即「项目周会安排」；验证后已清理测试邮件与投递行、会话与消息、工具审计、模型用量与登录记录，数据库回到基线。

### 4.43 文件模块增强：搜索、重命名与在线预览（本次追加）

1. **`FileService` 抽取**：新增 `ai.service.FileService`（注入 `JdbcTemplate` 与 `app.file.root`），提供：
   - `search(userId, keyword)`：在当前用户未被删除的文件中按名称模糊搜索（联表 `aoa_file_path` 返回所在文件夹名），最多 50 条，返回 `id`、`name`、`size`、`type`、`suffix`、`time`、`pathId`、`folder`。
   - `renameFile(userId, id, name)`：校验名称非空、≤120 字、不含斜杠，校验文件归属且未删除；同步更新 `file_name` 与由新名称推导的 `file_shuffix`。
   - `renameFolder(userId, id, name)`：同样校验名称，校验文件夹归属且未删除，拒绝重命名根目录（`parent_id = 1`）。
   - `preview(userId, id)`：仅本人未删除文件；路径解析统一归一化并校验位于 `fileRoot` 之下（阻止 `..` 路径穿越）；图片类（png/jpg/jpeg/gif/webp/bmp/svg，≤2MB）返回 `kind = image` 与 data URL；文本类（txt/md/markdown/csv/json/log/xml/yml/yaml/properties/sql/java/js/ts/tsx/jsx/html/htm/css/py/sh/ini/conf，最多读取前 100KB）返回 `kind = text`、`content` 与 `truncated`；其他类型返回 `kind = unsupported` 提示下载查看；文件丢失返回「文件已丢失，请重新上传」。
2. **接口**：`GET /api/workspace/files` 新增可选 `q` 参数，非空时在响应中附带 `search` 对象；新增 `PUT /api/workspace/files/{id}/rename`、`PUT /api/workspace/files/folders/{id}/rename`、`GET /api/workspace/files/{id}/preview`。
3. **前端**：文件页顶部新增跨文件夹搜索框（回车或点击搜索，结果列表展示文件、所在文件夹、大小与时间，提供预览与下载，支持清除搜索返回浏览）；文件列表每行新增「预览」按钮与重命名图标，文件夹行新增重命名图标（阻止冒泡）；新增重命名弹窗（预填原名、回车保存）与预览弹窗（文本 `pre` 滚动展示并在截断时提示、图片自适应展示、不支持类型与错误给出提示，底部提供下载文件与关闭）。
4. **测试与验证**：新增 `FileServiceTest`（4 个用例：跨文件夹名称搜索仅返回本人未删除文件与空关键词、文件重命名校验与后缀更新、文件夹重命名归属与根目录保护、文本/大文本截断/图片 data URL/不支持类型/越权/丢失文件/路径穿越预览），后端单测总数 237 → 241。真实环境验证：上传 `notes.md` 后调用重命名接口改为「项目周会纪要.md」成功；`GET /api/workspace/files?q=周会` 返回 1 条结果（位置「小李父斯基」、136 B、2027-01-01 16:41）；预览接口返回 `kind = text` 与文件内容；非法名称 `a/b.txt` 返回「文件名称不能包含斜杠」；文件页搜索「周会」展示结果列表，点击「预览」弹窗渲染 Markdown 文本并可下载；验证后已删除测试文件记录、物理文件、新建根目录与登录记录，数据库回到基线。

### 4.44 邮件草稿继续编辑与发送（本次追加）

1. **`MailService.send` 支持草稿原地更新**：请求体新增可选 `id`（草稿 `mail_id`）；先校验该邮件属于当前用户且 `mail_push = 0`（不存在或他人草稿返回「草稿不存在或无权操作」，已发送返回「该邮件已发送，不能再作为草稿修改」）；校验通过后：`draft = true` 时 `UPDATE aoa_in_mail_list SET mail_title, mail_content, mail_push = 0, in_receiver, mail_create_time = NOW(), mail_del = 0` 原地更新不产生重复草稿；`draft = false` 时 `mail_push = 1` 发送并先清理该邮件原有投递行再按收件人写入 `aoa_mail_reciver`；未传 `id` 时保持原有新建邮件逻辑；返回 `id`、`title`、`recipients` 与 `message`。
2. **前端草稿编辑**：草稿箱邮件详情操作区替换为「继续编辑」按钮（其他文件夹保持「回复 / 转发 / 关闭」）；点击后关闭抽屉并打开标题为「编辑草稿」的写邮件弹窗，预填收件人、主题与正文，底部「存草稿」原地更新、「发送」将草稿转为已发送并跳转已发送列表；`api.sendMail` 请求体支持可选 `id`，打开新写邮件或关闭弹窗时清空编辑中的草稿 ID。
3. **测试与验证**：`MailToolsTest` 新增 1 个用例（草稿原地更新并发送：`mail_push` 变 1、标题与收件人更新、生成投递行且不新增邮件；再次存草稿保持草稿态；已发送草稿修改被拒绝；越权与不存在草稿被拒绝），后端单测总数 241 → 242。真实环境验证：以李明身份创建两份草稿（`mail_id = 378` 周会安排草稿、`379` 月度总结草稿），将 378 带 `id` 发送后 `mail_push = 1`、标题更新为「项目周会安排」、`aoa_mail_reciver` 生成小罗投递行且 `aoa_in_mail_list` 未新增行；再次修改 378 返回「该邮件已发送，不能再作为草稿修改」；浏览器草稿箱打开「月度总结草稿」点击「继续编辑」弹出「编辑草稿」并预填收件人「小罗;花红」、主题与正文；验证后已删除测试草稿与投递行、登录记录，数据库回到基线（mails 215 / recs 208 / logins 137）。

### 4.45 AI 写作融入便签与讨论（本次追加）

1. **`AiWritingService` 新增 `note` 场景**：`sceneLabel` 返回「便签整理」，默认系统提示为便签整理助手（将零散记录整理为清晰的结构化要点列表，保留关键时间、人物与事项）；模型不可用时 `fallback` 将每行非空内容整理为「便签要点\n\n- 行…」要点列表；`PromptService` 的 `writing` 场景描述补充「便签整理」，提示词版本管理自动覆盖新场景。
2. **前端便签 AI 整理**：便签页新建 / 编辑弹窗内容字段标签右侧新增「AI 整理要点」按钮（内容为空或整理中禁用），调用 `POST /api/workspace/ai/write`（`scene: 'note'`，`tone: '简洁'`，带便签标题上下文）；结果以「AI 整理结果」卡片展示，提供「替换正文 / 追加到末尾 / 忽略」三个操作并 toast 提示，错误在内容下方展示；打开新建 / 编辑弹窗时重置 AI 状态。
3. **前端讨论 AI 总结**：讨论详情抽屉正文卡片与回复卡片之间新增「AI 讨论总结」卡片，按钮「总结讨论 / 重新总结」拼接讨论标题、正文与全部回复调用 AI 写作 `summary` 场景，提炼核心观点、已达成结论与待办事项；展示结果或错误提示，打开其他讨论时重置状态。
4. **测试与验证**：新增 `AiWritingServiceTest`（2 个用例：`note` 场景规则降级输出要点列表且行数为 4、空输入返回「请补充具体内容」），后端单测总数 242 → 244。真实环境验证：以李明身份调用 `POST /api/workspace/ai/write`（`scene: note`）返回 `sceneLabel = 便签整理` 与要点列表「今日待办：\n1. 联系客户确认需求\n2. 准备周会材料」；浏览器便签页新建便签点击「AI 整理要点」展示「AI 整理结果」卡片与替换 / 追加 / 忽略操作；讨论页打开「范德萨」点击「总结讨论」生成含核心观点、结论、待办与联系方式的总结卡片；验证后已删除本轮新增 `ai_llm_usage`（id > 215）与登录记录（record_id > 137），数据库回到基线（usage 66 / max 215、prompt_usage 0、discussions 23、notes 76、logins 137）。

### 4.46 AI 助理文件与便签工具（本次追加）

1. **`WorkspaceNoteService` 抽取便签新建**：`create(userId, body)` 校验标题非空且 ≤100 字，按名称（`catalog`）或 ID（`catalogId`）解析当前用户便签分类（不存在返回「便签分类不存在…」），未指定分类则归入未分类，`statusId` 默认 8（一般），写入 `aoa_note_list` 并返回 `id`、`title`、`catalogId`、`catalogName`、`statusId`；`POST /api/workspace/notes` 改为委托该服务，便签页与 AI 助理共用同一实现。
2. **只读工具**：`search_files`（`keyword` 必填、`limit` 默认 8 最大 20，复用 `FileService.search` 跨文件夹搜索当前用户未删除文件，返回文件 ID、名称、所在文件夹、大小、类型与上传时间）；`read_file`（`file_id` 必填，复用 `FileService.preview`：文本类返回 `content` 与 `truncated`，摘要「已读取文件「名称」（共 N 字）」；图片只返回文件信息与大小、不下发 data URL；其他类型返回「暂不支持读取内容，请下载查看」；越权与丢失文件给出明确错误）；`search_notes`（`keyword` 可选、`limit` 默认 8 最大 20，按标题或正文匹配当前用户便签，返回 ID、标题、摘要（前 100 字）、分类、重要程度与创建时间）。
3. **写工具**：`create_note`（`title` 必填、`content`、`catalog`、`important`；`requiresConfirmation = true`；调用 `WorkspaceNoteService.create`，摘要「已新建便签「标题」（分类：…）」）。工具总数 29 → 33（17 只读 + 16 写），工具权限矩阵自动纳入。
4. **前端**：AI 助理欢迎页新增「查找文件」（帮我找一下名称包含「周会」的文件并读取内容）与「记个便签」（帮我记个便签：标题客户沟通要点，内容确认需求范围，下周三前提交方案）两个快捷提问，欢迎文案补充「查找文件、搜索便签与记录便签」。
5. **测试与验证**：新增 `FileNoteToolsTest`（3 个用例：跨文件夹文件搜索与归属/已删过滤、文本读取与图片/不支持类型/越权/缺参提示、便签搜索与新建校验（空标题、超 100 字、分类不存在、默认状态、分类与重要标记解析）、工具确认属性），后端单测总数 244 → 247。真实环境验证：重启后 `/ai/tools` 返回 33 个工具并包含 `search_files`、`read_file`、`search_notes`、`create_note`（仅 `create_note` 需确认）；上传测试文件「项目周会纪要.md」（`file_id = 133`）并新建分类「工作」（`catalog_id = 36`）后，在 AI 助理点击「查找文件」→ 工具条显示「搜索文件 · 找到 1 个与「周会」相关的文件」「读取文件内容 · 已读取文件「项目周会纪要.md」（共 38 字）」并输出正文；输入记便签指令 → 确认卡片参数 `{"important":true,"catalog":"工作","title":"客户沟通要点","content":"确认需求范围，下周三前提交方案"}` → 点击「确认执行」后显示「已新建便签「客户沟通要点」（分类：工作）」，`aoa_note_list` 新增 `note_id = 211`（`catalog_id = 36`、`status_id = 9`、`createman_id = 4`）；再问「帮我找一下关于客户沟通的便签」→ 工具条显示「搜索便签 · 找到 1 条与「客户沟通」相关的便签」；验证后已删除测试文件记录与物理文件、测试便签、测试分类、会话与消息、工具审计、模型用量与登录记录，数据库回到基线（files 1 / max 130、notes 76 / max 209、catalogs 8 / max 34、usage 66 / max 215、audits 1 / max 6、convs 2 / max 8、msgs 8、logins 137）。

### 4.47 身份与安全增强：CSRF / SSO / LDAP / 外部密钥 / 多租户评估（本次追加）

1. **CSRF 防护**：新增 `CsrfFilter`（双提交 Cookie 模式）——安全方法自动下发 `XSRF-TOKEN` Cookie（48 位十六进制随机值、`Path=/`、`SameSite=Lax`、HTTPS 下加 `Secure`、非 `HttpOnly` 供前端读取）；非安全方法（POST/PUT/DELETE/PATCH）要求 `X-CSRF-Token`（或 `X-XSRF-TOKEN`）请求头或 `_csrf` 表单参数与 Cookie 一致，否则返回 403 JSON「CSRF 校验失败，请刷新页面后重试」；`/api/open/**` 使用 Bearer 令牌不依赖环境 Cookie，予以豁免。前端 `api.ts` 新增 `withCsrf` / `csrfHeaders`，`request`、文件上传与 `streamChat` 自动携带令牌（Cookie 缺失时先请求 `/api/health` 获取）；登录页 `login.js` 自动注入隐藏 `_csrf` 字段。
2. **外部密钥与轮换**：新增 `SecretResolver`，密钥值支持明文、`env:NAME`、`file:/path/to/secret` 与 `vault:<path>#<field>`（HashiCorp Vault KV v1/v2，支持 `X-Vault-Token`、`X-Vault-Namespace`、超时与缓存：文件 5 秒、Vault 60 秒）；已接入 `LlmGateway.providerList` 与 `ZhipuLlmClient`，更新挂载密钥文件或 Vault 中的值后无需重启即可生效；配置项 `app.secrets.vault.*`（`VAULT_ADDR` / `VAULT_TOKEN` / `VAULT_NAMESPACE`）。
3. **OAuth2 / OIDC 单点登录**：新增 `SsoService` 与 `SsoController`——`GET /api/auth/sso-config` 返回是否启用与提供方名称；`GET /oauth2/login` 生成随机 `state` 写入 Session 并重定向到授权端点；`GET /oauth2/callback` 校验 `state`、用授权码换取 `access_token`、拉取 `userinfo`，按邮箱（大小写不敏感）或用户名匹配本地 `aoa_user`，拒绝未匹配或冻结账号，成功后写入 Session `userId`、记录登录日志并跳转 `/workspace`；登录页通过 `sso-config` 动态显示「使用 <提供方> 登录」按钮；配置项 `app.sso.*`（`SSO_ENABLED` / `SSO_CLIENT_ID` / `SSO_CLIENT_SECRET` / `SSO_AUTHORIZE_URI` / `SSO_TOKEN_URI` / `SSO_USERINFO_URI` / `SSO_REDIRECT_URI` / 属性名映射）。
4. **LDAP 登录**：新增 `LdapAuthService`（JNDI simple bind）——按 `app.ldap.user-dn-pattern`（`{0}` 占位用户名，按 RFC 4514 转义特殊字符）构造 DN，空密码直接拒绝，设置连接/读取超时，区分 `SUCCESS` / `INVALID_CREDENTIALS` / `UNAVAILABLE` / `DISABLED`；`LoginsController` 在本地密码校验失败时回退 LDAP，LDAP 认证成功仍需匹配本地账号（未匹配提示联系管理员），登录失败限流与本地登录一致。
5. **多租户隔离评估**：新增 [多租户隔离评估](multi-tenant-isolation-assessment.md)，盘点现有数据模型与隔离手段、列出 7 类风险点、对比「单租户独立部署 / 共享库 `tenant_id` / Schema-per-tenant / 独立库」四种方案，给出 Phase 0–2 落地路线、工作量估算与结论（短期保持单租户独立部署，SaaS 化时再一次性引入 `tenant_id` + `TenantContext`）。
6. **测试与验证**：新增 `CsrfFilterTest`（5）、`SecretResolverTest`（4）、`SsoServiceTest`（3）、`SsoControllerTest`（5）、`LdapAuthServiceTest`（5），后端单测总数 247 → 269。真实环境验证：CSRF 下 POST 便签无令牌返回 403、携带 `X-CSRF-Token` 返回 200 并成功创建/删除，浏览器便签页新建「CSRF 浏览器测试」保存成功（toast「便签已保存」），`/api/open/**` 未被 CSRF 拦截，登录脚本携带 `_csrf` 登录成功；以本地假 Vault（KV v2）注入 `vault:secret/data/oasys#zhipu.api.key` 后 `/api/health` `aiConfigured = true` 且 AI 写作调用成功；以本地假 OIDC IdP 验证 `/api/auth/sso-config` 返回启用、登录页显示「使用 测试企业SSO 登录」、点击后经 authorize → token → userinfo 登录为李明（`/api/workspace/me` id = 4，登录记录 261，截图 `docs/screenshots/login-sso.png`）；以本地假 LDAP 服务验证 `soli` + LDAP 密码回退登录成功（`bind dn=uid=soli,ou=users,dc=example,dc=com ok=True`，登录记录 262）。验证后已清理测试便签、模型用量、登录记录与临时密钥文件，数据库回到基线（notes 76 / max 209、usage 66 / max 215、prompt_usage 0、audits 1、convs 2、msgs 8、logins 137），服务以 SSO/LDAP/Vault 关闭状态正常重启。

### 4.48 可观测性与告警：Prometheus 指标导出 / 监控告警 Webhook（本次追加）

1. **Prometheus 指标导出**：`SystemMonitorService.prometheus()` 将管理后台同一份运行时快照输出为 Prometheus 文本格式（0.0.4）——`oasys_up`、`oasys_info{version,java_version,os}`、`oasys_uptime_seconds`、`oasys_heap_used_mb` / `oasys_heap_max_mb` / `oasys_heap_used_percent`、`oasys_threads`、`oasys_processors`、`oasys_db_up` / `oasys_db_latency_ms`、`oasys_table_rows{table}`（用户 / 流程 / 任务 / 通知 / AI 会话 / 工具调用）、`oasys_sse_users` / `oasys_sse_connections`、`oasys_ai_calls_total` / `oasys_ai_calls_today` / `oasys_ai_tokens_today` / `oasys_ai_success_rate_percent` / `oasys_ai_cost_today`，以及每个定时任务的 `oasys_job_ran` / `oasys_job_last_run_success` / `oasys_job_last_run_duration_ms` / `oasys_job_last_run_timestamp_seconds`（带 `job` 标签，未运行时不输出时间戳）。标签值做 Prometheus 转义，数值避免科学计数法。
2. **抓取端点与鉴权**：新增 `MetricsController`（`GET /api/metrics/prometheus`，`text/plain; version=0.0.4`）——配置 `app.metrics.token`（`METRICS_TOKEN`）后接受 `Authorization: Bearer <token>` 或 `?token=`（常量时间比较），也允许已登录管理员 Session；未配置 Token 时仅管理员 Session 可访问；未授权统一返回 403 纯文本；`Interceptorconfig` 排除 `/api/metrics/**` 操作审计拦截，CSRF 对 GET 安全方法天然放行。管理后台另有 `GET /api/workspace/admin/metrics/prometheus` 供登录管理员直接查看/下载指标。
3. **规则告警与冷却去重**：新增 `MonitorAlertService`（`@Scheduled(fixedDelayString = "${app.monitor.alert.check-ms:60000}")`），基于系统监控快照评估四类规则：堆内存使用率 ≥ `app.monitor.alert.heap-threshold`（默认 85%）、数据库健康检查失败（critical）、已运行的定时任务最近一次失败、今日 AI 调用 ≥ 5 次且成功率 < 80%；按告警键（`heap` / `db` / `job:<任务名>` / `ai_success`）维护冷却（默认 30 分钟），条件持续时冷却期内不重复推送，条件恢复后清除冷却以便再次发生立即告警；每次通知写入内存历史（最多 50 条，含时间、键、级别、标题、内容、是否配置 Webhook、是否投递成功与错误信息）并累计 `totalAlerts`。
4. **Webhook 投递**：配置 `app.monitor.alert.webhook-url`（`MONITOR_ALERT_WEBHOOK`）后以 JSON POST 投递：`{"type":"oasys.alert","source":"OASYS","level":"warning|critical|info","key":"heap","title":"堆内存使用率过高","message":"...","time":"yyyy-MM-dd HH:mm:ss","version":"1.0.0"}`，超时 `app.monitor.alert.timeout-ms`（默认 5000ms），兼容钉钉 / 企业微信 / 飞书 / 通用 JSON 机器人；未配置 Webhook 时仍记录站内告警历史，投递失败记录错误并在日志中告警；配置项 `app.monitor.alert.enabled`（`MONITOR_ALERT_ENABLED`）、`app.monitor.alert.heap-threshold`（`MONITOR_ALERT_HEAP_THRESHOLD`）、`app.monitor.alert.cooldown-minutes`（`MONITOR_ALERT_COOLDOWN_MINUTES`）、`app.monitor.alert.check-ms`（`MONITOR_ALERT_CHECK_MS`）。
5. **告警管理端点**：`GET /api/workspace/admin/system-status` 新增 `alerts` 区块（enabled / webhookConfigured / 脱敏后的 webhookUrl / heapThreshold / cooldownMinutes / totalAlerts / active / recent）；新增 `POST /api/workspace/admin/monitor/test-alert`（发送测试告警并返回是否已投递）与 `POST /api/workspace/admin/monitor/check-alerts`（立即检查并返回活跃告警数与本次通知数），均校验管理员 `role_id <= 4`。告警指标追加到 Prometheus 输出：`oasys_alert_webhook_configured`、`oasys_alert_notifications_total`、`oasys_alert_active{key,level}`。
6. **管理后台 UI**：系统监控页新增「可观测性与告警」面板——活跃告警徽标与列表、Webhook 配置状态与脱敏地址、堆内存阈值 / 冷却时间 / 累计通知、Prometheus 抓取地址与一键复制指标地址 / 复制 Prometheus 抓取配置 / 查看指标、立即检查与发送测试告警按钮、最近告警通知历史表（时间 / 级别 / 标题 / 内容 / 投递状态：已投递 / 投递失败 / 仅站内），截图 `docs/screenshots/admin-observability.png`。
7. **测试与验证**：新增 `MonitorAlertServiceTest`（6：告警触发与 Webhook 投递、冷却去重与恢复后重新告警、数据库故障 critical 告警、测试告警投递与历史、未配置 Webhook 仅记录、Webhook 失败上报、Webhook 地址脱敏）、`MetricsControllerTest`（6：Bearer / query token / 管理员 Session / 非管理员 403 / 匿名与错误 token 403 / 空 Token 仅管理员）、`SystemMonitorControllerTest`（3：状态合并 alerts、非管理员拒绝、测试与检查委托），并在 `SystemMonitorServiceTest` 新增 2 个 Prometheus 输出用例，后端单测总数 269 → 286。真实环境验证：以 `METRICS_TOKEN` + 本地假 Webhook（`http://127.0.0.1:8299/hook`）+ `MONITOR_ALERT_HEAP_THRESHOLD=1` + `MONITOR_ALERT_CHECK_MS=5000` 启动，无凭证 / 错误 Token 抓取 `/api/metrics/prometheus` 返回 403，正确 Bearer 与 `?token=` 返回 200 且包含 JVM / 数据库 / AI / 定时任务 / 告警指标；管理员 Session 可访问指标与 `system-status`（`alerts.active=[heap]`、`webhookConfigured=true`）；定时检查自动触发堆内存告警并向假 Webhook 成功投递 UTF-8 中文 JSON，`test-alert` 返回「测试告警已发送到 Webhook」且 Webhook 收到 `key=test` 负载，`check-alerts` 返回 `activeCount=1, dispatched=0`（冷却生效），无 CSRF 令牌的 POST 返回 403；浏览器验证管理后台可观测性与告警面板并截图；验证后删除测试登录记录（`record_id = 271`），保留用户真实业务数据（会话 23、登录记录 270 / 263、模型用量 244、工具审计 28、请假申请 #84），服务以默认配置重启（`/api/health` UP，未配置 Token 时匿名抓取指标返回 403）。

### 4.49 审批全流程 AI 工具：撤回 / 转办 / 加签 / 催办 / 委托（本次追加）

1. **审批动作服务化**：新增 `ApprovalActionService`，把原先散落在 `ApprovalFlowController` 的审批动作抽离为可复用服务——`withdraw`（撤回自己发起且未处理的申请，运行中的工作流实例同步取消，写入存证链）、`transfer`（把待审批申请转办给同事，替换审批人并迁移待办任务）、`addApprover`（加签协办审批人，同步写入工作流节点任务与审批人列表）、`urge`（催办当前待审批人，写入站内通知并限制 1 小时内不可重复催办）、`delegations` / `createDelegation` / `deleteDelegation`（审批委托查询、创建、取消，校验时间段重叠与不能委托给自己）；`ApprovalFlowController` 委派给该服务，原有接口路径与返回结构保持不变。
2. **按标题关键词解析申请**：撤回与催办在未传 `process_id` 时按本人未处理申请（状态 23/24）模糊匹配标题；转办与加签按本人待审批申请（`aoa_reviewed` 待办）匹配标题；无匹配给出明确提示，多个匹配列出候选标题并提示补充更精确标题或 `process_id`。
3. **新增 7 个 AI 工具（33 → 40，18 只读 + 22 写）**：`withdraw_process`（撤回流程申请）、`transfer_process`（转办流程申请）、`add_approver`（加签审批人）、`urge_process`（催办流程申请）、`delegate_approval`（设置审批委托）、`cancel_delegation`（取消审批委托）均需确认；`get_my_delegations`（查询我的审批委托）只读。AI 助理因此可用自然语言完成「查申请 → 撤回 / 转办 / 加签 / 催办 → 设置 / 查询 / 取消委托」全流程。
4. **确认卡片与提示词**：`AiAgentService.describeAction` 为 6 个新写工具生成中文摘要（申请 ID / 标题、转办对象与说明、委托代理人及起止时间与流程类型、取消委托 ID），系统提示词写操作示例补充撤回 / 转办 / 加签 / 催办 / 委托；AI 审计页工具标签新增 7 项。
5. **测试与验证**：新增 `ApprovalActionServiceTest`（12：撤回本人申请与越权 / 已处理拦截、运行中工作流取消、标题匹配 / 无匹配 / 多匹配、转办与目标校验、加签与工作流任务、催办通知与 1 小时限流、委托创建 / 重叠 / 时间校验 / 列表映射 / 取消）、`ApprovalActionToolsTest`（8：7 个工具的确认属性、参数校验、服务委派与错误透传），后端单测总数 286 → 306。真实环境验证：重启后 `/ai/tools` 返回 40 个工具，7 个新工具标签与 `requiresConfirmation` 正确；AI 对话「我设置了哪些审批委托？」调用 `get_my_delegations` 并回复「您目前没有设置任何审批委托」；「帮我设置审批委托：委托小罗从 2027-01-05 到 2027-01-07 代为审批所有申请」生成确认卡片「设置审批委托：小罗（2027-01-05 ~ 2027-01-07），全部类型」，确认后回复已成功设置并写入 `ai_approval_delegation`；「帮我查一下我设置的审批委托有哪些，然后取消 2027-01-05 开始的那条委托」先查询（1 条）再生成「取消审批委托 #2」确认卡片，确认后回复取消成功且委托记录已删除；验证后清理测试会话 24、消息 14 条、待确认动作 13/14、工具审计 29–32、模型用量 274–280、登录记录 272 与测试委托，数据库回到基线（登录 270、会话 23、消息 128、工具审计 28、模型用量 273、委托 0），服务保持默认配置运行。

## 5. 后续路线图

### Phase 2：从「能查能办」到「懂业务」（建议 2–4 周）

1. **企业知识库 RAG** ✅ 已落地
   - 索引通知公告、制度文档、流程说明、历史审批意见。
   - 按用户权限过滤检索结果，回答带引用来源。
   - 工具：`search_knowledge`。
2. **审批 Copilot** ✅ 已落地
   - 审批前自动汇总申请人历史、同类申请金额分布、制度合规检查、风险提示。
   - 支持「一键批准/驳回 + 意见草稿」，仍走确认流程。
3. **主动智能** ✅ 部分落地
   - 每日定时简报推送（站内信 / 邮件 / IM）— 待接入外部通道。
   - 任务到期提醒、审批超时提醒、考勤异常提醒 ✅。
   - 基于订阅的「关注事项」：如「有新的报销申请时提醒我」✅。
4. **模型网关** ✅ 基础版已落地
   - 多模型路由（GLM / DeepSeek / Qwen / 私有化）、失败降级、限流、token 成本统计 ✅（多模型路由 + 降级 + token 统计）。
   - 提示词版本管理与 A/B 评测 ✅ 已落地（`ai_prompt_template` + `ai_prompt_usage`，按权重分流并统计成功率）。
5. **权限与审计增强** ✅ 已落地
   - 工具级权限表（角色 → 可用工具）✅（`ai_tool_permission` + 工具权限矩阵）。
   - 审计看板：谁在什么时候让 AI 做了什么 ✅（AI 审计页 + 用量统计）。
   - 敏感字段脱敏（身份证、银行卡、薪资）✅（`SensitiveMasker` 正则 + 字段名匹配）。
6. **会话历史 UI** ✅ 已落地
   - 侧边栏历史会话、重命名、搜索、置顶。

### Phase 3：从「单点助手」到「工作流自动化」（建议 4–8 周）

1. **自然语言工作流** ✅ 已落地：用一句话生成审批流草稿（表单字段、审批人、条件分支、依次审批、抄送等）并可在设计器继续调整；自动审批规则同样支持一句话生成。
2. **智能填单** ✅ 已落地：粘贴文本/发票/邮件内容，自动提取字段填充报销、请假、任务、日程表单。
3. **邮件与会议助手** ✅ 已落地：邮件摘要、待办提取（含截止日期）与回复草稿、待办一键建任务；会议纪要生成与任务派发。
4. **IM 集成**：钉钉 / 飞书 / 企业微信机器人，把 Agent 带到员工日常沟通场景。
5. **数据洞察** ✅ 已落地：自然语言问数（「本月各部门报销排行」），自动生成图表与结论。
6. **移动端 / 小程序**：随时随地的审批与简报。

### Phase 4：平台化与现代化（建议 8–12 周）

1. **API-first** ✅ 已落地：开放 API（`/api/open/v1/**`）+ OpenAPI 3.0 文档 + 个人访问令牌（read/write/approve、有效期、吊销），与前端、Agent 共用同一套领域工具。
2. **模块化拆分**：按领域拆分模块（身份、流程、任务、日程、通知、知识），为微服务化做准备。
3. **前端现代化** ✅ 大部分落地：SPA（React + Vite）组件化、设计系统与双主题、实时通知（SSE 角标与通知推送）✅；WebSocket 双向通道与移动端小程序仍待做。
4. **安全合规** ✅ 大部分落地：密码哈希（PBKDF2）、安全响应头与 CSP、统一异常、操作审计日志 ✅、敏感字段脱敏 ✅、CSRF 令牌 ✅、OAuth2/OIDC 单点登录 ✅、LDAP 登录 ✅、外部密钥（Vault / 文件）与无重启轮换 ✅、多租户隔离评估 ✅；KMS 托管密钥、旧智谱 Key 轮换与等保测评仍待运维侧完成。
5. **可观测性** ✅ 大部分落地：管理后台系统监控（JVM / 数据库 / SSE / AI 用量 / 定时任务最近运行 / 告警日志缓冲）✅、Prometheus 指标导出（`/api/metrics/prometheus`，Bearer Token / 管理员 Session 鉴权）✅、规则告警与 Webhook 通知（堆内存 / 数据库 / 定时任务失败 / AI 成功率，冷却去重、测试告警、历史记录）✅；链路追踪（OpenTelemetry）与更多告警渠道仍待做。
6. **AI 评测体系**：工具调用准确率、任务完成率、幻觉率、用户满意度、成本/延迟基线。

---

## 6. 治理与风险

| 风险 | 应对 |
|------|------|
| 模型越权操作 | 工具以当前用户身份执行；审批校验待办归属；写操作强制确认 |
| 提示词注入 | 工具参数白名单校验；不执行任意 SQL；RAG 结果标注来源；输出转义 |
| 数据隐私 | 最小化发送给模型的数据；敏感字段脱敏；支持私有化模型 |
| 模型不可用/超时 | 规则版简报降级；明确错误提示；后续接入多模型网关 |
| 成本失控 | 限制历史长度与工具返回大小；模型路由；token 预算与监控 |
| 密钥泄露 | **立即轮换已进入 Git 历史的智谱 Key**；使用环境变量/密钥管理；禁止硬编码 |
| 误操作 | 确认卡片展示人类可读摘要；审计可追溯；关键操作可撤销（后续） |

---

## 7. 验收标准

- **功能**：15 个工具在真实数据上可用；读工具准确率 ≥ 95%；写工具 100% 经过确认；审批越权 0 例。
- **体验**：首 token 延迟 < 2s；工具调用过程可见；确认卡片信息完整；刷新可恢复会话。
- **安全**：仓库无密钥；工具审计 100% 覆盖；敏感字段不进入模型上下文。
- **工程**：核心 Agent 逻辑单测覆盖；CI 可运行；新增工具无需改 Controller。
- **业务价值**：员工通过自然语言完成「查待办 → 发起申请 → 跟进审批」闭环；管理者每日收到可执行简报。

---

## 8. 快速开始

```bash
# 1. 设置智谱 API Key（不要写入仓库）
export ZHIPU_API_KEY=your_new_key

# 2. 启动（首次启动会自动创建 ai_* 表）
mvn spring-boot:run

# 3. 访问
# http://localhost:8088/logins
# 登录后点击右下角悬浮按钮使用 AI 办公助理
```

> 原有 `application.properties` 中的智谱 Key 已移除；请到智谱开放平台轮换旧 Key 后再配置新的环境变量。
