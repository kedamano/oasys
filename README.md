# OASYS - 智能OA办公自动化系统

<p align="center">
  <img src="https://img.shields.io/badge/Spring%20Boot-1.5.6-brightgreen" alt="Spring Boot">
  <img src="https://img.shields.io/badge/Java-1.8-orange" alt="Java">
  <img src="https://img.shields.io/badge/MySQL-8.0-blue" alt="MySQL">
  <img src="https://img.shields.io/badge/AI-智谱AI-purple" alt="智谱AI">
</p>

<p align="center">
  <b>集成智谱AI的智能办公自动化系统，让办公更高效、更智能</b>
</p>

---

## 🌟 项目亮点

- **🤖 AI智能助手** - 集成智谱AI大模型，提供智能问答、办公辅助功能
- **📊 全面办公管理** - 覆盖考勤、流程、任务、邮件等核心办公场景
- **🔧 灵活流程引擎** - 支持费用报销、出差、请假、加班等多种审批流程
- **📱 响应式设计** - 基于Bootstrap的现代化UI界面
- **🔒 安全可靠** - 完善的权限管理和用户认证体系

---

## 🚀 快速开始

### 环境要求

| 组件 | 版本要求 |
|------|---------|
| JDK | 1.8+ |
| MySQL | 8.0+ |
| Maven | 3.5+ |

### 安装部署

1. **克隆项目**
   ```bash
   git clone https://github.com/your-repo/oasys.git
   cd oasys
   ```

2. **导入数据库**
   ```bash
   mysql -u root -p < oasys.sql
   ```

3. **配置数据库**
   
   编辑 `src/main/resources/application.properties`：
   ```properties
   spring.datasource.url=jdbc:mysql://localhost:3306/oasys?autoReconnect=true&useSSL=false&characterEncoding=utf-8
   spring.datasource.username=root
   spring.datasource.password=your_password
   ```

4. **配置AI助手（可选）**
   
   在 `application.properties` 中添加智谱AI密钥：
   ```properties
   zhipu.api.key=your_zhipu_api_key
   ```
   
   > 💡 **获取API密钥**：访问 [智谱AI开放平台](https://open.bigmodel.cn/) 注册并获取API Key

5. **配置文件路径**
   
   修改文件存储路径（根据实际环境调整）：
   ```properties
   # Windows
   file.root.path=D:/oasys/resources/static/file
   img.rootpath=D:/oasys/resources/static/images
   attachment.roopath=D:/oasys/resources/static/attachment
   ```

6. **运行项目**
   ```bash
   mvn spring-boot:run
   ```
   或运行 `OasysApplication.java` 中的 `main` 方法

7. **访问系统**
   
   浏览器访问：`http://localhost:8088/logins`
   
   默认账号：
   - 账号：`soli` / 密码：`123456`
   - 账号：`test` / 密码：`test`

---

## 🤖 AI助手功能

### 功能介绍

OASYS集成了**智谱AI**大模型，提供智能办公助手功能：

- **💬 智能问答** - 解答OA系统使用问题，快速上手
- **📋 流程指导** - 协助发起请假、报销、出差等申请流程
- **📅 日程建议** - 提供日程管理和任务安排建议
- **🔍 功能导航** - 快速找到所需的系统功能
- **✍️ 办公辅助** - 协助撰写邮件、公告等内容

### 使用方法

1. 登录系统后，在右下角可以看到**悬浮AI助手按钮**
2. 点击按钮打开聊天窗口
3. 输入您的问题，例如：
   - "如何发起请假申请？"
   - "怎么查看我的考勤记录？"
   - "系统有哪些功能模块？"
4. AI助手会立即为您提供详细解答

### 快捷功能

AI助手提供常用功能的快捷入口：
- 📝 请假申请
- 📊 考勤查询
- 📧 发送邮件
- 📚 功能介绍

---

## 📋 系统功能模块

### 核心模块

| 模块 | 功能描述 |
|------|---------|
| **👤 用户管理** | 个人信息管理、密码修改、登录日志查看 |
| **📅 考勤管理** | 签到签退、考勤统计、请假申请、加班申请 |
| **📋 流程管理** | 费用报销、出差申请、转正申请、离职申请 |
| **📊 任务管理** | 任务分配、任务跟踪、任务统计、进度监控 |
| **📧 邮件管理** | 邮件收发、邮件模板、邮件分类管理 |
| **🗓️ 日程管理** | 日程安排、日程提醒、日历视图 |
| **📞 通讯录** | 内部通讯录、外部通讯录、联系人分组 |
| **📁 文件管理** | 文件上传下载、文件共享、版本管理 |
| **💬 讨论区** | 内部交流、话题讨论、投票功能 |
| **📢 公告通知** | 系统公告、个人通知、消息提醒 |

### 系统管理

- **角色权限管理** - 灵活的角色配置和权限分配
- **菜单管理** - 动态菜单配置
- **系统监控** - 用户日志、操作记录

---

## 🛠️ 技术架构

### 后端技术栈

| 技术 | 版本 | 说明 |
|------|------|------|
| Spring Boot | 1.5.6.RELEASE | 核心框架 |
| Spring Data JPA | 1.5.6.RELEASE | 数据持久层 |
| MyBatis | 1.3.0 | SQL映射框架 |
| MySQL | 8.0.26 | 数据库 |
| Maven | 3.x | 项目构建 |
| 智谱AI SDK | 2.0.2 | AI能力集成 |

### 前端技术栈

| 技术 | 版本 | 说明 |
|------|------|------|
| FreeMarker | - | 模板引擎 |
| Bootstrap | 3.3.7 | UI框架 |
| jQuery | 1.11.3 | JavaScript库 |
| KindEditor | 4.1.10 | 富文本编辑器 |
| My97 DatePicker | 4.8 | 日期选择器 |

---

## 📁 项目结构

```
oasys/
├── src/main/java/cn/gson/oasys/
│   ├── controller/          # 控制器层
│   │   ├── ai/             # AI助手控制器
│   │   ├── user/           # 用户管理
│   │   ├── attendce/       # 考勤管理
│   │   ├── process/        # 流程管理
│   │   ├── task/           # 任务管理
│   │   ├── mail/           # 邮件管理
│   │   └── ...
│   ├── model/              # 数据模型
│   │   ├── entity/         # 实体类
│   │   └── dao/            # 数据访问层
│   ├── services/           # 业务逻辑层
│   │   └── ai/             # AI服务
│   └── common/             # 公共组件
├── src/main/resources/
│   ├── templates/          # 页面模板
│   ├── static/             # 静态资源
│   │   ├── css/            # 样式文件
│   │   ├── js/             # 脚本文件
│   │   └── images/         # 图片资源
│   └── application.properties  # 配置文件
├── oasys.sql               # 数据库脚本
└── pom.xml                 # Maven配置
```

---

## 🔧 配置说明

### 数据库配置

```properties
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver
spring.datasource.url=jdbc:mysql://localhost:3306/oasys?autoReconnect=true&useSSL=false&characterEncoding=utf-8
spring.datasource.username=root
spring.datasource.password=your_password
```

### AI助手配置

```properties
# 智谱AI API密钥（必填）
zhipu.api.key=your_api_key_here

# 智谱AI API地址（可选，默认即可）
zhipu.api.url=https://open.bigmodel.cn/api/paas/v4/chat/completions

# 使用的AI模型（可选）
# glm-4-flash: 免费快速模型
# glm-4: 标准模型
# glm-4-plus: 增强模型
zhipu.model=glm-4-flash
```

### 文件存储配置

```properties
# Windows环境
file.root.path=D:/oasys/resources/static/file
img.rootpath=D:/oasys/resources/static/images
attachment.roopath=D:/oasys/resources/static/attachment

# Linux/Mac环境
# file.root.path=/opt/oasys/file
# img.rootpath=/opt/oasys/images
# attachment.roopath=/opt/oasys/attachment
```

---

## 📝 使用指南

### 员工日常使用

1. **每日考勤** - 登录后在首页进行签到/签退
2. **发起申请** - 通过流程管理模块发起请假、报销等申请
3. **查看任务** - 在任务管理查看分配的任务并更新进度
4. **收发邮件** - 使用邮件模块进行内部沟通
5. **管理日程** - 在日程管理安排个人工作计划

### 管理员操作

1. **用户管理** - 添加/编辑员工账号，分配角色权限
2. **流程配置** - 配置审批流程和审批人
3. **系统监控** - 查看系统日志和用户操作记录
4. **公告发布** - 发布系统公告和通知

---

## 🤝 参与贡献

欢迎提交Issue和Pull Request！

1. Fork 本仓库
2. 创建特性分支 (`git checkout -b feature/AmazingFeature`)
3. 提交更改 (`git commit -m 'Add some AmazingFeature'`)
4. 推送分支 (`git push origin feature/AmazingFeature`)
5. 创建 Pull Request

---

## 📄 开源协议

本项目基于 [MIT](LICENSE) 协议开源。

---

## 💖 支持项目

如果这个项目对您有帮助，欢迎：
- ⭐ 给项目点个 Star
- 🍴 Fork 并贡献代码
- 📢 分享给更多需要的朋友

---

## 📞 联系我们

- **QQ交流群**：416473872
- **项目主页**：[GitHub](https://github.com/your-repo/oasys)
- **问题反馈**：[提交Issue](https://github.com/your-repo/oasys/issues)

---

<p align="center">
  <b>Made with ❤️ by OASYS Team</b>
</p>
