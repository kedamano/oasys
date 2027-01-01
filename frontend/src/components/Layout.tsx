import { useEffect, useRef, useState } from 'react';
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import {
  BarChart3,
  Bell,
  BookOpen,
  CalendarClock,
  CalendarDays,
  CheckCheck,
  CheckSquare,
  ChevronRight,
  ClipboardCheck,
  Clock,
  FileText,
  FolderOpen,
  GitBranch,
  Grid3X3,
  History,
  Inbox,
  LayoutDashboard,
  ListTodo,
  LogOut,
  Mail,
  Megaphone,
  MessagesSquare,
  Moon,
  ReceiptText,
  Rss,
  Scale,
  Search,
  Settings,
  ShieldCheck,
  Sparkles,
  Stamp,
  StickyNote,
  Sun,
  UserCircle,
  Users,
} from 'lucide-react';
import { api } from '../api';
import { useWorkspace } from '../context';
import { useToast } from './Toast';
import type { MessageItem, Reminder } from '../types';
import { CommandPalette } from './CommandPalette';

const PAGE_META: Record<string, { title: string; subtitle: string }> = {
  '/': { title: '工作台', subtitle: '今日概览与 AI 简报' },
  '/assistant': { title: 'AI 助理', subtitle: '查任务、看审批、发起申请' },
  '/tasks': { title: '任务', subtitle: '我的待办与已发布任务' },
  '/approvals': { title: '审批', subtitle: '待我审批与我发起的申请' },
  '/schedule': { title: '日程', subtitle: '近期日程安排' },
  '/meetings': { title: '会议', subtitle: '会议室预定、冲突检测与 AI 纪要' },
  '/knowledge': { title: '知识库', subtitle: '制度文档管理与 AI 检索测试' },
  '/doc-assistant': { title: '公文与合同助手', subtitle: '公文拟稿、敏感词检测与合同审查' },
  '/process-designer': { title: '流程设计', subtitle: '低代码流程模板、自动审批规则与数据存证链' },
  '/esign': { title: '电子签章', subtitle: '印章管理、文档签署与哈希验签' },
  '/expense-control': { title: '费控中心', subtitle: '发票识别、发票台账、费控规则与费用分析' },
  '/collect': { title: '智能采集', subtitle: 'RSS/Atom 行业资讯抓取与推送' },
  '/attendance': { title: '考勤', subtitle: '考勤记录与统计' },
  '/messages': { title: '消息中心', subtitle: '消息、待办与已办一站式处理' },
  '/announcements': { title: '通知公告', subtitle: '公司公告发布、已读统计与实时推送' },
  '/todo': { title: '待办', subtitle: '待我审批、任务、日程与会议' },
  '/done': { title: '已办', subtitle: '我审批的、我发起的与已完成任务' },
  '/weekly-report': { title: 'AI 周报', subtitle: '自动汇总本周工作，一键生成可交付的周报' },
  '/notices': { title: '消息中心', subtitle: '消息、待办与已办一站式处理' },
  '/contacts': { title: '通讯录', subtitle: '同事通讯录与地址簿' },
  '/insights': { title: '数据洞察', subtitle: '自然语言问数与可视化分析' },
  '/mail': { title: '邮件', subtitle: '收件箱、已发送、草稿与星标' },
  '/files': { title: '文件', subtitle: '个人云盘与文件管理' },
  '/notes': { title: '便签', subtitle: '随手记录与分类管理' },
  '/discuss': { title: '讨论', subtitle: '团队话题与回复交流' },
  '/plans': { title: '计划', subtitle: '周计划、月计划与进度' },
  '/flows': { title: '流程管理', subtitle: '全部流程与审批记录' },
  '/profile': { title: '个人中心', subtitle: '资料、密码与登录记录' },
  '/admin': { title: '系统管理', subtitle: '用户、部门、职位与角色' },
  '/apps': { title: '更多应用', subtitle: '全部 OA 模块入口' },
  '/audit': { title: 'AI 审计', subtitle: 'AI 工具调用记录与模型用量' },
};

export function Layout() {
  const { me, theme, toggleTheme, refreshMe } = useWorkspace();
  const { toast } = useToast();
  const location = useLocation();
  const navigate = useNavigate();
  const [liveConnected, setLiveConnected] = useState(false);
  const lastNoticeRef = useRef(0);
  const userId = me?.user?.id;
  const [commandOpen, setCommandOpen] = useState(false);
  const [remindersOpen, setRemindersOpen] = useState(false);
  const [reminders, setReminders] = useState<Reminder[]>([]);
  const [popoverTab, setPopoverTab] = useState<'messages' | 'reminders'>('messages');
  const [popMessages, setPopMessages] = useState<MessageItem[]>([]);
  const [popUnread, setPopUnread] = useState(0);
  const [popLoading, setPopLoading] = useState(false);
  const [userMenuOpen, setUserMenuOpen] = useState(false);
  const actionsRef = useRef<HTMLDivElement>(null);

  const meta = PAGE_META[location.pathname] || { title: 'OASYS', subtitle: '' };
  const counts = me?.counts;
  const user = me?.user;

  useEffect(() => {
    const handler = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault();
        setCommandOpen((open) => !open);
      }
    };
    window.addEventListener('keydown', handler);
    return () => window.removeEventListener('keydown', handler);
  }, []);

  useEffect(() => {
    const handler = (event: MouseEvent) => {
      if (actionsRef.current && !actionsRef.current.contains(event.target as Node)) {
        setRemindersOpen(false);
        setUserMenuOpen(false);
      }
    };
    document.addEventListener('mousedown', handler);
    return () => document.removeEventListener('mousedown', handler);
  }, []);

  useEffect(() => {
    if (!userId || typeof EventSource === 'undefined') {
      return;
    }
    const source = new EventSource('/api/workspace/events');
    const applySnapshot = (payload: any, announce: boolean) => {
      const latestId = Number(payload?.latestNoticeId || 0);
      const previous = lastNoticeRef.current;
      if (latestId > 0) {
        if (announce && previous > 0 && latestId > previous && payload?.latestNoticeTitle) {
          toast(`新通知：${payload.latestNoticeTitle}`, 'info');
        }
        lastNoticeRef.current = Math.max(previous, latestId);
      }
    };
    source.addEventListener('connected', (event) => {
      setLiveConnected(true);
      try {
        applySnapshot(JSON.parse((event as MessageEvent).data), false);
      } catch {
        // ignore malformed payload
      }
      refreshMe();
    });
    source.addEventListener('update', (event) => {
      setLiveConnected(true);
      try {
        applySnapshot(JSON.parse((event as MessageEvent).data), true);
      } catch {
        // ignore malformed payload
      }
      refreshMe();
    });
    source.addEventListener('ping', () => setLiveConnected(true));
    source.onopen = () => setLiveConnected(true);
    source.onerror = () => setLiveConnected(false);
    return () => {
      source.close();
      setLiveConnected(false);
    };
  }, [userId, refreshMe, toast]);

  const openBell = async () => {
    const next = !remindersOpen;
    setRemindersOpen(next);
    setUserMenuOpen(false);
    if (next) {
      setPopLoading(true);
      try {
        const [reminderResponse, messageResponse] = await Promise.all([
          api.reminders().catch(() => ({ reminders: [] as Reminder[] })),
          api.messageCenterMessages({ folder: 'inbox', read: 'unread', size: 6 }).catch(() => null),
        ]);
        setReminders(reminderResponse.reminders || []);
        if (messageResponse?.success) {
          setPopMessages(messageResponse.items || []);
          setPopUnread(messageResponse.counts?.unread ?? 0);
        }
      } finally {
        setPopLoading(false);
      }
    }
  };

  const initials = (user?.name || 'O').slice(0, 1);

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <div className="sidebar-brand">
          <div className="brand-mark">O</div>
          <div className="brand-text">
            <span className="brand-name">OASYS</span>
            <span className="brand-sub">AI Workspace</span>
          </div>
        </div>
        <nav className="sidebar-nav">
          <div className="nav-section-label">工作</div>
          <NavLink to="/" end className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <LayoutDashboard size={17} />
            <span className="label">工作台</span>
          </NavLink>
          <NavLink to="/assistant" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <Sparkles size={17} />
            <span className="label">AI 助理</span>
          </NavLink>
          <NavLink to="/tasks" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <CheckSquare size={17} />
            <span className="label">任务</span>
            {!!counts?.pendingTasks && <span className="nav-count">{counts.pendingTasks}</span>}
          </NavLink>
          <NavLink to="/approvals" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <ClipboardCheck size={17} />
            <span className="label">审批</span>
            {!!counts?.pendingApprovals && <span className="nav-count">{counts.pendingApprovals}</span>}
          </NavLink>
          <NavLink to="/schedule" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <CalendarDays size={17} />
            <span className="label">日程</span>
          </NavLink>
          <NavLink to="/meetings" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <CalendarClock size={17} />
            <span className="label">会议</span>
          </NavLink>
          <NavLink to="/attendance" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <Clock size={17} />
            <span className="label">考勤</span>
          </NavLink>
          <NavLink to="/messages" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <Inbox size={17} />
            <span className="label">消息中心</span>
            {!!(counts?.unreadMessages ?? counts?.unreadNotices) && (
              <span className="nav-count">{counts?.unreadMessages ?? counts?.unreadNotices}</span>
            )}
          </NavLink>
          <NavLink to="/announcements" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <Megaphone size={17} />
            <span className="label">通知公告</span>
          </NavLink>
          <NavLink to="/todo" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <ListTodo size={17} />
            <span className="label">待办</span>
            {!!counts?.pendingTodo && <span className="nav-count">{counts.pendingTodo}</span>}
          </NavLink>
          <NavLink to="/done" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <History size={17} />
            <span className="label">已办</span>
          </NavLink>
          <NavLink to="/weekly-report" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <FileText size={17} />
            <span className="label">AI 周报</span>
          </NavLink>
          <NavLink to="/contacts" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <Users size={17} />
            <span className="label">通讯录</span>
          </NavLink>

          <div className="nav-section-label">应用</div>
          <NavLink to="/mail" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <Mail size={17} />
            <span className="label">邮件</span>
          </NavLink>
          <NavLink to="/files" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <FolderOpen size={17} />
            <span className="label">文件</span>
          </NavLink>
          <NavLink to="/notes" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <StickyNote size={17} />
            <span className="label">便签</span>
          </NavLink>
          <NavLink to="/discuss" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <MessagesSquare size={17} />
            <span className="label">讨论</span>
          </NavLink>
          <NavLink to="/plans" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <ListTodo size={17} />
            <span className="label">计划</span>
          </NavLink>
          <NavLink to="/flows" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <GitBranch size={17} />
            <span className="label">流程管理</span>
          </NavLink>
          <NavLink to="/knowledge" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <BookOpen size={17} />
            <span className="label">知识库</span>
          </NavLink>
          <NavLink to="/doc-assistant" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <Scale size={17} />
            <span className="label">公文与合同</span>
          </NavLink>
          <NavLink to="/process-designer" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <GitBranch size={17} />
            <span className="label">流程设计</span>
          </NavLink>
          <NavLink to="/esign" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <Stamp size={17} />
            <span className="label">电子签章</span>
          </NavLink>
          <NavLink to="/expense-control" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <ReceiptText size={17} />
            <span className="label">费控中心</span>
          </NavLink>
          <NavLink to="/collect" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <Rss size={17} />
            <span className="label">智能采集</span>
          </NavLink>

          <div className="nav-section-label">更多</div>
          <NavLink to="/insights" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <BarChart3 size={17} />
            <span className="label">数据洞察</span>
          </NavLink>
          <NavLink to="/profile" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <UserCircle size={17} />
            <span className="label">个人中心</span>
          </NavLink>
          <NavLink to="/admin" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <Settings size={17} />
            <span className="label">系统管理</span>
          </NavLink>
          <NavLink to="/apps" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <Grid3X3 size={17} />
            <span className="label">更多应用</span>
          </NavLink>
          <NavLink to="/audit" className={({ isActive }) => `nav-item ${isActive ? 'active' : ''}`}>
            <ShieldCheck size={17} />
            <span className="label">AI 审计</span>
          </NavLink>
        </nav>
        <div className="sidebar-footer">
          <div className="user-card">
            <div className="avatar">{initials}</div>
            <div className="user-info">
              <div className="user-name">{user?.name || '加载中...'}</div>
              <div className="user-role">
                {user ? `${user.dept}${user.position ? ' · ' + user.position : ''}` : ''}
              </div>
            </div>
          </div>
        </div>
      </aside>

      <div className="main">
        <header className="topbar">
          <div>
            <div className="topbar-title">{meta.title}</div>
            <div className="topbar-subtitle">{meta.subtitle}</div>
          </div>
          <div className="topbar-spacer" />
          <button className="search-trigger" onClick={() => setCommandOpen(true)}>
            <Search size={14} />
            <span>搜索或问 AI...</span>
            <kbd>⌘K</kbd>
          </button>
          <div className="topbar-actions" ref={actionsRef}>
            <button
              className="icon-btn"
              onClick={openBell}
              aria-label="消息与提醒"
              title={liveConnected ? '实时通知已连接' : '实时通知连接中...'}
            >
              <Bell size={17} />
              {liveConnected && <span className="live-dot" />}
              {!!(counts?.unreadMessages ?? counts?.unreadNotices) && (
                <span className="icon-count">{Math.min(99, counts?.unreadMessages ?? counts?.unreadNotices ?? 0)}</span>
              )}
            </button>
            <button className="icon-btn" onClick={toggleTheme} aria-label="切换主题">
              {theme === 'dark' ? <Sun size={17} /> : <Moon size={17} />}
            </button>
            <button className="icon-btn" onClick={() => { setUserMenuOpen((open) => !open); setRemindersOpen(false); }} aria-label="用户菜单">
              <div className="avatar avatar-sm">{initials}</div>
            </button>

            {remindersOpen && (
              <div className="popover mc-popover">
                <div className="mc-pop-tabs">
                  <button className={`mc-pop-tab ${popoverTab === 'messages' ? 'active' : ''}`} onClick={() => setPopoverTab('messages')}>
                    <Inbox size={13} /> 消息 {!!popUnread && <span className="badge badge-red">{popUnread}</span>}
                  </button>
                  <button className={`mc-pop-tab ${popoverTab === 'reminders' ? 'active' : ''}`} onClick={() => setPopoverTab('reminders')}>
                    <Bell size={13} /> 提醒 {!!reminders.length && <span className="badge badge-yellow">{reminders.length}</span>}
                  </button>
                </div>
                {popoverTab === 'messages' ? (
                  popLoading ? (
                    <div className="popover-empty">加载中...</div>
                  ) : popMessages.length === 0 ? (
                    <div className="popover-empty">没有未读消息</div>
                  ) : (
                    <>
                      {popMessages.map((item) => (
                        <button
                          key={item.id}
                          className="mc-pop-msg"
                          onClick={async () => {
                            setRemindersOpen(false);
                            try {
                              await api.messageCenterRead([item.id]);
                            } catch {
                              // ignore read failure
                            }
                            refreshMe();
                            navigate(item.route || '/messages');
                          }}
                        >
                          <span className={`mc-pop-dot ${item.read ? '' : 'unread'}`} />
                          <div style={{ minWidth: 0 }}>
                            <div className="mc-pop-title">{item.title}</div>
                            <div className="mc-pop-meta">
                              {item.typeLabel} · {item.time}
                            </div>
                          </div>
                        </button>
                      ))}
                      <div className="mc-pop-footer">
                        <button
                          className="btn btn-sm btn-ghost"
                          onClick={async () => {
                            try {
                              await api.messageCenterReadAll();
                            } catch {
                              // ignore
                            }
                            setPopMessages([]);
                            setPopUnread(0);
                            refreshMe();
                          }}
                        >
                          <CheckCheck size={13} /> 全部已读
                        </button>
                        <button
                          className="btn btn-sm"
                          onClick={() => {
                            setRemindersOpen(false);
                            navigate('/messages');
                          }}
                        >
                          查看全部 <ChevronRight size={12} />
                        </button>
                      </div>
                    </>
                  )
                ) : reminders.length === 0 ? (
                  <div className="popover-empty">暂无需要关注的事项</div>
                ) : (
                  reminders.map((reminder, index) => (
                    <button
                      key={index}
                      className={`reminder-item reminder-${reminder.level}`}
                      onClick={() => {
                        setRemindersOpen(false);
                        navigate(reminder.route);
                      }}
                    >
                      <div>
                        <div className="reminder-title">{reminder.title}</div>
                        <div className="reminder-desc">{reminder.description}</div>
                      </div>
                      <ChevronRight size={14} className="muted" style={{ marginLeft: 'auto', flexShrink: 0 }} />
                    </button>
                  ))
                )}
              </div>
            )}

            {userMenuOpen && (
              <div className="popover" style={{ width: 220 }}>
                <div className="popover-user">
                  <div className="avatar">{initials}</div>
                  <div>
                    <div className="user-name">{user?.name}</div>
                    <div className="user-role">{user?.role} · {user?.dept}</div>
                  </div>
                </div>
                <a className="popover-item" href="/workspace/profile">
                  <UserCircle size={14} /> 个人中心
                </a>
                <a className="popover-item" href="/loginout">
                  <LogOut size={14} /> 退出登录
                </a>
              </div>
            )}
          </div>
        </header>
        <main className="content">
          <Outlet />
        </main>
      </div>

      <CommandPalette open={commandOpen} onClose={() => setCommandOpen(false)} />
    </div>
  );
}
