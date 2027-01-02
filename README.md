<div align="center">

# OASYS

**AI 原生 OA 办公自动化系统 · AI-Native Workspace**

用一句话查数据、办审批、写申请、记便签。
AI 助理连接任务、审批、日程、考勤、邮件、文件与知识库，让日常办公更高效。

[![Java](https://img.shields.io/badge/Java-17-orange?logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-2.7.18-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![React](https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black)](https://react.dev/)
[![TypeScript](https://img.shields.io/badge/TypeScript-5-3178C6?logo=typescript&logoColor=white)](https://www.typescriptlang.org/)
[![Vite](https://img.shields.io/badge/Vite-8-646CFF?logo=vite&logoColor=white)](https://vite.dev/)
[![MySQL](https://img.shields.io/badge/MySQL-8.0-4479A1?logo=mysql&logoColor=white)](https://www.mysql.com/)
[![AI](https://img.shields.io/badge/AI-智谱%20GLM-7C3AED)](https://open.bigmodel.cn/)
[![License](https://img.shields.io/badge/License-MIT-green)](LICENSE)

[快速开始](#-快速开始) · [产品价值](#-为什么选择-oasys) · [核心能力](#-核心能力) · [界面预览](#-界面预览) · [系统架构](#-系统架构) · [文档](#-文档)

</div>

![OASYS 工作台](docs/screenshots/dashboard.png)

## 💡 为什么选择 OASYS

传统 OA 是「表单 + 审批流 + 菜单」，员工要记住入口、填写表单、在多个模块之间来回跳转。OASYS 把 **AI Agent 作为系统的一等公民**：回答来自真实业务数据，操作落到真实流程，而不是一个只会聊天的外挂。

- **说得清就能办**：用自然语言查询任务、日程、考勤、审批、文件与便签，发起请假、报销、会议、邮件与便签，还能撤回申请、转办 / 加签 / 催办、设置审批委托；所有写操作先弹出确认卡片，确认后才真正执行。
- **懂业务，不只懂语言**：审批 Copilot 自动风险预审，制度知识库 RAG 问答带来源引用，数据洞察支持自然语言问数，智能填单从一段话 / 发票 / 邮件中提取表单字段。
- **全流程闭环**：从申请、审批、会签、并行分支、SLA 超时升级，到审批讨论与落实任务，覆盖日常办公的完整链路。
- **AI 原生体验**：统一 SPA 工作台、⌘K 全局搜索、SSE 实时通知、消息中心 / 待办 / 已办聚合、亮暗双主题、PWA 可安装。
- **企业级可信**：40 个工具按角色授权，写操作确认 + AI 审计，敏感字段脱敏，PBKDF2 密码哈希，操作审计，开放 API 与个人访问令牌。
- **不锁定模型**：多模型网关（智谱 GLM / DeepSeek / 通义千问 / 私有化 OpenAI 兼容端点），失败自动降级，模型不可用时规则模板兜底。

## 🖼️ 界面预览

| 工作台 · AI 今日简报 | AI 助理 · 流式对话与工具时间线 |
| --- | --- |
| ![工作台](docs/screenshots/dashboard.png) | ![AI 助理](docs/screenshots/assistant.png) |
| **审批 · 批量审批与 AI 预审** | **待办工作台 · 多源事项聚合** |
| ![审批](docs/screenshots/approvals.png) | ![待办](docs/screenshots/todo-center.png) |
| **可视化流程设计器** | **数据洞察 · 自然语言问数** |
| ![流程设计器](docs/screenshots/workflow-designer-v3.png) | ![数据洞察](docs/screenshots/insights.png) |
| **邮件 · AI 助手与草稿继续编辑** | **文件 · 搜索 / 重命名 / 在线预览** |
| ![邮件](docs/screenshots/mail.png) | ![文件](docs/screenshots/files.png) |
| **便签 · AI 整理要点** | **讨论 · AI 讨论总结** |
| ![便签](docs/screenshots/notes-ai.png) | ![讨论](docs/screenshots/discuss-ai-summary.png) |
| **AI 助理 · 搜索文件并读取内容** | **AI 助理 · 新建便签** |
| ![AI 助理文件读取](docs/screenshots/assistant-file-tools.png) | ![AI 助理新建便签](docs/screenshots/assistant-note-tool.png) |
| **登录 · 企业单点登录（OAuth2/OIDC）** | **系统管理 · 可观测性与告警** |
| ![单点登录](docs/screenshots/login-sso.png) | ![可观测性与告警](docs/screenshots/admin-observability.png) |

> 更多界面（审批流、会议、考勤、知识库、电子签章、费控、工作流高级能力等）见 [docs/screenshots/](docs/screenshots/)。

## ✨ 核心能力

### 🤖 AI 助理

- **40 个领域工具**：18 个只读 + 22 个写（写操作需确认），覆盖个人档案、任务、日程、会议、邮件、考勤补卡、审批、流程、通讯录、通知、简报、知识库、数据洞察、长期记忆、周报、文件与便签；审批支持撤回、转办、加签、催办与委托全流程。
- **对话体验**：SSE 流式输出、工具调用时间线、确认卡片、会话历史搜索 / 重命名 / 置顶 / 导出、快捷提问与消息反馈。
- **AI 写作**：覆盖审批意见、邮件、通知公告、工作总结、会议纪要、发言稿、便签整理、讨论总结 8 类场景，支持提示词版本管理与 A/B 评测。
- **办公智能**：今日简报、主动提醒与订阅、AI 周报、AI 邮件助手、审批 Copilot、智能填单、自然语言生成审批规则与流程草稿。
- **个人长期记忆**：`save_memory` 需确认保存，个人中心可管理，自动注入后续对话。

### 🖥️ 工作台与协同

- **工作台**：AI 今日简报（按天缓存、可重新生成）、待办 / 审批 / 通知 / 日程统计、需要关注提醒、今日日程与快捷操作。
- **消息中心 / 待办 / 已办**：通知、会议、补卡、抄送、审批、任务、公告统一归类；收件箱 / 星标 / 归档 / 废件箱；待办聚合审批、任务、日程、会议与待批补卡，支持就地审批与批量操作；SSE 实时角标与通知推送。
- **任务 / 日程 / 会议 / 考勤**：任务列表与看板（拖拽流转、子任务、评论、AI 拆解）；日程月历与 ICS 订阅；会议室预定、冲突检测、AI 纪要与落实任务；考勤补卡申请与管理员审批。
- **邮件 / 文件 / 便签 / 讨论 / 计划**：站内邮件（AI 助手、转发、草稿继续编辑）、个人云盘（搜索、重命名、在线预览）、便签 AI 整理、讨论 AI 总结、周 / 月计划。
- **通知公告 / 通讯录 / 个人中心 / 系统管理**：按部门或指定成员发布公告并统计已读；同事通讯录与地址簿；个人资料、密码与登录记录；用户 / 部门 / 职位 / 角色 / 菜单 / 日志管理。

### 🔄 审批与工作流

- **审批**：待我审批 / 我发起的、批量审批、撤回 / 转办 / 加签 / 催办 / 委托、审批讨论、流程效率分析、多人待办自动关闭。
- **可视化工作流**：拖拽式设计器（审批 / 会审 / 条件 / 并行 / 汇聚 / 子流程 / 结束等），会签与或签、超时边界与自动升级、版本发布与回滚、字段级权限、模拟运行与回放、实例监控与流程挖掘。
- **流程模板 / 自动审批 / 存证链**：低代码流程模板与动态表单、条件自动审批规则、审批结果哈希存证与防篡改校验。

### 🧩 平台化与集成

- **开放 API**：`/api/open/v1/**` + OpenAPI 3.0 文档 + 个人访问令牌（read / write / approve、有效期、SHA-256 存储、吊销即时生效）。
- **多模型网关**：智谱 / DeepSeek / 通义千问 / 私有化路由、失败降级、RPM 限流、每日 Token 预算与成本核算。
- **工具权限与审计**：角色 → 工具矩阵、AI 工具审计、操作审计日志、系统监控（JVM / 数据库 / SSE / AI 用量 / 定时任务 / 告警日志）、Prometheus 指标导出（`/api/metrics/prometheus`）、监控告警 Webhook（堆内存 / 数据库 / 定时任务 / AI 成功率，冷却去重，支持钉钉 / 企业微信 / 飞书 / 通用 JSON）。
- **扩展模块**：知识库、公文拟稿（15 种国标公文）、合同审查、电子签章、费控中心（发票识别 / 费控规则 / 费用统计）、智能采集（RSS / Atom）。
- **工程与安全**：PBKDF2 密码哈希与明文透明迁移、CSRF 双提交令牌、OAuth2/OIDC 单点登录与 LDAP 登录、Vault / 文件外部密钥与无重启轮换、Prometheus 指标导出与监控告警、安全响应头与 CSP、统一异常与请求 ID、登录失败限流、操作审计、Docker Compose、GitHub Actions CI、PWA。

### 💬 试着对 AI 助理说

- 「我有哪些待办任务？」「待我审批的有哪些？」
- 「帮我请明天上午的假，事由是个人事务」
- 「报销超过 5000 元需要谁审批？」
- 「本月各部门报销金额排行」
- 「帮我预定明天下午 3 点在「三楼会议室」开项目周会，参会人小罗」
- 「帮我给项目周会写会议纪要：确认了进度同步方案，小罗下周三前输出排期」
- 「帮我找一下名称包含「周会」的文件并读取内容」
- 「帮我记个便签：标题客户沟通要点，内容确认需求范围，下周三前提交方案」
- 「把待我审批的请假转给芳芳，说明出差期间请代为处理」「催一下我发起的报销申请」
- 「我设置了哪些审批委托？」「委托小罗 1 月 5 日到 7 日代我审批」「撤回我刚刚提交的申请」

写操作会在确认卡片上展示解析结果，点击「确认执行」或「取消」。

## 🏗️ 系统架构

```mermaid
flowchart TB
    subgraph Client["前端 · React 19 + TypeScript + Vite"]
        SPA["AI 原生工作台 SPA<br/>/workspace/*"]
        LOGIN["登录页<br/>/app/login.html"]
    end

    subgraph API["后端 · Spring Boot 2.7"]
        WC["WorkspaceController<br/>工作台 / AI / 任务 / 审批 / 日程 / 考勤 / 通知 / 通讯录"]
        MC["ModulesController<br/>邮件 / 文件 / 便签 / 讨论 / 计划 / 流程"]
        AC["AdminController<br/>个人中心 / 系统管理 / 地址簿"]
        LC["LoginsController<br/>登录 / 验证码 / 登出"]
    end

    subgraph AI["AI Agent Core"]
        AGENT["Agent 运行时<br/>规划循环 · SSE 流式 · 写操作确认"]
        TOOLS["AiToolRegistry<br/>40 个领域工具"]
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

- **前端**：单一 SPA 入口 `static/app/`，`BrowserRouter basename="/workspace"`，Spring Boot 对 `/workspace/**` 做 SPA fallback；旧版 FreeMarker 页面与旧控制器已全部下线，旧路由 302 重定向到新页面。
- **接口层**：`/api/workspace/*` 与 AI 工具复用同一套领域服务，保证页面与 AI 数据一致；未登录 API 返回 401 JSON。
- **AI 层**：Agent 运行时、工具注册表、模型网关、知识库、审批 Copilot、数据洞察、智能填单、主动提醒。
- **数据层**：MySQL 8.0 存业务数据与 `ai_*` 表（启动时自动建表，幂等）；文件存本地 `./uploads`。

## 🛠️ 技术栈

| 层 | 技术 |
| --- | --- |
| 后端 | Java 17、Spring Boot 2.7.18、Spring Data JPA、MyBatis、MySQL 8.0、Maven |
| 前端 | React 19、TypeScript 5、Vite 8、lucide-react、marked + DOMPurify |
| AI | 智谱 GLM（OpenAI 兼容流式接口），可扩展 DeepSeek / 通义千问 / 私有化模型 |
| 部署 | Docker 多阶段构建 + docker-compose（MySQL 8.0 + 应用）、GitHub Actions CI |

## 🚀 快速开始

### 环境要求

| 组件 | 版本要求 |
| --- | --- |
| JDK | 17+ |
| MySQL | 8.0+ |
| Maven | 3.5+ |
| Node.js | 20+（仅重新构建前端时需要） |

### 1. 克隆并导入数据库

```bash
git clone https://github.com/kedamano/oasys.git
cd oasys
mysql -u root -p < oasys.sql
```

编辑 `src/main/resources/application.properties` 配置数据库连接：

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/oasys?autoReconnect=true&useSSL=false&characterEncoding=utf-8
spring.datasource.username=root
spring.datasource.password=your_password
```

### 2. 配置 AI（可选）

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

### 3. 构建前端（可选）

仓库已包含构建产物 `src/main/resources/static/app/`，仅在修改前端源码后需要重新构建：

```bash
cd frontend
npm install
npm run typecheck
npm run build   # 输出到 src/main/resources/static/app
```

### 4. 启动并访问

```bash
mvn spring-boot:run
# 或打包运行
mvn -Dmaven.test.skip=true package && java -jar target/oasys.jar
```

浏览器访问 `http://localhost:8088/logins`，登录后自动进入 AI 原生工作台 `/workspace`。

- 默认示例账号：`soli` / `123456`（更多账号见 `oasys.sql`）
- 健康检查：`curl http://localhost:8088/api/health`

### 5. Docker 一键部署（可选）

```bash
export ZHIPU_API_KEY="your_api_key_here"
docker compose up -d --build
# 访问 http://localhost:8088/logins
```

`docker-compose.yml` 自动初始化 MySQL 并导入 `oasys.sql`，通过 `SPRING_DATASOURCE_URL` / `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` 覆盖数据库连接，`uploads` 卷持久化上传文件。

### 关键配置

| 配置 / 环境变量 | 说明 |
| --- | --- |
| `ZHIPU_API_KEY` | 智谱 API Key（AI 助理、写作、审批预审等），也支持 `file:/path` 或 `vault:<path>#<field>` |
| `VAULT_ADDR` / `VAULT_TOKEN` | HashiCorp Vault 地址与令牌（外部密钥，支持 KV v1/v2） |
| `SSO_ENABLED` / `SSO_CLIENT_ID` / `SSO_CLIENT_SECRET` / `SSO_AUTHORIZE_URI` / `SSO_TOKEN_URI` / `SSO_USERINFO_URI` / `SSO_REDIRECT_URI` | OAuth2/OIDC 单点登录（启用后登录页显示单点登录按钮） |
| `LDAP_ENABLED` / `LDAP_URL` / `LDAP_USER_DN_PATTERN` | LDAP 登录（`{0}` 为用户名占位，例如 `uid={0},ou=users,dc=example,dc=com`） |
| `SPRING_DATASOURCE_URL` / `USERNAME` / `PASSWORD` | 数据库连接（Docker 部署常用） |
| `app.file.root` | 上传文件根目录，默认 `./uploads` |
| `ai.llm.provider.*` | 多模型网关供应商、限流、Token 预算与成本（详见 `application.properties` 注释） |
| `ai.push.*` / `app.collect.cron` | 主动推送（站内信 / 邮件 / IM Webhook）与智能采集定时任务 |

更多配置项见 [src/main/resources/application.properties](src/main/resources/application.properties)。

## 📁 项目结构

```text
oasys/
├── src/main/java/cn/gson/oasys/
│   ├── ai/                 # AI Agent 核心（agent / llm / tool / service / entity / dao）
│   ├── controller/ai/      # AI 助理与全模块 JSON API
│   ├── controller/login/   # 登录、验证码、登出
│   ├── model/              # 实体与数据访问层
│   └── services/ common/   # 业务逻辑与公共组件
├── src/main/resources/
│   ├── static/app/         # 前端构建产物（工作台 SPA + 登录页 + PWA 资源）
│   ├── db/                 # AI 表结构与知识库种子数据
│   └── application.properties
├── frontend/               # React + TypeScript + Vite 源码
├── docs/                   # 重构蓝图、产品 / UI 方案、调研与截图
├── oasys.sql               # 数据库脚本
└── pom.xml
```

## ✅ 测试与质量

- **306 个后端单元测试**：覆盖 Agent 循环、确认 / 取消、越权、知识检索、审批预审与审批动作（撤回 / 转办 / 加签 / 催办 / 委托）、数据洞察、智能填单、模型网关降级与用量、工具权限、工作流校验、消息中心、AI 写作、AI 助理工具（会议 / 邮件 / 任务 / 日程 / 文件 / 便签 / 审批）、CSRF、外部密钥解析、SSO 与 LDAP、Prometheus 指标与监控告警等。
- **前端检查**：TypeScript 类型检查与 Vite 构建。
- **CI**：`.github/workflows/ci.yml` 在 push / PR 时自动运行后端测试与前端构建。

```bash
mvn test

cd frontend
npm run typecheck
npm run build
```

## 📚 文档

- [AI 时代重构蓝图](docs/ai-oa-refactor-blueprint.md) — 现状审计、目标架构与各阶段落地记录
- [AI 原生工作台 · 产品与 UI 重构方案](docs/ai-oa-ux-refactor.md) — 产品定位、信息架构、设计系统与页面设计
- [OA 头部厂商产品调研与差距落地](docs/oa-vendor-research.md) — 泛微 e-cology 10 / 蓝凌 EKP V17 拆解与差距矩阵
- [开放 API 文档](docs/open-api.md) — 个人访问令牌、权限范围、接口清单与示例
- [信创适配方案](docs/xinchuang-adaptation.md) — 国产软硬件适配、离线部署与等保 2.0 对照
- [多租户隔离评估](docs/multi-tenant-isolation-assessment.md) — 单租户现状、风险点、方案对比与 SaaS 化路线
- [界面截图](docs/screenshots/) — 全模块界面预览

## 🗺️ 路线图

**已落地**：AI Agent Core、AI 原生工作台、全模块迁移、40 个领域工具（含审批撤回 / 转办 / 加签 / 催办 / 委托）、确认与审计、多模型网关、知识库 RAG、审批 Copilot、数据洞察、智能填单、AI 写作、可视化工作流引擎、消息中心 / 待办 / 已办、开放 API 与操作审计、CSRF 防护、OAuth2/OIDC 单点登录、LDAP 登录、Vault / 文件外部密钥与轮换、Prometheus 指标导出、监控告警 Webhook、PWA。

**下一步**：多租户与组织隔离（评估见 [docs/multi-tenant-isolation-assessment.md](docs/multi-tenant-isolation-assessment.md)）、移动端小程序、WebSocket 双向通道、链路追踪（OpenTelemetry）与更多告警渠道、更多 AI 场景与工具。

## 🤝 参与贡献

欢迎提交 Issue 和 Pull Request。Fork 仓库后创建特性分支，提交更改并推送，然后创建 Pull Request 即可。

## 📄 开源协议

本项目基于 [MIT](LICENSE) 协议开源，版权归 kedamano (lcl) 所有。

---

<div align="center">

**Made with ❤️ by OASYS Team**

如果这个项目对您有帮助，欢迎 ⭐ Star 支持一下！

</div>
