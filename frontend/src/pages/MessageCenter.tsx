import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import {
  AlertTriangle,
  Archive,
  ArrowRight,
  Bell,
  CalendarClock,
  CalendarDays,
  Check,
  CheckCheck,
  CheckCircle2,
  CheckSquare,
  ChevronRight,
  ClipboardCheck,
  Clock,
  Download,
  FileText,
  History,
  Inbox,
  ListTodo,
  Loader2,
  Mail,
  MailOpen,
  Megaphone,
  RefreshCw,
  RotateCcw,
  Search,
  Send,
  Square,
  Star,
  StarOff,
  Trash2,
  User,
  UserCheck,
  X,
} from 'lucide-react';
import { api } from '../api';
import { useWorkspace } from '../context';
import { useToast } from '../components/Toast';
import { Drawer, Modal } from '../components/Modal';
import type {
  DoneCounts,
  DoneItem,
  MessageCenterCounts,
  MessageCenterSummary,
  MessageItem,
  TodoCounts,
  TodoItem,
} from '../types';

const CATEGORY_META: Record<string, { label: string; color: string; bg: string; icon: ReactNode }> = {
  approval: { label: '审批', color: '#0969da', bg: 'rgba(9, 105, 218, 0.12)', icon: <ClipboardCheck size={16} /> },
  cc: { label: '抄送', color: '#8250df', bg: 'rgba(130, 80, 223, 0.12)', icon: <Send size={16} /> },
  task: { label: '任务', color: '#0d9488', bg: 'rgba(13, 148, 136, 0.12)', icon: <CheckCircle2 size={16} /> },
  meeting: { label: '会议', color: '#bc4c00', bg: 'rgba(188, 76, 0, 0.12)', icon: <CalendarClock size={16} /> },
  notice: { label: '公告', color: '#9a6700', bg: 'rgba(154, 103, 0, 0.12)', icon: <Megaphone size={16} /> },
  system: { label: '系统', color: '#59636e', bg: 'rgba(89, 99, 110, 0.12)', icon: <Bell size={16} /> },
  schedule: { label: '日程', color: '#0d9488', bg: 'rgba(13, 148, 136, 0.12)', icon: <CalendarDays size={16} /> },
  attendance: { label: '补卡审批', color: '#bf3989', bg: 'rgba(191, 57, 137, 0.12)', icon: <UserCheck size={16} /> },
  approved: { label: '我审批的', color: '#1a7f37', bg: 'rgba(26, 127, 55, 0.12)', icon: <CheckCircle2 size={16} /> },
  mine: { label: '我发起的', color: '#0969da', bg: 'rgba(9, 105, 218, 0.12)', icon: <FileText size={16} /> },
};

const TONE_BADGE: Record<string, string> = {
  green: 'badge-green',
  red: 'badge-red',
  yellow: 'badge-yellow',
  blue: 'badge-blue',
  gray: 'badge-gray',
};

function dayLabel(time: string): string {
  if (!time) {
    return '更早';
  }
  const day = time.slice(0, 10);
  const now = new Date();
  const pad = (value: number) => String(value).padStart(2, '0');
  const today = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
  const yesterdayDate = new Date(now.getTime() - 86400000);
  const yesterday = `${yesterdayDate.getFullYear()}-${pad(yesterdayDate.getMonth() + 1)}-${pad(yesterdayDate.getDate())}`;
  if (day === today) {
    return '今天';
  }
  if (day === yesterday) {
    return '昨天';
  }
  return day;
}

function categoryMeta(category: string) {
  return CATEGORY_META[category] || CATEGORY_META.system;
}

export function MessageCenter() {
  const location = useLocation();
  const navigate = useNavigate();
  const { refreshMe } = useWorkspace();
  const tab: 'messages' | 'todo' | 'done' = location.pathname.startsWith('/todo')
    ? 'todo'
    : location.pathname.startsWith('/done')
      ? 'done'
      : 'messages';
  const [summary, setSummary] = useState<MessageCenterSummary | null>(null);
  const [refreshKey, setRefreshKey] = useState(0);

  const loadSummary = useCallback(() => {
    api
      .messageCenterSummary()
      .then((response) => {
        if (response.success) {
          setSummary(response);
        }
      })
      .catch(() => undefined);
  }, []);

  useEffect(() => {
    loadSummary();
  }, [loadSummary, location.pathname, refreshKey]);

  const onChanged = useCallback(() => {
    loadSummary();
    refreshMe();
  }, [loadSummary, refreshMe]);

  const goTab = (next: 'messages' | 'todo' | 'done') => {
    navigate(next === 'todo' ? '/todo' : next === 'done' ? '/done' : '/messages');
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">消息中心</h1>
          <div className="page-desc">
            未读消息 {summary?.unreadMessages ?? '—'} 条 · 待办 {summary?.pendingTodo ?? '—'} 项 · 已办 {summary?.done?.all ?? '—'} 条
          </div>
        </div>
        <div className="row">
          <button
            className="btn"
            onClick={() => {
              setRefreshKey((key) => key + 1);
              loadSummary();
            }}
          >
            <RefreshCw size={14} /> 刷新
          </button>
        </div>
      </div>

      <div className="tabs">
        <button className={`tab ${tab === 'messages' ? 'active' : ''}`} onClick={() => goTab('messages')}>
          <Inbox size={14} /> 消息
          {!!summary?.unreadMessages && <span className="badge badge-red">{summary.unreadMessages}</span>}
        </button>
        <button className={`tab ${tab === 'todo' ? 'active' : ''}`} onClick={() => goTab('todo')}>
          <ListTodo size={14} /> 待办
          {!!summary?.pendingTodo && <span className="badge badge-yellow">{summary.pendingTodo}</span>}
        </button>
        <button className={`tab ${tab === 'done' ? 'active' : ''}`} onClick={() => goTab('done')}>
          <History size={14} /> 已办
        </button>
      </div>

      {tab === 'messages' && <MessagesTab onChanged={onChanged} refreshKey={refreshKey} />}
      {tab === 'todo' && <TodoTab onChanged={onChanged} refreshKey={refreshKey} />}
      {tab === 'done' && <DoneTab refreshKey={refreshKey} />}
    </div>
  );
}

/* ------------------------------ 消息 ------------------------------ */

function MessagesTab({ onChanged, refreshKey }: { onChanged: () => void; refreshKey: number }) {
  const { toast } = useToast();
  const navigate = useNavigate();
  const [folder, setFolder] = useState<'inbox' | 'starred' | 'archived' | 'trash'>('inbox');
  const [type, setType] = useState('all');
  const [read, setRead] = useState('all');
  const [keywordInput, setKeywordInput] = useState('');
  const [keyword, setKeyword] = useState('');
  const [items, setItems] = useState<MessageItem[]>([]);
  const [counts, setCounts] = useState<MessageCenterCounts | null>(null);
  const [total, setTotal] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [page, setPage] = useState(1);
  const [loading, setLoading] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);
  const [selected, setSelected] = useState<number[]>([]);
  const [detail, setDetail] = useState<MessageItem | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [markingAll, setMarkingAll] = useState(false);

  const load = useCallback(
    async (nextPage = 1, append = false) => {
      if (append) {
        setLoadingMore(true);
      } else {
        setLoading(true);
      }
      try {
        const response = await api.messageCenterMessages({ folder, type, read, keyword, page: nextPage, size: 20 });
        if (!response.success) {
          toast('加载消息失败', 'error');
          return;
        }
        setItems((prev) => (append ? [...prev, ...response.items] : response.items));
        setCounts(response.counts);
        setTotal(response.total);
        setPage(response.page);
        setHasMore(response.hasMore);
        if (!append) {
          setSelected([]);
        }
      } catch (error: any) {
        toast(error?.message || '加载消息失败', 'error');
      } finally {
        setLoading(false);
        setLoadingMore(false);
      }
    },
    [folder, type, read, keyword, toast],
  );

  useEffect(() => {
    load(1, false);
  }, [load, refreshKey]);

  const refresh = async () => {
    await load(1, false);
    onChanged();
  };

  const openDetail = async (item: MessageItem) => {
    setDetail(item);
    setDetailLoading(true);
    try {
      const response = await api.messageCenterMessage(item.id);
      if (response.success && response.message) {
        setDetail(response.message);
        if (!item.read) {
          setItems((prev) => prev.map((entry) => (entry.id === item.id ? { ...entry, read: true } : entry)));
          onChanged();
        }
      }
    } catch {
      // keep list item as fallback
    } finally {
      setDetailLoading(false);
    }
  };

  const toggleSelect = (id: number) => {
    setSelected((prev) => (prev.includes(id) ? prev.filter((value) => value !== id) : [...prev, id]));
  };

  const allSelected = items.length > 0 && items.every((item) => selected.includes(item.id));
  const toggleSelectAll = () => {
    setSelected(allSelected ? [] : items.map((item) => item.id));
  };

  const batch = async (action: string, label: string) => {
    if (selected.length === 0 || busy) {
      return;
    }
    setBusy(true);
    try {
      const response = await api.messageCenterBatch(selected, action);
      if (!response.success) {
        toast(response.message || '操作失败', 'error');
        return;
      }
      toast(response.message || label, 'success');
      await refresh();
    } catch (error: any) {
      toast(error?.message || '操作失败', 'error');
    } finally {
      setBusy(false);
    }
  };

  const batchOne = async (id: number, action: string) => {
    try {
      const response = await api.messageCenterBatch([id], action);
      if (!response.success) {
        toast(response.message || '操作失败', 'error');
        return;
      }
      await refresh();
    } catch (error: any) {
      toast(error?.message || '操作失败', 'error');
    }
  };

  const flag = async (item: MessageItem, action: 'star' | 'unstar' | 'archive' | 'unarchive' | 'delete' | 'restore') => {
    try {
      const response = await api.messageCenterFlag(item.id, action);
      if (!response.success) {
        toast(response.message || '操作失败', 'error');
        return;
      }
      if (detail && detail.id === item.id) {
        if (action === 'star') setDetail({ ...detail, starred: true });
        if (action === 'unstar') setDetail({ ...detail, starred: false });
        if (action === 'archive') setDetail({ ...detail, archived: true });
        if (action === 'unarchive') setDetail({ ...detail, archived: false });
        if (action === 'delete') setDetail({ ...detail, deleted: true });
        if (action === 'restore') setDetail({ ...detail, deleted: false });
      }
      await refresh();
    } catch (error: any) {
      toast(error?.message || '操作失败', 'error');
    }
  };

  const markAllRead = async () => {
    if (markingAll) {
      return;
    }
    setMarkingAll(true);
    try {
      const response = await api.messageCenterReadAll(type === 'all' ? undefined : type);
      if (!response.success) {
        toast(response.message || '操作失败', 'error');
        return;
      }
      toast(response.message || '已全部标记为已读', 'success');
      await refresh();
    } catch (error: any) {
      toast(error?.message || '操作失败', 'error');
    } finally {
      setMarkingAll(false);
    }
  };

  const groups = useMemo(() => {
    const map = new Map<string, MessageItem[]>();
    items.forEach((item) => {
      const key = dayLabel(item.time);
      if (!map.has(key)) {
        map.set(key, []);
      }
      map.get(key)!.push(item);
    });
    return Array.from(map.entries());
  }, [items]);

  const folders: { key: 'inbox' | 'starred' | 'archived' | 'trash'; label: string; count: number; icon: ReactNode }[] = [
    { key: 'inbox', label: '收件箱', count: counts?.all ?? 0, icon: <Inbox size={13} /> },
    { key: 'starred', label: '星标', count: counts?.starred ?? 0, icon: <Star size={13} /> },
    { key: 'archived', label: '归档', count: counts?.archived ?? 0, icon: <Archive size={13} /> },
    { key: 'trash', label: '废件箱', count: counts?.trash ?? 0, icon: <Trash2 size={13} /> },
  ];

  const types: { key: string; label: string; count: number }[] = [
    { key: 'all', label: '全部', count: counts?.all ?? 0 },
    { key: 'approval', label: '审批', count: counts?.approval ?? 0 },
    { key: 'cc', label: '抄送', count: counts?.cc ?? 0 },
    { key: 'task', label: '任务', count: counts?.task ?? 0 },
    { key: 'meeting', label: '会议', count: counts?.meeting ?? 0 },
    { key: 'attendance', label: '补卡', count: counts?.attendance ?? 0 },
    { key: 'notice', label: '公告', count: counts?.notice ?? 0 },
    { key: 'system', label: '系统', count: counts?.system ?? 0 },
  ];

  return (
    <div className="stack">
      <div className="mc-folder-row">
        {folders.map((item) => (
          <button
            key={item.key}
            className={`mc-folder ${folder === item.key ? 'active' : ''}`}
            onClick={() => {
              setFolder(item.key);
              setSelected([]);
            }}
          >
            {item.icon}
            {item.label}
            <span className="mc-folder-count">{item.count}</span>
          </button>
        ))}
        <div style={{ flex: 1 }} />
        <button className="btn btn-sm" onClick={markAllRead} disabled={markingAll || (counts?.unread ?? 0) === 0}>
          <CheckCheck size={13} /> {markingAll ? '处理中...' : '全部已读'}
        </button>
      </div>

      <div className="mc-chips">
        {types.map((item) => (
          <button
            key={item.key}
            className={`mc-chip ${type === item.key ? 'active' : ''}`}
            onClick={() => {
              setType(item.key);
              setSelected([]);
            }}
          >
            {item.label}
            <span className="mc-chip-count">{item.count}</span>
          </button>
        ))}
      </div>

      <div className="toolbar" style={{ marginBottom: 0 }}>
        <div className="row" style={{ flex: 1, minWidth: 200 }}>
          <Search size={15} className="muted" />
          <input
            className="input"
            placeholder="搜索消息标题或内容..."
            value={keywordInput}
            onChange={(event) => setKeywordInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter') {
                setKeyword(keywordInput.trim());
              }
            }}
          />
        </div>
        <select className="select" style={{ width: 120 }} value={read} onChange={(event) => setRead(event.target.value)}>
          <option value="all">全部状态</option>
          <option value="unread">未读</option>
          <option value="read">已读</option>
        </select>
        <button className="btn" onClick={() => setKeyword(keywordInput.trim())}>
          搜索
        </button>
        {keyword && (
          <button
            className="btn btn-ghost"
            onClick={() => {
              setKeywordInput('');
              setKeyword('');
            }}
          >
            清除
          </button>
        )}
      </div>

      <div className="card">
        {selected.length > 0 && (
          <div className="batch-bar">
            <button className="btn btn-sm" onClick={toggleSelectAll}>
              {allSelected ? <CheckSquare size={13} /> : <Square size={13} />}
              {allSelected ? '取消全选' : '全选本页'}
            </button>
            <span className="muted" style={{ fontSize: 12 }}>
              已选 {selected.length} 条
            </span>
            <div style={{ flex: 1 }} />
            <button className="btn btn-sm" disabled={busy} onClick={() => batch('read', '已标为已读')}>
              <MailOpen size={13} /> 标为已读
            </button>
            <button className="btn btn-sm" disabled={busy} onClick={() => batch('unread', '已标为未读')}>
              <Mail size={13} /> 标为未读
            </button>
            <button className="btn btn-sm" disabled={busy} onClick={() => batch('star', '已星标')}>
              <Star size={13} /> 星标
            </button>
            {folder === 'trash' ? (
              <button className="btn btn-sm" disabled={busy} onClick={() => batch('restore', '已恢复')}>
                <RotateCcw size={13} /> 恢复
              </button>
            ) : (
              <>
                <button className="btn btn-sm" disabled={busy} onClick={() => batch('archive', '已归档')}>
                  <Archive size={13} /> 归档
                </button>
                <button className="btn btn-sm" disabled={busy} onClick={() => batch('delete', '已删除')}>
                  <Trash2 size={13} /> 删除
                </button>
              </>
            )}
            <button className="btn btn-sm btn-ghost" onClick={() => setSelected([])}>
              取消选择
            </button>
          </div>
        )}

        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 64 }} />
            <div className="skeleton" style={{ height: 64 }} />
            <div className="skeleton" style={{ height: 64 }} />
          </div>
        ) : items.length === 0 ? (
          <div className="empty">
            <div className="empty-icon">
              <Inbox size={20} />
            </div>
            <div className="empty-title">{folder === 'trash' ? '废件箱是空的' : folder === 'starred' ? '还没有星标消息' : folder === 'archived' ? '还没有归档消息' : '没有符合条件的消息'}</div>
            <div className="empty-desc">{folder === 'inbox' ? '新的审批、任务、会议与公告消息会出现在这里' : '换个筛选条件试试'}</div>
          </div>
        ) : (
          <>
            <div className="mc-select-row">
              <button className="btn btn-sm btn-ghost" onClick={toggleSelectAll}>
                {allSelected ? <CheckSquare size={13} /> : <Square size={13} />}
                {allSelected ? '取消全选' : '全选'}
              </button>
              <span className="muted" style={{ fontSize: 12 }}>
                共 {total} 条 · 已显示 {items.length} 条
              </span>
            </div>
            {groups.map(([day, list]) => (
              <div key={day}>
                <div className="mc-day">{day}</div>
                {list.map((item) => {
                  const meta = categoryMeta(item.type);
                  return (
                    <div className={`list-item mc-msg ${item.read ? '' : 'is-unread'}`} key={item.id} onClick={() => openDetail(item)}>
                      <button
                        type="button"
                        className={`select-check ${selected.includes(item.id) ? 'checked' : ''}`}
                        onClick={(event) => {
                          event.stopPropagation();
                          toggleSelect(item.id);
                        }}
                        aria-label="选择消息"
                      >
                        {selected.includes(item.id) ? <CheckSquare size={16} /> : <Square size={16} />}
                      </button>
                      <span className="mc-cat-icon" style={{ color: meta.color, background: meta.bg }}>
                        {meta.icon}
                      </span>
                      <div className="list-main">
                        <div className="list-title">
                          {!item.read && <span className="unread-dot" />}
                          <span className="mc-msg-title">{item.title}</span>
                          {item.top && <span className="badge badge-red">置顶</span>}
                          <span className="badge badge-gray">{item.typeLabel}</span>
                          {item.starred && <Star size={12} className="mc-star-on" />}
                        </div>
                        <div className="list-desc mc-msg-content">{item.content}</div>
                        <div className="list-meta">
                          {item.sender && (
                            <span className="row">
                              <User size={12} /> {item.sender}
                            </span>
                          )}
                          <span className="row">
                            <Clock size={12} /> {item.time}
                          </span>
                        </div>
                      </div>
                      <div className="list-actions mc-msg-actions">
                        {item.read ? (
                          <button
                            className="btn btn-sm btn-ghost"
                            title="标为未读"
                            onClick={(event) => {
                              event.stopPropagation();
                              batchOne(item.id, 'unread');
                            }}
                          >
                            <Mail size={13} />
                          </button>
                        ) : (
                          <button
                            className="btn btn-sm btn-ghost"
                            title="标为已读"
                            onClick={(event) => {
                              event.stopPropagation();
                              batchOne(item.id, 'read');
                            }}
                          >
                            <MailOpen size={13} />
                          </button>
                        )}
                        <button
                          className="btn btn-sm btn-ghost"
                          title={item.starred ? '取消星标' : '星标'}
                          onClick={(event) => {
                            event.stopPropagation();
                            flag(item, item.starred ? 'unstar' : 'star');
                          }}
                        >
                          {item.starred ? <Star size={13} className="mc-star-on" /> : <Star size={13} />}
                        </button>
                        {folder === 'trash' ? (
                          <button
                            className="btn btn-sm btn-ghost"
                            title="恢复"
                            onClick={(event) => {
                              event.stopPropagation();
                              flag(item, 'restore');
                            }}
                          >
                            <RotateCcw size={13} />
                          </button>
                        ) : (
                          <>
                            <button
                              className="btn btn-sm btn-ghost"
                              title={item.archived ? '取消归档' : '归档'}
                              onClick={(event) => {
                                event.stopPropagation();
                                flag(item, item.archived ? 'unarchive' : 'archive');
                              }}
                            >
                              <Archive size={13} />
                            </button>
                            <button
                              className="btn btn-sm btn-ghost"
                              title="删除"
                              onClick={(event) => {
                                event.stopPropagation();
                                flag(item, 'delete');
                              }}
                            >
                              <Trash2 size={13} />
                            </button>
                          </>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
            ))}
            {hasMore && (
              <div className="mc-more">
                <button className="btn" onClick={() => load(page + 1, true)} disabled={loadingMore}>
                  {loadingMore ? <Loader2 size={14} className="spin" /> : <ChevronRight size={14} />}
                  {loadingMore ? '加载中...' : '加载更多'}
                </button>
              </div>
            )}
          </>
        )}
      </div>

      {detail && (
        <Drawer title="消息详情" onClose={() => setDetail(null)}>
          <div className="stack">
            <div className="card" style={{ marginBottom: 0 }}>
              <div className="card-body">
                <div className="row-between">
                  <div className="list-title" style={{ fontSize: 16 }}>
                    {detail.title}
                  </div>
                  <span className="badge badge-gray">{detail.typeLabel}</span>
                </div>
                <div className="list-meta" style={{ marginTop: 8 }}>
                  {detail.sender && (
                    <span className="row">
                      <User size={12} /> {detail.sender}
                    </span>
                  )}
                  <span className="row">
                    <Clock size={12} /> {detail.time}
                  </span>
                  {detail.top && <span className="badge badge-red">置顶</span>}
                  {detail.starred && <span className="badge badge-yellow">已星标</span>}
                  {detail.archived && <span className="badge badge-gray">已归档</span>}
                  {detail.deleted && <span className="badge badge-red">废件箱</span>}
                </div>
                {detailLoading ? (
                  <div className="stack" style={{ marginTop: 12 }}>
                    <div className="skeleton" style={{ height: 16, width: '90%' }} />
                    <div className="skeleton" style={{ height: 16, width: '70%' }} />
                  </div>
                ) : (
                  <div className="mc-detail-content">{detail.content || '（无正文）'}</div>
                )}
              </div>
            </div>
            <div className="row" style={{ flexWrap: 'wrap' }}>
              <button className="btn btn-sm" onClick={() => flag(detail, detail.starred ? 'unstar' : 'star')}>
                {detail.starred ? <StarOff size={13} /> : <Star size={13} />}
                {detail.starred ? '取消星标' : '星标'}
              </button>
              <button
                className="btn btn-sm"
                onClick={() => {
                  flag(detail, detail.archived ? 'unarchive' : 'archive');
                  setDetail(null);
                }}
              >
                <Archive size={13} /> {detail.archived ? '取消归档' : '归档'}
              </button>
              {detail.deleted ? (
                <button
                  className="btn btn-sm"
                  onClick={() => {
                    flag(detail, 'restore');
                    setDetail(null);
                  }}
                >
                  <RotateCcw size={13} /> 恢复
                </button>
              ) : (
                <button
                  className="btn btn-sm"
                  onClick={() => {
                    flag(detail, 'delete');
                    setDetail(null);
                  }}
                >
                  <Trash2 size={13} /> 删除
                </button>
              )}
              {detail.route && detail.route !== '/messages' && (
                <button
                  className="btn btn-sm btn-primary"
                  onClick={() => {
                    setDetail(null);
                    navigate(detail.route);
                  }}
                >
                  <ArrowRight size={13} /> 前往处理
                </button>
              )}
            </div>
          </div>
        </Drawer>
      )}
    </div>
  );
}

/* ------------------------------ 待办 ------------------------------ */

function TodoTab({ onChanged, refreshKey }: { onChanged: () => void; refreshKey: number }) {
  const { toast } = useToast();
  const navigate = useNavigate();
  const [type, setType] = useState('all');
  const [keywordInput, setKeywordInput] = useState('');
  const [keyword, setKeyword] = useState('');
  const [overdueOnly, setOverdueOnly] = useState(false);
  const [sort, setSort] = useState<'due' | 'time'>('due');
  const [items, setItems] = useState<TodoItem[]>([]);
  const [counts, setCounts] = useState<TodoCounts | null>(null);
  const [total, setTotal] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [page, setPage] = useState(1);
  const [loading, setLoading] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);
  const [selectedApprovals, setSelectedApprovals] = useState<number[]>([]);
  const [decision, setDecision] = useState<{ processIds: number[]; decision: '批准' | '驳回'; title: string } | null>(null);
  const [advice, setAdvice] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [busyTask, setBusyTask] = useState<number | null>(null);
  const [busyFix, setBusyFix] = useState<number | null>(null);

  const load = useCallback(
    async (nextPage = 1, append = false) => {
      if (append) {
        setLoadingMore(true);
      } else {
        setLoading(true);
      }
      try {
        const response = await api.messageCenterTodo({ type, keyword, overdue: overdueOnly, sort, page: nextPage, size: 20 });
        if (!response.success) {
          toast('加载待办失败', 'error');
          return;
        }
        setItems((prev) => (append ? [...prev, ...response.items] : response.items));
        setCounts(response.counts);
        setTotal(response.total);
        setPage(response.page);
        setHasMore(response.hasMore);
        if (!append) {
          setSelectedApprovals([]);
        }
      } catch (error: any) {
        toast(error?.message || '加载待办失败', 'error');
      } finally {
        setLoading(false);
        setLoadingMore(false);
      }
    },
    [type, keyword, overdueOnly, sort, toast],
  );

  useEffect(() => {
    load(1, false);
  }, [load, refreshKey]);

  const refresh = async () => {
    await load(1, false);
    onChanged();
  };

  const openDecision = (item: TodoItem, next: '批准' | '驳回') => {
    if (!item.processId) {
      return;
    }
    setDecision({ processIds: [item.processId], decision: next, title: item.title });
    setAdvice(next === '批准' ? '同意。' : '请补充相关材料后再提交。');
  };

  const openBatchDecision = (next: '批准' | '驳回') => {
    if (selectedApprovals.length === 0) {
      return;
    }
    setDecision({ processIds: selectedApprovals, decision: next, title: `已选 ${selectedApprovals.length} 条待审批申请` });
    setAdvice(next === '批准' ? '同意。' : '请补充相关材料后再提交。');
  };

  const submitDecision = async () => {
    if (!decision || submitting) {
      return;
    }
    setSubmitting(true);
    try {
      const text = advice.trim() || decision.decision;
      const response =
        decision.processIds.length === 1
          ? await api.decide(decision.processIds[0], decision.decision, text)
          : await api.batchDecide(decision.processIds, decision.decision, text);
      if (!response.success) {
        toast((response as any).error || (response as any).message || '审批失败', 'error');
        return;
      }
      toast((response as any).summary || (response as any).message || '审批完成', 'success');
      setDecision(null);
      setSelectedApprovals([]);
      await refresh();
    } catch (error: any) {
      toast(error?.message || '审批失败', 'error');
    } finally {
      setSubmitting(false);
    }
  };

  const completeTask = async (item: TodoItem) => {
    if (!item.taskId || busyTask) {
      return;
    }
    if (!window.confirm(`确定将任务「${item.title}」标记为已完成吗？`)) {
      return;
    }
    setBusyTask(item.taskId);
    try {
      const response = await api.completeTask(item.taskId);
      if (!response.success) {
        toast(response.message || '操作失败', 'error');
        return;
      }
      toast(response.message || '任务已完成', 'success');
      await refresh();
    } catch (error: any) {
      toast(error?.message || '操作失败', 'error');
    } finally {
      setBusyTask(null);
    }
  };

  const decideFix = async (item: TodoItem, pass: boolean) => {
    if (!item.fixId || busyFix) {
      return;
    }
    const label = pass ? '通过' : '驳回';
    if (!window.confirm(`确定${label}「${item.applicant || '员工'}」的补卡申请吗？`)) {
      return;
    }
    setBusyFix(item.fixId);
    try {
      const response = await api.approveAttendanceFix(item.fixId, pass, pass ? '同意。' : '请补充说明后重新提交。');
      if (!response.success) {
        toast((response as any).message || (response as any).error || '操作失败', 'error');
        return;
      }
      toast((response as any).message || `已${label}补卡申请`, 'success');
      await refresh();
    } catch (error: any) {
      toast(error?.message || '操作失败', 'error');
    } finally {
      setBusyFix(null);
    }
  };

  const acceptTask = async (item: TodoItem) => {
    if (!item.taskId || busyTask) {
      return;
    }
    setBusyTask(item.taskId);
    try {
      const response = await api.acceptTask(item.taskId);
      if (!response.success) {
        toast(response.message || '操作失败', 'error');
        return;
      }
      toast(response.message || '已接收任务', 'success');
      await refresh();
    } catch (error: any) {
      toast(error?.message || '操作失败', 'error');
    } finally {
      setBusyTask(null);
    }
  };

  const toggleApproval = (processId: number) => {
    setSelectedApprovals((prev) => (prev.includes(processId) ? prev.filter((id) => id !== processId) : [...prev, processId]));
  };

  const types: { key: string; label: string; count: number }[] = [
    { key: 'all', label: '全部', count: counts?.all ?? 0 },
    { key: 'approval', label: '审批', count: counts?.approval ?? 0 },
    { key: 'task', label: '任务', count: counts?.task ?? 0 },
    { key: 'schedule', label: '日程', count: counts?.schedule ?? 0 },
    { key: 'meeting', label: '会议', count: counts?.meeting ?? 0 },
    { key: 'attendance', label: '补卡审批', count: counts?.attendance ?? 0 },
  ];

  return (
    <div className="stack">
      <div className="mc-stat-grid">
        <button className={`mc-stat ${type === 'approval' ? 'active' : ''}`} onClick={() => setType(type === 'approval' ? 'all' : 'approval')}>
          <span className="mc-stat-icon" style={{ color: '#0969da', background: 'rgba(9, 105, 218, 0.12)' }}>
            <ClipboardCheck size={16} />
          </span>
          <div>
            <div className="mc-stat-label">待我审批</div>
            <div className="mc-stat-value">{counts?.approval ?? '—'}</div>
          </div>
        </button>
        <button className={`mc-stat ${type === 'task' ? 'active' : ''}`} onClick={() => setType(type === 'task' ? 'all' : 'task')}>
          <span className="mc-stat-icon" style={{ color: '#0d9488', background: 'rgba(13, 148, 136, 0.12)' }}>
            <CheckCircle2 size={16} />
          </span>
          <div>
            <div className="mc-stat-label">待办任务</div>
            <div className="mc-stat-value">{counts?.task ?? '—'}</div>
          </div>
        </button>
        <button className={`mc-stat ${type === 'schedule' ? 'active' : ''}`} onClick={() => setType(type === 'schedule' ? 'all' : 'schedule')}>
          <span className="mc-stat-icon" style={{ color: '#0d9488', background: 'rgba(13, 148, 136, 0.12)' }}>
            <CalendarDays size={16} />
          </span>
          <div>
            <div className="mc-stat-label">今日日程</div>
            <div className="mc-stat-value">{counts?.schedule ?? '—'}</div>
          </div>
        </button>
        <button className={`mc-stat ${type === 'meeting' ? 'active' : ''}`} onClick={() => setType(type === 'meeting' ? 'all' : 'meeting')}>
          <span className="mc-stat-icon" style={{ color: '#bc4c00', background: 'rgba(188, 76, 0, 0.12)' }}>
            <CalendarClock size={16} />
          </span>
          <div>
            <div className="mc-stat-label">即将会议</div>
            <div className="mc-stat-value">{counts?.meeting ?? '—'}</div>
          </div>
        </button>
        <button className={`mc-stat ${type === 'attendance' ? 'active' : ''}`} onClick={() => setType(type === 'attendance' ? 'all' : 'attendance')}>
          <span className="mc-stat-icon" style={{ color: '#bf3989', background: 'rgba(191, 57, 137, 0.12)' }}>
            <UserCheck size={16} />
          </span>
          <div>
            <div className="mc-stat-label">待批补卡</div>
            <div className="mc-stat-value">{counts?.attendance ?? '—'}</div>
          </div>
        </button>
        <button className={`mc-stat ${overdueOnly ? 'active' : ''}`} onClick={() => setOverdueOnly((value) => !value)}>
          <span className="mc-stat-icon" style={{ color: '#cf222e', background: 'rgba(207, 34, 46, 0.12)' }}>
            <AlertTriangle size={16} />
          </span>
          <div>
            <div className="mc-stat-label">逾期 / 紧急</div>
            <div className="mc-stat-value">{counts?.overdue ?? '—'}</div>
          </div>
        </button>
      </div>

      <div className="mc-chips">
        {types.map((item) => (
          <button key={item.key} className={`mc-chip ${type === item.key ? 'active' : ''}`} onClick={() => setType(item.key)}>
            {item.label}
            <span className="mc-chip-count">{item.count}</span>
          </button>
        ))}
        <button className={`mc-chip ${overdueOnly ? 'active' : ''}`} onClick={() => setOverdueOnly((value) => !value)}>
          <AlertTriangle size={12} /> 仅看逾期
        </button>
      </div>

      <div className="toolbar" style={{ marginBottom: 0 }}>
        <div className="row" style={{ flex: 1, minWidth: 200 }}>
          <Search size={15} className="muted" />
          <input
            className="input"
            placeholder="搜索待办标题、申请人或流程节点..."
            value={keywordInput}
            onChange={(event) => setKeywordInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter') {
                setKeyword(keywordInput.trim());
              }
            }}
          />
        </div>
        <select className="select" style={{ width: 140 }} value={sort} onChange={(event) => setSort(event.target.value as 'due' | 'time')}>
          <option value="due">按到期时间</option>
          <option value="time">按接收时间</option>
        </select>
        <button className="btn" onClick={() => setKeyword(keywordInput.trim())}>
          搜索
        </button>
        {keyword && (
          <button
            className="btn btn-ghost"
            onClick={() => {
              setKeywordInput('');
              setKeyword('');
            }}
          >
            清除
          </button>
        )}
      </div>

      <div className="card">
        {selectedApprovals.length > 0 && (
          <div className="batch-bar">
            <span className="muted" style={{ fontSize: 12 }}>
              已选 {selectedApprovals.length} 条待审批
            </span>
            <div style={{ flex: 1 }} />
            <button className="btn btn-sm btn-success" onClick={() => openBatchDecision('批准')}>
              <Check size={13} /> 批量批准
            </button>
            <button className="btn btn-sm" onClick={() => openBatchDecision('驳回')}>
              <X size={13} /> 批量驳回
            </button>
            <button className="btn btn-sm btn-ghost" onClick={() => setSelectedApprovals([])}>
              取消选择
            </button>
          </div>
        )}

        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 64 }} />
            <div className="skeleton" style={{ height: 64 }} />
            <div className="skeleton" style={{ height: 64 }} />
          </div>
        ) : items.length === 0 ? (
          <div className="empty">
            <div className="empty-icon">
              <CheckCircle2 size={20} />
            </div>
            <div className="empty-title">当前没有待办事项</div>
            <div className="empty-desc">待审批、任务、补卡审批、日程与会议会集中显示在这里</div>
          </div>
        ) : (
          <>
            <div className="mc-select-row">
              <span className="muted" style={{ fontSize: 12 }}>
                共 {total} 项待办 · 已显示 {items.length} 项
              </span>
            </div>
            <div className="list">
              {items.map((item) => {
                const meta = categoryMeta(item.category);
                const isApproval = item.category === 'approval';
                const isTask = item.category === 'task';
                const isAttendance = item.category === 'attendance';
                return (
                  <div className={`list-item mc-todo ${item.overdue ? 'is-overdue' : ''}`} key={item.id}>
                    {isApproval && item.processId != null && (
                      <button
                        type="button"
                        className={`select-check ${selectedApprovals.includes(item.processId) ? 'checked' : ''}`}
                        onClick={() => toggleApproval(item.processId!)}
                        aria-label="选择待审批"
                      >
                        {selectedApprovals.includes(item.processId) ? <CheckSquare size={16} /> : <Square size={16} />}
                      </button>
                    )}
                    <span className="mc-cat-icon" style={{ color: meta.color, background: meta.bg }}>
                      {meta.icon}
                    </span>
                    <div className="list-main">
                      <div className="list-title">
                        {item.title}
                        <span className="badge badge-gray">{item.categoryLabel}</span>
                        {item.urgent && <span className="badge badge-red">紧急</span>}
                        {item.overdue && (
                          <span className="badge badge-red">
                            <AlertTriangle size={11} /> 已逾期
                          </span>
                        )}
                        {item.delegatedFrom && <span className="badge badge-purple">代 {item.delegatedFrom} 审批</span>}
                        {item.workflowNode && <span className="badge badge-blue">节点：{item.workflowNode}</span>}
                        {!!item.slaLevel && item.slaLevel > 0 && <span className="badge badge-yellow">SLA {item.slaLevel} 级</span>}
                        {isTask && item.status && <span className="badge badge-blue">{item.status}</span>}
                      </div>
                      <div className="list-meta">
                        <span>{item.subtitle}</span>
                        {item.time && item.category !== 'meeting' && item.category !== 'schedule' && (
                          <span className="row">
                            <Clock size={12} /> {item.time}
                          </span>
                        )}
                        {item.dueTime && item.category !== 'meeting' && item.category !== 'schedule' && (
                          <span className="row">
                            <AlertTriangle size={12} /> 截止 {item.dueTime}
                          </span>
                        )}
                        {(isApproval || isAttendance) && (item.waitedHours ?? 0) > 0 && <span>已等待 {item.waitedHours} 小时</span>}
                      </div>
                      {item.reason && <div className="list-desc">{item.reason}</div>}
                      {item.description && <div className="list-desc">{item.description}</div>}
                    </div>
                    <div className="list-actions">
                      {isApproval && (
                        <>
                          <button className="btn btn-sm btn-success" onClick={() => openDecision(item, '批准')}>
                            <Check size={13} /> 批准
                          </button>
                          <button className="btn btn-sm" onClick={() => openDecision(item, '驳回')}>
                            <X size={13} /> 驳回
                          </button>
                        </>
                      )}
                      {isTask && (
                        <>
                          {item.status === '新任务' && (
                            <button className="btn btn-sm" onClick={() => acceptTask(item)} disabled={busyTask === item.taskId}>
                              <Check size={13} /> 接收
                            </button>
                          )}
                          <button className="btn btn-sm btn-success" onClick={() => completeTask(item)} disabled={busyTask === item.taskId}>
                            {busyTask === item.taskId ? <Loader2 size={13} className="spin" /> : <CheckCircle2 size={13} />} 完成
                          </button>
                        </>
                      )}
                      {isAttendance && (
                        <>
                          <button className="btn btn-sm btn-success" onClick={() => decideFix(item, true)} disabled={busyFix === item.fixId}>
                            {busyFix === item.fixId ? <Loader2 size={13} className="spin" /> : <Check size={13} />} 通过
                          </button>
                          <button className="btn btn-sm" onClick={() => decideFix(item, false)} disabled={busyFix === item.fixId}>
                            <X size={13} /> 驳回
                          </button>
                        </>
                      )}
                      <button className="btn btn-sm btn-ghost" onClick={() => navigate(item.route)}>
                        去处理 <ArrowRight size={13} />
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
            {hasMore && (
              <div className="mc-more">
                <button className="btn" onClick={() => load(page + 1, true)} disabled={loadingMore}>
                  {loadingMore ? <Loader2 size={14} className="spin" /> : <ChevronRight size={14} />}
                  {loadingMore ? '加载中...' : '加载更多'}
                </button>
              </div>
            )}
          </>
        )}
      </div>

      {decision && (
        <Modal
          title={decision.decision === '批准' ? '批准申请' : '驳回申请'}
          onClose={() => setDecision(null)}
          footer={
            <>
              <button className="btn" onClick={() => setDecision(null)} disabled={submitting}>
                取消
              </button>
              <button
                className={`btn ${decision.decision === '批准' ? 'btn-success' : 'btn-danger'}`}
                onClick={submitDecision}
                disabled={submitting}
              >
                {submitting ? '提交中...' : `确认${decision.decision}`}
              </button>
            </>
          }
        >
          <div className="card mb-16">
            <div className="card-body">
              <div className="list-title">{decision.title}</div>
              <div className="list-meta">
                {decision.processIds.length > 1 ? `共 ${decision.processIds.length} 条申请将批量${decision.decision}` : '请填写审批意见后提交'}
              </div>
            </div>
          </div>
          <div className="field">
            <label className="field-label">审批意见</label>
            <textarea className="textarea" rows={3} value={advice} onChange={(event) => setAdvice(event.target.value)} />
          </div>
        </Modal>
      )}
    </div>
  );
}

/* ------------------------------ 已办 ------------------------------ */

function DoneTab({ refreshKey }: { refreshKey: number }) {
  const { toast } = useToast();
  const navigate = useNavigate();
  const [type, setType] = useState('all');
  const [status, setStatus] = useState('');
  const [keywordInput, setKeywordInput] = useState('');
  const [keyword, setKeyword] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [rangeError, setRangeError] = useState('');
  const [items, setItems] = useState<DoneItem[]>([]);
  const [counts, setCounts] = useState<DoneCounts | null>(null);
  const [total, setTotal] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [page, setPage] = useState(1);
  const [loading, setLoading] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);

  const load = useCallback(
    async (nextPage = 1, append = false) => {
      if (from && to && from > to) {
        setRangeError('开始日期不能晚于结束日期');
        setItems([]);
        setTotal(0);
        setHasMore(false);
        setLoading(false);
        setLoadingMore(false);
        return;
      }
      setRangeError('');
      if (append) {
        setLoadingMore(true);
      } else {
        setLoading(true);
      }
      try {
        const response = await api.messageCenterDone({
          type,
          status: status || undefined,
          keyword,
          from: from || undefined,
          to: to || undefined,
          page: nextPage,
          size: 20,
        });
        if (!response.success) {
          toast('加载已办失败', 'error');
          return;
        }
        setItems((prev) => (append ? [...prev, ...response.items] : response.items));
        setCounts(response.counts);
        setTotal(response.total);
        setPage(response.page);
        setHasMore(response.hasMore);
      } catch (error: any) {
        toast(error?.message || '加载已办失败', 'error');
      } finally {
        setLoading(false);
        setLoadingMore(false);
      }
    },
    [type, status, keyword, from, to, toast],
  );

  useEffect(() => {
    load(1, false);
  }, [load, refreshKey]);

  const types: { key: string; label: string; count: number }[] = [
    { key: 'all', label: '全部', count: counts?.all ?? 0 },
    { key: 'approved', label: '我审批的', count: counts?.approved ?? 0 },
    { key: 'mine', label: '我发起的', count: counts?.mine ?? 0 },
    { key: 'task', label: '已完成任务', count: counts?.task ?? 0 },
  ];

  return (
    <div className="stack">
      <div className="mc-stat-grid">
        <button className={`mc-stat ${type === 'approved' ? 'active' : ''}`} onClick={() => setType(type === 'approved' ? 'all' : 'approved')}>
          <span className="mc-stat-icon" style={{ color: '#1a7f37', background: 'rgba(26, 127, 55, 0.12)' }}>
            <CheckCircle2 size={16} />
          </span>
          <div>
            <div className="mc-stat-label">我审批的</div>
            <div className="mc-stat-value">{counts?.approved ?? '—'}</div>
          </div>
        </button>
        <button className={`mc-stat ${type === 'mine' ? 'active' : ''}`} onClick={() => setType(type === 'mine' ? 'all' : 'mine')}>
          <span className="mc-stat-icon" style={{ color: '#0969da', background: 'rgba(9, 105, 218, 0.12)' }}>
            <FileText size={16} />
          </span>
          <div>
            <div className="mc-stat-label">我发起的</div>
            <div className="mc-stat-value">{counts?.mine ?? '—'}</div>
          </div>
        </button>
        <button className={`mc-stat ${type === 'task' ? 'active' : ''}`} onClick={() => setType(type === 'task' ? 'all' : 'task')}>
          <span className="mc-stat-icon" style={{ color: '#0d9488', background: 'rgba(13, 148, 136, 0.12)' }}>
            <CheckSquare size={16} />
          </span>
          <div>
            <div className="mc-stat-label">已完成任务</div>
            <div className="mc-stat-value">{counts?.task ?? '—'}</div>
          </div>
        </button>
        <button className={`mc-stat ${type === 'all' ? 'active' : ''}`} onClick={() => setType('all')}>
          <span className="mc-stat-icon" style={{ color: '#8250df', background: 'rgba(130, 80, 223, 0.12)' }}>
            <History size={16} />
          </span>
          <div>
            <div className="mc-stat-label">已办总数</div>
            <div className="mc-stat-value">{counts?.all ?? '—'}</div>
          </div>
        </button>
      </div>

      <div className="row-between">
        <div className="mc-chips">
          {types.map((item) => (
            <button key={item.key} className={`mc-chip ${type === item.key ? 'active' : ''}`} onClick={() => setType(item.key)}>
              {item.label}
              <span className="mc-chip-count">{item.count}</span>
            </button>
          ))}
        </div>
        <a
          className="btn btn-sm"
          href={`/api/workspace/export/done?type=${encodeURIComponent(type)}${
            status ? `&status=${encodeURIComponent(status)}` : ''
          }${keyword ? `&keyword=${encodeURIComponent(keyword)}` : ''}${from ? `&from=${encodeURIComponent(from)}` : ''}${
            to ? `&to=${encodeURIComponent(to)}` : ''
          }`}
          download
        >
          <Download size={14} /> 导出 CSV
        </a>
      </div>

      <div className="toolbar" style={{ marginBottom: 0 }}>
        <div className="row" style={{ flex: 1, minWidth: 180 }}>
          <Search size={15} className="muted" />
          <input
            className="input"
            placeholder="搜索标题、申请人或审批意见..."
            value={keywordInput}
            onChange={(event) => setKeywordInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter') {
                setKeyword(keywordInput.trim());
              }
            }}
          />
        </div>
        <select className="select" style={{ width: 130 }} value={status} onChange={(event) => setStatus(event.target.value)}>
          <option value="">全部状态</option>
          <option value="已批准">已批准</option>
          <option value="未通过">未通过</option>
          <option value="未处理">未处理</option>
          <option value="处理中">处理中</option>
          <option value="已撤回">已撤回</option>
          <option value="已转办">已转办</option>
          <option value="已关闭">已关闭</option>
          <option value="已完成">已完成</option>
        </select>
        <input
          className={`input${rangeError ? ' is-invalid' : ''}`}
          type="date"
          style={{ width: 140 }}
          value={from}
          max={to || undefined}
          onChange={(event) => setFrom(event.target.value)}
          title="开始日期"
          aria-label="开始日期"
          aria-invalid={!!rangeError}
        />
        <span className="muted">至</span>
        <input
          className={`input${rangeError ? ' is-invalid' : ''}`}
          type="date"
          style={{ width: 140 }}
          value={to}
          min={from || undefined}
          onChange={(event) => setTo(event.target.value)}
          title="结束日期"
          aria-label="结束日期"
          aria-invalid={!!rangeError}
        />
        <button className="btn" onClick={() => setKeyword(keywordInput.trim())}>
          搜索
        </button>
        {(keyword || from || to || status) && (
          <button
            className="btn btn-ghost"
            onClick={() => {
              setKeywordInput('');
              setKeyword('');
              setFrom('');
              setTo('');
              setStatus('');
            }}
          >
            清除
          </button>
        )}
      </div>
      {rangeError && (
        <div className="field-error" style={{ marginTop: -4 }}>
          {rangeError}
        </div>
      )}

      <div className="card">
        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 64 }} />
            <div className="skeleton" style={{ height: 64 }} />
            <div className="skeleton" style={{ height: 64 }} />
          </div>
        ) : items.length === 0 ? (
          <div className="empty">
            <div className="empty-icon">
              <History size={20} />
            </div>
            <div className="empty-title">没有符合条件的已办记录</div>
            <div className="empty-desc">审批过的申请、发起的流程与已完成任务会归档在这里</div>
          </div>
        ) : (
          <>
            <div className="mc-select-row">
              <span className="muted" style={{ fontSize: 12 }}>
                共 {total} 条已办 · 已显示 {items.length} 条
              </span>
            </div>
            <div className="list">
              {items.map((item) => {
                const meta = categoryMeta(item.category);
                return (
                  <div className="list-item mc-done" key={item.id}>
                    <span className="mc-cat-icon" style={{ color: meta.color, background: meta.bg }}>
                      {meta.icon}
                    </span>
                    <div className="list-main">
                      <div className="list-title">
                        {item.title}
                        <span className={`badge ${TONE_BADGE[item.statusTone] || 'badge-gray'}`}>{item.status}</span>
                        <span className="badge badge-gray">{item.categoryLabel}</span>
                      </div>
                      <div className="list-meta">
                        <span>{item.subtitle}</span>
                        {item.time && (
                          <span className="row">
                            <Clock size={12} /> {item.time}
                          </span>
                        )}
                      </div>
                      {item.advice && <div className="list-desc">审批意见：{item.advice}</div>}
                      {item.reason && <div className="list-desc">{item.reason}</div>}
                    </div>
                    <div className="list-actions">
                      <button className="btn btn-sm" onClick={() => navigate(item.route)}>
                        查看 <ArrowRight size={13} />
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
            {hasMore && (
              <div className="mc-more">
                <button className="btn" onClick={() => load(page + 1, true)} disabled={loadingMore}>
                  {loadingMore ? <Loader2 size={14} className="spin" /> : <ChevronRight size={14} />}
                  {loadingMore ? '加载中...' : '加载更多'}
                </button>
              </div>
            )}
          </>
        )}
      </div>
    </div>
  );
}
