# OASYS 信创适配方案

> 目标：让 OASYS 能在国产化软硬件环境（麒麟/统信操作系统、国产 CPU、国产数据库、国产中间件、国产浏览器）中稳定运行，并满足等保 2.0 与政企内网部署要求。
> 说明：本文档给出适配清单、代码层已做的兼容设计、分阶段实施步骤与验证清单；本仓库当前在 Windows + MySQL 8 + OpenJDK 17 环境完成开发与验证，国产数据库/中间件/操作系统需在目标环境按本文清单逐项验证。

---

## 1. 技术栈与适配目标

| 层次 | 当前选型 | 信创目标选型 | 适配方式 |
|------|----------|--------------|----------|
| CPU / 操作系统 | x86_64 / Windows | 鲲鹏、飞腾、海光、龙芯 / 麒麟 V10、统信 UOS | JDK 与依赖均为纯 Java，无本地库；按目标 CPU 选用对应 JDK 发行版 |
| JDK | OpenJDK 17 | 毕昇 JDK 17（鲲鹏）、腾讯 Kona JDK 17、龙芯 JDK 17 | 直接替换 JDK，无需改代码 |
| 数据库 | MySQL 8 | 达梦 DM8、人大金仓 KingbaseES、OceanBase、TiDB | 替换 JDBC 驱动与方言，按第 4 节清单调整 SQL |
| 中间件 | 内嵌 Tomcat 9 | 东方通 TongWeb 7、宝兰德 BES、金蝶 Apusic | 以 WAR 方式部署或使用外置容器，关闭内嵌容器 |
| 浏览器 | Chrome / Edge | 奇安信可信浏览器、360 政企浏览器、红莲花、UOS 浏览器 | 前端仅使用 ES2018 + CSS 变量，无外部 CDN 与在线字体 |
| 大模型 | 智谱 GLM（公网） | 私有化部署模型（GLM / Qwen / DeepSeek / 讯飞星火等 OpenAI 兼容端点） | 模型网关支持任意 OpenAI 兼容端点，配置 `ai.llm.provider.private.*` 即可 |
| 电子签章 | 自研哈希签章 + 存证链 | 第三方 CA / 电子签章平台（e签宝、法大大、契约锁等） | 签章记录与验签码结构已预留，可替换签名实现并对接 CA |
| 发票 OCR | 文本解析（可插拔） | 百度/腾讯/阿里 OCR 或私有化 OCR | 识别结果字段与台账结构已统一，接入 OCR 后将识别文本填入即可 |

---

## 2. 代码层已做的兼容设计

1. **配置外置**：端口、数据源、文件路径、模型供应商、推送 Webhook 均通过 `application.properties` + 环境变量配置，不写死环境相关路径。
2. **前端离线化**：React 工作台由 Vite 打包为静态资源（`src/main/resources/static/app/`），无任何外部 CDN、无 Google Fonts、无外链脚本；PWA manifest 与 Service Worker 同源提供。
3. **无本地依赖**：后端全部为纯 Java 依赖（Spring Boot 2.7 / JPA / MyBatis / FastJSON / MySQL 驱动），无 JNI、无本地编译产物。
4. **文件存储可配置**：`app.file.root`、`file.root.path`、`img.rootpath`、`attachment.roopath` 可指向国产 OS 的任意挂载目录。
5. **模型网关可切换私有化模型**：`ai.llm.providers` 支持多供应商顺序路由与失败降级；内网部署时只配置 `private` 供应商即可完全离线运行大模型能力。
6. **安全与合规能力**：登录限流与验证码、角色/工具级权限矩阵、AI 工具调用审计、审批与签章数据存证链（哈希链 + 篡改检测）、敏感词检测、通知已读状态。
7. **定时任务**：主动推送（每日简报/待办提醒）与智能采集（每日 08:30）均通过 Spring `@Scheduled` 运行，cron 可配置。

---

## 3. 数据库适配（MySQL → 达梦 / 金仓）

### 3.1 驱动与连接

```properties
# 达梦 DM8 示例
spring.datasource.driver-class-name=dm.jdbc.driver.DmDriver
spring.datasource.url=jdbc:dm://127.0.0.1:5236/OASYS?schema=OASYS&compatibleMode=mysql&useUnicode=true&characterEncoding=utf-8
spring.datasource.username=OASYS
spring.datasource.password=******

# 人大金仓 KingbaseES 示例（MySQL 兼容模式）
spring.datasource.driver-class-name=com.kingbase8.Driver
spring.datasource.url=jdbc:kingbase8://127.0.0.1:54321/oasys?currentSchema=public
```

> 达梦 DM8 建议开启 `COMPATIBLE_MODE=4`（MySQL 兼容）或使用 `compatibleMode=mysql` 连接参数；金仓建议使用 MySQL 兼容模式，可显著减少 SQL 改写量。

### 3.2 需要检查/改写的 SQL 点

| 位置 | MySQL 写法 | 国产库处理建议 |
|------|-----------|----------------|
| `db/ai-agent-schema.sql` | `ENGINE=InnoDB DEFAULT CHARSET=utf8mb4`、`AUTO_INCREMENT`、`TINYINT(1)`、`MEDIUMTEXT`、`DATETIME` | 达梦/金仓在 MySQL 兼容模式下大多可直接执行；否则去掉 `ENGINE/CHARSET`，`AUTO_INCREMENT` 改为序列或 `IDENTITY`，`MEDIUMTEXT` 改为 `CLOB/TEXT` |
| 种子数据 | `INSERT IGNORE INTO ...` | 达梦用 `MERGE INTO` 或 `INSERT ... WHERE NOT EXISTS`；金仓 MySQL 模式支持 `INSERT IGNORE` |
| 业务代码 | `NOW()`、`LAST_INSERT_ID()`、`LIMIT n`、`LEFT(content, 160)`、`MOD(amount, 1000)` | `NOW()` 通用；`LAST_INSERT_ID()` 改为 `SELECT SCOPE_IDENTITY()`（达梦）或 `RETURNING`；`LIMIT` 达梦/金仓均支持；`LEFT/MOD` 通用 |
| 分页 | JPA `Pageable` / MyBatis `LIMIT` | JPA 自动按方言生成分页 SQL；MyBatis 手写 `LIMIT` 需确认兼容 |
| 大小写 | 表名/列名小写 | 达梦默认大写，需配置大小写不敏感或统一使用小写加引号 |

### 3.3 适配步骤

1. 在目标数据库创建库与用户，导入 `oasys` 基础表结构与演示数据。
2. 启动应用，`spring.sql.init.mode=always` 会自动创建 `ai_*` 表并写入种子数据（如遇 SQL 方言问题，按上表逐条调整）。
3. 运行核心回归：登录、工作台、审批、报销、会议、知识库、电子签章、费控、智能采集、AI 助理。
4. 校验存证链：`POST /api/workspace/evidence/verify` 返回 `valid=true`。

---

## 4. 中间件与操作系统适配

### 4.1 外置容器（TongWeb / 宝兰德）

1. `pom.xml` 中将 `spring-boot-starter-web` 的内嵌 Tomcat 设为 `provided`，打包方式改为 `war`。
2. 启动类继承 `SpringBootServletInitializer` 并重写 `configure`。
3. 将 `oasys.war` 部署到 TongWeb/BES 的应用目录，按容器要求配置 JDK 17 与上下文路径。
4. 静态资源（`static/app/`）随 WAR 一起发布，无需额外 Web 服务器。

### 4.2 操作系统（麒麟 / 统信）

- 安装对应 CPU 架构的 JDK 17（毕昇 / Kona / 龙芯 JDK），`java -version` 验证。
- 文件存储目录（`app.file.root` 等）设置为应用用户可读写路径，如 `/data/oasys/uploads`。
- 使用 systemd 托管服务（示例）：

```ini
[Unit]
Description=OASYS OA
After=network.target

[Service]
User=oasys
WorkingDirectory=/opt/oasys
Environment=ZHIPU_API_KEY=
ExecStart=/usr/lib/jvm/bisheng-17/bin/java -jar /opt/oasys/oasys.jar --server.port=8088
Restart=always

[Install]
WantedBy=multi-user.target
```

- 浏览器兼容：前端构建目标为现代浏览器（ES2018+），国产浏览器请使用 Chromium 内核模式（极速模式）。

---

## 5. 离线部署

1. **依赖离线化**：在联网机器执行 `mvn -DskipTests package` 生成可执行 jar（已包含全部依赖）；或准备内网 Maven 私服（Nexus）并导入依赖。
2. **前端离线化**：`frontend` 构建产物已提交到 `src/main/resources/static/app/`，部署时无需 Node 环境。
3. **镜像离线化**：`docker save oasys:latest -o oasys.tar`，拷贝到内网后 `docker load -i oasys.tar`，配合 `docker-compose.yml` 启动。
4. **模型离线化**：内网部署 OpenAI 兼容推理服务（如 vLLM + Qwen/GLM），在 `application.properties` 配置 `ai.llm.provider.private.*` 并设置 `ai.llm.providers=private`。
5. **智能采集离线化**：内网无法访问公网 RSS 时，可将采集源指向内网信息门户的 RSS/Atom 地址，或关闭定时采集（`ai.collect.cron=-`）。

---

## 6. 安全与等保 2.0 对照

| 等保要求 | OASYS 对应能力 |
|----------|----------------|
| 身份鉴别 | 登录验证码、登录失败限流、会话超时、密码修改 |
| 访问控制 | 角色权限（`role_id`）、工具级权限矩阵、知识库文档角色可见范围 |
| 安全审计 | AI 工具调用审计、登录记录、审批记录、数据存证链（哈希链 + 校验） |
| 数据完整性 | 审批/撤回/签章写入存证链；电子签章内容哈希 + 签名 + 验签码 |
| 数据保密性 | 敏感词检测、公文/合同审查、AI 输出可追溯（模型与用量统计） |
| 备份恢复 | MySQL/达梦定时备份 + 文件目录备份；Docker 卷持久化 |
| 传输安全 | 生产环境由 Nginx/TongWeb 配置 HTTPS（TLS 1.2+）反向代理 |

---

## 7. 生态合作对接点

| 能力 | 当前实现 | 对接方式 |
|------|----------|----------|
| 电子签章 / CA | 自研 SHA-256 内容哈希 + 签章绑定签名 + 验签码 + 存证链 | 在 `EsignService.sign/verify` 中替换为 CA 签名（RSA/SM2）与时间戳服务；签章记录表结构可直接复用 |
| 发票 OCR | 文本解析（发票号/代码/金额/日期/购销方/类别）+ 可插拔外部 OCR | 前端/后端调用 OCR 服务得到文本后，调用 `POST /api/workspace/expense/ocr` 或直接写入台账 |
| 短信 / 邮件 / IM | 站内信 + 邮件 + Webhook（钉钉/企业微信/飞书/通用 JSON） | 配置 `ai.push.webhook-url` 与 `ai.push.webhook-type` |
| 国产大模型 | 模型网关（多供应商、降级、限流、预算） | 配置 `ai.llm.provider.*`，支持 OpenAI 兼容端点 |
| 统一身份认证 | 本地账号体系 | 可在登录入口对接 LDAP / OAuth2 / CAS（扩展 `LoginController`） |

---

## 8. 验证清单（目标环境逐项打勾）

- [ ] 目标 OS + 国产 JDK 17 启动成功，`/api/health` 返回 `UP`
- [ ] 国产数据库建表、种子数据、核心业务读写正常
- [ ] 外置中间件部署访问正常（静态资源、API、WebSocket/SSE 流式对话）
- [ ] 国产浏览器登录、工作台、审批、电子签章、费控、智能采集页面正常
- [ ] 私有化模型对话与工具调用正常（断网环境）
- [ ] 存证链校验 `valid=true`；电子签章验签通过、篡改后验签失败
- [ ] 登录限流、权限矩阵、审计日志符合等保要求
- [ ] 备份与恢复演练通过

---

## 9. 待办与风险

- 国产数据库方言适配需要在真实达梦/金仓实例上逐条回归（当前仅在 MySQL 8 验证）。
- 外置中间件（TongWeb/宝兰德）部署需按容器版本调整打包方式与依赖。
- 电子签章当前为自研哈希签章，不具备 CA 法律效力；正式合同签署需对接具备资质的第三方电子签章平台。
- 发票 OCR 当前为文本解析模式，图片识别需接入外部 OCR 服务。
- 智能采集依赖目标 RSS/Atom 源可达性，内网环境需配置内网源或关闭定时任务。
