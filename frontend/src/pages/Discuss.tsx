import { useCallback, useEffect, useState } from 'react';
import {
  Clock,
  Eye,
  Loader2,
  MessageCircle,
  MessagesSquare,
  Plus,
  RefreshCw,
  Search,
  Send,
  Sparkles,
  Trash2,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Drawer, Modal } from '../components/Modal';
import { Field } from '../components/Field';
import { hasErrors, type FieldErrors } from '../utils/validate';
import type { Discussion, DiscussionDetail, ReplyItem } from '../types';

export function Discuss() {
  const { toast } = useToast();
  const [discussions, setDiscussions] = useState<Discussion[]>([]);
  const [loading, setLoading] = useState(true);
  const [query, setQuery] = useState('');
  const [createOpen, setCreateOpen] = useState(false);
  const [title, setTitle] = useState('');
  const [content, setContent] = useState('');
  const [saving, setSaving] = useState(false);
  const [detail, setDetail] = useState<DiscussionDetail | null>(null);
  const [replies, setReplies] = useState<ReplyItem[]>([]);
  const [detailLoading, setDetailLoading] = useState(false);
  const [replyText, setReplyText] = useState('');
  const [replying, setReplying] = useState(false);
  const [errors, setErrors] = useState<FieldErrors>({});
  const [summarizing, setSummarizing] = useState(false);
  const [summary, setSummary] = useState('');
  const [summaryError, setSummaryError] = useState('');

  const load = useCallback(
    async (q = query) => {
      setLoading(true);
      try {
        const response = await api.discuss(q.trim() || undefined);
        setDiscussions(response.discussions || []);
      } catch (error: any) {
        toast(error?.message || '加载讨论失败', 'error');
      } finally {
        setLoading(false);
      }
    },
    [query, toast],
  );

  useEffect(() => {
    load();
  }, [load]);

  const runSummary = async () => {
    if (!detail || summarizing) return;
    setSummarizing(true);
    setSummaryError('');
    try {
      const replyTexts = replies.map((reply, index) => `${index + 1}. ${reply.author || '成员'}：${reply.content}`).join('\n');
      const response = await api.aiWrite({
        scene: 'summary',
        prompt:
          `讨论标题：${detail.title}\n正文：${detail.content || '（无正文）'}` +
          (replyTexts ? `\n回复：\n${replyTexts}` : '\n暂无回复'),
        tone: '简洁',
        context: '请提炼讨论的核心观点、已达成的结论与待办事项，便于快速回顾。',
      });
      if (!response.success || !response.text) {
        setSummaryError(response.message || 'AI 总结失败');
        return;
      }
      setSummary(response.text.trim());
    } catch (error: any) {
      setSummaryError(error?.message || 'AI 总结失败');
    } finally {
      setSummarizing(false);
    }
  };

  const openDetail = async (discussion: Discussion) => {
    setDetailLoading(true);
    setDetail(null);
    setReplies([]);
    setSummary('');
    setSummaryError('');
    try {
      const response = await api.discussDetail(discussion.id);
      if (response.success && response.discussion) {
        setDetail(response.discussion);
        setReplies(response.replies || []);
        load();
      } else {
        toast(response.message || '讨论不存在', 'error');
      }
    } catch (error: any) {
      toast(error?.message || '加载讨论失败', 'error');
    } finally {
      setDetailLoading(false);
    }
  };

  const createDiscussion = async () => {
    if (saving) return;
    const nextErrors: FieldErrors = {};
    if (!title.trim()) {
      nextErrors.title = '请填写讨论标题';
    }
    if (!content.trim()) {
      nextErrors.content = '请填写讨论内容';
    }
    setErrors(nextErrors);
    if (hasErrors(nextErrors)) {
      return;
    }
    setSaving(true);
    try {
      const response = await api.createDiscuss({ title: title.trim(), content });
      if (!response.success) {
        toast(response.message || '发布失败', 'error');
        return;
      }
      toast('讨论已发布', 'success');
      setCreateOpen(false);
      setTitle('');
      setContent('');
      load();
    } catch (error: any) {
      toast(error?.message || '发布失败', 'error');
    } finally {
      setSaving(false);
    }
  };

  const submitReply = async () => {
    if (!detail || replying) return;
    if (!replyText.trim()) {
      setErrors({ reply: '请填写回复内容' });
      return;
    }
    setErrors({});
    setReplying(true);
    try {
      const response = await api.replyDiscuss(detail.id, replyText.trim());
      if (!response.success) {
        toast(response.message || '回复失败', 'error');
        return;
      }
      setReplyText('');
      const refreshed = await api.discussDetail(detail.id);
      if (refreshed.success && refreshed.discussion) {
        setDetail(refreshed.discussion);
        setReplies(refreshed.replies || []);
      }
      load();
    } catch (error: any) {
      toast(error?.message || '回复失败', 'error');
    } finally {
      setReplying(false);
    }
  };

  const removeDiscussion = async (event: React.MouseEvent, discussion: Discussion) => {
    event.stopPropagation();
    try {
      await api.deleteDiscuss(discussion.id);
      toast('讨论已删除', 'success');
      if (detail?.id === discussion.id) {
        setDetail(null);
      }
      load();
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">讨论</h1>
          <div className="page-desc">团队话题、经验分享与问答交流</div>
        </div>
        <div className="row">
          <button className="btn" onClick={() => load()} disabled={loading}>
            <RefreshCw size={14} className={loading ? 'spin' : ''} /> 刷新
          </button>
          <button
            className="btn btn-primary"
            onClick={() => {
              setErrors({});
              setCreateOpen(true);
            }}
          >
            <Plus size={14} /> 发起讨论
          </button>
        </div>
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <MessagesSquare size={15} /> 全部讨论
            <span className="badge badge-gray">{discussions.length} 个话题</span>
          </div>
          <div className="conversation-search" style={{ border: '1px solid var(--border)', borderRadius: 6, padding: '4px 8px' }}>
            <Search size={13} />
            <input
              placeholder="搜索讨论标题..."
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') load(query);
              }}
              style={{ width: 160 }}
            />
          </div>
        </div>
        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 64 }} />
            <div className="skeleton" style={{ height: 64 }} />
          </div>
        ) : discussions.length === 0 ? (
          <div className="empty">
            <div className="empty-icon">
              <MessagesSquare size={20} />
            </div>
            <div className="empty-title">还没有讨论</div>
            <div className="empty-desc">发起第一个话题，和同事交流想法</div>
          </div>
        ) : (
          <div className="list">
            {discussions.map((discussion) => (
              <div className="list-item" key={discussion.id} style={{ cursor: 'pointer' }} onClick={() => openDetail(discussion)}>
                <div className="list-main">
                  <div className="list-title">
                    {discussion.title}
                    {discussion.mine && <span className="badge badge-blue">我发起的</span>}
                  </div>
                  <div className="list-meta">
                    <span>{discussion.author || '未知'}</span>
                    <span className="row">
                      <Clock size={12} /> {discussion.time}
                    </span>
                    <span className="row">
                      <Eye size={12} /> {discussion.visits}
                    </span>
                    <span className="row">
                      <MessageCircle size={12} /> {discussion.replies}
                    </span>
                  </div>
                  <div className="list-desc">{discussion.preview}</div>
                </div>
                {discussion.mine && (
                  <div className="list-actions">
                    <button className="icon-btn" onClick={(event) => removeDiscussion(event, discussion)} aria-label="删除讨论">
                      <Trash2 size={15} />
                    </button>
                  </div>
                )}
              </div>
            ))}
          </div>
        )}
      </div>

      {(detail || detailLoading) && (
        <Drawer title="讨论详情" onClose={() => setDetail(null)}>
          {detailLoading ? (
            <div className="stack">
              <div className="skeleton" style={{ height: 24, width: '60%' }} />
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
                    <span>{detail.author || '未知'}</span>
                    <span>{detail.time}</span>
                    <span>浏览 {detail.visits}</span>
                  </div>
                  <div style={{ whiteSpace: 'pre-wrap', lineHeight: 1.7, marginTop: 12 }}>{detail.content || '（无正文）'}</div>
                </div>
              </div>
              <div className="card">
                <div className="card-header">
                  <div className="card-title">
                    <Sparkles size={15} /> AI 讨论总结
                  </div>
                  <button className="btn btn-sm btn-primary" onClick={runSummary} disabled={summarizing}>
                    {summarizing ? <Loader2 size={13} className="spin" /> : <Sparkles size={13} />}
                    {summarizing ? '总结中...' : summary ? '重新总结' : '总结讨论'}
                  </button>
                </div>
                <div className="card-body stack">
                  {summaryError && <div className="field-error">{summaryError}</div>}
                  {!summary && !summaryError && (
                    <div className="muted" style={{ fontSize: 12 }}>
                      一键提炼讨论正文与回复中的核心观点、结论与待办事项
                    </div>
                  )}
                  {summary && <div style={{ whiteSpace: 'pre-wrap', lineHeight: 1.7 }}>{summary}</div>}
                </div>
              </div>
              <div className="card">
                <div className="card-header">
                  <div className="card-title">
                    <MessageCircle size={15} /> 回复
                    <span className="badge badge-gray">{replies.length}</span>
                  </div>
                </div>
                <div className="card-body stack">
                  {replies.length === 0 ? (
                    <div className="muted">还没有回复，来说两句吧</div>
                  ) : (
                    replies.map((reply) => (
                      <div key={reply.id} className="insight-process-row">
                        <div className="list-meta">
                          <span style={{ fontWeight: 600 }}>{reply.author || '未知'}</span>
                          <span>{reply.time}</span>
                        </div>
                        <div style={{ whiteSpace: 'pre-wrap' }}>{reply.content}</div>
                      </div>
                    ))
                  )}
                  <Field label="回复内容" required error={errors.reply}>
                    <textarea
                      className={`textarea${errors.reply ? ' is-invalid' : ''}`}
                      rows={3}
                      placeholder="写下你的回复..."
                      value={replyText}
                      aria-invalid={!!errors.reply}
                      onChange={(event) => {
                        setReplyText(event.target.value);
                        if (errors.reply) setErrors((prev) => ({ ...prev, reply: '' }));
                      }}
                    />
                  </Field>
                  <div className="row">
                    <button className="btn btn-primary" onClick={submitReply} disabled={replying}>
                      {replying ? <Loader2 size={14} className="spin" /> : <Send size={14} />} 回复
                    </button>
                  </div>
                </div>
              </div>
            </div>
          ) : null}
        </Drawer>
      )}

      {createOpen && (
        <Modal
          title="发起讨论"
          onClose={() => setCreateOpen(false)}
          footer={
            <>
              <button className="btn" onClick={() => setCreateOpen(false)} disabled={saving}>
                取消
              </button>
              <button className="btn btn-primary" onClick={createDiscussion} disabled={saving}>
                {saving ? <Loader2 size={14} className="spin" /> : null} 发布
              </button>
            </>
          }
        >
          <div className="stack">
            <Field label="标题" required error={errors.title}>
              <input
                className={`input${errors.title ? ' is-invalid' : ''}`}
                autoFocus
                maxLength={100}
                value={title}
                aria-invalid={!!errors.title}
                onChange={(event) => {
                  setTitle(event.target.value);
                  if (errors.title) setErrors((prev) => ({ ...prev, title: '' }));
                }}
              />
            </Field>
            <Field label="内容" required error={errors.content}>
              <textarea
                className={`textarea${errors.content ? ' is-invalid' : ''}`}
                rows={8}
                value={content}
                aria-invalid={!!errors.content}
                onChange={(event) => {
                  setContent(event.target.value);
                  if (errors.content) setErrors((prev) => ({ ...prev, content: '' }));
                }}
              />
            </Field>
          </div>
        </Modal>
      )}
    </div>
  );
}
