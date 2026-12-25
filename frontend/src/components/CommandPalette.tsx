import { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Bell,
  CalendarDays,
  CheckSquare,
  ClipboardCheck,
  Clock,
  ExternalLink,
  Grid3X3,
  LayoutDashboard,
  LogOut,
  Search,
  ShieldCheck,
  Sparkles,
  Users,
} from 'lucide-react';

interface Command {
  id: string;
  label: string;
  description: string;
  icon: React.ReactNode;
  keywords: string;
  run: () => void;
}

export function CommandPalette({ open, onClose }: { open: boolean; onClose: () => void }) {
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const [activeIndex, setActiveIndex] = useState(0);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (open) {
      setQuery('');
      setActiveIndex(0);
      window.setTimeout(() => inputRef.current?.focus(), 30);
    }
  }, [open]);

  const commands = useMemo<Command[]>(() => {
    const go = (path: string) => () => navigate(path);
    const external = (path: string) => () => {
      window.location.href = path;
    };
    return [
      { id: 'dashboard', label: '工作台', description: '今日概览与 AI 简报', icon: <LayoutDashboard size={15} />, keywords: 'dashboard home 首页 工作台', run: go('/') },
      { id: 'assistant', label: 'AI 助理', description: '对话、查询、发起申请', icon: <Sparkles size={15} />, keywords: 'ai assistant chat 助手 对话', run: go('/assistant') },
      { id: 'tasks', label: '任务', description: '我的待办与已发布任务', icon: <CheckSquare size={15} />, keywords: 'task todo 任务 待办', run: go('/tasks') },
      { id: 'approvals', label: '审批', description: '待我审批与我发起的申请', icon: <ClipboardCheck size={15} />, keywords: 'approval process 审批 流程', run: go('/approvals') },
      { id: 'schedule', label: '日程', description: '近期日程安排', icon: <CalendarDays size={15} />, keywords: 'schedule calendar 日程 日历', run: go('/schedule') },
      { id: 'attendance', label: '考勤', description: '考勤记录与统计', icon: <Clock size={15} />, keywords: 'attendance 考勤 打卡', run: go('/attendance') },
      { id: 'notices', label: '通知', description: '通知公告与未读消息', icon: <Bell size={15} />, keywords: 'notice 通知 公告', run: go('/notices') },
      { id: 'contacts', label: '通讯录', description: '搜索同事联系方式', icon: <Users size={15} />, keywords: 'contact 通讯录 同事', run: go('/contacts') },
      { id: 'apps', label: '更多应用', description: '邮件、文件、便签等旧版模块', icon: <Grid3X3 size={15} />, keywords: 'apps 应用 更多 邮件 文件', run: go('/apps') },
      { id: 'audit', label: 'AI 审计', description: '查看 AI 工具调用记录', icon: <ShieldCheck size={15} />, keywords: 'audit 审计 日志', run: go('/audit') },
      { id: 'legacy', label: '旧版系统', description: '打开传统 OA 首页', icon: <ExternalLink size={15} />, keywords: 'legacy old 旧版 传统', run: external('/index') },
      { id: 'logout', label: '退出登录', description: '结束当前会话', icon: <LogOut size={15} />, keywords: 'logout 退出 登录', run: external('/loginout') },
    ];
  }, [navigate]);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) {
      return commands;
    }
    return commands.filter(
      (command) =>
        command.label.toLowerCase().includes(q) ||
        command.description.toLowerCase().includes(q) ||
        command.keywords.toLowerCase().includes(q),
    );
  }, [commands, query]);

  const showAskAi = query.trim().length > 0;
  const total = filtered.length + (showAskAi ? 1 : 0);

  useEffect(() => {
    setActiveIndex(0);
  }, [query]);

  if (!open) {
    return null;
  }

  const runIndex = (index: number) => {
    if (showAskAi && index === 0) {
      const question = query.trim();
      onClose();
      navigate(`/assistant?q=${encodeURIComponent(question)}`);
      return;
    }
    const commandIndex = showAskAi ? index - 1 : index;
    const command = filtered[commandIndex];
    if (command) {
      onClose();
      command.run();
    }
  };

  return (
    <div
      className="cmdk-backdrop"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) {
          onClose();
        }
      }}
    >
      <div className="cmdk" role="dialog" aria-modal="true" aria-label="命令面板">
        <div className="row" style={{ padding: '0 14px' }}>
          <Search size={16} className="muted" />
          <input
            ref={inputRef}
            className="cmdk-input"
            style={{ borderBottom: 'none', paddingLeft: 4 }}
            placeholder="搜索页面、功能，或直接输入问题问 AI..."
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'ArrowDown') {
                event.preventDefault();
                setActiveIndex((index) => (total ? (index + 1) % total : 0));
              } else if (event.key === 'ArrowUp') {
                event.preventDefault();
                setActiveIndex((index) => (total ? (index - 1 + total) % total : 0));
              } else if (event.key === 'Enter') {
                event.preventDefault();
                runIndex(activeIndex);
              } else if (event.key === 'Escape') {
                onClose();
              }
            }}
          />
        </div>
        <div className="cmdk-list">
          {showAskAi && (
            <button
              className={`cmdk-item ${activeIndex === 0 ? 'active' : ''}`}
              onMouseEnter={() => setActiveIndex(0)}
              onClick={() => runIndex(0)}
            >
              <Sparkles size={15} />
              <span>问 AI：{query.trim()}</span>
              <span className="cmdk-item-desc">Enter</span>
            </button>
          )}
          {filtered.map((command, index) => {
            const itemIndex = showAskAi ? index + 1 : index;
            return (
              <button
                key={command.id}
                className={`cmdk-item ${activeIndex === itemIndex ? 'active' : ''}`}
                onMouseEnter={() => setActiveIndex(itemIndex)}
                onClick={() => runIndex(itemIndex)}
              >
                {command.icon}
                <span>{command.label}</span>
                <span className="cmdk-item-desc">{command.description}</span>
              </button>
            );
          })}
          {!showAskAi && filtered.length === 0 && (
            <div className="empty" style={{ padding: '24px 12px' }}>
              没有匹配的功能
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
