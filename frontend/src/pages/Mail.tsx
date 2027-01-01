import { useCallback, useEffect, useState } from 'react';
import {
  Archive,
  Check,
  Clock,
  FileText,
  Forward,
  Inbox,
  Loader2,
  Mail as MailIcon,
  PenSquare,
  Plus,
  RefreshCw,
  Search,
  Send,
  Sparkles,
  Star,
  Trash2,
  X,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Drawer, Modal } from '../components/Modal';
import { Field } from '../components/Field';
import { hasErrors, type FieldErrors } from '../utils/validate';
import type { MailAssistResult, MailAssistTodo, MailCounts, MailDetail, MailItem } from '../types';

const FOLDERS = [
  { key: 'inbox', label: '收件箱', icon: Inbox },
  { key: 'sent', label: '已发送', icon: Send },
  { key: 'draft', label: '草稿箱', icon: FileText },
  { key: 'star', label: '星标', icon: Star },
  { key: 'trash', label: '回收站', icon: Trash2 },
];

export function Mail() {
  const { toast } = useToast();
  const [folder, setFolder] = useState('inbox');
  const [mails, setMails] = useState<MailItem[]>([]);
  const [counts, setCounts] = useState<MailCounts | null>(null);
  const [loading, setLoading] = useState(true);
  const [query, setQuery] = useState('');
  const [detail, setDetail] = useState<MailDetail | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [composeOpen, setComposeOpen] = useState(false);
  const [editingDraftId, setEditingDraftId] = useState<number | null>(null);
  const [composeTitle, setComposeTitle] = useState('');
  const [composeReceiver, setComposeReceiver] = useState('');
  const [composeContent, setComposeContent] = useState('');
  const [composeErrors, setComposeErrors] = useState<FieldErrors>({});
  const [sending, setSending] = useState(false);
  const [aiDrafting, setAiDrafting] = useState(false);
  const [users, setUsers] = useState<{ id: number; username: string; name: string }[]>([]);
  const [myUsername, setMyUsername] = useState('');
  const [assist, setAssist] = useState<MailAssistResult | null>(null);
  const [assistLoading, setAssistLoading] = useState(false);
  const [assistError, setAssistError] = useState('');
  const [creatingTodo, setCreatingTodo] = useState<number | null>(null);
  const [createdTodos, setCreatedTodos] = useState<Record<number, boolean>>({});

  const load = useCallback(
    async (nextFolder = folder, q = query) => {
      setLoading(true);
      try {
        const response = await api.mail(nextFolder, q.trim() || undefined);
        setMails(response.mails || []);
        setCounts(response.counts);
      } catch (error: any) {
        toast(error?.message || '加载邮件失败', 'error');
      } finally {
        setLoading(false);
      }
    },
    [folder, query, toast],
  );

  useEffect(() => {
    load();
  }, [load]);

  useEffect(() => {
    api
      .mailUsers()
      .then((response) => setUsers(response.users || []))
      .catch(() => setUsers([]));
    api
      .me()
      .then((response) => setMyUsername(response.user?.username || ''))
      .catch(() => setMyUsername(''));
  }, []);

  const openMail = async (mail: MailItem) => {
    setDetailLoading(true);
    setDetail(null);
    setAssist(null);
    setAssistError('');
    setCreatedTodos({});
    try {
      const response = await api.mailDetail(mail.id);
      if (response.success && response.mail) {
        setDetail(response.mail);
        if (folder === 'inbox' && !mail.read) {
          load();
        }
      } else {
        toast(response.message || '邮件不存在', 'error');
      }
    } catch (error: any) {
      toast(error?.message || '加载邮件失败', 'error');
    } finally {
      setDetailLoading(false);
    }
  };

  const toggleStar = async (event: React.MouseEvent, mail: MailItem) => {
    event.stopPropagation();
    try {
      await api.starMail(mail.id, !mail.star);
      load();
    } catch (error: any) {
      toast(error?.message || '操作失败', 'error');
    }
  };

  const removeMail = async (event: React.MouseEvent, mail: MailItem) => {
    event.stopPropagation();
    try {
      await api.deleteMail(mail.id, mail.folder || folder);
      toast('已删除', 'success');
      load();
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const openCompose = () => {
    setEditingDraftId(null);
    setComposeTitle('');
    setComposeReceiver('');
    setComposeContent('');
    setComposeErrors({});
    setComposeOpen(true);
  };

  const closeCompose = () => {
    setComposeOpen(false);
    setEditingDraftId(null);
  };

  const sendMail = async (draft: boolean) => {
    if (sending) return;
    const nextErrors: FieldErrors = {};
    if (!draft && !composeReceiver.trim()) {
      nextErrors.receiver = '请填写收件人';
    }
    if (!draft && !composeTitle.trim()) {
      nextErrors.title = '请填写邮件主题';
    }
    if (!draft && !composeContent.trim()) {
      nextErrors.content = '请填写邮件正文';
    }
    if (draft && !composeTitle.trim() && !composeContent.trim()) {
      nextErrors.title = '草稿至少需要填写主题或正文';
    }
    setComposeErrors(nextErrors);
    if (hasErrors(nextErrors)) {
      return;
    }
    setSending(true);
    try {
      const response = await api.sendMail({
        id: editingDraftId ?? undefined,
        title: composeTitle.trim(),
        content: composeContent,
        receiver: composeReceiver.trim(),
        draft,
      });
      if (!response.success) {
        toast(response.message || '发送失败', 'error');
        return;
      }
      toast(response.message || '已发送', 'success');
      closeCompose();
      setComposeTitle('');
      setComposeReceiver('');
      setComposeContent('');
      setFolder(draft ? 'draft' : 'sent');
      load(draft ? 'draft' : 'sent', '');
    } catch (error: any) {
      toast(error?.message || '发送失败', 'error');
    } finally {
      setSending(false);
    }
  };

  const runAssist = async () => {
    if (!detail || assistLoading) return;
    setAssistLoading(true);
    setAssistError('');
    try {
      const response = await api.mailAssist(detail.id);
      if (!response.success) {
        setAssistError(response.message || 'AI 分析失败');
        return;
      }
      setAssist(response);
    } catch (error: any) {
      setAssistError(error?.message || 'AI 分析失败');
    } finally {
      setAssistLoading(false);
    }
  };

  const createTaskFromTodo = async (index: number, todo: MailAssistTodo) => {
    if (creatingTodo !== null) return;
    if (!myUsername) {
      toast('未获取到当前用户信息，无法创建任务', 'error');
      return;
    }
    setCreatingTodo(index);
    try {
      const response = await api.createTask({
        title: todo.title,
        assignees: [myUsername],
        description: `来自邮件「${detail?.title || ''}」的待办`,
        due_date: todo.dueDate || undefined,
        type: '公事',
      });
      if (!response.success) {
        toast(response.error || response.summary || '创建任务失败', 'error');
        return;
      }
      setCreatedTodos((prev) => ({ ...prev, [index]: true }));
      toast('已创建任务：' + todo.title, 'success');
    } catch (error: any) {
      toast(error?.message || '创建任务失败', 'error');
    } finally {
      setCreatingTodo(null);
    }
  };

  const draftMail = async () => {
    if (aiDrafting) return;
    const prompt = composeTitle.trim() || composeContent.trim();
    if (!prompt) {
      toast('请先填写邮件主题或正文要点，AI 再帮你起草', 'error');
      return;
    }
    setAiDrafting(true);
    try {
      const response = await api.aiWrite({
        scene: 'mail',
        prompt,
        context: composeReceiver.trim() ? `收件人：${composeReceiver.trim()}` : undefined,
        tone: '正式',
      });
      if (!response.success || !response.text) {
        toast(response.message || 'AI 起草失败', 'error');
        return;
      }
      setComposeContent(response.text.trim());
      toast(response.generatedBy === 'ai' ? 'AI 已起草邮件正文' : '已生成邮件模板', 'success');
    } catch (error: any) {
      toast(error?.message || 'AI 起草失败', 'error');
    } finally {
      setAiDrafting(false);
    }
  };

  const folderCount = (key: string) => {
    if (!counts) return 0;
    return (counts as any)[key] ?? 0;
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">邮件</h1>
          <div className="page-desc">站内邮件与通知，支持收件箱、已发送、草稿、星标与回收站</div>
        </div>
        <div className="row">
          <button className="btn" onClick={() => load()} disabled={loading}>
            <RefreshCw size={14} className={loading ? 'spin' : ''} /> 刷新
          </button>
          <button className="btn btn-primary" onClick={openCompose}>
            <PenSquare size={14} /> 写邮件
          </button>
        </div>
      </div>

      <div className="tabs">
        {FOLDERS.map((item) => (
          <button
            key={item.key}
            className={`tab ${folder === item.key ? 'active' : ''}`}
            onClick={() => {
              setFolder(item.key);
              setQuery('');
            }}
          >
            <item.icon size={13} style={{ marginRight: 4 }} />
            {item.label}
            {folderCount(item.key) > 0 && <span className="badge badge-gray">{folderCount(item.key)}</span>}
          </button>
        ))}
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <MailIcon size={15} /> {FOLDERS.find((f) => f.key === folder)?.label}
            {counts && folder === 'inbox' && counts.unread > 0 && (
              <span className="badge badge-blue">{counts.unread} 封未读</span>
            )}
          </div>
          <div className="row" style={{ gap: 6 }}>
            <div className="conversation-search" style={{ border: '1px solid var(--border)', borderRadius: 6, padding: '4px 8px' }}>
              <Search size={13} />
              <input
                placeholder="搜索邮件标题..."
                value={query}
                onChange={(event) => setQuery(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === 'Enter') load(folder, query);
                }}
                style={{ width: 160 }}
              />
            </div>
          </div>
        </div>
        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 56 }} />
            <div className="skeleton" style={{ height: 56 }} />
            <div className="skeleton" style={{ height: 56 }} />
          </div>
        ) : mails.length === 0 ? (
          <div className="empty">
            <div className="empty-icon">
              <Inbox size={20} />
            </div>
            <div className="empty-title">这里没有邮件</div>
            <div className="empty-desc">可以写一封新邮件，或切换到其他文件夹</div>
          </div>
        ) : (
          <div className="list">
            {mails.map((mail) => (
              <div className={`list-item mail-item ${mail.read ? '' : 'mail-unread'}`} key={`${mail.folder}-${mail.id}`} onClick={() => openMail(mail)}>
                <div className="list-main">
                  <div className="list-title">
                    {!mail.read && <span className="unread-dot" />}
                    {mail.title}
                    {mail.star && <Star size={13} style={{ color: 'var(--warning)', fill: 'var(--warning)' }} />}
                  </div>
                  <div className="list-meta">
                    <span>发件人：{mail.sender}</span>
                    {mail.receiver && <span>收件人：{mail.receiver}</span>}
                    <span className="row">
                      <Clock size={12} /> {mail.time}
                    </span>
                  </div>
                  <div className="list-desc">{mail.preview}</div>
                </div>
                <div className="list-actions">
                  <button className="icon-btn" onClick={(event) => toggleStar(event, mail)} aria-label="星标">
                    <Star size={15} style={mail.star ? { color: 'var(--warning)', fill: 'var(--warning)' } : undefined} />
                  </button>
                  <button className="icon-btn" onClick={(event) => removeMail(event, mail)} aria-label="删除">
                    <Trash2 size={15} />
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {(detail || detailLoading) && (
        <Drawer title="邮件详情" onClose={() => setDetail(null)}>
          {detailLoading ? (
            <div className="stack">
              <div className="skeleton" style={{ height: 24, width: '60%' }} />
              <div className="skeleton" style={{ height: 16, width: '40%' }} />
              <div className="skeleton" style={{ height: 120 }} />
            </div>
          ) : detail ? (
            <div className="stack">
              <div className="card">
                <div className="card-body">
                  <div className="list-title" style={{ fontSize: 16 }}>
                    {detail.title}
                  </div>
                  <div className="list-meta" style={{ marginTop: 8 }}>
                    <span>发件人：{detail.sender}</span>
                    {detail.receiver && <span>收件人：{detail.receiver}</span>}
                    <span>{detail.time}</span>
                  </div>
                </div>
              </div>
              <div className="card">
                <div className="card-body" style={{ whiteSpace: 'pre-wrap', lineHeight: 1.7 }}>
                  {detail.content || '（无正文）'}
                </div>
              </div>
              <div className="card">
                <div className="card-header">
                  <div className="card-title">
                    <Sparkles size={14} /> AI 邮件助手
                  </div>
                  <button className="btn btn-sm btn-primary" onClick={runAssist} disabled={assistLoading}>
                    {assistLoading ? <Loader2 size={13} className="spin" /> : <Sparkles size={13} />}
                    {assistLoading ? '分析中...' : assist ? '重新分析' : '摘要与待办'}
                  </button>
                </div>
                <div className="card-body stack">
                  {assistError && <div className="field-error">{assistError}</div>}
                  {!assist && !assistError && (
                    <div className="muted" style={{ fontSize: 12 }}>
                      一键生成邮件摘要、提取待办事项并起草回复，待办可直接创建为任务
                    </div>
                  )}
                  {assist && (
                    <>
                      <div>
                        <div className="field-label">摘要{assist.generatedBy === 'ai' ? ' · AI 生成' : ' · 规则提取'}</div>
                        <div style={{ lineHeight: 1.7 }}>{assist.summary}</div>
                      </div>
                      <div>
                        <div className="field-label">待办事项（{(assist.todos || []).length}）</div>
                        {(assist.todos || []).length === 0 ? (
                          <div className="muted" style={{ fontSize: 12 }}>
                            未识别到需要处理的待办
                          </div>
                        ) : (
                          <div className="stack" style={{ gap: 6 }}>
                            {(assist.todos || []).map((todo, index) => (
                              <div
                                key={index}
                                className="row-between"
                                style={{ gap: 8, padding: '6px 8px', border: '1px solid var(--border-muted)', borderRadius: 6 }}
                              >
                                <div style={{ flex: 1 }}>
                                  <div>{todo.title}</div>
                                  {todo.dueDate && (
                                    <div className="muted" style={{ fontSize: 11 }}>
                                      截止：{todo.dueDate}
                                    </div>
                                  )}
                                </div>
                                <button
                                  className="btn btn-sm"
                                  onClick={() => createTaskFromTodo(index, todo)}
                                  disabled={creatingTodo !== null || !!createdTodos[index]}
                                >
                                  {createdTodos[index] ? (
                                    <Check size={13} />
                                  ) : creatingTodo === index ? (
                                    <Loader2 size={13} className="spin" />
                                  ) : (
                                    <Plus size={13} />
                                  )}
                                  {createdTodos[index] ? '已创建' : '创建任务'}
                                </button>
                              </div>
                            ))}
                          </div>
                        )}
                      </div>
                      {assist.reply && (
                        <div>
                          <div className="row-between">
                            <div className="field-label">建议回复</div>
                            <button
                              className="btn btn-sm btn-ghost"
                              onClick={() => {
                                setComposeTitle('回复：' + detail.title);
                                setComposeReceiver(detail.sender);
                                setComposeContent(assist.reply || '');
                                setComposeErrors({});
                                setDetail(null);
                                setComposeOpen(true);
                              }}
                            >
                              <Send size={13} /> 填入回复
                            </button>
                          </div>
                          <div className="muted" style={{ lineHeight: 1.7 }}>
                            {assist.reply}
                          </div>
                        </div>
                      )}
                    </>
                  )}
                </div>
              </div>
              <div className="row">
                {folder === 'draft' && detail.mine ? (
                  <button
                    className="btn btn-primary"
                    onClick={() => {
                      setEditingDraftId(detail.id);
                      setComposeTitle(detail.title || '');
                      setComposeReceiver(detail.receiver || '');
                      setComposeContent(detail.content || '');
                      setComposeErrors({});
                      setDetail(null);
                      setComposeOpen(true);
                    }}
                  >
                    <PenSquare size={14} /> 继续编辑
                  </button>
                ) : (
                  <>
                    <button
                      className="btn"
                      onClick={() => {
                        setEditingDraftId(null);
                        setComposeTitle('回复：' + detail.title);
                        setComposeReceiver(detail.sender);
                        setComposeContent('\n\n--- 原邮件 ---\n' + detail.content);
                        setComposeErrors({});
                        setDetail(null);
                        setComposeOpen(true);
                      }}
                    >
                      <Send size={14} /> 回复
                    </button>
                    <button
                      className="btn"
                      onClick={() => {
                        setEditingDraftId(null);
                        setComposeTitle(('转发：' + detail.title).slice(0, 120));
                        setComposeReceiver('');
                        setComposeContent(
                          '\n\n---------- 转发邮件 ----------\n发件人：' +
                            detail.sender +
                            '\n时间：' +
                            detail.time +
                            '\n收件人：' +
                            detail.receiver +
                            '\n主题：' +
                            detail.title +
                            '\n\n' +
                            detail.content,
                        );
                        setComposeErrors({});
                        setDetail(null);
                        setComposeOpen(true);
                      }}
                    >
                      <Forward size={14} /> 转发
                    </button>
                  </>
                )}
                <button className="btn" onClick={() => setDetail(null)}>
                  <X size={14} /> 关闭
                </button>
              </div>
            </div>
          ) : null}
        </Drawer>
      )}

      {composeOpen && (
        <Modal
          title={editingDraftId ? '编辑草稿' : '写邮件'}
          onClose={closeCompose}
          footer={
            <>
              <button className="btn" onClick={closeCompose} disabled={sending}>
                取消
              </button>
              <button className="btn" onClick={() => sendMail(true)} disabled={sending}>
                存草稿
              </button>
              <button className="btn btn-primary" onClick={() => sendMail(false)} disabled={sending}>
                {sending ? <Loader2 size={14} className="spin" /> : <Send size={14} />} 发送
              </button>
            </>
          }
        >
          <div className="stack">
            <Field label="收件人（多个用分号分隔，可填账号或姓名）" required error={composeErrors.receiver} hint="可从下拉建议中选择同事账号">
              <input
                className={`input${composeErrors.receiver ? ' is-invalid' : ''}`}
                list="mail-users"
                placeholder="例如：soli;朱丽叶"
                value={composeReceiver}
                autoFocus
                aria-invalid={!!composeErrors.receiver}
                onChange={(event) => {
                  setComposeReceiver(event.target.value);
                  if (composeErrors.receiver) setComposeErrors((prev) => ({ ...prev, receiver: '' }));
                }}
              />
              <datalist id="mail-users">
                {users.map((user) => (
                  <option key={user.id} value={user.username}>
                    {user.name}（{user.username}）
                  </option>
                ))}
              </datalist>
            </Field>
            <Field label="主题" required error={composeErrors.title}>
              <input
                className={`input${composeErrors.title ? ' is-invalid' : ''}`}
                value={composeTitle}
                maxLength={120}
                aria-invalid={!!composeErrors.title}
                onChange={(event) => {
                  setComposeTitle(event.target.value);
                  if (composeErrors.title) setComposeErrors((prev) => ({ ...prev, title: '' }));
                }}
              />
            </Field>
            <Field label="正文" required error={composeErrors.content}>
              <div className="row-between" style={{ marginBottom: 6 }}>
                <span className="field-hint">支持纯文本，AI 起草会基于主题与收件人生成正文</span>
                <button className="btn btn-sm btn-ghost" onClick={draftMail} disabled={aiDrafting}>
                  {aiDrafting ? <Loader2 size={13} className="spin" /> : <Sparkles size={13} />}
                  {aiDrafting ? '起草中...' : 'AI 起草'}
                </button>
              </div>
              <textarea
                className={`textarea${composeErrors.content ? ' is-invalid' : ''}`}
                rows={8}
                value={composeContent}
                aria-invalid={!!composeErrors.content}
                onChange={(event) => {
                  setComposeContent(event.target.value);
                  if (composeErrors.content) setComposeErrors((prev) => ({ ...prev, content: '' }));
                }}
              />
            </Field>
          </div>
        </Modal>
      )}
    </div>
  );
}
