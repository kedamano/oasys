import { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Bell,
  BookOpen,
  CalendarClock,
  CalendarDays,
  CheckSquare,
  ClipboardCheck,
  Clock,
  FileText,
  GitBranch,
  Grid3X3,
  History,
  LayoutDashboard,
  ListTodo,
  LogOut,
  ReceiptText,
  Rss,
  Scale,
  Search,
  ShieldCheck,
  Sparkles,
  Stamp,
  Users,
} from 'lucide-react';
import { api } from '../api';
import type { SearchGroup } from '../types';

interface Command {
  id: string;
  label: string;
  description: string;
  icon: React.ReactNode;
  keywords: string;
  run: () => void;
}

type FlatItem =
  | { kind: 'ask' }
  | { kind: 'command'; command: Command }
  | { kind: 'result'; group: SearchGroup; index: number };

export function CommandPalette({ open, onClose }: { open: boolean; onClose: () => void }) {
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const [activeIndex, setActiveIndex] = useState(0);
  const [groups, setGroups] = useState<SearchGroup[]>([]);
  const [searching, setSearching] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (open) {
      setQuery('');
      setActiveIndex(0);
      setGroups([]);
      window.setTimeout(() => inputRef.current?.focus(), 30);
    }
  }, [open]);

  useEffect(() => {
    const q = query.trim();
    if (!open || q.length < 1) {
      setGroups([]);
      setSearching(false);
      return;
    }
    setSearching(true);
    const timer = window.setTimeout(() => {
      api
        .search(q)
        .then((response) => setGroups(response.groups || []))
        .catch(() => setGroups([]))
        .finally(() => setSearching(false));
    }, 220);
    return () => window.clearTimeout(timer);
  }, [open, query]);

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
      { id: 'meetings', label: '会议', description: '会议室预定、冲突检测与 AI 纪要', icon: <CalendarClock size={15} />, keywords: 'meeting room 会议 会议室 纪要', run: go('/meetings') },
      { id: 'knowledge', label: '知识库', description: '制度文档管理与 AI 检索测试', icon: <BookOpen size={15} />, keywords: 'knowledge 知识库 制度 文档', run: go('/knowledge') },
      { id: 'doc-assistant', label: '公文与合同', description: '公文拟稿、敏感词检测与合同审查', icon: <Scale size={15} />, keywords: 'official contract 公文 合同 敏感词', run: go('/doc-assistant') },
      { id: 'process-designer', label: '流程设计', description: '低代码流程模板、自动审批规则与存证链', icon: <GitBranch size={15} />, keywords: 'process designer 流程设计 模板 自动审批 存证', run: go('/process-designer') },
      { id: 'esign', label: '电子签章', description: '印章管理、文档签署与哈希验签', icon: <Stamp size={15} />, keywords: 'esign seal sign 电子签章 印章 签署 验签', run: go('/esign') },
      { id: 'expense-control', label: '费控中心', description: '发票识别、发票台账、费控规则与费用分析', icon: <ReceiptText size={15} />, keywords: 'expense invoice ocr 费控 发票 报销 预算', run: go('/expense-control') },
      { id: 'collect', label: '智能采集', description: 'RSS/Atom 行业资讯抓取与推送', icon: <Rss size={15} />, keywords: 'collect rss feed 智能采集 资讯 抓取', run: go('/collect') },
      { id: 'attendance', label: '考勤', description: '考勤记录与统计', icon: <Clock size={15} />, keywords: 'attendance 考勤 打卡', run: go('/attendance') },
      { id: 'messages', label: '消息中心', description: '消息、待办与已办一站式处理', icon: <Bell size={15} />, keywords: 'message notice inbox 消息 通知 公告 未读', run: go('/messages') },
      { id: 'todo', label: '待办', description: '待我审批、任务、日程与会议', icon: <ListTodo size={15} />, keywords: 'todo 待办 审批 任务 日程 会议', run: go('/todo') },
      { id: 'done', label: '已办', description: '我审批的、我发起的与已完成任务', icon: <History size={15} />, keywords: 'done history 已办 已处理 我发起的', run: go('/done') },
      { id: 'weekly-report', label: 'AI 周报', description: '自动汇总本周工作，一键生成可交付的周报', icon: <FileText size={15} />, keywords: 'weekly report 周报 复盘 总结 汇报', run: go('/weekly-report') },
      { id: 'contacts', label: '通讯录', description: '搜索同事联系方式', icon: <Users size={15} />, keywords: 'contact 通讯录 同事', run: go('/contacts') },
      { id: 'apps', label: '更多应用', description: '邮件、文件、便签等全部模块', icon: <Grid3X3 size={15} />, keywords: 'apps 应用 更多 邮件 文件', run: go('/apps') },
      { id: 'audit', label: 'AI 审计', description: '查看 AI 工具调用记录与质量评测', icon: <ShieldCheck size={15} />, keywords: 'audit 审计 日志', run: go('/audit') },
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

  const flat = useMemo<FlatItem[]>(() => {
    const items: FlatItem[] = [];
    if (showAskAi) {
      items.push({ kind: 'ask' });
    }
    filtered.forEach((command) => items.push({ kind: 'command', command }));
    groups.forEach((group) => group.items.forEach((_, index) => items.push({ kind: 'result', group, index })));
    return items;
  }, [filtered, groups, showAskAi]);

  useEffect(() => {
    setActiveIndex(0);
  }, [query]);

  if (!open) {
    return null;
  }

  const runItem = (item: FlatItem | undefined) => {
    if (!item) {
      return;
    }
    if (item.kind === 'ask') {
      const question = query.trim();
      onClose();
      navigate(`/assistant?q=${encodeURIComponent(question)}`);
      return;
    }
    if (item.kind === 'command') {
      onClose();
      item.command.run();
      return;
    }
    onClose();
    navigate(item.group.route);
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
            placeholder="搜索任务、审批、通知、联系人、邮件、知识库、会议、日程、流程模板，或直接输入问题问 AI..."
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'ArrowDown') {
                event.preventDefault();
                setActiveIndex((index) => (flat.length ? (index + 1) % flat.length : 0));
              } else if (event.key === 'ArrowUp') {
                event.preventDefault();
                setActiveIndex((index) => (flat.length ? (index - 1 + flat.length) % flat.length : 0));
              } else if (event.key === 'Enter') {
                event.preventDefault();
                runItem(flat[activeIndex]);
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
              onClick={() => runItem({ kind: 'ask' })}
            >
              <Sparkles size={15} />
              <span>问 AI：{query.trim()}</span>
              <span className="cmdk-item-desc">Enter</span>
            </button>
          )}

          {filtered.length > 0 && (
            <div className="cmdk-section">{showAskAi ? '页面与功能' : '页面与功能'}</div>
          )}
          {filtered.map((command, index) => {
            const itemIndex = showAskAi ? index + 1 : index;
            return (
              <button
                key={command.id}
                className={`cmdk-item ${activeIndex === itemIndex ? 'active' : ''}`}
                onMouseEnter={() => setActiveIndex(itemIndex)}
                onClick={() => runItem({ kind: 'command', command })}
              >
                {command.icon}
                <span>{command.label}</span>
                <span className="cmdk-item-desc">{command.description}</span>
              </button>
            );
          })}

          {groups.map((group) => {
            const startIndex = flat.findIndex((item) => item.kind === 'result' && item.group.type === group.type);
            return (
              <div key={group.type}>
                <div className="cmdk-section">
                  {group.label}
                  <span className="badge badge-gray">{group.items.length}</span>
                </div>
                {group.items.map((item, index) => {
                  const itemIndex = startIndex + index;
                  return (
                    <button
                      key={`${group.type}-${item.id ?? index}`}
                      className={`cmdk-item ${activeIndex === itemIndex ? 'active' : ''}`}
                      onMouseEnter={() => setActiveIndex(itemIndex)}
                      onClick={() => runItem({ kind: 'result', group, index })}
                    >
                      <span className="cmdk-result-title">{item.title}</span>
                      <span className="cmdk-item-desc">{item.subtitle}</span>
                    </button>
                  );
                })}
              </div>
            );
          })}

          {searching && (
            <div className="muted" style={{ padding: '8px 14px', fontSize: 12 }}>
              正在搜索...
            </div>
          )}
          {!showAskAi && filtered.length === 0 && (
            <div className="empty" style={{ padding: '24px 12px' }}>
              没有匹配的功能
            </div>
          )}
          {showAskAi && !searching && filtered.length === 0 && groups.length === 0 && (
            <div className="muted" style={{ padding: '8px 14px', fontSize: 12 }}>
              没有找到匹配的业务数据，按 Enter 直接问 AI
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
