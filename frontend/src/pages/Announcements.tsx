import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Eye,
  Loader2,
  Megaphone,
  Plus,
  RefreshCw,
  Search,
  Trash2,
  User,
} from 'lucide-react';
import { api } from '../api';
import { useWorkspace } from '../context';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import { Field } from '../components/Field';
import type { AnnouncementDetail, AnnouncementItem, AnnouncementTargets } from '../types';

const PRIORITY_BADGE: Record<string, string> = {
  normal: 'badge-gray',
  important: 'badge-yellow',
  urgent: 'badge-red',
};

const PRIORITY_OPTIONS: { value: string; label: string }[] = [
  { value: 'normal', label: '一般' },
  { value: 'important', label: '重要' },
  { value: 'urgent', label: '紧急' },
];

const EMPTY_FORM = {
  title: '',
  content: '',
  priority: 'normal',
  targetType: 'all',
  top: false,
};

export function Announcements() {
  const { toast } = useToast();
  const { refreshMe } = useWorkspace();
  const [items, setItems] = useState<AnnouncementItem[]>([]);
  const [canPublish, setCanPublish] = useState(false);
  const [loading, setLoading] = useState(true);
  const [keywordInput, setKeywordInput] = useState('');
  const [keyword, setKeyword] = useState('');
  const [expanded, setExpanded] = useState<number | null>(null);

  const [publishOpen, setPublishOpen] = useState(false);
  const [targets, setTargets] = useState<AnnouncementTargets | null>(null);
  const [targetsLoading, setTargetsLoading] = useState(false);
  const [form, setForm] = useState({ ...EMPTY_FORM });
  const [targetIds, setTargetIds] = useState<number[]>([]);
  const [errors, setErrors] = useState<{ title?: string; content?: string; targets?: string }>({});
  const [publishing, setPublishing] = useState(false);
  const [userFilter, setUserFilter] = useState('');

  const [detail, setDetail] = useState<AnnouncementDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailTab, setDetailTab] = useState<'unread' | 'read'>('unread');

  const load = useCallback(
    async (kw = '', silent = false) => {
      if (!silent) {
        setLoading(true);
      }
      try {
        const response = await api.announcements(kw || undefined);
        if (!response.success) {
          if (!silent) {
            toast('加载公告失败', 'error');
          }
          return;
        }
        setItems(response.items || []);
        setCanPublish(!!response.canPublish);
      } catch (error: any) {
        if (!silent) {
          toast(error?.message || '加载公告失败', 'error');
        }
      } finally {
        if (!silent) {
          setLoading(false);
        }
      }
    },
    [toast],
  );

  useEffect(() => {
    load(keyword);
  }, [load, keyword]);

  const toggleOpen = async (item: AnnouncementItem) => {
    const next = expanded === item.id ? null : item.id;
    setExpanded(next);
    if (next && !item.read && item.recipient) {
      try {
        await api.readNotice(item.noticeId);
        setItems((prev) => prev.map((entry) => (entry.id === item.id ? { ...entry, read: true } : entry)));
        refreshMe();
        await load(keyword, true);
      } catch {
        // reading failure does not block viewing
      }
    }
  };

  const openPublish = async () => {
    setForm({ ...EMPTY_FORM });
    setTargetIds([]);
    setErrors({});
    setUserFilter('');
    setPublishOpen(true);
    if (!targets) {
      setTargetsLoading(true);
      try {
        const response = await api.announcementTargets();
        if (!response.success) {
          toast(response.message || '加载推送范围失败', 'error');
          setPublishOpen(false);
          return;
        }
        setTargets(response);
      } catch (error: any) {
        toast(error?.message || '加载推送范围失败', 'error');
      } finally {
        setTargetsLoading(false);
      }
    }
  };

  const toggleTargetId = (id: number) => {
    setTargetIds((prev) => (prev.includes(id) ? prev.filter((entry) => entry !== id) : [...prev, id]));
    if (errors.targets) {
      setErrors((prev) => ({ ...prev, targets: undefined }));
    }
  };

  const submitPublish = async () => {
    if (publishing) return;
    const nextErrors: { title?: string; content?: string; targets?: string } = {};
    const title = form.title.trim();
    const content = form.content.trim();
    if (!title) {
      nextErrors.title = '请填写公告标题';
    } else if (title.length > 100) {
      nextErrors.title = '公告标题不能超过 100 个字';
    }
    if (!content) {
      nextErrors.content = '请填写公告正文';
    } else if (content.length > 2000) {
      nextErrors.content = '公告正文不能超过 2000 个字';
    }
    if (form.targetType !== 'all' && targetIds.length === 0) {
      nextErrors.targets = form.targetType === 'dept' ? '请选择要推送的部门' : '请选择要推送的成员';
    }
    setErrors(nextErrors);
    if (nextErrors.title || nextErrors.content || nextErrors.targets) {
      return;
    }
    setPublishing(true);
    try {
      const response = await api.publishAnnouncement({
        title,
        content,
        priority: form.priority,
        targetType: form.targetType,
        targetIds: form.targetType === 'all' ? [] : targetIds,
        top: form.top,
      });
      if (!response.success) {
        toast(response.message || '发布失败', 'error');
        return;
      }
      toast(response.message || '公告已发布', 'success');
      setPublishOpen(false);
      await load(keyword);
    } catch (error: any) {
      toast(error?.message || '发布失败', 'error');
    } finally {
      setPublishing(false);
    }
  };

  const openDetail = async (item: AnnouncementItem) => {
    setDetailLoading(true);
    setDetailTab('unread');
    try {
      const response = await api.announcementDetail(item.id);
      if (!response.success) {
        toast(response.message || '加载已读统计失败', 'error');
        return;
      }
      setDetail(response);
    } catch (error: any) {
      toast(error?.message || '加载已读统计失败', 'error');
    } finally {
      setDetailLoading(false);
    }
  };

  const removeAnnouncement = async (item: AnnouncementItem) => {
    if (!window.confirm(`确定删除公告「${item.title}」吗？删除后所有成员的公告与消息中心都将不再显示。`)) return;
    try {
      const response = await api.deleteAnnouncement(item.id);
      if (!response.success) {
        toast(response.message || '删除失败', 'error');
        return;
      }
      toast('公告已删除', 'success');
      setItems((prev) => prev.filter((entry) => entry.id !== item.id));
      if (detail?.announcement?.id === item.id) {
        setDetail(null);
      }
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const filteredUsers = useMemo(() => {
    const list = targets?.users || [];
    const q = userFilter.trim().toLowerCase();
    if (!q) return list;
    return list.filter(
      (user) => user.name.toLowerCase().includes(q) || user.dept.toLowerCase().includes(q) || user.position.toLowerCase().includes(q),
    );
  }, [targets, userFilter]);

  const detailPeople = detail ? (detailTab === 'unread' ? detail.unreaders : detail.readers) : [];

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">通知公告</h1>
          <div className="page-desc">
            共 {items.length} 条公告{canPublish ? ' · 可发布公告并查看已读统计' : ''}
          </div>
        </div>
        <div className="row">
          <button className="btn" onClick={() => load(keyword)} disabled={loading}>
            <RefreshCw size={14} className={loading ? 'spin' : ''} /> 刷新
          </button>
          {canPublish && (
            <button className="btn btn-primary" onClick={openPublish}>
              <Plus size={14} /> 发布公告
            </button>
          )}
        </div>
      </div>

      <div className="toolbar">
        <div className="row" style={{ flex: 1 }}>
          <Search size={15} className="muted" />
          <input
            className="input"
            placeholder="搜索公告标题或正文..."
            value={keywordInput}
            onChange={(event) => setKeywordInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter') {
                setKeyword(keywordInput.trim());
              }
            }}
          />
        </div>
        <button className="btn" onClick={() => setKeyword(keywordInput.trim())}>
          搜索
        </button>
      </div>

      {loading ? (
        <div className="card">
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 72 }} />
            <div className="skeleton" style={{ height: 72 }} />
          </div>
        </div>
      ) : items.length === 0 ? (
        <div className="card">
          <div className="empty">
            <div className="empty-icon">
              <Megaphone size={20} />
            </div>
            <div className="empty-title">{keyword ? '没有匹配的公告' : '暂无公告'}</div>
            <div className="empty-desc">
              {canPublish ? '点击右上角「发布公告」，向全员、部门或指定成员推送通知，发布后在线成员会实时收到提醒' : '管理员发布公告后会显示在这里，并同步到消息中心'}
            </div>
          </div>
        </div>
      ) : (
        <div className="stack">
          {items.map((item) => {
            const open = expanded === item.id;
            return (
              <div className="card ann-card" key={item.id}>
                <div className="card-body stack" style={{ gap: 10 }}>
                  <div className="row-between" style={{ alignItems: 'flex-start', gap: 12 }}>
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div className="row" style={{ gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
                        {item.top && <span className="badge badge-red">置顶</span>}
                        <span className={`badge ${PRIORITY_BADGE[item.priority] || 'badge-gray'}`}>{item.priorityLabel}</span>
                        <button type="button" className="ann-title" onClick={() => toggleOpen(item)}>
                          {item.title}
                        </button>
                        {item.recipient && !item.read && <span className="badge badge-yellow">未读</span>}
                      </div>
                      <div className="list-meta" style={{ marginTop: 6 }}>
                        <User size={12} style={{ verticalAlign: -2, marginRight: 4 }} />
                        {item.publisher || '管理员'} · {item.noticeTime} · {item.targetDesc}
                      </div>
                    </div>
                    <div className="row" style={{ gap: 6 }}>
                      {item.canManage && (
                        <button className="btn btn-sm" onClick={() => openDetail(item)} disabled={detailLoading}>
                          <Eye size={13} /> 已读统计
                        </button>
                      )}
                      {item.canManage && (
                        <button className="btn btn-sm" onClick={() => removeAnnouncement(item)}>
                          <Trash2 size={13} /> 删除
                        </button>
                      )}
                    </div>
                  </div>

                  <div className={open ? 'ann-content' : 'ann-preview'}>{item.content}</div>

                  <div className="row-between" style={{ gap: 12, flexWrap: 'wrap' }}>
                    <button className="btn btn-sm btn-ghost" onClick={() => toggleOpen(item)}>
                      {open ? (
                        <>
                          <ChevronUp size={13} /> 收起
                        </>
                      ) : (
                        <>
                          <ChevronDown size={13} /> 展开全文
                        </>
                      )}
                    </button>
                    {item.canManage && item.targetCount != null && (
                      <div className="row" style={{ gap: 8 }}>
                        <span className="muted" style={{ fontSize: 12 }}>
                          已读 {item.readCount ?? 0} / {item.targetCount}（{item.readRate ?? 0}%）
                        </span>
                        <div className="ann-progress">
                          <div style={{ width: `${item.readRate ?? 0}%` }} />
                        </div>
                      </div>
                    )}
                  </div>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {publishOpen && (
        <Modal
          title="发布公告"
          onClose={() => setPublishOpen(false)}
          footer={
            <>
              <button className="btn" onClick={() => setPublishOpen(false)} disabled={publishing}>
                取消
              </button>
              <button className="btn btn-primary" onClick={submitPublish} disabled={publishing || targetsLoading}>
                {publishing ? <Loader2 size={14} className="spin" /> : <Megaphone size={14} />} 发布公告
              </button>
            </>
          }
        >
          <div className="stack">
            <Field label="公告标题" required error={errors.title}>
              <input
                className={`input${errors.title ? ' is-invalid' : ''}`}
                placeholder="例如：关于元旦放假安排的通知"
                value={form.title}
                maxLength={100}
                autoFocus
                aria-invalid={!!errors.title}
                onChange={(event) => {
                  setForm((prev) => ({ ...prev, title: event.target.value }));
                  if (errors.title) setErrors((prev) => ({ ...prev, title: undefined }));
                }}
              />
            </Field>
            <Field label="公告正文" required error={errors.content}>
              <textarea
                className={`textarea${errors.content ? ' is-invalid' : ''}`}
                placeholder="填写公告正文，支持多行文本，发布后将推送给目标成员并在消息中心与实时通知中展示"
                style={{ minHeight: 140 }}
                value={form.content}
                maxLength={2000}
                aria-invalid={!!errors.content}
                onChange={(event) => {
                  setForm((prev) => ({ ...prev, content: event.target.value }));
                  if (errors.content) setErrors((prev) => ({ ...prev, content: undefined }));
                }}
              />
              <div className="muted" style={{ fontSize: 12, textAlign: 'right' }}>
                {form.content.length} / 2000
              </div>
            </Field>
            <div className="field-row">
              <Field label="重要程度">
                <select
                  className="select"
                  value={form.priority}
                  onChange={(event) => setForm((prev) => ({ ...prev, priority: event.target.value }))}
                >
                  {PRIORITY_OPTIONS.map((option) => (
                    <option key={option.value} value={option.value}>
                      {option.label}
                    </option>
                  ))}
                </select>
              </Field>
              <Field label="置顶">
                <label className="row" style={{ height: 34 }}>
                  <input
                    type="checkbox"
                    checked={form.top}
                    onChange={(event) => setForm((prev) => ({ ...prev, top: event.target.checked }))}
                  />
                  <span className="secondary">在公告列表顶部显示</span>
                </label>
              </Field>
            </div>
            <Field label="推送范围" required error={errors.targets}>
              <div className="stack" style={{ gap: 10 }}>
                <div className="row" style={{ gap: 16 }}>
                  {[
                    ['all', '全员'],
                    ['dept', '按部门'],
                    ['users', '指定成员'],
                  ].map(([value, label]) => (
                    <label key={value} className="row" style={{ gap: 5, fontSize: 13, cursor: 'pointer' }}>
                      <input
                        type="radio"
                        name="announcement-target"
                        checked={form.targetType === value}
                        onChange={() => {
                          setForm((prev) => ({ ...prev, targetType: value }));
                          setTargetIds([]);
                          if (errors.targets) setErrors((prev) => ({ ...prev, targets: undefined }));
                        }}
                      />
                      {label}
                    </label>
                  ))}
                </div>
                {targetsLoading && (
                  <div className="muted" style={{ fontSize: 12 }}>
                    正在加载部门与成员...
                  </div>
                )}
                {form.targetType === 'dept' && targets && (
                  <div className="ann-picker">
                    {targets.depts.map((dept) => (
                      <label key={dept.id} className="ann-pick-item">
                        <input
                          type="checkbox"
                          checked={targetIds.includes(dept.id)}
                          onChange={() => toggleTargetId(dept.id)}
                        />
                        <span>{dept.name}</span>
                        <span className="muted">{dept.userCount} 人</span>
                      </label>
                    ))}
                  </div>
                )}
                {form.targetType === 'users' && targets && (
                  <div className="stack" style={{ gap: 8 }}>
                    <div className="row" style={{ gap: 6 }}>
                      <Search size={14} className="muted" />
                      <input
                        className="input"
                        placeholder="搜索姓名、部门或职位..."
                        value={userFilter}
                        onChange={(event) => setUserFilter(event.target.value)}
                      />
                    </div>
                    <div className="ann-picker">
                      {filteredUsers.map((user) => (
                        <label key={user.id} className="ann-pick-item">
                          <input
                            type="checkbox"
                            checked={targetIds.includes(user.id)}
                            onChange={() => toggleTargetId(user.id)}
                          />
                          <span>{user.name}</span>
                          <span className="muted">
                            {user.dept}
                            {user.position ? ` · ${user.position}` : ''}
                          </span>
                        </label>
                      ))}
                      {filteredUsers.length === 0 && (
                        <div className="muted" style={{ fontSize: 12 }}>
                          没有匹配的成员
                        </div>
                      )}
                    </div>
                  </div>
                )}
                <div className="muted" style={{ fontSize: 12 }}>
                  {form.targetType === 'all'
                    ? '将推送给全部在职成员'
                    : form.targetType === 'dept'
                      ? `已选 ${targetIds.length} 个部门`
                      : `已选 ${targetIds.length} 位成员`}
                </div>
              </div>
            </Field>
          </div>
        </Modal>
      )}

      {detail && detail.announcement && (
        <Modal
          title="已读统计"
          onClose={() => setDetail(null)}
          footer={
            <button className="btn" onClick={() => setDetail(null)}>
              关闭
            </button>
          }
        >
          <div className="stack">
            <div className="card" style={{ marginBottom: 0 }}>
              <div className="card-body stack" style={{ gap: 8 }}>
                <div className="list-title">{detail.announcement.title}</div>
                <div className="list-meta">
                  {detail.announcement.publisher || '管理员'} · {detail.announcement.noticeTime} · {detail.announcement.targetDesc}
                </div>
                <div className="row" style={{ gap: 10 }}>
                  <div className="ann-progress" style={{ flex: 1 }}>
                    <div style={{ width: `${detail.readRate}%` }} />
                  </div>
                  <span className="muted" style={{ fontSize: 12, whiteSpace: 'nowrap' }}>
                    已读 {detail.readCount} / {detail.targetCount}（{detail.readRate}%）
                  </span>
                </div>
              </div>
            </div>
            <div className="tabs" style={{ marginBottom: 0 }}>
              <button className={`tab ${detailTab === 'unread' ? 'active' : ''}`} onClick={() => setDetailTab('unread')}>
                未读 {detail.unreaders.length}
              </button>
              <button className={`tab ${detailTab === 'read' ? 'active' : ''}`} onClick={() => setDetailTab('read')}>
                <CheckCircle2 size={13} style={{ verticalAlign: -2, marginRight: 4 }} />
                已读 {detail.readers.length}
              </button>
            </div>
            {detailPeople.length === 0 ? (
              <div className="muted" style={{ fontSize: 12, padding: '8px 0' }}>
                {detailTab === 'unread' ? '所有成员都已阅读该公告' : '还没有成员阅读该公告'}
              </div>
            ) : (
              <div className="ann-people">
                {detailPeople.map((person) => (
                  <div key={person.userId} className="ann-person">
                    <div className="avatar avatar-sm">{(person.name || '?').slice(0, 1)}</div>
                    <div>
                      <div style={{ fontSize: 13 }}>{person.name || `用户 ${person.userId}`}</div>
                      <div className="muted" style={{ fontSize: 12 }}>
                        {person.dept || '未分配部门'}
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        </Modal>
      )}
    </div>
  );
}
