import { useCallback, useEffect, useMemo, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { AlertTriangle, CheckSquare, Clock, Plus, Search, Sparkles, User } from 'lucide-react';
import { api } from '../api';
import { useWorkspace } from '../context';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import type { Task } from '../types';

const STATUS_BADGE: Record<string, string> = {
  新任务: 'badge-blue',
  已接收: 'badge-purple',
  进行中: 'badge-yellow',
  已提交: 'badge-blue',
  已完成: 'badge-green',
  已取消: 'badge-gray',
};

export function Tasks() {
  const navigate = useNavigate();
  const { refreshMe } = useWorkspace();
  const { toast } = useToast();
  const [searchParams, setSearchParams] = useSearchParams();
  const [tasks, setTasks] = useState<Task[]>([]);
  const [counts, setCounts] = useState<Record<string, number>>({});
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(true);
  const [tab, setTab] = useState<'全部' | '未完成' | '已完成'>('全部');
  const [keyword, setKeyword] = useState('');
  const [modalOpen, setModalOpen] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [form, setForm] = useState({ title: '', description: '', assignees: '', due_date: '', type: '公事' });
  const focusId = searchParams.get('focus');

  const load = useCallback(async (status: string) => {
    setLoading(true);
    try {
      const response = await api.tasks(status === '全部' ? undefined : status);
      const data = response.data;
      setTasks(data?.tasks || []);
      setCounts(data?.counts || {});
      setTotal(data?.total || 0);
    } catch (error: any) {
      toast(error?.message || '加载任务失败', 'error');
    } finally {
      setLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    load(tab);
  }, [load, tab]);

  useEffect(() => {
    if (searchParams.get('new') === '1') {
      setModalOpen(true);
      setSearchParams({}, { replace: true });
    }
  }, [searchParams, setSearchParams]);

  useEffect(() => {
    if (!focusId || loading) {
      return;
    }
    const element = document.getElementById(`task-${focusId}`);
    if (element) {
      element.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }
  }, [focusId, loading, tasks]);

  const openCount = useMemo(
    () =>
      Object.entries(counts)
        .filter(([key]) => key !== '已完成' && key !== '已取消')
        .reduce((sum, [, value]) => sum + (Number(value) || 0), 0),
    [counts],
  );

  const filtered = useMemo(() => {
    const q = keyword.trim().toLowerCase();
    if (!q) return tasks;
    return tasks.filter(
      (task) =>
        task.title?.toLowerCase().includes(q) ||
        task.assignees?.toLowerCase().includes(q) ||
        task.publisher?.toLowerCase().includes(q) ||
        task.description?.toLowerCase().includes(q),
    );
  }, [keyword, tasks]);

  const submit = async () => {
    if (!form.title.trim()) {
      toast('请填写任务标题', 'error');
      return;
    }
    const assignees = form.assignees
      .split(/[,，;；\s]+/)
      .map((item) => item.trim())
      .filter(Boolean);
    if (assignees.length === 0) {
      toast('请至少填写一位接收人', 'error');
      return;
    }
    setSubmitting(true);
    try {
      const response = await api.createTask({
        title: form.title.trim(),
        description: form.description.trim(),
        assignees,
        due_date: form.due_date || undefined,
        type: form.type,
      });
      if (!response.success) {
        toast(response.error || '创建失败', 'error');
        return;
      }
      toast(response.summary || '任务已创建', 'success');
      setModalOpen(false);
      setForm({ title: '', description: '', assignees: '', due_date: '', type: '公事' });
      await load(tab);
      refreshMe();
    } catch (error: any) {
      toast(error?.message || '创建失败', 'error');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">任务</h1>
          <div className="page-desc">共 {total} 条相关任务 · 未完成 {openCount} 条</div>
        </div>
        <button className="btn btn-primary" onClick={() => setModalOpen(true)}>
          <Plus size={14} /> 新建任务
        </button>
      </div>

      <div className="tabs">
        {(['全部', '未完成', '已完成'] as const).map((item) => (
          <button key={item} className={`tab ${tab === item ? 'active' : ''}`} onClick={() => setTab(item)}>
            {item}
          </button>
        ))}
      </div>

      <div className="toolbar">
        <div className="row" style={{ flex: 1 }}>
          <Search size={15} className="muted" />
          <input
            className="input"
            placeholder="搜索任务标题、负责人或描述..."
            value={keyword}
            onChange={(event) => setKeyword(event.target.value)}
          />
        </div>
      </div>

      <div className="card">
        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 56 }} />
            <div className="skeleton" style={{ height: 56 }} />
            <div className="skeleton" style={{ height: 56 }} />
          </div>
        ) : filtered.length === 0 ? (
          <div className="empty">
            <div className="empty-icon">
              <CheckSquare size={20} />
            </div>
            <div className="empty-title">没有符合条件的任务</div>
            <div className="empty-desc">试试切换筛选条件，或新建一个任务</div>
          </div>
        ) : (
          <div className="list">
            {filtered.map((task) => (
              <div className={`list-item ${focusId === String(task.taskId) ? 'is-focus' : ''}`} key={task.taskId} id={`task-${task.taskId}`}>
                <div className="list-main">
                  <div className="list-title">
                    {task.title}
                    <span className={`badge ${STATUS_BADGE[task.status] || 'badge-gray'}`}>{task.status}</span>
                    {task.overdue && (
                      <span className="badge badge-red">
                        <AlertTriangle size={11} /> 已逾期
                      </span>
                    )}
                    <span className="badge badge-gray">{task.type}</span>
                  </div>
                  <div className="list-meta">
                    <span className="row">
                      <User size={12} /> 发布人：{task.publisher}
                    </span>
                    <span className="row">
                      <CheckSquare size={12} /> 负责人：{task.assignees}
                    </span>
                    <span className="row">
                      <Clock size={12} /> 截止：{task.endTime || '未设置'}
                    </span>
                  </div>
                  {task.description && <div className="list-desc">{task.description}</div>}
                </div>
                <div className="list-actions">
                  <button
                    className="btn btn-sm"
                    onClick={() => navigate(`/assistant?q=${encodeURIComponent(`帮我看看任务「${task.title}」的进展，并给出推进建议`)}`)}
                  >
                    <Sparkles size={13} /> 问 AI
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {modalOpen && (
        <Modal
          title="新建任务"
          onClose={() => setModalOpen(false)}
          footer={
            <>
              <button className="btn" onClick={() => setModalOpen(false)} disabled={submitting}>
                取消
              </button>
              <button className="btn btn-primary" onClick={submit} disabled={submitting}>
                {submitting ? '创建中...' : '创建任务'}
              </button>
            </>
          }
        >
          <div className="field">
            <label className="field-label">任务标题 *</label>
            <input
              className="input"
              placeholder="例如：整理 Q1 客户反馈"
              value={form.title}
              onChange={(event) => setForm({ ...form, title: event.target.value })}
            />
          </div>
          <div className="field">
            <label className="field-label">任务描述</label>
            <textarea
              className="textarea"
              placeholder="补充任务背景、交付标准或注意事项"
              value={form.description}
              onChange={(event) => setForm({ ...form, description: event.target.value })}
            />
          </div>
          <div className="field">
            <label className="field-label">接收人 *（账号或姓名，多个用逗号分隔）</label>
            <input
              className="input"
              placeholder="例如：soli, 红之花"
              value={form.assignees}
              onChange={(event) => setForm({ ...form, assignees: event.target.value })}
            />
          </div>
          <div className="field-row">
            <div className="field">
              <label className="field-label">截止日期</label>
              <input
                className="input"
                type="date"
                value={form.due_date}
                onChange={(event) => setForm({ ...form, due_date: event.target.value })}
              />
            </div>
            <div className="field">
              <label className="field-label">任务类型</label>
              <select className="select" value={form.type} onChange={(event) => setForm({ ...form, type: event.target.value })}>
                <option value="公事">公事</option>
                <option value="私事">私事</option>
              </select>
            </div>
          </div>
        </Modal>
      )}
    </div>
  );
}
