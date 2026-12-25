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
  Trash2,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Drawer, Modal } from '../components/Modal';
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

  const openDetail = async (discussion: Discussion) => {
    setDetailLoading(true);
    setDetail(null);
    setReplies([]);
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
    if (!title.trim() || saving) return;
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
    if (!detail || !replyText.trim() || replying) return;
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
          <button className="btn btn-primary" onClick={() => setCreateOpen(true)}>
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
                  <div className="field">
                    <textarea
                      className="textarea"
                      rows={3}
                      placeholder="写下你的回复..."
                      value={replyText}
                      onChange={(event) => setReplyText(event.target.value)}
                    />
                  </div>
                  <div className="row">
                    <button className="btn btn-primary" onClick={submitReply} disabled={replying || !replyText.trim()}>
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
              <button className="btn btn-primary" onClick={createDiscussion} disabled={saving || !title.trim()}>
                {saving ? <Loader2 size={14} className="spin" /> : null} 发布
              </button>
            </>
          }
        >
          <div className="stack">
            <div className="field">
              <label className="field-label">标题</label>
              <input className="input" autoFocus value={title} onChange={(event) => setTitle(event.target.value)} />
            </div>
            <div className="field">
              <label className="field-label">内容</label>
              <textarea className="textarea" rows={8} value={content} onChange={(event) => setContent(event.target.value)} />
            </div>
          </div>
        </Modal>
      )}
    </div>
  );
}
