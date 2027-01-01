import { useCallback, useEffect, useMemo, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { AlertTriangle, CheckSquare, Clock, Download, Eye, List, Plus, Search, Sparkles, SquareKanban, User } from 'lucide-react';
import { api } from '../api';
import { useWorkspace } from '../context';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import { TaskDetailDrawer } from '../components/TaskDetailDrawer';
import { Field } from '../components/Field';
import { hasErrors, todayDateString, type FieldErrors } from '../utils/validate';
import type { Contact, Task } from '../types';

const STATUS_BADGE: Record<string, string> = {
  新任务: 'badge-blue',
  已接收: 'badge-purple',
  进行中: 'badge-yellow',
  已提交: 'badge-blue',
  已完成: 'badge-green',
  已取消: 'badge-gray',
};

const BOARD_COLUMNS: { status: string; hint: string }[] = [
  { status: '新任务', hint: '待接收' },
  { status: '已接收', hint: '已确认' },
  { status: '进行中', hint: '处理中' },
  { status: '已提交', hint: '待验收' },
  { status: '已完成', hint: '已交付' },
];

export function Tasks() {
  const navigate = useNavigate();
  const { refreshMe } = useWorkspace();
  const { toast } = useToast();
  const [searchParams, setSearchParams] = useSearchParams();
  const [tasks, setTasks] = useState<Task[]>([]);
  const [counts, setCounts] = useState<Record<string, number>>({});
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(true);
  const [view, setView] = useState<'list' | 'board'>(() => (localStorage.getItem('oasys_tasks_view') === 'board' ? 'board' : 'list'));
  const [dragTaskId, setDragTaskId] = useState<number | null>(null);
  const [dragOverStatus, setDragOverStatus] = useState<string | null>(null);
  const [movingId, setMovingId] = useState<number | null>(null);
  const [tab, setTab] = useState<'全部' | '未完成' | '已完成'>('全部');
  const [keyword, setKeyword] = useState('');
  const [modalOpen, setModalOpen] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [form, setForm] = useState({ title: '', description: '', assignees: '', due_date: '', type: '公事' });
  const [errors, setErrors] = useState<FieldErrors>({});
  const [contacts, setContacts] = useState<Contact[]>([]);
  const [detailId, setDetailId] = useState<number | null>(null);
  const focusId = searchParams.get('focus');

  useEffect(() => {
    api
      .contacts()
      .then((response) => setContacts(response.data || []))
      .catch(() => setContacts([]));
  }, []);

  const openModal = () => {
    setForm({ title: '', description: '', assignees: '', due_date: '', type: '公事' });
    setErrors({});
    setModalOpen(true);
  };

  const updateForm = (key: 'title' | 'description' | 'assignees' | 'due_date' | 'type', value: string) => {
    setForm((prev) => ({ ...prev, [key]: value }));
    if (errors[key]) {
      setErrors((prev) => ({ ...prev, [key]: '' }));
    }
  };

  const load = useCallback(
    async (status: string, silent = false) => {
      if (!silent) {
        setLoading(true);
      }
      try {
        const response = await api.tasks(status === '全部' ? undefined : status, 50);
        const data = response.data;
        setTasks(data?.tasks || []);
        setCounts(data?.counts || {});
        setTotal(data?.total || 0);
      } catch (error: any) {
        if (!silent) {
          toast(error?.message || '加载任务失败', 'error');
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
    load(tab);
  }, [load, tab]);

  useEffect(() => {
    localStorage.setItem('oasys_tasks_view', view);
  }, [view]);

  useEffect(() => {
    if (searchParams.get('new') === '1') {
      openModal();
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

  const moveTask = async (task: Task, targetStatus: string) => {
    if (task.status === targetStatus || movingId) {
      return;
    }
    if (task.status === '已完成') {
      toast('已完成的任务不能重新打开', 'error');
      return;
    }
    setMovingId(task.taskId);
    setTasks((prev) => prev.map((entry) => (entry.taskId === task.taskId ? { ...entry, status: targetStatus } : entry)));
    try {
      const response = await api.changeTaskStatus(task.taskId, targetStatus);
      if (!response.success) {
        toast(response.message || '更新任务状态失败', 'error');
        await load(tab, true);
        return;
      }
      toast(response.message || `任务已移动到「${targetStatus}」`, 'success');
      await load(tab, true);
      refreshMe();
    } catch (error: any) {
      toast(error?.message || '更新任务状态失败', 'error');
      await load(tab, true);
    } finally {
      setMovingId(null);
    }
  };

  const boardGroups = useMemo(() => {
    const groups: Record<string, Task[]> = {};
    BOARD_COLUMNS.forEach((column) => {
      groups[column.status] = [];
    });
    filtered.forEach((task) => {
      if (groups[task.status]) {
        groups[task.status].push(task);
      }
    });
    return groups;
  }, [filtered]);

  const otherTasks = useMemo(
    () => filtered.filter((task) => !BOARD_COLUMNS.some((column) => column.status === task.status)),
    [filtered],
  );

  const submit = async () => {
    if (submitting) return;
    const nextErrors: FieldErrors = {};
    if (!form.title.trim()) {
      nextErrors.title = '请填写任务标题';
    } else if (form.title.trim().length > 100) {
      nextErrors.title = '任务标题不能超过 100 个字';
    }
    const assignees = form.assignees
      .split(/[,，;；\s]+/)
      .map((item) => item.trim())
      .filter(Boolean);
    if (assignees.length === 0) {
      nextErrors.assignees = '请至少填写一位接收人';
    }
    if (form.due_date && form.due_date < todayDateString()) {
      nextErrors.due_date = '截止日期不能早于今天';
    }
    setErrors(nextErrors);
    if (hasErrors(nextErrors)) {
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
        <div className="row">
          <a
            className="btn"
            href={`/api/workspace/export/tasks${tab === '全部' ? '' : `?status=${encodeURIComponent(tab)}`}`}
            download
          >
            <Download size={14} /> 导出 CSV
          </a>
          <button className="btn btn-primary" onClick={openModal}>
            <Plus size={14} /> 新建任务
          </button>
        </div>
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
        <div className="row" style={{ gap: 4 }}>
          <button className={`btn btn-sm${view === 'list' ? ' btn-primary' : ''}`} onClick={() => setView('list')}>
            <List size={14} /> 列表
          </button>
          <button className={`btn btn-sm${view === 'board' ? ' btn-primary' : ''}`} onClick={() => setView('board')}>
            <SquareKanban size={14} /> 看板
          </button>
        </div>
      </div>

      {view === 'board' ? (
        loading ? (
          <div className="card">
            <div className="card-body stack">
              <div className="skeleton" style={{ height: 120 }} />
              <div className="skeleton" style={{ height: 120 }} />
            </div>
          </div>
        ) : (
          <div className="kanban">
            {BOARD_COLUMNS.map((column) => {
              const items = boardGroups[column.status] || [];
              const over = dragOverStatus === column.status;
              return (
                <div
                  key={column.status}
                  className={`kanban-col${over ? ' drag-over' : ''}`}
                  onDragOver={(event) => {
                    event.preventDefault();
                    if (dragOverStatus !== column.status) {
                      setDragOverStatus(column.status);
                    }
                  }}
                  onDragLeave={(event) => {
                    if (!event.currentTarget.contains(event.relatedTarget as Node)) {
                      setDragOverStatus(null);
                    }
                  }}
                  onDrop={(event) => {
                    event.preventDefault();
                    const raw = event.dataTransfer.getData('text/plain');
                    const id = Number(raw || dragTaskId || 0);
                    const task = tasks.find((entry) => entry.taskId === id);
                    setDragOverStatus(null);
                    setDragTaskId(null);
                    if (task) {
                      moveTask(task, column.status);
                    }
                  }}
                >
                  <div className="kanban-col-head">
                    <span className={`badge ${STATUS_BADGE[column.status] || 'badge-gray'}`}>{column.status}</span>
                    <span className="muted" style={{ fontSize: 12 }}>
                      {column.hint}
                    </span>
                    <span className="kanban-count">{items.length}</span>
                  </div>
                  <div className="kanban-col-body">
                    {items.length === 0 ? (
                      <div className="kanban-empty">拖动任务到此列</div>
                    ) : (
                      items.map((task) => (
                        <div
                          key={task.taskId}
                          id={`task-${task.taskId}`}
                          className={`kanban-card${dragTaskId === task.taskId ? ' dragging' : ''}${
                            movingId === task.taskId ? ' moving' : ''
                          }`}
                          draggable={task.status !== '已完成' && movingId !== task.taskId}
                          onDragStart={(event) => {
                            event.dataTransfer.setData('text/plain', String(task.taskId));
                            event.dataTransfer.effectAllowed = 'move';
                            setDragTaskId(task.taskId);
                          }}
                          onDragEnd={() => {
                            setDragTaskId(null);
                            setDragOverStatus(null);
                          }}
                        >
                          <div className="kanban-card-title kanban-card-link" title="查看任务详情" onClick={() => setDetailId(task.taskId)}>
                            {task.title}
                          </div>
                          <div className="row" style={{ gap: 6, flexWrap: 'wrap' }}>
                            <span className="badge badge-gray">{task.type}</span>
                            {task.overdue && (
                              <span className="badge badge-red">
                                <AlertTriangle size={11} /> 已逾期
                              </span>
                            )}
                          </div>
                          <div className="kanban-card-meta">
                            <span className="row">
                              <User size={12} /> {task.assignees}
                            </span>
                            <span className="row">
                              <Clock size={12} /> {task.endTime || '未设置'}
                            </span>
                          </div>
                        </div>
                      ))
                    )}
                  </div>
                </div>
              );
            })}
            {otherTasks.length > 0 && (
              <div className="kanban-col">
                <div className="kanban-col-head">
                  <span className="badge badge-gray">已取消</span>
                  <span className="kanban-count">{otherTasks.length}</span>
                </div>
                <div className="kanban-col-body">
                  {otherTasks.map((task) => (
                    <div key={task.taskId} id={`task-${task.taskId}`} className="kanban-card">
                      <div className="kanban-card-title kanban-card-link" title="查看任务详情" onClick={() => setDetailId(task.taskId)}>
                        {task.title}
                      </div>
                      <div className="kanban-card-meta">
                        <span className="row">
                          <User size={12} /> {task.assignees}
                        </span>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            )}
          </div>
        )
      ) : (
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
                  <button className="btn btn-sm" onClick={() => setDetailId(task.taskId)}>
                    <Eye size={13} /> 详情
                  </button>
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
      )}

      {detailId !== null && (
        <TaskDetailDrawer taskId={detailId} onClose={() => setDetailId(null)} onChanged={() => load(tab, true)} />
      )}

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
          <Field label="任务标题" required error={errors.title}>
            <input
              className={`input${errors.title ? ' is-invalid' : ''}`}
              placeholder="例如：整理 Q1 客户反馈"
              value={form.title}
              autoFocus
              maxLength={100}
              aria-invalid={!!errors.title}
              onChange={(event) => updateForm('title', event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') {
                  event.preventDefault();
                  submit();
                }
              }}
            />
          </Field>
          <Field label="任务描述">
            <textarea
              className="textarea"
              placeholder="补充任务背景、交付标准或注意事项"
              value={form.description}
              onChange={(event) => updateForm('description', event.target.value)}
            />
          </Field>
          <Field
            label="接收人（账号或姓名，多个用逗号分隔）"
            required
            error={errors.assignees}
            hint="可从通讯录中选择，输入多个时用逗号或空格分隔"
          >
            <input
              className={`input${errors.assignees ? ' is-invalid' : ''}`}
              list="task-assignees"
              placeholder="例如：soli, 红之花"
              value={form.assignees}
              aria-invalid={!!errors.assignees}
              onChange={(event) => updateForm('assignees', event.target.value)}
            />
            <datalist id="task-assignees">
              {contacts.map((contact) => (
                <option key={contact.username || contact.name} value={contact.username || contact.name}>
                  {contact.name}
                  {contact.dept ? `（${contact.dept}）` : ''}
                </option>
              ))}
            </datalist>
          </Field>
          <div className="field-row">
            <Field label="截止日期" error={errors.due_date}>
              <input
                className={`input${errors.due_date ? ' is-invalid' : ''}`}
                type="date"
                min={todayDateString()}
                value={form.due_date}
                aria-invalid={!!errors.due_date}
                onChange={(event) => updateForm('due_date', event.target.value)}
              />
            </Field>
            <Field label="任务类型">
              <select className="select" value={form.type} onChange={(event) => updateForm('type', event.target.value)}>
                <option value="公事">公事</option>
                <option value="私事">私事</option>
              </select>
            </Field>
          </div>
        </Modal>
      )}
    </div>
  );
}
