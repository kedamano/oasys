# OASYS 开放 API（Open API v1）

OASYS 开放接口让第三方系统（企业微信 / 钉钉 / 飞书机器人、自建门户、RPA、数据看板等）以个人访问令牌调用任务、审批、通知、日程与通讯录能力。接口复用 AI 助理与工作台相同的领域工具，业务规则、权限与副作用完全一致。

## 1. 快速开始

1. 登录 OASYS，进入「个人中心 → 个人访问令牌（开放 API）」。
2. 填写令牌名称、勾选权限范围（读取 / 写入 / 审批）与有效期（30 / 90 / 365 天或永不过期），点击「创建令牌」。
3. 复制只显示一次的令牌明文（形如 `oasys_pat_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx`）。
4. 调用接口时在请求头携带：

```http
Authorization: Bearer oasys_pat_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
```

基础地址：`https://<你的 OASYS 域名>/api/open/v1`

```bash
# 查看当前令牌对应的用户
curl -H "Authorization: Bearer $OASYS_TOKEN" https://oa.example.com/api/open/v1/me

# 查看我的任务
curl -H "Authorization: Bearer $OASYS_TOKEN" "https://oa.example.com/api/open/v1/tasks?limit=5"

# 创建任务（需要 write 权限）
curl -X POST https://oa.example.com/api/open/v1/tasks \
  -H "Authorization: Bearer $OASYS_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"title":"整理季度报表","assignees":["soli"],"due_date":"2026-12-31","description":"来自外部系统"}'
```

## 2. 权限范围（Scopes）

| 范围 | 说明 |
| --- | --- |
| `read` | 读取类接口（档案、任务、审批、通知、日程、通讯录）；勾选写入或审批时自动包含 |
| `write` | 创建任务、创建日程 |
| `approve` | 审批流程（批准 / 驳回） |

令牌在创建时按 SHA-256 哈希存储，明文只显示一次；列表只展示前缀（如 `oasys_pat_AbCd…`）。吊销后立即失效；过期、已吊销、账号被冻结的令牌一律返回 `401`；权限不足返回 `403`。

## 3. 接口清单

| 方法 | 路径 | 权限 | 说明 | 参数 / 请求体 |
| --- | --- | --- | --- | --- |
| GET | `/openapi.json` | 无需令牌 | OpenAPI 3.0 文档 | — |
| GET | `/me` | read | 当前用户档案 | — |
| GET | `/tasks` | read | 我的任务列表 | `status`（全部/未完成/新任务/已接收/进行中/已提交/已完成）、`limit`（默认 10） |
| POST | `/tasks` | write | 创建任务 | `title`（必填）、`assignees`（必填，账号或姓名数组）、`description`、`due_date`（yyyy-MM-dd）、`type`（公事/私事） |
| GET | `/approvals/pending` | read | 待我审批列表 | — |
| GET | `/approvals/mine` | read | 我发起的申请 | `status`（全部/未处理/处理中/已批准/未通过/已撤回）、`limit` |
| POST | `/approvals/{id}/approve` | approve | 审批流程 | `decision`（批准/驳回，必填）、`advice`（审批意见） |
| GET | `/notices` | read | 通知公告 | `keyword`、`limit`（默认 5） |
| GET | `/schedules` | read | 我的日程 | `start_date`、`end_date`（yyyy-MM-dd）、`limit`（默认 20） |
| POST | `/schedules` | write | 创建日程 | `title`（必填）、`start_time`、`end_time`（yyyy-MM-dd HH:mm，必填）、`description`、`priority`（一般/重要/紧急） |
| GET | `/contacts` | read | 搜索通讯录 | `keyword`（姓名、部门或电话）、`limit`（默认 8） |

## 4. 响应格式

成功：

```json
{
  "success": true,
  "summary": "共 5 条相关任务，返回 2 条",
  "data": { "total": 5, "tasks": [ ... ] },
  "error": null
}
```

失败（HTTP 状态码同时反映错误类型）：

```json
{
  "success": false,
  "message": "令牌缺少 write 权限",
  "status": 403
}
```

| 状态码 | 含义 |
| --- | --- |
| 200 | 成功（业务失败时 `success=false` 且 `error` 给出原因，如接收人不存在） |
| 400 | 请求参数不正确（缺少必填字段、日期格式错误等） |
| 401 | 未携带令牌、令牌无效、已吊销、已过期或账号被冻结 |
| 403 | 令牌缺少所需权限范围 |

## 5. 审批示例

```bash
# 查看待我审批
curl -H "Authorization: Bearer $OASYS_TOKEN" https://oa.example.com/api/open/v1/approvals/pending

# 批准流程 83
curl -X POST https://oa.example.com/api/open/v1/approvals/83/approve \
  -H "Authorization: Bearer $OASYS_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"decision":"批准","advice":"同意，按计划执行"}'
```

审批会走与页面相同的审批工具：关闭其余待办、写入审批意见、推进可视化工作流节点、记录存证链并通知申请人。

## 6. 日历订阅（ICS）与数据导出

### 6.1 日历订阅地址

在「日程 → 订阅日历」点击「生成订阅地址」，系统会创建一个只读（`read`）且有效期 365 天的个人访问令牌（名称「日历订阅」），并返回订阅地址：

```
https://oa.example.com/api/calendar/feed.ics?token=oasys_pat_xxxxxxxx
```

- 该地址无需登录会话，可直接填入 Outlook、Apple 日历、Google 日历的「订阅日历 / 通过 URL 添加日历」。
- 每次生成都会吊销旧的「日历订阅」令牌，旧地址立即失效；可在「个人中心 → 个人访问令牌」查看或吊销。
- 输出内容为 RFC 5545 iCalendar：个人日程、共享日程与本人组织/参会的会议，时间统一为 UTC（`Asia/Shanghai` 换算），客户端按 `REFRESH-INTERVAL:PT1H` 定时拉取。
- 令牌无效、已吊销或已过期时返回 `401` JSON，客户端会保留上次成功拉取的日历。

```bash
# 用已有只读令牌手动验证订阅输出
curl "https://oa.example.com/api/calendar/feed.ics?token=$OASYS_TOKEN" | head -20
```

### 6.2 CSV 导出接口（会话认证）

以下接口使用浏览器会话（Cookie）认证，由前端「导出 CSV」按钮调用，也可在同源页面内直接访问：

| 接口 | 说明 |
|------|------|
| `GET /api/workspace/export/tasks?status=` | 我的任务（我发布的 + 我负责的），`status` 支持 `全部` / `未完成` 或具体状态名 |
| `GET /api/workspace/export/approvals?scope=pending&status=` | 待我审批的申请 |
| `GET /api/workspace/export/approvals?scope=mine&status=` | 我发起的申请 |
| `GET /api/workspace/export/done?type=&status=&keyword=&from=&to=` | 已办事项（我审批的 / 我发起的 / 已完成任务） |
| `GET /api/workspace/calendar.ics?download=1` | 当前用户的日历 ICS 文件（`download=1` 以附件下载） |

CSV 统一使用 UTF-8 BOM + CRLF 行尾，RFC 4180 转义，并对 `=` `+` `-` `@` 开头的单元格做公式注入中和。

## 7. 安全建议

- 为每个集成单独创建令牌并设置最短必要权限与有效期，不要共用令牌。
- 令牌明文只显示一次，请保存在密钥管理系统中，不要写入代码仓库或日志。
- 集成下线或人员离职时立即在「个人中心 → 个人访问令牌」吊销令牌。
- 所有令牌的创建与吊销都会写入「系统管理 → 操作审计」。
- 生产环境请通过 HTTPS 访问，避免令牌在传输中泄露。
