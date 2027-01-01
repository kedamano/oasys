<div align="center">

# OASYS

**AI 原生 OA 办公自动化系统 · AI-Native Workspace**

用一句话查数据、办审批、写申请。AI 助理连接任务、审批、日程、考勤、邮件与知识库，让日常办公更高效。

[![Java](https://img.shields.io/badge/Java-17-orange?logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-2.7.18-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![React](https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black)](https://react.dev/)
[![TypeScript](https://img.shields.io/badge/TypeScript-5-3178C6?logo=typescript&logoColor=white)](https://www.typescriptlang.org/)
[![Vite](https://img.shields.io/badge/Vite-8-646CFF?logo=vite&logoColor=white)](https://vite.dev/)
[![MySQL](https://img.shields.io/badge/MySQL-8.0-4479A1?logo=mysql&logoColor=white)](https://www.mysql.com/)
[![AI](https://img.shields.io/badge/AI-智谱%20GLM-7C3AED)](https://open.bigmodel.cn/)
[![License](https://img.shields.io/badge/License-MIT-green)](LICENSE)

[快速开始](#-快速开始) · [功能特性](#-功能特性) · [AI 能力](#-ai-能力) · [系统架构](#-系统架构) · [文档](#-文档) · [路线图](#-路线图)

</div>

![OASYS 工作台](docs/screenshots/dashboard.png)

## 📖 目录

- [项目简介](#-项目简介)
- [界面预览](#-界面预览)
- [功能特性](#-功能特性)
- [AI 能力](#-ai-能力)
- [系统架构](#-系统架构)
- [技术栈](#-技术栈)
- [快速开始](#-快速开始)
- [配置说明](#-配置说明)
- [生产级加固与运维](#-生产级加固与运维)
- [项目结构](#-项目结构)
- [测试](#-测试)
- [文档](#-文档)
- [路线图](#-路线图)
- [参与贡献](#-参与贡献)
- [开源协议](#-开源协议)

## 🌟 项目简介

OASYS 是一个面向 AI 时代的开源 OA 办公自动化系统。它不只是把传统 OA 搬到浏览器里，而是把 **AI Agent** 作为系统的一等公民：

- **AI 能查**：用自然语言查询任务、日程、考勤、流程、审批、通讯录、通知与制度知识库，数据全部来自真实 OA 数据库，不编造。
- **AI 能办**：发起请假、费用报销、创建任务与日程、审批流程；所有写操作先展示确认卡片，用户确认后才真正执行。
- **AI 能懂业务**：审批 Copilot 自动做风险预审与制度依据匹配；数据洞察支持自然语言问数并生成图表；智能填单从一段话/发票/邮件中自动提取表单字段。
- **全模块新 UI**：工作台、AI 助理、任务、审批、日程、考勤、通知、通讯录、邮件、文件、便签、讨论、计划、流程管理、个人中心、系统管理全部重构为统一的 AI 原生 SPA；旧版 FreeMarker 页面与旧控制器已全部下线，旧路由 302 重定向到新页面。
- **全程可审计**：每次工具调用记录用户、参数、结果、耗时；模型网关记录每次调用的模型、Token 用量、耗时与成功率。

> 产品与 UI 重构方案见 [docs/ai-oa-ux-refactor.md](docs/ai-oa-ux-refactor.md)，架构与路线图见 [docs/ai-oa-refactor-blueprint.md](docs/ai-oa-refactor-blueprint.md)。

## 🖼️ 界面预览

| 工作台 · AI 今日简报 | AI 助理 · 流式对话与工具时间线 |
| --- | --- |
| ![工作台](docs/screenshots/dashboard.png) | ![AI 助理](docs/screenshots/assistant.png) |
| **审批 · 批量审批与 AI 预审** | **审批流可视化 · 审批进度时间线** |
| ![审批](docs/screenshots/approvals.png) | ![审批流](docs/screenshots/flow-timeline.png) |
| **数据洞察 · 自然语言问数** | **智能填单 · 一段话自动填表** |
| ![数据洞察](docs/screenshots/insights.png) | ![智能填单](docs/screenshots/smart-form.png) |
| **工具权限 · 角色 → 工具矩阵** | **AI 审计 · 模型网关 / 质量评测 / 主动推送** |
| ![工具权限](docs/screenshots/tool-permissions.png) | ![AI 审计](docs/screenshots/audit.png) |
| **系统管理 · 用户/部门/职位/角色** | **邮件 · 收件箱/已发送/草稿/星标** |
| ![系统管理](docs/screenshots/admin.png) | ![邮件](docs/screenshots/mail.png) |
| **文件 · 个人云盘（上传 / 搜索 / 预览 / 重命名）** | **全新登录页** |
| ![文件](docs/screenshots/files.png) | ![登录页](docs/screenshots/login.png) |
| **全局搜索 · ⌘K 跨模块实时检索** | **通知 · 未读提醒与一键已读** |
| ![全局搜索](docs/screenshots/global-search.png) | ![通知](docs/screenshots/notices.png) |
| **审批 · 撤回/转办/加签/催办/委托** | **流程效率分析 · 瓶颈与审批人效率** |
| ![审批流程](docs/screenshots/approvals-flow.png) | ![效率分析](docs/screenshots/approvals-analytics.png) |
| **AI 写作 · 审批意见一键起草** | **AI 写作 · 邮件正文起草** |
| ![AI 起草审批意见](docs/screenshots/approvals-ai-draft.png) | ![AI 起草邮件](docs/screenshots/mail-ai-draft.png) |
| **会议 · 预定、冲突检测与 AI 纪要** | **知识库 · 文档管理与角色可见范围** |
| ![会议](docs/screenshots/meetings.png) | ![知识库](docs/screenshots/knowledge.png) |
| **公文与合同 · 15 种文种 AI 拟稿** | **合同审查 · 要素抽取与风险点** |
| ![公文拟稿](docs/screenshots/doc-assistant.png) | ![合同审查](docs/screenshots/contract-review.png) |
| **流程设计 · 低代码流程模板与动态表单** | **自动审批规则 · 命中即自动批准** |
| ![流程模板](docs/screenshots/process-templates.png) | ![自动审批规则](docs/screenshots/process-rules.png) |
| **数据存证链 · 哈希链校验防篡改** | **按模板发起 · 动态表单** |
| ![数据存证链](docs/screenshots/process-evidence.png) | ![按模板发起](docs/screenshots/process-submit.png) |
| ![电子签章](docs/screenshots/esign.png) | ![发票识别与费控校验](docs/screenshots/expense-ocr.png) |
| ![费用统计](docs/screenshots/expense-stats.png) | ![智能采集](docs/screenshots/collect.png) |
| ![提示词版本与 A/B 评测](docs/screenshots/prompts.png) | ![会话导出](docs/screenshots/assistant-export.png) |
| ![自然语言生成审批规则](docs/screenshots/process-ai-rule.png) | ![智能采集源](docs/screenshots/collect-sources.png) |
| **可视化流程设计器 · 拖拽节点与条件分支** | **节点属性 · 审批人、审批模式与条件配置** |
| ![可视化流程设计器](docs/screenshots/workflow-designer.png) | ![节点属性面板](docs/screenshots/workflow-node-props.png) |
| **流程进度 · 工作流节点状态与流转日志** | **流程设计器 · 组件库与画布总览** |
| ![工作流节点与流转日志](docs/screenshots/workflow-progress.png) | ![流程设计器总览](docs/screenshots/workflow-designer-overview.png) |
| **并行分支与汇聚 · 拖拽式流程设计** | **流程模拟与图形回放** |
| ![并行分支与汇聚](docs/screenshots/workflow-parallel.png) | ![流程回放](docs/screenshots/workflow-replay.png) |
| **实例监控 · 统计、瓶颈与超时催办** | **流程版本发布与灰度回滚** |
| ![实例监控](docs/screenshots/workflow-monitor.png) | ![版本管理](docs/screenshots/workflow-versions.png) |
| **表单字段权限矩阵** | **审批节点表单字段权限** |
| ![字段权限矩阵](docs/screenshots/workflow-field-permissions.png) | ![审批表单字段](docs/screenshots/workflow-approval-form.png) |
| **多级 SLA 与边界信号 · 动态审批人** | **组合条件表达式 · 表达式目标** |
| ![多级 SLA 与边界信号](docs/screenshots/workflow-signal-sla.png) | ![组合条件表达式](docs/screenshots/workflow-expression.png) |
| **信号捕获节点 · 等待外部信号** | **流程挖掘 · 路径变体、节点耗时、偏差与吞吐** |
| ![信号捕获节点](docs/screenshots/workflow-signal-node.png) | ![流程挖掘](docs/screenshots/workflow-mining.png) |
| **实例批量转办 · 勾选运行中流程** | **审批抽屉 · 发送信号推进流程** |
| ![实例批量转办](docs/screenshots/workflow-batch-transfer.png) | ![发送信号](docs/screenshots/workflow-signal-drawer.png) |
| **版本管理 · 运行中实例迁移** | **流程变更影响分析** |
| ![运行中实例迁移](docs/screenshots/workflow-version-migrate.png) | ![流程挖掘](docs/screenshots/workflow-mining.png) |
| **React Flow 流程设计器 · 拖拽节点与连线自定义** | **节点卡片 · 悬浮工具条与属性面板** |
| ![React Flow 流程设计器](docs/screenshots/workflow-designer-v3.png) | ![节点卡片与工具条](docs/screenshots/workflow-node-cards-v3.png) |
| **连线操作 · 悬停/选中插入审批节点或删除** | **网关菱形 · 并行分支与汇聚** |
| ![连线操作](docs/screenshots/workflow-edge-actions-v3.png) | ![网关菱形](docs/screenshots/workflow-gateway-v3.png) |
| **消息中心 · 收件箱/星标/归档/废件箱与批量操作** | **消息详情 · 自动已读与快捷处理** |
| ![消息中心](docs/screenshots/message-center.png) | ![消息详情](docs/screenshots/message-center-detail.png) |
| **待办工作台 · 审批/任务/日程/会议/待批补卡聚合** | **待办审批 · 批准/驳回意见弹窗** |
| ![待办工作台](docs/screenshots/todo-center.png) | ![待办审批](docs/screenshots/todo-approve-modal.png) |
| **已办查询 · 我审批的/我发起的/已完成任务** | **顶栏铃铛 · 消息与提醒双 Tab 弹层** |
| ![已办查询](docs/screenshots/done-center.png) | ![顶栏铃铛](docs/screenshots/message-center-bell.png) |
| **个人中心 · 资料卡、双列表单与登录记录表格** | **个人中心 · 浅色主题** |
| ![个人中心](docs/screenshots/profile.png) | ![个人中心浅色主题](docs/screenshots/profile-light.png) |
| **表单校验 · 必填星标、行内错误与错误态红框** | **会议预定 · 日期时间选择器与通讯录联想** |
| ![任务表单校验](docs/screenshots/form-validation-tasks.png) | ![会议预定表单](docs/screenshots/form-validation-meetings.png) |
| **智能填单 · 必填字段与行内校验** | **审批意见 · 常用意见快捷短语** |
| ![智能填单校验](docs/screenshots/form-validation-smartform.png) | ![审批快捷意见](docs/screenshots/approval-quick-advice.png) |
| **AI 一句话生成流程 · 自动生成表单、审批人与条件分支** | **AI 生成流程 · 在设计器中继续拖拽调整** |
| ![AI 生成流程](docs/screenshots/ai-workflow-generate.png) | ![AI 生成流程设计器](docs/screenshots/ai-workflow-designer.png) |
| **AI 邮件助手 · 摘要、待办提取与回复草稿** | **全局搜索扩展 · 知识库/会议/日程/流程模板** |
| ![AI 邮件助手](docs/screenshots/mail-assistant.png) | ![全局搜索扩展](docs/screenshots/global-search-extended.png) |
| **个人访问令牌 · 开放 API 权限范围与有效期** | **操作审计 · 管理员敏感操作留痕** |
| ![个人访问令牌](docs/screenshots/api-tokens.png) | ![操作审计](docs/screenshots/operation-audit.png) |
| **通知公告中心 · 发布与已读统计** | **任务看板 · 拖拽换列与状态流转** |
| ![通知公告](docs/screenshots/announcements.png) | ![任务看板](docs/screenshots/task-kanban.png) |
| **AI 周报 · 汇总本周工作数据与一键生成** | |
| ![AI 周报](docs/screenshots/weekly-report.png) | |
| **任务详情抽屉 · 子任务清单与 AI 拆解** | **任务协作 · 评论与流转日志** |
| ![任务详情](docs/screenshots/task-detail.png) | ![任务协作](docs/screenshots/task-detail-comments.png) |
| **日程月历 · 月视图与优先级配色** | **日程当日面板 · 编辑与删除** |
| ![日程月历](docs/screenshots/schedule-calendar.png) | ![当日日程](docs/screenshots/schedule-day-panel.png) |
| **考勤补卡 · 管理员审批待处理补卡与最近已处理** | |
| ![考勤补卡](docs/screenshots/attendance-fix.png) | |
| **审批讨论 · 流程进度下的讨论区与站内通知** | |
| ![审批讨论](docs/screenshots/approval-discussion.png) | |
| **AI 助理 · 一句话更新任务状态（确认卡片 + 工具结果）** | |
| ![AI 助理任务操作](docs/screenshots/assistant-task-tool.png) | |
| **待办工作台 · 待批补卡聚合与就地审批** | |
| ![待办补卡审批](docs/screenshots/todo-attendance-fix.png) | |
| **AI 助理 · 一句话预定 / 取消会议（确认卡片 + 工具结果）** | |
| ![AI 助理会议操作](docs/screenshots/assistant-meeting-tools.png) | |
| **AI 助理 · 口述要点生成结构化会议纪要** | |
| ![AI 助理会议纪要](docs/screenshots/assistant-meeting-minutes.png) | |
| **AI 助理 · 一句话发送站内邮件（确认卡片 + 投递结果）** | |
| ![AI 助理发送邮件](docs/screenshots/assistant-send-mail.png) | |
| **AI 助理 · 搜索文件并读取内容** | **AI 助理 · 新建便签（确认卡片 + 结果）** |
| ![AI 助理文件读取](docs/screenshots/assistant-file-tools.png) | ![AI 助理新建便签](docs/screenshots/assistant-note-tool.png) |
| **邮件 · 一键转发（引用原邮件内容）** | **知识库 · 从文件导入文档** |
| ![邮件转发](docs/screenshots/mail-forward.png) | ![知识库导入](docs/screenshots/knowledge-import.png) |
| **文件 · 跨文件夹名称搜索** | **文件 · 文本 / 图片在线预览** |
| ![文件搜索](docs/screenshots/files-search.png) | ![文件预览](docs/screenshots/files-preview.png) |
| **邮件 · 草稿箱继续编辑并发送** | **便签 · AI 整理要点** |
| ![邮件草稿编辑](docs/screenshots/mail-draft-edit.png) | ![便签 AI 整理](docs/screenshots/notes-ai.png) |
| **讨论 · AI 讨论总结** | |
| ![讨论 AI 总结](docs/screenshots/discuss-ai-summary.png) | |

## ✨ 功能特性

### 🤖 AI Agent Core

- **33 个领域工具**：17 个只读工具 + 16 个写工具（写操作需确认），覆盖个人档案、任务查询与状态流转、日程查询 / 创建 / 改期 / 取消、会议查询 / 预定 / 取消 / 会议纪要、站内邮件发送 / 草稿、考勤与补卡、流程、待审批、通讯录、通知、简报、知识库、数据洞察、长期记忆、工作周报、文件搜索与读取、便签搜索与新建。
- **Agent 运行时**：规划循环 + 工具调用 + SSE 流式回复 + 工具时间线 + 写操作确认卡片（提议 → 确认 → 执行 → 回填）。
- **AI 个人长期记忆**：`ai_user_memory` 表（每人最多 50 条、单条 200 字、自动去重、字段截断），个人中心「AI 记忆」卡片可手动添加/删除/清空；对话中说「记住…」时模型调用 `save_memory` 工具，经用户确认后写入；每次对话把最近 10 条记忆（≤1000 字）注入系统提示词，让助理记住审批关注点、回复风格等个人偏好。
- **制度知识库 RAG-lite**：`ai_knowledge_doc` 表 + 6 篇制度种子数据，支持关键词/二元组检索与来源引用。
- **审批 Copilot**：汇总申请信息、申请人历史、风险信号与制度依据，输出结构化预审结果（摘要/风险等级/风险点/制度依据/建议/意见草稿），模型不可用时规则降级。
- **数据洞察**：对流程、报销、任务、考勤、部门人数做确定性 SQL 聚合，支持自然语言问数并生成图表与 AI 结论。
- **智能填单**：粘贴一段话/发票/邮件内容，自动提取报销、请假、任务、日程字段，支持 LLM 结构化提取与规则降级。
- **模型网关**：多模型顺序路由与失败自动降级（`ai.llm.models`、`ai.llm.fallback-enabled`），记录模型、Token、耗时、成功率到 `ai_llm_usage`。
- **主动提醒**：逾期任务、待审批、待审批补卡（管理员，点击直达待办工作台就地审批）、未读通知、今日日程、未签到、审批超时（>24h）提醒；支持按审批类型、任务关键词、通知关键词订阅提醒。
- **主动推送**：定时任务每天 08:00 生成每日简报、09:00 / 14:00 / 18:00 检查待办提醒，按用户开关推送到站内信、邮件与 IM Webhook（钉钉 / 企业微信 / 飞书 / 通用 JSON），支持当日去重与推送日志。
- **模型网关增强**：多供应商（智谱 GLM / DeepSeek / 通义千问 / 私有化 OpenAI 兼容端点）按优先级路由与失败降级，支持每供应商 RPM 限流、每日 Token 预算、成本核算与供应商状态看板。
- **工具级权限**：角色 → 可用工具矩阵配置，AI 助理只向模型暴露并执行被允许的工具；审计看板支持按角色筛选调用记录。
- **会话历史增强**：对话搜索、重命名、置顶；会话与消息持久化可恢复。
- **全程审计**：`ai_tool_audit` 记录每次工具调用，AI 审计页展示调用记录与模型用量。

### 🖥️ AI 原生工作台

- **统一设计系统**：参考 GitHub Primer / Linear / Vercel / Ant Design，Light / Dark 双主题、CSS Tokens、响应式布局。
- **全局 ⌘K 命令面板**：输入关键词实时跨模块搜索（任务、审批、通知、联系人、邮件、便签、讨论、计划、文件、知识库、会议、日程、流程模板），分组展示结果并一键跳转；也可直接向 AI 提问或跳转页面。
- **工作台**：AI 今日简报（按用户按天缓存，支持「重新生成」）、待办/审批/通知/日程统计、需要关注提醒、今日日程、快捷操作。
- **通知已读**：点击通知或「标为已读」即时标记已读并同步侧边栏角标，支持「全部已读」。
- **统一消息中心**：对标金蝶云星空「信息中心」与用友 BPM「消息中心」，将通知公告、会议邀请、补卡申请与审批、抄送、审批/任务提醒、AI 助理消息统一归类（会议/补卡/抄送/系统/审批/任务/公告）到 `/messages`；支持收件箱 / 星标 / 归档 / 废件箱四个文件夹、类型筛选、已读筛选、关键词搜索、按天分组、未读高亮、消息详情抽屉（打开自动标已读）、星标/归档/删除/恢复、全选与批量操作（标为已读/未读、星标、归档、删除、恢复）、全部已读与加载更多；消息状态持久化在 `ai_message_state`。
- **待办工作台**：`/todo` 聚合待我审批（含工作流节点名、SLA 级别、到期时间、委托来源、已等待小时与逾期标记）、待办任务（新任务/已接收/进行中）、今日日程、未来 7 天会议与管理员待审批的补卡申请（申请人、部门、补卡日期时间与类型、原因、已等待小时与超 24 小时逾期标记），按逾期优先 + 到期时间排序；顶部 6 个统计卡（待我审批/待办任务/今日日程/即将会议/待批补卡/逾期紧急），支持类型筛选（含「补卡审批」）、仅看逾期、排序与搜索；审批可直接批准/驳回（意见弹窗）或勾选批量批准/驳回，任务可一键接收/完成（完成自动通知发布人），补卡可直接通过/驳回（带确认并写审批意见），并可跳转原页面处理。
- **已办查询**：`/done` 汇总我审批的（含审批意见与流程节点名）、我发起的、已完成任务，支持类型筛选、状态筛选（已批准/未通过/已完成）、日期范围与关键词搜索（标题/申请人/审批意见）。
- **顶栏消息铃铛**：消息 / 提醒双 Tab 弹层——未读消息前 6 条、全部已读、查看全部；提醒列表复用主动提醒（逾期任务、待审批、待审批补卡、审批超时、未签到），铃铛显示未读数角标。
- **实时通知推送（SSE）**：登录后 `EventSource` 连接 `/api/workspace/events`，服务端每 5 秒比较快照（未读通知、待办任务、待审批、待审批补卡、逾期任务、最新通知），变化即推送并刷新角标，新通知弹出「新通知：标题」toast；空闲 25 秒心跳保活，铃铛绿色圆点标识实时连接状态。
- **CSV 导出与日历订阅**：任务 / 待我审批 / 我发起的 / 已办支持一键导出 CSV（RFC 4180 转义、公式注入中和、UTF-8 BOM + CRLF，Excel/WPS 直接打开）；日程页「订阅日历」可下载 `.ics` 或生成只读令牌订阅地址 `/api/calendar/feed.ics?token=...`，同步个人日程、共享日程与会议到 Outlook / Apple 日历 / Google 日历，重新生成即吊销旧地址。
- **任务看板**：任务页右上角切换「列表 / 看板」（偏好存 localStorage），看板按 新任务 / 已接收 / 进行中 / 已提交 / 已完成 五列展示并显示列计数，拖动卡片即调用 `POST /api/workspace/tasks/{id}/status` 流转状态（乐观更新、失败回滚并 toast 提示），已完成任务锁定不可拖出，已取消任务单独成列；状态流转写入 `aoa_task_logger`，完成时通知发布人。
- **AI 助理任务与日程操作**：新增写工具 `update_task_status`（按任务 ID 或标题关键词匹配唯一任务并流转状态，复用任务状态接口的权限 / 已完成校验与日志）、`reschedule_schedule`（按 ID 或标题定位本人日程，改期时未传结束时间自动保持原时长，可改描述与优先级）、`cancel_schedule`（取消本人日程并清理共享）；均需在确认卡片点击「确认执行」，结果写回对话并记录 AI 审计。
- **审批讨论**：流程进度抽屉新增「讨论」区，申请人、审批人、工作流处理人与管理员可在审批单下留言（≤500 字）；新评论自动生成站内通知「【审批讨论】<流程名>」推送给其他参与人（申请人 + 所有审批人，评论者本人除外），进入消息中心与顶栏角标；本人或管理员可删除评论；接口 `GET/POST /api/workspace/processes/{id}/comments`、`DELETE .../{commentId}`。
- **考勤补卡**：考勤页新增「补卡申请」弹窗（补卡日期限最近 30 天且不晚于今天、补卡时间 HH:mm、类型上班/下班、原因 ≤500 字，同一日期同一类型仅允许一条待审批或已通过申请）；「我的补卡申请」卡片展示日期时间、类型、状态徽标（待审批/已通过/已驳回）、原因、审批人与意见，待审批可撤回；管理员（`role_id <= 4`）额外看到「待我审批的补卡」队列（申请人、部门、原因、提交时间，通过/驳回带审批意见弹窗，不能审批自己的申请）与「最近已处理」列表；提交补卡时向全部管理员（`role_id <= 4`，不含申请人）推送站内通知「【补卡申请】」，审批后向申请人推送「【补卡审批】补卡申请已通过/被驳回」（含审批人与意见），消息中心自动归类为「补卡」并可跳转考勤页；AI 助理可通过 `request_attendance_fix` 工具（需确认）提交补卡。
- **日程月历**：日程页「日历 / 列表」双视图（偏好存 localStorage，默认月历），月历按周一开头展示当月及相邻月份日期，今天高亮，每格最多显示 3 条日程色条（一般蓝 / 重要黄 / 紧急红，共享日程虚线边框）与「+N 更多」；顶部「上个月 / 下个月 / 今天」导航与优先级图例；点击日期在当日面板查看该日全部日程（时间段、优先级、共享来源、提醒标记、描述），可编辑（标题、起止时间、描述、优先级、提醒）或删除自己的日程，并支持「在此日新建」；后端提供 `GET /api/workspace/schedules/month`、`PUT /api/workspace/schedules/{id}`、`DELETE /api/workspace/schedules/{id}`，仅本人可修改删除，删除同步清理共享关系。
- **任务协作**：任务列表「详情」按钮或看板卡片标题打开任务详情抽屉（宽 560px），展示标题 / 状态 / 类型 / 发布人 / 负责人 / 截止时间 / 描述，以及子任务清单（进度条与完成数、勾选完成、删除、回车快速添加，单任务上限 20 个）、「AI 拆解」按任务标题与描述生成 3–5 个可执行子任务（模型 JSON 输出，失败降级规则模板：按描述换行 / 分号拆解或通用四步）、评论（≤500 字，作者头像与时间，本人或管理员可删除）、流转日志时间线（`aoa_task_logger`）；仅任务接收人、发布人与管理员可查看与协作。
- **AI 周报**：`/weekly-report` 按自然周汇总当前用户的真实工作数据（完成任务、待办与逾期任务、我发布的任务、处理审批、发起申请、会议、日程），顶部 4 个统计卡 + 已完成 / 待办与逾期 / 审批处理 / 会议与日程 / 我发起的申请明细；「生成周报」调用模型网关按固定结构（本周成果 / 进行中与风险 / 下周计划）撰写 Markdown 周报并存入 `ai_weekly_report`（同一周重复生成自动覆盖），模型不可用时降级为规则模板；支持复制、下载 Markdown、按周切换（本周 / 上周 / 任意日期）与历史周报列表（删除）；提示词纳入「AI 周报」场景（`weekly`）可版本化评测，AI 助理亦可通过 `generate_weekly_report` 工具生成周报。
- **深链直达**：消息中心与待办「去处理」支持 `/approvals?focus=<流程ID>`（待审批直接打开批准弹窗、我发起的打开流程进度抽屉）与 `/tasks?focus=<任务ID>`（高亮并滚动到任务）。
- **个人中心重构**：顶部个人资料卡（头像、姓名、角色徽标、账号/部门/职位与直属上级、入职时间、假期余额三项信息块）；基本资料改为双列表单（姓名/性别、邮箱/手机号同行，地址与个性签名通栏）；修改密码新增「确认新密码」实时一致性校验；最近登录记录由大卡片改为紧凑表格（登录时间含「最近」标记、IP 等宽字体、设备/浏览器），默认展示 8 条并支持展开全部/收起。
- **密码哈希与透明迁移**：登录密码使用 PBKDF2-HMAC-SHA256（120,000 次迭代 + 16 字节随机盐）存储为 `pbkdf2$迭代次数$盐$哈希`；历史明文密码在首次成功登录时自动透明迁移为哈希，修改密码与管理员创建用户统一写入哈希；登录记录取真实客户端 IP（支持 `X-Forwarded-For` / `X-Real-IP`）。
- **安全响应头与 CSP**：全站响应附加 `Content-Security-Policy`（`script-src 'self'`，登录页脚本外置为 `/app/login.js`）、`X-Content-Type-Options: nosniff`、`X-Frame-Options: SAMEORIGIN`、`Referrer-Policy`、`Permissions-Policy`；哈希静态资源 `Cache-Control: public, max-age=31536000, immutable`，HTML 与 Service Worker `no-cache`。
- **统一异常与请求追踪**：API 异常统一返回 `{success:false,message,status,path}` JSON（400/405/413/415/500），不泄露堆栈；每个响应带 `X-Request-Id` 并写入日志 MDC，便于按请求排查。
- **会话与稳定性**：会话 Cookie `HttpOnly` + `SameSite=Lax`、8 小时超时；优雅停机（20 秒）；上传限制 100MB / 请求 120MB；前端 `ErrorBoundary` 捕获渲染异常与发版后的懒加载失败并提供刷新入口。
- **数据库索引与日志**：`SchemaMigration` 幂等补齐 15 个高频查询复合索引（消息、待办、已办、审批、任务、日程、登录记录、审计等）；Logback 控制台 + 按天滚动文件日志（`logs/oasys.log`，单文件 10MB、保留 7 天、总量 200MB）。
- **健康检查与容器**：`/api/health` 返回状态、数据库、AI 配置、版本号与运行时长；Dockerfile 与 docker-compose 增加健康检查与 JVM 内存参数。
- **表单字段交互优化**：统一 `Field` 组件与校验工具（必填星标、行内错误提示、错误态红框、`aria-invalid`、提示文案），覆盖任务、日程、会议、邮件、审批智能填单、审批委托、个人中心、系统管理、通讯录、费控、电子签章、知识库、采集源、公文助手、便签、计划、讨论与工作流表单；任务接收人、会议参会人、邮件收件人支持通讯录 datalist 联想；会议时间与审批委托改用 `datetime-local` 选择器；日程修改开始时间自动顺延结束时间；任务截止日期、计划结束日期、已办日期范围校验先后顺序；审批意见与批量审批提供常用意见快捷短语；弹窗与抽屉支持 Esc 关闭；工作流表单必填字段保存前校验。
- **登录安全**：登录失败 5 次后锁定 10 分钟（按账号 + IP 计数），成功登录自动清零。
- **健康检查**：`GET /api/health` 返回服务、数据库与 AI 配置状态，便于容器编排与监控探活。
- **全模块页面**：任务、审批（AI 预审 + 智能填单 + 批量审批）、消息中心 / 待办 / 已办、日程、考勤、通讯录（同事通讯录 + 地址簿）、邮件、文件、便签、讨论、计划、流程管理（审批进度时间线）、数据洞察、个人中心、系统管理、AI 审计。
- **审批增强**：待我审批支持多选与批量批准/驳回；「我发起的」与流程详情提供审批进度时间线（提交 → 审批节点 → 结果）。
- **审批流程闭环**：申请人可撤回未处理申请、一键催办（1 小时限一次）；审批人可转办、加签协办；支持审批委托（按时间段与流程类型代理审批，意见自动标注「代 XX 审批」）；任一审批人处理后其余待办自动关闭。
- **流程效率分析**：审批页「效率分析」标签展示申请总量与状态分布、平均审批时长、超 24 小时积压、按流程类型/审批人统计、近 7 天趋势与瓶颈清单。
- **AI 写作助手**：审批意见与邮件撰写支持「AI 起草」，覆盖审批意见、邮件、通知公告、工作总结、会议纪要、发言稿、便签整理、讨论总结 8 类场景，模型不可用时自动降级模板。
- **会议管理**：会议室管理、会议预定（自动检测会议室时间冲突）、参会人站内通知、会议取消通知；会议纪要支持 AI 生成（主题/时间/地点/参会人/讨论要点/决议/待办）并可一键生成待办任务。
- **知识库文档管理**：制度文档增删改查、分类与来源管理、按角色设置可见范围（AI 检索自动按角色过滤）、AI 检索测试（RAG-lite 关键词/二元组命中与相关度）；新增「从文件导入」（`.txt` / `.md` / `.csv`，≤100KB，本地 FileReader 读取并自动填充标题、来源与正文，可编辑后再保存，不占用上传带宽）。
- **邮件转发与知识库导入**：邮件详情新增「转发」——自动生成「转发：<原主题>」、清空收件人并引用原邮件的发件人 / 时间 / 收件人 / 主题 / 正文，可补充说明后发送或存草稿；知识库新增文档弹窗支持从本地文本文件一键导入并自动补全标题与来源。
- **草稿继续编辑与发送**：草稿箱打开邮件详情显示「继续编辑」——弹窗以「编辑草稿」打开并预填收件人、主题与正文，可继续修改后「存草稿」（原地更新不产生重复草稿）或直接「发送」（原草稿 `mail_push` 置 1、投递到收件人收件箱并移入已发送）；已发送邮件不能再作为草稿修改，越权或不存在草稿给出明确提示。
- **便签 AI 整理与讨论 AI 总结**：便签编辑弹窗内容区新增「AI 整理要点」按钮，调用 AI 写作 `note` 场景（便签整理）将零散记录整理为结构化要点列表，结果卡片支持「替换正文 / 追加到末尾 / 忽略」；讨论详情抽屉新增「AI 讨论总结」卡片，一键总结正文与回复中的核心观点、结论与待办事项，可「重新总结」；模型不可用时自动降级模板。
- **文件模块增强**：`FileService` 抽取文件搜索 / 重命名 / 预览逻辑——顶部搜索框跨全部文件夹按名称搜索（`GET /api/workspace/files?q=`，返回位置文件夹、大小与时间），文件与文件夹支持重命名（`PUT /api/workspace/files/{id}/rename`、`PUT /api/workspace/files/folders/{id}/rename`，校验空名、超 120 字、斜杠、归属与根目录保护），文件支持在线预览（`GET /api/workspace/files/{id}/preview`：文本类前 100KB 直接展示并提示截断、图片 ≤2MB 以 data URL 内嵌、其他类型提示下载查看，路径穿越与丢失文件均安全拦截）。
- **AI 助理文件与便签工具**：新增只读工具 `search_files`（跨文件夹按名称搜索本人未删除文件）、`read_file`（读取文本类文件内容，最多前 100KB；图片与其他类型仅返回文件信息提示）与 `search_notes`（按标题或内容搜索本人便签，返回摘要、分类与重要程度）；新增写工具 `create_note`（需确认，支持标题、正文、分类名称与重要标记）。`WorkspaceNoteService` 抽取便签新建领域逻辑，便签页与 AI 助理共用；AI 助理欢迎页新增「查找文件」「记个便签」快捷提问。
- **每日简报与提醒纳入待审批补卡**：`/ai/briefing` 与每日简报新增 `pendingAttendanceFixes`（管理员可见的待审批补卡数量与前 5 条明细：申请人、部门、日期时间、类型、原因、提交时间）；主动提醒新增「待你审批的补卡」并跳转 `/todo`；SSE 快照 `pendingTodo` 计入待审批补卡，与待办工作台、侧边栏角标保持一致。
- **公文与合同助手**：15 种国标公文文种 AI 拟稿、敏感词检测（内置 19 个 + 自定义词库，标注分类与上下文）、合同要素抽取与风险审查（甲方/乙方/标的/金额/期限/签订日期 + 风险点与修改建议 + 签署建议）。
- **可视化工作流引擎（拖拽式流程设计器）**：对标金蝶/用友高端工作流引擎，全屏画布支持从组件库拖拽开始、审批、会审、条件分支、消息、抄送、并行分支、汇聚、子流程、结束 10 类节点，节点拖动定位、端口拖拽连线、属性面板配置审批人/审批模式（单人/或签/会签）、条件分支（字段 + 运算符 + 比较值 → 目标节点 + 默认分支）、消息/抄送收件人与模板占位符、超时边界（提醒/升级/自动批准/自动驳回）、子流程模板，支持自动布局与前后端校验；运行时按流程图执行会签/或签、条件分支、消息与抄送通知、并行分支与汇聚、子流程嵌套、超时升级、驳回终止与撤回取消，每个动作写入流转日志与数据存证链；审批页流程进度抽屉展示工作流节点状态、流转日志与表单字段权限。
- **工作流高级能力**：流程版本发布/灰度/回滚（`ai_process_template_version`）、表单字段级权限矩阵（提交与审批节点隐藏/只读/可编辑/必填，审批人可修改授权字段）、流程模拟运行与图形回放（`WorkflowReplay`）、实例监控看板（状态统计、节点积压瓶颈、按模板统计、超时催办与回放）。
- **工作流对标补齐**：动态审批人令牌（applicant/leader/leader:N/role/dept/deptleader/field）、信号捕获节点与审批节点边界信号中断跳转、组合条件表达式（&&/||/!/比较/括号/contains/startsWith/endsWith/len/in）、多级 SLA 升级策略（逐级 notify/escalate/approve/reject）、流程变更影响分析与运行中实例迁移、流程挖掘（路径变体、节点耗时、偏差实例、吞吐趋势）、实例批量转办与终止（仅管理员）。
- **React Flow 专业流程设计器**：基于 GitHub 高星开源组件库 `@xyflow/react`（React Flow）重写可视化流程设计器，专注拖拽式审批节点与连线自定义——自定义节点卡片（渐变图标块、类型标签、名称、审批人头像圈、摘要、SLA/信号/条件/模式徽标、悬浮/选中工具条复制与删除）、并行/汇聚菱形网关、开始/结束渐变描边胶囊、自定义连线（平滑折线、箭头、条件/默认/边界信号标签胶囊、选中流动虚线）、点阵背景、缩放控制条、可拖拽小地图、框选/多选/Delete 删除、滚轮平移与缩放、面板收起/展开、适应画布与自动布局；节点卡片与连线样式统一走主题变量，深浅色主题自适应。
- **组件高级交互**：撤销/重做（工具栏按钮与 Ctrl+Z / Ctrl+Shift+Z / Ctrl+Y，最多 60 步）、Ctrl+D 复制节点、节点悬浮工具条复制/删除、连线悬停或选中显示中点操作胶囊（「+」在连线中插入审批节点、「×」删除连线）、选中连线流动虚线动画、连线标签与操作按钮随缩放反向补偿保持可读、10px 网格吸附、工具栏实时缩放百分比、连接校验（禁止结束节点出线、条件节点直连、连入开始节点、自连与重复连线）、拖拽节点与连线操作全部纳入撤销历史。
- **审批节点类型扩展**：组件库按「审批节点 / 流程控制 / 通知协作」分组，新增「或签」「会签」「依次审批」「自动审批」「等待延迟」节点；审批/会审节点属性面板提供动态审批人令牌快捷插入（申请人/直属上级/上两级/部门负责人/角色/部门/表单字段）、审批模式（单人/或签/会签/依次审批）、多级 SLA 与边界信号配置；自动审批节点支持自动通过/自动驳回与触发条件表达式；等待延迟节点支持配置等待小时数。
- **依次审批（seq）**：`joint` 节点新增 `mode=seq`，运行时仅为首位审批人创建待办，审批通过后按审批人顺序自动为下一位创建待办并通知，全部通过后继续流转；驳回则终止流程。
- **自动审批（auto）**：新增 `auto` 节点（`autoAction` approve/reject + 可选 `expression`），表达式为空或为真时执行自动通过/自动驳回（驳回复用统一驳回逻辑：跳过待办、关闭审批记录、流程置为未通过并通知申请人），表达式为假时不执行动作直接流转到下一节点（支持「满足条件自动通过，否则人工审批」）。
- **等待延迟（timer）**：新增 `timer` 节点（`delayHours`），到达节点后创建系统等待任务并暂停流程，等待到期后由超时扫描任务自动继续流转；`ai_workflow_task.assignee_id` 允许为空（`SchemaMigration` 自动迁移），监控统计、催办与批量转办自动排除等待任务。
- **低代码流程模板**：配置流程模板（名称、分类、表单字段：文本/多行/数字/日期/下拉 + 必填、审批人链），按模板发起申请自动生成动态表单并进入审批流；流程详情展示模板表单数据。
- **智能审批规则**：按流程类型 + 条件（金额/天数/标题/类型 + 比较/包含）配置自动审批规则，命中规则的申请提交后自动批准（复用审批工具，考勤/意见等副作用一致）；支持「立即执行规则」批量处理待办。
- **数据存证链**：审批决定与撤回自动写入哈希存证链（`chain_hash = SHA-256(prev_hash + content_hash)`），提供存证记录列表与一键校验，任何篡改都会导致校验失败。
- **AI 评测体系**：AI 助理回答支持 👍/👎 反馈；AI 审计页展示工具调用成功率、AI 预审采纳率、任务闭环率、用户满意度与工具调用排行。
- **提示词版本管理与 A/B 评测**：AI 审计页可管理各场景（AI 助理 / AI 写作 / 合同审查 / 审批 Copilot / 数据洞察 / 智能填单 / 审批规则生成）的提示词版本，按权重随机分流并记录每个版本的调用次数与成功率。
- **敏感字段脱敏**：身份证号、银行卡号、手机号、薪资与密码在进入模型上下文、工具返回与审计记录前自动脱敏（如 `138****5678`、`110101********1234`）。
- **会话导出**：AI 助理会话支持一键导出 Markdown（`/ai/conversations/{id}/export?format=md`，也支持 `format=json`）。
- **自然语言生成审批规则**：在「流程设计 → 自动审批规则」输入一句话（如「500 元以下的费用报销自动批准」）即可生成规则草稿并填入表单；AI 助理也可通过 `create_approval_rule` 工具创建规则（需确认）。
- **AI 一句话生成审批流**：在「流程设计 → 新建流程模板」输入一句话（如「员工请假 3 天以上需要部门经理审批，超过 5 天加总经理审批」「采购 1000 元以下由部门经理审批，1000 到 5000 元由财务经理审批，超过 5000 元由总经理审批，抄送人事」），自动生成流程名称、分类、说明、动态表单字段、审批人与可视化流程图（条件分支 / 依次审批 / 会签 / 抄送 / 自动通过），可直接打开设计器继续拖拽调整后保存；LLM 结构化生成后经 `WorkflowService.normalize` 校验与修复（节点类型别名、审批人令牌归一化、按名称解析目标节点、补全开始/结束与悬空连线、剔除不支持节点并旁路连线），模型不可用或草稿无效时自动降级为中文规则解析（阈值/区间/否则分支/会签/依次/抄送/具体审批人）。
- **开放 API 与个人访问令牌**：在「个人中心 → 个人访问令牌（开放 API）」创建令牌（名称、权限范围 read/write/approve、有效期 30/90/365 天或永不过期），明文只显示一次，列表展示前缀、权限、状态、最近使用与过期时间并支持吊销；令牌以 SHA-256 哈希存储，通过 `Authorization: Bearer oasys_pat_...` 调用 `/api/open/v1/**` 开放接口（当前用户档案、我的任务、创建任务、待我审批、我发起的、审批流程、通知公告、我的日程、创建日程、搜索通讯录），并自动跳过会话登录拦截；提供 OpenAPI 3.0 文档 `/api/open/v1/openapi.json` 与 [开放 API 文档](docs/open-api.md)；过期、已吊销、账号冻结返回 401，权限不足返回 403。
- **通知公告中心**：`ai_announcement` 表记录发布人、推送范围与重要程度；公告正文写入 `aoa_notice_list`（content 升级为 MEDIUMTEXT）并为每位接收人生成 `aoa_notice_user_relation`，与消息中心、顶栏角标和 SSE 实时推送天然打通；发布/删除公告写入操作审计。
- **系统监控**：管理后台「系统监控」页签（`GET /api/workspace/admin/system-status`，仅管理员）展示服务运行时长、JVM 堆内存与线程、数据库连通性与延迟、关键表数据量（用户/流程/任务/通知/AI 会话/工具调用）、SSE 实时连接数、AI 今日调用与 Token 用量、5 个定时任务最近运行状态（成功/失败/耗时/结果，`JobRuns` 内存注册表）以及最近 WARN/ERROR 告警日志（`LogBuffer` 环形缓冲 + Logback `LogBufferAppender`，保留最近 50 条）。
- **操作审计日志**：新增 `ai_operation_log` 表与「系统管理 → 操作审计」页签，自动记录管理员对用户（创建/更新/冻结/解冻/删除）、部门、职位、角色、工具权限、流程模板（创建/更新/删除/发布版本/回滚/迁移实例）、流程实例批量终止/转办、提示词版本与 API 令牌（创建/吊销）的操作，包含操作人、模块、动作、对象、详情、IP 与时间，支持按模块筛选、关键词搜索与分页。
- **AI 邮件助手**：邮件详情抽屉一键「摘要与待办」——生成邮件摘要、提取待办事项并识别截止日期（`yyyy-MM-dd`、`M月D日`、今天/明天/后天、本周/下周X、N 天内）、起草建议回复；每条待办可一键创建为任务（自动带入截止日期并指派给当前用户），建议回复可一键填入回复邮件；LLM 不可用时降级为规则提取。
- **移动端 PWA**：支持安装到桌面/主屏幕，Service Worker 缓存离线壳与静态资源，响应式布局适配手机。
- **性能优化**：前端路由级懒加载（主包从 550KB 降至 300KB）、移除旧版静态资源与拦截器冗余查询、修复验证码会话偶发丢失问题。
- **全新登录页**：`/app/login.html`，品牌渐变面板 + 登录卡片 + 验证码 + 错误提示。

### 🏢 企业级 OA 能力

| 模块 | 能力 |
| --- | --- |
| **任务** | 我的待办 / 我发布的，状态与进度管理；列表 / 看板双视图，看板支持拖拽换列（新任务 → 已接收 → 进行中 → 已提交 → 已完成），已完成任务锁定不可重开，已取消任务单独成列；任务详情抽屉含子任务清单与进度、AI 拆解子任务、评论与流转日志 |
| **审批 / 流程** | 待我审批 / 我发起的，费用报销、出差、请假、加班、离职等流程，AI 预审与智能填单；流程进度抽屉含审批进度时间线、工作流节点、表单字段与「讨论」区（参与人评论 + 站内通知） |
| **日程 / 会议 / 考勤** | 日程月历视图（周一开头月网格、今天高亮、优先级配色、当日面板）与列表视图，新建 / 编辑 / 删除日程与 ICS 订阅；会议室预定、冲突检测、会议邀请/取消通知、会议纪要与待办（AI 助理可查询 / 预定 / 取消会议与生成会议纪要）；月度考勤统计与明细、补卡申请与审批（提交 / 撤回 / 管理员通过或驳回、站内通知） |
| **消息中心 / 待办 / 已办** | 统一消息中心（收件箱/星标/归档/废件箱、分类筛选、批量操作、详情抽屉、补卡消息归类）；待办工作台（审批/任务/日程/会议/待批补卡聚合、逾期优先、批量批准/驳回、任务接收/完成、补卡就地通过/驳回）；已办查询（我审批的/我发起的/已完成任务、状态与日期筛选） |
| **通知公告 / 通讯录** | 通知公告中心：管理员发布公告（全员 / 按部门 / 指定成员，一般/重要/紧急，置顶，正文最长 2000 字），发布后实时推送到在线成员（SSE 角标 + toast）并进入消息中心；公告列表含当前用户已读状态，发布者可查看已读率与已读/未读明细；同事通讯录与个人地址簿 |
| **AI 周报** | 按自然周汇总真实工作数据（完成任务 / 待办与逾期 / 处理审批 / 发起申请 / 会议 / 日程），一键生成结构化周报（AI 撰写或规则模板）、复制与下载 Markdown、按周切换与历史周报管理 |
| **邮件** | 收件箱、已发送、草稿箱（草稿可继续编辑并原地更新或发送）、星标、回收站，写邮件、回复、转发（引用原邮件）、AI 邮件助手（摘要 / 待办 / 回复草稿）、AI 助理发邮件（需确认，可存草稿）、星标、删除 |
| **文件** | 个人云盘：跨文件夹名称搜索、文件夹、上传、在线预览（文本 / 图片）、重命名文件与文件夹、下载、删除；AI 助理可搜索文件并读取文本内容 |
| **便签 / 讨论 / 计划** | 分类便签与重要标记（AI 整理要点：替换正文 / 追加到末尾 / 忽略；AI 助理可搜索与新建便签）；话题与回复（AI 讨论总结：核心观点 / 结论 / 待办）；周/月计划与状态 |
| **电子签章** | 印章管理（组织印章/个人签名）、文档签署、哈希验签、签署文档预览与打印、存证链锚定 |
| **费控中心** | 发票文本识别、发票台账、费控规则（单笔/类别/月度预算）、重复/连号/大额整数/超标校验、月度费用统计 |
| **智能采集** | RSS/Atom 采集源管理、立即采集与每日定时采集、资讯列表、一键推送到通知 |
| **个人中心 / 系统管理** | 资料、密码、登录记录；用户、部门、职位、角色、菜单、状态、类型、登录日志 |

## 🧠 AI 能力

### 工具清单（33 个）

| 只读工具 | 写工具（需确认） |
| --- | --- |
| `get_my_profile` 个人档案 | `create_leave_request` 发起请假 |
| `get_my_tasks` 我的任务 | `create_expense_request` 发起报销 |
| `get_my_schedule` 我的日程 | `create_task` 创建任务 |
| `get_my_attendance` 我的考勤 | `create_schedule` 创建日程 |
| `get_my_meetings` 我的会议 | `request_attendance_fix` 提交补卡申请 |
| | `update_task_status` 更新任务状态 |
| | `reschedule_schedule` 调整日程时间 |
| | `cancel_schedule` 取消日程 |
| | `book_meeting` 预定会议 |
| | `cancel_meeting` 取消会议 |
| | `generate_meeting_minutes` 生成会议纪要 |
| | `send_mail` 发送邮件（可存草稿） |
| | `create_note` 新建便签 |
| `search_files` 搜索文件 | |
| `read_file` 读取文件内容 | |
| `search_notes` 搜索便签 | |
| `get_my_processes` 我的申请 | `approve_process` 审批流程 |
| `get_pending_approvals` 待我审批 | `create_approval_rule` 创建自动审批规则 |
| `search_contacts` 通讯录 | |
| `search_notices` 通知公告 | |
| `get_today_briefing` 今日简报 | |
| `search_knowledge` 制度知识库 | |
| `query_insights` 数据洞察分析 | |
| `list_my_memories` 查看长期记忆 | `save_memory` 保存长期记忆 |
| `generate_weekly_report` 生成工作周报 | |

### 使用示例

登录后进入 `/workspace`，点击「AI 助理」或右下角悬浮按钮，直接输入自然语言：

- 「我有哪些待办任务？」
- 「待我审批的有哪些？」
- 「帮我请明天上午的假，事由是个人事务」
- 「查一下我本月的考勤情况」
- 「报销超过 5000 元需要谁审批？」
- 「本月各部门报销金额排行」
- 「生成今日工作简报」
- 「生成本周工作周报」
- 「帮我补昨天的上班卡，忘记打卡了」
- 「我明天有什么会议？」
- 「帮我预定明天下午 3 点在「三楼会议室」开项目周会，参会人小罗，议题：进度同步」
- 「把刚才预定的项目周会取消」
- 「帮我给项目周会写会议纪要：确认了进度同步方案，小罗下周三前输出排期」
- 「帮我给小罗发邮件，主题：项目周会安排，内容：明天下午 3 点在「三楼会议室」开项目周会，请准时参加」
- 「把任务「整理年度预算」标记为进行中」
- 「把明天的项目周会改到下午 3 点」
- 「取消明天下午的日程」
- 「帮我找一下名称包含「周会」的文件并读取内容」
- 「帮我找一下关于客户沟通的便签」
- 「帮我记个便签：标题客户沟通要点，内容确认需求范围，下周三前提交方案，分类工作」

涉及写操作时，在确认卡片上点击「确认执行」或「取消」。

## 🏗️ 系统架构

```mermaid
flowchart TB
    subgraph Client["前端 · React 19 + TypeScript + Vite"]
        SPA["AI 原生工作台 SPA<br/>/workspace/*"]
        LOGIN["全新登录页<br/>/app/login.html"]
    end

    subgraph API["后端 · Spring Boot 2.7"]
        WC["WorkspaceController<br/>工作台 / AI / 任务 / 审批 / 日程 / 考勤 / 通知 / 通讯录"]
        MC["ModulesController<br/>邮件 / 文件 / 便签 / 讨论 / 计划 / 流程"]
        AC["AdminController<br/>个人中心 / 系统管理 / 地址簿"]
        LC["LoginsController<br/>登录 / 验证码 / 登出"]
        LR["LegacyRedirectController<br/>旧路由 302 到新 SPA"]
    end

    subgraph AI["AI Agent Core"]
        AGENT["Agent 运行时<br/>规划循环 · SSE 流式 · 写操作确认"]
        TOOLS["AiToolRegistry<br/>16 个领域工具"]
        GW["LlmGateway<br/>多模型路由 · 降级 · 用量统计"]
        RAG["KnowledgeService<br/>制度知识库检索"]
        COPILOT["ApprovalCopilotService<br/>审批预审"]
        INSIGHT["InsightsService<br/>数据洞察"]
        FORM["SmartFormService<br/>智能填单"]
        REMIND["ReminderService<br/>主动提醒 / 订阅"]
    end

    subgraph Data["数据层"]
        MYSQL[("MySQL 8.0<br/>OA 业务表 + ai_* 表")]
        FILES[("本地文件存储<br/>./uploads")]
        LLM["智谱 GLM / OpenAI 兼容模型"]
    end

    SPA --> WC & MC & AC
    LOGIN --> LC
    WC --> AGENT & TOOLS & RAG & COPILOT & INSIGHT & FORM & REMIND
    AGENT --> GW --> LLM
    AGENT --> TOOLS --> MYSQL
    RAG --> MYSQL
    COPILOT --> GW
    INSIGHT --> MYSQL
    FORM --> GW
    MC --> MYSQL & FILES
    AC --> MYSQL
```

**分层职责**

- **前端**：单一 SPA 入口 `static/app/`，`BrowserRouter basename="/workspace"`，Spring Boot 对 `/workspace/**` 做 SPA fallback。
- **接口层**：`/api/workspace/*` 复用领域工具与 JdbcTemplate 查询，保证 UI 与 AI 数据一致；未登录 API 返回 401 JSON。
- **AI 层**：Agent 运行时、工具注册表、模型网关、知识库、审批 Copilot、数据洞察、智能填单、主动提醒。
- **数据层**：MySQL 8.0 存业务数据与 `ai_*` 表（启动时自动建表，幂等）；文件存本地 `./uploads`。

## 🛠️ 技术栈

### 后端

| 技术 | 版本 | 说明 |
| --- | --- | --- |
| Spring Boot | 2.7.18 | 核心框架 |
| Java | 17 | 运行时 |
| Spring Data JPA | 2.7.18 | 数据持久层 |
| MyBatis | 2.3.2 | SQL 映射框架 |
| MySQL | 8.0 | 数据库 |
| Maven | 3.x | 项目构建 |
| 智谱 GLM（OpenAI 兼容流式接口） | glm-4-flash | AI Agent 模型 |

### 前端

| 技术 | 版本 | 说明 |
| --- | --- | --- |
| React | 19 | 工作台 SPA |
| TypeScript | 5 | 类型安全 |
| Vite | 8 | 构建工具 |
| lucide-react | - | 图标库 |
| marked + DOMPurify | - | Markdown 渲染与净化 |

> 旧版 FreeMarker 模板（153 个 `.ftl`）、旧页面控制器与旧前端页面已全部删除，`spring.freemarker.enabled=false`；`static/app/` 为唯一前端入口（`index.html` 工作台 SPA + `login.html` 登录页）。

## 🚀 快速开始

### 环境要求

| 组件 | 版本要求 |
| --- | --- |
| JDK | 17+ |
| MySQL | 8.0+ |
| Maven | 3.5+ |
| Node.js | 20+（仅重新构建前端时需要） |

### 1. 克隆项目

```bash
git clone https://github.com/kedamano/oasys.git
cd oasys
```

### 2. 导入数据库

```bash
mysql -u root -p < oasys.sql
```

### 3. 配置数据库

编辑 `src/main/resources/application.properties`：

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/oasys?autoReconnect=true&useSSL=false&characterEncoding=utf-8
spring.datasource.username=root
spring.datasource.password=your_password
```

### 4. 配置 AI（可选）

API Key 通过环境变量提供，**不要写入仓库**：

```bash
# Windows PowerShell
$env:ZHIPU_API_KEY="your_api_key_here"

# macOS / Linux
export ZHIPU_API_KEY="your_api_key_here"
```

```properties
zhipu.api.key=${ZHIPU_API_KEY:}
zhipu.api.url=https://open.bigmodel.cn/api/paas/v4/chat/completions
zhipu.model=glm-4-flash
```

> 未配置 `ZHIPU_API_KEY` 时，AI 对话会提示未配置，今日简报自动降级为规则版；其余功能不受影响。

### 5. 构建前端（可选）

仓库已包含构建产物 `src/main/resources/static/app/`，仅在修改前端源码后需要重新构建：

```bash
cd frontend
npm install
npm run typecheck
npm run build   # 输出到 src/main/resources/static/app
```

### 6. 启动项目

```bash
mvn spring-boot:run
```

或运行 `OasysApplication.java` 中的 `main` 方法，或打包后运行：

```bash
mvn -Dmaven.test.skip=true package
java -jar target/oasys.jar
```

### 7. 访问系统

浏览器访问：`http://localhost:8088/logins`，进入全新登录页 `/app/login.html`，登录后自动进入 AI 原生工作台 `/workspace`。

健康检查：`curl http://localhost:8088/api/health` 返回 `{"status":"UP","db":true,"aiConfigured":true,...}`。

### 8. Docker 一键部署（可选）

仓库提供多阶段构建的 `Dockerfile` 与 `docker-compose.yml`（MySQL 8.0 + 应用，自动导入 `oasys.sql` 初始化）：

```bash
# 可选：提供 AI Key 以启用大模型能力
export ZHIPU_API_KEY="your_api_key_here"
docker compose up -d --build
# 访问 http://localhost:8088/logins
```

`docker-compose.yml` 通过 `SPRING_DATASOURCE_URL` / `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` 覆盖数据库连接，`uploads` 卷持久化上传文件。

### 9. 持续集成

`.github/workflows/ci.yml` 在 push / PR 时自动执行：后端 `mvn -B test`（102 个单元测试）与前端 `npm ci && npm run typecheck && npm run build`。

默认账号：

- 账号：`soli` / 密码：`123456`
- 账号：`test` / 密码：`test`

> 旧版路由（`/index`、`/task`、`/mail`、`/filemanage`、`/noteview`、`/chatmanage`、`/planview`、`/flowmanage`、`/usermanage`、`/addrmanage`、`/userpanel` 等）统一 302 重定向到对应的新 SPA 页面。

## ⚙️ 配置说明

### 数据库

```properties
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver
spring.datasource.url=jdbc:mysql://localhost:3306/oasys?autoReconnect=true&useSSL=false&characterEncoding=utf-8
spring.datasource.username=root
spring.datasource.password=your_password
```

### AI 助理与模型网关

```properties
# 智谱AI API密钥（从环境变量读取）
zhipu.api.key=${ZHIPU_API_KEY:}

# 智谱AI API地址（可选，默认即可）
zhipu.api.url=https://open.bigmodel.cn/api/paas/v4/chat/completions

# 使用的AI模型（可选）
# glm-4-flash: 免费快速模型
# glm-4: 标准模型
# glm-4-plus: 增强模型
zhipu.model=glm-4-flash

# 模型网关：多模型顺序路由与失败自动降级
ai.llm.models=glm-4-flash,glm-4-plus
ai.llm.fallback-enabled=true

# AI Agent 表结构自动初始化（幂等）
spring.sql.init.mode=always
spring.sql.init.schema-locations=classpath:db/ai-agent-schema.sql
```

> 首次启动会自动创建 `ai_conversation`、`ai_message`、`ai_pending_action`、`ai_tool_audit`、`ai_knowledge_doc`、`ai_conversation_pin`、`ai_subscription`、`ai_llm_usage`、`ai_push_log`、`ai_push_setting`、`ai_role_tool`、`ai_seal`、`ai_esign_record`、`ai_invoice`、`ai_expense_policy`、`ai_collect_source`、`ai_collect_item` 等表。

### 电子签章 / 费控 / 智能采集

```properties
# 智能采集定时任务（默认每天 08:30；设为 "-" 可关闭）
ai.collect.cron=0 30 8 * * *
```

> 电子签章为自研 SHA-256 哈希签章（内容哈希 + 签章绑定签名 + 验签码 + 存证链），正式合同签署可对接第三方 CA/电子签章平台；发票识别当前为文本解析模式，可对接外部 OCR 服务；信创适配详见 [docs/xinchuang-adaptation.md](docs/xinchuang-adaptation.md)。

### 多模型网关（多供应商 / 限流 / 成本预算）

```properties
# 启用的供应商列表（按 priority 升序尝试，失败自动降级）
ai.llm.providers=zhipu
ai.llm.provider.zhipu.name=\u667a\u8c31 GLM
ai.llm.provider.zhipu.base-url=https://open.bigmodel.cn/api/paas/v4/chat/completions
ai.llm.provider.zhipu.api-key=${ZHIPU_API_KEY:}
ai.llm.provider.zhipu.models=glm-4-flash,glm-4-plus
ai.llm.provider.zhipu.rpm=60
ai.llm.provider.zhipu.daily-token-budget=2000000
ai.llm.provider.zhipu.cost-per-1k-input=0
ai.llm.provider.zhipu.cost-per-1k-output=0

# DeepSeek（OpenAI 兼容）
# ai.llm.provider.deepseek.name=DeepSeek
# ai.llm.provider.deepseek.base-url=https://api.deepseek.com/chat/completions
# ai.llm.provider.deepseek.api-key=${DEEPSEEK_API_KEY:}
# ai.llm.provider.deepseek.models=deepseek-chat
# ai.llm.provider.deepseek.rpm=60
# ai.llm.provider.deepseek.daily-token-budget=1000000
# ai.llm.provider.deepseek.cost-per-1k-input=0.002
# ai.llm.provider.deepseek.cost-per-1k-output=0.008

# 通义千问（DashScope OpenAI 兼容模式）
# ai.llm.provider.qwen.name=\u901a\u4e49\u5343\u95ee
# ai.llm.provider.qwen.base-url=https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions
# ai.llm.provider.qwen.api-key=${DASHSCOPE_API_KEY:}
# ai.llm.provider.qwen.models=qwen-plus
# ai.llm.provider.qwen.rpm=60
# ai.llm.provider.qwen.daily-token-budget=1000000
# ai.llm.provider.qwen.cost-per-1k-input=0.0008
# ai.llm.provider.qwen.cost-per-1k-output=0.002

# 私有化模型（任意 OpenAI 兼容端点）
# ai.llm.provider.private.name=\u79c1\u6709\u5316\u6a21\u578b
# ai.llm.provider.private.base-url=http://localhost:8000/v1/chat/completions
# ai.llm.provider.private.api-key=${PRIVATE_LLM_API_KEY:}
# ai.llm.provider.private.models=local-model
# ai.llm.provider.private.rpm=120
# ai.llm.provider.private.daily-token-budget=0
# ai.llm.provider.private.priority=10
```

### 主动推送

```properties
ai.push.enabled=true
ai.push.briefing-cron=0 0 8 * * ?
ai.push.reminder-cron=0 0 9,14,18 * * ?
# IM Webhook（钉钉/企业微信/飞书/通用 JSON），留空则跳过 webhook 渠道
ai.push.webhook-url=
ai.push.webhook-type=generic
```

### 文件存储

```properties
# 上传文件根目录（相对路径会解析为绝对路径）
app.file.root=./uploads
```

## 🛡️ 生产级加固与运维

### 环境变量

| 变量 | 说明 | 默认值 |
| --- | --- | --- |
| `DB_URL` | 数据库 JDBC 地址 | `jdbc:mysql://localhost:3306/oasys?...` |
| `DB_USERNAME` | 数据库账号 | `root` |
| `DB_PASSWORD` | 数据库密码 | `123456` |
| `ZHIPU_API_KEY` | 智谱 GLM API Key（不写入仓库） | 空 |
| `LOG_FILE` | 滚动日志文件路径 | `logs/oasys.log` |
| `JAVA_OPTS` | JVM 参数（Docker 镜像默认 `-XX:MaxRAMPercentage=75 -XX:+UseG1GC`） | — |

### 安全基线

- **密码存储**：PBKDF2-HMAC-SHA256（120,000 次迭代、16 字节随机盐、256 位密钥），格式 `pbkdf2$120000$<salt>$<hash>`；历史明文密码在首次登录成功时自动升级为哈希，无需人工重置。演示账号 `soli / 123456` 首次登录后数据库中的密码即为哈希值，登录方式不变。
- **会话**：Cookie `HttpOnly` + `SameSite=Lax`，会话 8 小时过期；未登录访问 `/api/*`、`/ai/*` 返回 401 JSON；登录失败 5 次锁定 10 分钟。
- **响应头**：`Content-Security-Policy`（`default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob: https:; connect-src 'self'; frame-ancestors 'self'`）、`X-Content-Type-Options: nosniff`、`X-Frame-Options: SAMEORIGIN`、`Referrer-Policy: strict-origin-when-cross-origin`、`Permissions-Policy`。
- **上传限制**：单文件 100MB、单请求 120MB，超限返回 413 JSON。
- **异常处理**：API 异常统一为 `{success:false,message,status,path}`，服务端记录带 `X-Request-Id` 的错误日志，不向客户端暴露堆栈。

### 日志与健康检查

- 日志同时输出到控制台与 `logs/oasys.log`（按天 + 10MB 滚动，保留 7 天，总量上限 200MB），每行包含请求 ID。
- 健康检查：`curl http://127.0.0.1:8088/api/health` 返回 `status`、`db`、`aiConfigured`、`version`、`uptimeSeconds`；Docker 镜像与 compose 已配置 `HEALTHCHECK`。
- 优雅停机：`server.shutdown=graceful`，停机时等待进行中的请求完成（最长 20 秒）。

### 数据库索引与备份

- 启动时 `SchemaMigration` 幂等创建 15 个复合索引（消息关系、已办、流程、任务、日程、登录记录、邮件、审计、会话消息、工作流实例等），已存在则跳过。
- 备份与恢复示例：

```bash
# 备份
mysqldump -uroot -p --single-transaction --routines --triggers oasys > backup_$(date +%Y%m%d).sql
# 恢复
mysql -uroot -p oasys < backup_20261227.sql
# 上传文件目录（app.file.root，默认 ./uploads）一并备份
```

## 📁 项目结构

```text
oasys/
├── src/main/java/cn/gson/oasys/
│   ├── ai/                 # AI Agent 核心
│   │   ├── agent/          # 规划循环、SSE、确认、简报
│   │   ├── llm/            # OpenAI 兼容流式模型客户端、LlmGateway
│   │   ├── tool/           # 工具契约、注册表、16 个领域工具
│   │   ├── service/        # 知识库、审批 Copilot、数据洞察、智能填单、提醒
│   │   ├── entity/ dao/    # 会话、消息、待确认操作、审计、订阅、用量
│   │   └── dto/            # 请求模型
│   ├── controller/         # 控制器层
│   │   ├── ai/             # AI 助理 + 工作台/全模块 JSON API（Workspace/Modules/Admin/LegacyRedirect）
│   │   └── login/          # 登录、验证码、登出
│   ├── model/              # 数据模型
│   │   ├── entity/         # 实体类
│   │   └── dao/            # 数据访问层
│   ├── services/           # 业务逻辑层
│   └── common/             # 公共组件
├── src/main/resources/
│   ├── static/app/         # 新前端构建产物（工作台 SPA + 登录页 + manifest + 图标）
│   ├── static/sw.js        # Service Worker（PWA 离线壳）
│   ├── db/                 # AI Agent 表结构与知识库种子数据
│   └── application.properties
├── frontend/               # AI 原生工作台（React + TypeScript + Vite）
├── docs/                   # 重构蓝图、产品/UI 方案、截图
├── oasys.sql               # 数据库脚本
└── pom.xml                 # Maven 配置
```

## ✅ 测试

后端 247 个单元测试覆盖 Agent 循环、确认/取消、越权、知识检索、审批预审、数据洞察、智能填单、模型网关降级与用量、角色工具权限、费控校验、敏感脱敏、审批规则、消息中心（消息分类/文件夹/批量操作/待办聚合/已办查询/任务接收完成/任务看板状态流转与已完成锁定）、密码哈希与明文透明迁移、安全响应头与缓存策略、AI 流程生成（规则解析/阈值与区间分支/依次审批与抄送/LLM 草稿校验修复与降级）、AI 邮件助手（摘要/待办与截止日期提取/回复草稿/LLM 降级）、开放 API 令牌（创建/权限归一化/认证/吊销/过期/冻结账号/列表状态）与操作审计（记录/截断/容错/筛选分页），可视化工作流校验（含条件表达式求值、信号节点与多级 SLA 校验、流程变更影响分析、依次审批/自动审批/等待延迟节点规范化与模拟），CSV 导出（转义/公式中和/BOM/分页聚合）与 ICS 订阅（时区换算/折行/转义）、SSE 快照与增量推送、AI 长期记忆（校验/去重/上限/归属/提示词注入）、系统监控（状态聚合/数据库故障降级/定时任务记录/告警日志缓冲）与通知公告（权限校验/全员与部门与指定成员推送/重要程度与置顶/已读统计与明细/删除）、AI 周报（周数据聚合与逾期识别/规则模板降级/AI 撰写与提示词记录/非法日期校验/空周处理/历史归属与删除）、任务协作（详情权限校验/子任务增删改与上限/AI 拆解 JSON 与规则降级/评论发布与删除归属）、日程月历（月视图聚合与共享标记/默认月份与非法格式/编辑权限与字段校验/删除权限与共享清理/空月处理）、考勤补卡（字段与日期校验/重复申请拦截/管理员审批与本人回避/撤回归属/列表与审批队列/提交与审批站内通知）、审批讨论（访问权限校验/评论校验与参与人通知/越权拦截/评论列表与管理员标记/删除归属）、待办工作台补卡聚合（仅管理员可见他人待审批补卡、字段与逾期判定、计入待办与可操作计数、消息分类与路由）、AI 助理任务/日程操作工具（任务状态按 ID 与标题匹配、歧义与非法状态校验、服务端错误透传、日程改期保持原时长、时间与优先级校验、按标题改期与取消）与 AI 助理会议工具（我的会议默认未来 7 天与关键词过滤、日期范围校验、预定会议的会议室名称模糊匹配与停用拦截、时间冲突检测、参会人解析与未知名单报错、默认 1 小时时长、会议邀请/取消通知、按标题取消的歧义与越权拦截），每日简报待审批补卡聚合（管理员判定、字段与时间格式化、非管理员不返回、预览截断）与提醒/SSE 快照（待审批补卡提醒与 `pendingTodo` 计入），AI 助理会议纪要工具（会议按标题/ID 解析与歧义/不存在/格式校验、空纪要拦截、纪要落库与摘要字数），AI 助理邮件发送工具（主题/收件人/未知收件人校验、按账号或姓名匹配并写入收件人收件箱、草稿跳过收件人校验与投递），文件服务（跨文件夹名称搜索与归属过滤、文件与文件夹重命名校验与后缀更新、根目录保护、文本/图片预览与截断、超大图片与不支持类型提示、路径穿越与丢失文件拦截），以及邮件草稿编辑（草稿原地更新与发送、投递行重建、已发送拒绝修改、越权与不存在草稿拦截），AI 写作场景（便签整理要点列表规则降级与空输入校验），AI 助理文件与便签工具（跨文件夹文件搜索与归属过滤、文本读取与图片/不支持类型提示、便签搜索与归属过滤、便签新建校验与分类解析、工具确认属性）：

```bash
mvn -DskipTests=false \
  -Dtest=AiToolRegistryTest,OaToolSupportTest,AiAgentServiceTest,KnowledgeServiceTest,ApprovalCopilotServiceTest,SmartFormServiceTest,InsightsServiceTest,LlmGatewayTest,ToolPermissionTest,ExpenseControlServiceTest,SensitiveMaskerTest,ApprovalRuleServiceTest,WorkflowServiceTest,MessageCenterServiceTest,PasswordHasherTest,SecurityHeadersFilterTest,WorkflowGenerationServiceTest,MailAssistantServiceTest,ApiTokenServiceTest,OperationLogServiceTest,ExportServiceTest,NotificationStreamServiceTest,MemoryServiceTest,SystemMonitorServiceTest,LogBufferTest,JobRunsTest,AnnouncementServiceTest,WeeklyReportServiceTest,TaskCollabServiceTest,ScheduleServiceTest,AttendanceFixServiceTest,ProcessCommentServiceTest,AssistantActionToolsTest,AiWritingServiceTest,FileNoteToolsTest \
  test
```

前端类型检查与构建：

```bash
cd frontend
npm run typecheck
npm run build
```

## 📚 文档

- [AI 时代重构蓝图](docs/ai-oa-refactor-blueprint.md) — 现状审计、目标架构、Phase 1/2/2.5/3 落地记录与路线图
- [AI 原生工作台 · 产品与 UI 重构方案](docs/ai-oa-ux-refactor.md) — 产品定位、信息架构、设计系统、页面设计与验证
- [OA 头部厂商产品调研与差距落地](docs/oa-vendor-research.md) — 泛微 e-cology 10 / 蓝凌 EKP V17 产品拆解、真实痛点、差距矩阵与落地清单
- [开放 API 文档](docs/open-api.md) — 个人访问令牌、权限范围、接口清单、响应格式与 curl 示例
- [信创适配方案](docs/xinchuang-adaptation.md) — 国产 OS/JDK/数据库/中间件/浏览器适配清单、离线部署、等保 2.0 对照与生态合作对接点
- [界面截图](docs/screenshots/) — 工作台、AI 助理、AI 助理任务操作、AI 助理会议操作、AI 助理会议纪要、AI 助理发送邮件、审批、审批讨论、流程效率分析、审批委托、数据洞察、智能填单、消息中心、待办、待办补卡审批、已办、通知公告、任务看板、任务详情、AI 周报、日程月历、考勤补卡、AI 记忆、系统监控、邮件、邮件转发、邮件草稿编辑、便签 AI 整理、讨论 AI 总结、AI 助理文件读取、AI 助理新建便签、知识库导入、文件、文件搜索、文件预览、系统管理、登录页

## 🗺️ 路线图

- [x] **Phase 1 · AI Agent Core**：16 个领域工具、Agent 运行时、SSE 流式、写操作确认、今日简报、工具审计
- [x] **Phase 2 · AI 原生工作台**：SPA 工作台、设计系统、知识库 RAG-lite、审批 Copilot、主动提醒
- [x] **Phase 2.5 / 3 首批**：数据洞察、智能填单、模型网关与用量、会话搜索/重命名/置顶、订阅提醒
- [x] **全模块迁移**：旧版模板与旧控制器全部下线，邮件/文件/便签/讨论/计划/流程管理/个人中心/系统管理/地址簿全部迁移为新 SPA 页面，旧路由 302 兼容
- [x] **主动推送**：定时任务生成每日简报/待办提醒，接入站内信、邮件与 IM Webhook（钉钉/企业微信/飞书/通用 JSON），支持去重与推送日志
- [x] **多模型网关增强**：多供应商（智谱 / DeepSeek / 通义千问 / 私有化）路由与降级、RPM 限流、每日 Token 预算、成本核算与状态看板
- [x] **工具级权限**：角色 → 可用工具矩阵配置；审计看板按角色筛选
- [x] **审批增强**：批量审批、审批流可视化（审批进度时间线）
- [x] **移动端 PWA**：可安装到主屏幕、离线壳缓存、响应式适配（小程序待做）
- [x] **评测体系**：工具调用成功率、AI 预审采纳率、任务闭环率、用户满意度（消息反馈）
- [x] **体验与工程化**：全局 ⌘K 跨模块搜索、简报按天缓存、通知已读、登录失败限流、`/api/health` 健康检查、Docker Compose 部署与 GitHub Actions CI
- [x] **对标头部 OA 差距落地**：审批撤回/转办/加签/催办/委托、多人待办自动关闭、流程效率分析、AI 写作助手（邮件/审批意见/通知/纪要/发言稿）
- [x] **会议 / 知识库 / 公文合同**：会议室预定与冲突检测、AI 会议纪要与待办、知识库文档管理与角色可见范围、15 种国标公文拟稿、敏感词检测、合同要素抽取与风险审查
- [x] **流程设计 / 自动审批 / 存证链**：低代码流程模板与动态表单、按条件自动审批规则、审批结果哈希存证链与防篡改校验
- [x] **可视化工作流引擎**：拖拽式流程设计器（开始/审批/会审/条件分支/消息/抄送/并行分支/汇聚/子流程/结束）、会签与或签、条件分支与默认分支、消息/抄送通知、驳回终止与撤回取消、工作流节点状态与流转日志
- [x] **工作流高级能力**：并行网关与汇聚、子流程嵌套、超时边界与自动升级/批准/驳回、流程版本发布/灰度/回滚、表单字段级权限矩阵、流程模拟运行与图形回放、实例监控看板与超时催办
- [x] **实时通知与开放集成**：SSE 实时角标与通知推送、任务/审批/已办 CSV 导出、日历 ICS 订阅（只读令牌 + 可吊销）、开放 API（OpenAPI 3.0 + 个人访问令牌）、操作审计日志
- [x] **AI 记忆与可观测性**：AI 个人长期记忆（个人中心管理 + `save_memory` 确认保存 + 提示词注入）、管理后台系统监控（JVM/数据库/SSE/AI 用量/定时任务最近运行/最近告警日志）
- [x] **通知公告中心**：发布公告（全员/按部门/指定成员、重要程度、置顶、2000 字正文）、实时推送（SSE 角标与 toast）、已读状态与已读率统计、已读/未读明细、删除与操作审计
- [x] **任务看板（Kanban）**：任务页列表 / 看板视图切换（偏好持久化）、新任务/已接收/进行中/已提交/已完成五列拖拽换列（乐观更新 + 失败回滚 + toast）、状态流转接口 `POST /api/workspace/tasks/{id}/status`（状态名或状态 ID）、写任务日志并通知发布人、已完成锁定与已取消单列
- [x] **AI 周报（工作复盘）**：按自然周汇总真实工作数据（完成任务 / 待办与逾期 / 审批处理 / 发起申请 / 会议 / 日程）、`POST /api/workspace/weekly-reports` 生成结构化 Markdown 周报（模型撰写 + 规则模板降级，落库 `ai_weekly_report` 同周覆盖）、本周/上周/任意日期切换、历史周报列表与删除、复制与下载 Markdown、AI 助理工具 `generate_weekly_report`、提示词场景 `weekly`
- [x] **任务协作（详情抽屉）**：任务详情抽屉（子任务清单与进度条、勾选完成、删除、上限 20 个）、评论（发布 / 删除，本人或管理员）、流转日志时间线；`POST /api/workspace/tasks/{id}/subtasks`、`POST .../subtasks/ai`（AI 拆解子任务，模型 JSON + 规则模板降级，提示词场景 `task_breakdown`）、`POST .../comments` 等接口，仅接收人 / 发布人 / 管理员可协作
- [x] **日程月历与日程维护**：日历 / 列表双视图（周一开头月网格、优先级配色、共享日程标记、今天高亮、当日面板与「在此日新建」）、编辑与删除自己的日程（`GET /api/workspace/schedules/month`、`PUT/DELETE /api/workspace/schedules/{id}`），删除同步清理共享关系
- [x] **考勤补卡申请与审批**：`ai_attendance_fix` 表 + `AttendanceFixService`（提交校验、最近 30 天限制、同日期同类型重复拦截、本人撤回）、管理员审批队列与通过/驳回（本人回避）、考勤页「补卡申请 / 我的补卡申请 / 待我审批的补卡 / 最近已处理」、AI 助理工具 `request_attendance_fix`
- [x] **审批讨论**：`ai_process_comment` 表 + `ProcessCommentService`（申请人/审批人/工作流处理人/管理员可见可评论、评论 ≤500 字、新评论向其他参与人推送站内通知「【审批讨论】流程名」、本人或管理员可删除）、流程进度抽屉「讨论」区（`GET/POST /api/workspace/processes/{id}/comments`、`DELETE .../{commentId}`）
- [x] **AI 助理任务与日程操作工具**：`update_task_status`（按任务 ID 或标题匹配唯一任务并流转状态，复用任务状态接口校验与日志）、`reschedule_schedule`（按 ID 或标题定位本人日程，改期未传结束时间保持原时长，可改描述与优先级）、`cancel_schedule`（取消本人日程并清理共享），均需确认卡片确认，工具总数 21 → 24
- [x] **AI 助理文件与便签工具**：`search_files`（跨文件夹搜索本人未删除文件）、`read_file`（读取文本文件前 100KB，图片/不支持类型返回提示）、`search_notes`（按标题或内容搜索本人便签）与 `create_note`（写，需确认，支持标题、正文、分类与重要标记），`WorkspaceNoteService` 抽取便签新建逻辑供便签页与助理共用，工具总数 29 → 33（17 只读 + 16 写）；AI 助理欢迎页新增「查找文件」「记个便签」快捷提问
- [x] **便签 AI 整理与讨论 AI 总结**：`AiWritingService` 新增 `note` 场景（便签整理，`sceneLabel` 与默认系统提示、规则降级为要点列表），`PromptService` 写作场景描述补充便签整理；便签弹窗「AI 整理要点」（替换正文 / 追加到末尾 / 忽略），讨论详情抽屉「AI 讨论总结」（一键总结正文与回复并支持重新总结）
- [x] **邮件草稿继续编辑与发送**：`MailService.send` 支持 `id` 参数对草稿原地更新（校验归属与草稿状态，发送时 `mail_push` 置 1 并重建收件人投递行），草稿箱详情新增「继续编辑」打开预填的「编辑草稿」弹窗，可继续存草稿或直接发送
- [x] **文件模块增强（搜索 / 重命名 / 在线预览）**：`FileService` 提供跨文件夹名称搜索（`GET /api/workspace/files?q=`）、文件与文件夹重命名（空名 / 超 120 字 / 斜杠 / 归属 / 根目录保护，文件后缀同步更新）、在线预览（文本前 100KB、图片 ≤2MB data URL、其他类型提示下载、路径穿越拦截）；文件页新增搜索框与结果列表、预览弹窗与重命名弹窗
- [x] **AI 助理邮件发送工具**：`MailService` 抽取站内邮件发送领域逻辑（主题与收件人校验、按登录名/姓名精确与模糊解析收件人、未知收件人汇总报错、写 `aoa_in_mail_list` 并为每位收件人写 `aoa_mail_reciver` 投递行、草稿仅存不发），邮件页与 AI 助理共用；新增 `send_mail`（写，需确认，支持 `draft=true` 存草稿），工具总数 28 → 29（14 只读 + 15 写）
- [x] **AI 助理会议纪要工具**：`generate_meeting_minutes`（写，需确认）——按 `meeting_id` 或 `title` 关键词定位本人组织或参加的会议（未取消，歧义时列出候选），根据 `notes` 会议记录要点调用 `AiWritingService`「minutes」场景生成结构化纪要并保存到 `ai_meeting.minutes`（会议页可直接查看，并支持一键创建落实任务）；`MeetingService.generateMinutes` 与会议页 `/meetings/{id}/minutes` 共用同一实现，工具总数 27 → 28（14 只读 + 14 写）
- [x] **邮件转发、知识库文件导入与简报补卡提醒**：邮件详情「转发」（引用原邮件头与正文、清空收件人、可发送或存草稿）；知识库新增文档支持从 `.txt` / `.md` / `.csv`（≤100KB）导入并自动填充标题、来源与正文；每日简报新增 `pendingAttendanceFixes`（管理员待审批补卡数量与明细）、主动提醒新增「待你审批的补卡」（跳转 `/todo`）、SSE 快照 `pendingTodo` 计入待审批补卡
- [x] **AI 助理会议工具**：`MeetingService` 抽取会议查询 / 预定 / 取消领域逻辑（会议室名称或 ID 解析、停用拦截、时间冲突检测、参会人姓名/用户名解析与未知报错、默认 1 小时时长、会议邀请与取消通知），会议页与 AI 助理共用同一实现；新增 `get_my_meetings`（只读，默认未来 7 天、日期范围与关键词过滤）、`book_meeting`（写，需确认）、`cancel_meeting`（写，需确认，按 ID 或标题唯一匹配且仅限组织者），工具总数 24 → 27（14 只读 + 13 写）
- [x] **待办工作台聚合补卡审批与补卡通知**：管理员待审批补卡进入 `/todo`（「待批补卡」统计卡与「补卡审批」筛选，可直接通过/驳回，计入待办与可操作数量）；补卡提交向管理员推送「【补卡申请】」、审批后向申请人推送「【补卡审批】」，消息中心新增「补卡」分类与路由（`/attendance`）
- [x] **消息中心 / 待办 / 已办**：对标金蝶云星空信息中心与用友 BPM 消息中心，统一消息中心（收件箱/星标/归档/废件箱、分类筛选、批量操作、详情抽屉、补卡消息归类）、待办工作台（审批/任务/日程/会议/待批补卡聚合、逾期优先、批量批准/驳回、任务接收/完成、补卡就地审批）、已办查询（我审批的/我发起的/已完成任务、状态与日期筛选）、顶栏消息/提醒双 Tab 弹层与深链直达
- [x] **生产级加固**：PBKDF2 密码哈希与明文透明迁移、安全响应头与 CSP、统一 API 异常与请求 ID、会话 Cookie 加固与优雅停机、15 个复合索引、滚动日志、健康检查增强、前端错误边界、Docker 健康检查
- [x] **AI 工作流与邮件助手**：一句话生成审批流草稿（LLM 结构化生成 + 校验修复 + 规则降级，自动填充表单字段、审批人与条件分支并可在设计器继续调整）、AI 邮件助手（摘要、待办提取与截止日期识别、回复草稿、待办一键建任务）、全局搜索扩展（知识库 / 会议 / 日程 / 流程模板）
- [x] **平台化与合规**：开放 API（`/api/open/v1/**` + OpenAPI 3.0 文档 + 个人访问令牌 read/write/approve 权限与有效期、SHA-256 哈希存储、吊销即时生效）、操作审计日志（管理员对用户/部门/职位/角色/工具权限/流程模板/提示词/API 令牌的操作留痕与筛选分页）

## 🤝 参与贡献

欢迎提交 Issue 和 Pull Request！

1. Fork 本仓库
2. 创建特性分支（`git checkout -b feature/AmazingFeature`）
3. 提交更改（`git commit -m 'feat: add some amazing feature'`）
4. 推送分支（`git push origin feature/AmazingFeature`）
5. 创建 Pull Request

## 📄 开源协议

本项目基于 [MIT](LICENSE) 协议开源，版权归 kedamano 所有。

---

<div align="center">

**Made with ❤️ by OASYS Team**

如果这个项目对您有帮助，欢迎 ⭐ Star 支持一下！

</div>
