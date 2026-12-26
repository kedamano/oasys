import { Link } from 'react-router-dom';
import {
  BarChart3,
  BellRing,
  BookOpen,
  Building2,
  CalendarClock,
  CalendarDays,
  CheckSquare,
  Clock,
  Contact,
  FileText,
  FolderOpen,
  GitBranch,
  LayoutDashboard,
  ListTodo,
  Mail,
  MessagesSquare,
  ReceiptText,
  Rss,
  Scale,
  Settings,
  ShieldCheck,
  Sparkles,
  Stamp,
  StickyNote,
  UserCircle,
  Users,
} from 'lucide-react';

const APPS = [
  { name: '工作台', desc: '今日概览与 AI 简报', to: '/', icon: <LayoutDashboard size={18} /> },
  { name: 'AI 助理', desc: '自然语言查数据、办业务', to: '/assistant', icon: <Sparkles size={18} /> },
  { name: '邮件', desc: '收件箱、已发送、草稿与星标', to: '/mail', icon: <Mail size={18} /> },
  { name: '文件', desc: '个人云盘、上传与下载', to: '/files', icon: <FolderOpen size={18} /> },
  { name: '便签', desc: '随手记录与分类管理', to: '/notes', icon: <StickyNote size={18} /> },
  { name: '讨论', desc: '团队话题与回复交流', to: '/discuss', icon: <MessagesSquare size={18} /> },
  { name: '计划', desc: '周计划、月计划与进度', to: '/plans', icon: <ListTodo size={18} /> },
  { name: '任务', desc: '我的待办与已发布任务', to: '/tasks', icon: <CheckSquare size={18} /> },
  { name: '审批', desc: '待我审批、我发起的与 AI 预审', to: '/approvals', icon: <ShieldCheck size={18} /> },
  { name: '流程管理', desc: '全部流程、审批进度与记录', to: '/flows', icon: <GitBranch size={18} /> },
  { name: '日程', desc: '近期日程与安排', to: '/schedule', icon: <CalendarDays size={18} /> },
  { name: '会议', desc: '会议室预定、冲突检测与 AI 纪要', to: '/meetings', icon: <CalendarClock size={18} /> },
  { name: '知识库', desc: '制度文档管理与 AI 检索测试', to: '/knowledge', icon: <BookOpen size={18} /> },
  { name: '公文与合同', desc: '公文拟稿、敏感词检测与合同审查', to: '/doc-assistant', icon: <Scale size={18} /> },
  { name: '流程设计', desc: '低代码流程模板、自动审批规则与存证链', to: '/process-designer', icon: <GitBranch size={18} /> },
  { name: '电子签章', desc: '印章管理、文档签署与哈希验签', to: '/esign', icon: <Stamp size={18} /> },
  { name: '费控中心', desc: '发票识别、发票台账、费控规则与费用分析', to: '/expense-control', icon: <ReceiptText size={18} /> },
  { name: '智能采集', desc: 'RSS/Atom 行业资讯抓取与推送', to: '/collect', icon: <Rss size={18} /> },
  { name: '考勤', desc: '考勤记录与统计', to: '/attendance', icon: <Clock size={18} /> },
  { name: '通知', desc: '通知公告与未读消息', to: '/notices', icon: <BellRing size={18} /> },
  { name: '通讯录', desc: '同事通讯录与地址簿', to: '/contacts', icon: <Contact size={18} /> },
  { name: '数据洞察', desc: '自然语言问数与图表', to: '/insights', icon: <BarChart3 size={18} /> },
  { name: '个人中心', desc: '资料、密码与登录记录', to: '/profile', icon: <UserCircle size={18} /> },
  { name: '系统管理', desc: '用户、部门、职位与角色', to: '/admin', icon: <Settings size={18} /> },
  { name: 'AI 审计', desc: '工具调用与模型用量', to: '/audit', icon: <Users size={18} /> },
];

export function Apps() {
  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">更多应用</h1>
          <div className="page-desc">全部 OA 模块已迁移到新工作台，点击即可进入</div>
        </div>
      </div>
      <div className="app-grid">
        {APPS.map((app) => (
          <Link className="app-card" to={app.to} key={app.to}>
            <div className="app-icon">{app.icon}</div>
            <div className="app-name">{app.name}</div>
            <div className="app-desc">{app.desc}</div>
          </Link>
        ))}
      </div>
      <div className="card mt-16">
        <div className="card-body row">
          <FileText size={15} className="muted" />
          <span className="secondary">
            旧版页面已全部下线，所有模块统一使用新工作台界面；管理后台仅对部门经理及以上角色开放。
          </span>
        </div>
      </div>
    </div>
  );
}
