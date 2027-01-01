import { useCallback, useEffect, useState } from 'react';
import { Check, CheckSquare, Clock, ListChecks, Loader2, MessageSquare, Plus, Send, Sparkles, Trash2, User } from 'lucide-react';
import { api } from '../api';
import { useWorkspace } from '../context';
import { useToast } from './Toast';
import { Drawer } from './Modal';
import type { TaskComment, TaskDetail, TaskSubtask } from '../types';

const STATUS_BADGE: Record<string, string> = {
  新任务: 'badge-blue',
  已接收: 'badge-purple',
  进行中: 'badge-yellow',
  已提交: 'badge-blue',
  已完成: 'badge-green',
  已取消: 'badge-gray',
};

interface TaskDetailDrawerProps {
  taskId: number;
  onClose: () => void;
  onChanged?: () => void;
}

export function TaskDetailDrawer({ taskId, onClose, onChanged }: TaskDetailDrawerProps) {
  const { toast } = useToast();
  const { me } = useWorkspace();
  const [detail, setDetail] = useState<TaskDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [subtaskTitle, setSubtaskTitle] = useState('');
  const [addingSubtask, setAddingSubtask] = useState(false);
  const [breaking, setBreaking] = useState(false);
  const [busySubtaskId, setBusySubtaskId] = useState<number | null>(null);
  const [comment, setComment] = useState('');
  const [posting, setPosting] = useState(false);
  const myId = me?.user?.id;

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const response = await api.taskDetail(taskId);
      if (!response.success) {
        toast(response.message || '加载任务详情失败', 'error');
        onClose();
        return;
      }
      setDetail(response);
    } catch (error: any) {
      toast(error?.message || '加载任务详情失败', 'error');
    } finally {
      setLoading(false);
    }
  }, [taskId, toast, onClose]);

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [taskId]);

  const applySubtasks = (subtasks?: TaskSubtask[], progress?: { total: number; done: number }) => {
    if (!subtasks) {
      return;
    }
    setDetail((prev) =>
      prev
        ? {
            ...prev,
            subtasks,
            progress: progress || {
              total: subtasks.length,
              done: subtasks.filter((item) => item.done).length,
            },
          }
        : prev,
    );
  };

  const addSubtask = async () => {
    const title = subtaskTitle.trim();
    if (!title) {
      toast('请填写子任务标题', 'error');
      return;
    }
    if (addingSubtask) {
      return;
    }
    setAddingSubtask(true);
    try {
      const response = await api.addSubtask(taskId, title);
      if (!response.success) {
        toast(response.message || '添加子任务失败', 'error');
        return;
      }
      applySubtasks(response.subtasks, response.progress);
      setSubtaskTitle('');
      toast(response.message || '子任务已添加', 'success');
    } catch (error: any) {
      toast(error?.message || '添加子任务失败', 'error');
    } finally {
      setAddingSubtask(false);
    }
  };

  const toggleSubtask = async (subtask: TaskSubtask) => {
    if (busySubtaskId) {
      return;
    }
    setBusySubtaskId(subtask.id);
    try {
      const response = await api.toggleSubtask(taskId, subtask.id, !subtask.done);
      if (!response.success) {
        toast(response.message || '更新子任务失败', 'error');
        return;
      }
      applySubtasks(response.subtasks, response.progress);
      toast(response.message || (subtask.done ? '子任务已恢复为未完成' : '子任务已完成'), 'success');
    } catch (error: any) {
      toast(error?.message || '更新子任务失败', 'error');
    } finally {
      setBusySubtaskId(null);
    }
  };

  const removeSubtask = async (subtask: TaskSubtask) => {
    if (!window.confirm(`确定删除子任务「${subtask.title}」吗？`)) {
      return;
    }
    try {
      const response = await api.deleteSubtask(taskId, subtask.id);
      if (!response.success) {
        toast(response.message || '删除子任务失败', 'error');
        return;
      }
      applySubtasks(response.subtasks, response.progress);
      toast(response.message || '子任务已删除', 'success');
    } catch (error: any) {
      toast(error?.message || '删除子任务失败', 'error');
    }
  };

  const breakdown = async () => {
    if (breaking) {
      return;
    }
    setBreaking(true);
    try {
      const response = await api.breakdownSubtasks(taskId);
      if (!response.success) {
        toast(response.message || 'AI 拆解失败', 'error');
        return;
      }
      applySubtasks(response.subtasks, response.progress);
      toast(`${response.message || '已拆解子任务'}${response.generatedBy === 'ai' ? '（AI 拆解）' : '（规则模板）'}`, 'success');
    } catch (error: any) {
      toast(error?.message || 'AI 拆解失败', 'error');
    } finally {
      setBreaking(false);
    }
  };

  const postComment = async () => {
    const content = comment.trim();
    if (!content) {
      toast('请填写评论内容', 'error');
      return;
    }
    if (posting) {
      return;
    }
    setPosting(true);
    try {
      const response = await api.addTaskComment(taskId, content);
      if (!response.success) {
        toast(response.message || '发布评论失败', 'error');
        return;
      }
      setDetail((prev) => (prev ? { ...prev, comments: response.comments || prev.comments } : prev));
      setComment('');
      toast(response.message || '评论已发布', 'success');
    } catch (error: any) {
      toast(error?.message || '发布评论失败', 'error');
    } finally {
      setPosting(false);
    }
  };

  const removeComment = async (entry: TaskComment) => {
    if (!window.confirm('确定删除这条评论吗？')) {
      return;
    }
    try {
      const response = await api.deleteTaskComment(taskId, entry.id);
      if (!response.success) {
        toast(response.message || '删除评论失败', 'error');
        return;
      }
      setDetail((prev) => (prev ? { ...prev, comments: response.comments || prev.comments } : prev));
      toast(response.message || '评论已删除', 'success');
    } catch (error: any) {
      toast(error?.message || '删除评论失败', 'error');
    }
  };

  const progress = detail?.progress || { total: 0, done: 0 };
  const percent = progress.total > 0 ? Math.round((progress.done / progress.total) * 100) : 0;

  return (
    <Drawer title="任务详情" onClose={onClose} wide>
      {loading ? (
        <div className="stack">
          <div className="skeleton" style={{ height: 28, width: '60%' }} />
          <div className="skeleton" style={{ height: 18, width: '40%' }} />
          <div className="skeleton" style={{ height: 120 }} />
          <div className="skeleton" style={{ height: 120 }} />
        </div>
      ) : detail && detail.task ? (
        <div className="stack">
          <div>
            <div className="task-detail-title">{detail.task.title}</div>
            <div className="row" style={{ gap: 6, marginTop: 8, flexWrap: 'wrap' }}>
              <span className={`badge ${STATUS_BADGE[detail.task.status] || 'badge-gray'}`}>{detail.task.status}</span>
              <span className="badge badge-gray">{detail.task.type}</span>
            </div>
            <div className="task-detail-meta">
              <span className="row">
                <User size={12} /> 发布人：{detail.task.publisher || '—'}
              </span>
              <span className="row">
                <CheckSquare size={12} /> 负责人：{detail.task.assignees || '—'}
              </span>
              <span className="row">
                <Clock size={12} /> 截止：{detail.task.endTime || '未设置'}
              </span>
            </div>
            {detail.task.description && <div className="task-detail-desc">{detail.task.description}</div>}
          </div>

          <div className="task-section">
            <div className="task-section-head">
              <div className="task-section-title">
                <ListChecks size={15} /> 子任务
                <span className="muted">
                  （{progress.done}/{progress.total}）
                </span>
              </div>
              <button className="btn btn-sm" onClick={breakdown} disabled={breaking}>
                {breaking ? <Loader2 size={13} className="spin" /> : <Sparkles size={13} />} AI 拆解
              </button>
            </div>
            {progress.total > 0 && (
              <div className="task-progress" title={`已完成 ${progress.done}/${progress.total}`}>
                <div className="task-progress-bar" style={{ width: `${percent}%` }} />
              </div>
            )}
            <div className="stack" style={{ gap: 6 }}>
              {detail.subtasks.length === 0 ? (
                <div className="muted" style={{ fontSize: 13 }}>
                  还没有子任务，添加检查项或用「AI 拆解」自动生成
                </div>
              ) : (
                detail.subtasks.map((subtask) => (
                  <div key={subtask.id} className={`task-subtask${subtask.done ? ' done' : ''}`}>
                    <button
                      className="task-check"
                      onClick={() => toggleSubtask(subtask)}
                      disabled={busySubtaskId === subtask.id}
                      aria-label={subtask.done ? '标记为未完成' : '标记为已完成'}
                    >
                      {subtask.done && <Check size={12} />}
                    </button>
                    <div className="task-subtask-main">
                      <div className="task-subtask-title">{subtask.title}</div>
                      <div className="muted task-subtask-meta">
                        {subtask.done && subtask.doneAt
                          ? `${subtask.creator || '成员'} · 完成于 ${subtask.doneAt}`
                          : `${subtask.creator || '成员'}${subtask.createdAt ? ` · ${subtask.createdAt}` : ''}`}
                      </div>
                    </div>
                    <button className="icon-btn" onClick={() => removeSubtask(subtask)} aria-label="删除子任务">
                      <Trash2 size={13} />
                    </button>
                  </div>
                ))
              )}
            </div>
            <div className="row" style={{ marginTop: 8 }}>
              <input
                className="input"
                placeholder="添加子任务，回车确认"
                value={subtaskTitle}
                maxLength={100}
                onChange={(event) => setSubtaskTitle(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === 'Enter') {
                    event.preventDefault();
                    addSubtask();
                  }
                }}
              />
              <button className="btn btn-sm" onClick={addSubtask} disabled={addingSubtask}>
                {addingSubtask ? <Loader2 size={13} className="spin" /> : <Plus size={13} />} 添加
              </button>
            </div>
          </div>

          <div className="task-section">
            <div className="task-section-head">
              <div className="task-section-title">
                <MessageSquare size={15} /> 评论
                <span className="muted">（{detail.comments.length}）</span>
              </div>
            </div>
            <div className="row" style={{ alignItems: 'flex-start' }}>
              <textarea
                className="textarea"
                style={{ flex: 1 }}
                rows={2}
                placeholder="写下进展、问题或需要协同的事项..."
                value={comment}
                maxLength={500}
                onChange={(event) => setComment(event.target.value)}
              />
              <button className="btn btn-primary btn-sm" onClick={postComment} disabled={posting}>
                {posting ? <Loader2 size={13} className="spin" /> : <Send size={13} />} 发布
              </button>
            </div>
            <div className="stack" style={{ gap: 8, marginTop: 8 }}>
              {detail.comments.length === 0 ? (
                <div className="muted" style={{ fontSize: 13 }}>
                  还没有评论，发布第一条进展吧
                </div>
              ) : (
                detail.comments.map((entry) => (
                  <div key={entry.id} className="task-comment">
                    <div className="task-avatar">{(entry.author || '?').slice(0, 1)}</div>
                    <div className="task-comment-main">
                      <div className="row-between">
                        <span className="task-comment-author">
                          {entry.author || '成员'} <span className="muted">{entry.createdAt}</span>
                        </span>
                        {(entry.userId === myId || detail.isAdmin) && (
                          <button className="icon-btn" onClick={() => removeComment(entry)} aria-label="删除评论">
                            <Trash2 size={12} />
                          </button>
                        )}
                      </div>
                      <div className="task-comment-content">{entry.content}</div>
                    </div>
                  </div>
                ))
              )}
            </div>
          </div>

          <div className="task-section">
            <div className="task-section-title">
              <Clock size={15} /> 流转日志
              <span className="muted">（{detail.logs.length}）</span>
            </div>
            <div className="task-timeline">
              {detail.logs.length === 0 ? (
                <div className="muted" style={{ fontSize: 13 }}>
                  暂无流转记录
                </div>
              ) : (
                detail.logs.map((log) => (
                  <div key={log.id} className="task-log">
                    <span className="task-log-dot" />
                    <div>
                      <div className="task-log-action">{log.action}</div>
                      <div className="muted task-log-meta">
                        {log.username} · {log.time}
                      </div>
                    </div>
                  </div>
                ))
              )}
            </div>
          </div>
        </div>
      ) : (
        <div className="muted">任务详情加载失败</div>
      )}
    </Drawer>
  );
}
