import { useCallback, useEffect, useState } from 'react';
import {
  CalendarRange,
  CheckCircle2,
  Clock,
  ListChecks,
  Loader2,
  Pencil,
  Plus,
  RefreshCw,
  RotateCcw,
  Trash2,
  XCircle,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import { Field } from '../components/Field';
import { hasErrors, type FieldErrors } from '../utils/validate';
import type { PlanItem } from '../types';

const STATUS_BADGE: Record<number, string> = {
  17: 'badge-yellow',
  18: 'badge-green',
  19: 'badge-gray',
};

const FILTERS = [
  { key: undefined, label: '全部' },
  { key: 17, label: '未完成' },
  { key: 18, label: '已完成' },
  { key: 19, label: '已取消' },
];

export function Plans() {
  const { toast } = useToast();
  const [plans, setPlans] = useState<PlanItem[]>([]);
  const [statusFilter, setStatusFilter] = useState<number | undefined>(undefined);
  const [loading, setLoading] = useState(true);
  const [editorOpen, setEditorOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [title, setTitle] = useState('');
  const [content, setContent] = useState('');
  const [summary, setSummary] = useState('');
  const [label, setLabel] = useState('');
  const [startTime, setStartTime] = useState('');
  const [endTime, setEndTime] = useState('');
  const [saving, setSaving] = useState(false);
  const [errors, setErrors] = useState<FieldErrors>({});

  const load = useCallback(
    async (nextStatus = statusFilter) => {
      setLoading(true);
      try {
        const response = await api.plans(nextStatus);
        setPlans(response.plans || []);
      } catch (error: any) {
        toast(error?.message || '加载计划失败', 'error');
      } finally {
        setLoading(false);
      }
    },
    [statusFilter, toast],
  );

  useEffect(() => {
    load();
  }, [load]);

  const openCreate = () => {
    setEditingId(null);
    setTitle('');
    setContent('');
    setSummary('');
    setLabel('');
    const today = new Date();
    const weekLater = new Date(today.getTime() + 7 * 24 * 3600 * 1000);
    setStartTime(today.toISOString().slice(0, 10));
    setEndTime(weekLater.toISOString().slice(0, 10));
    setErrors({});
    setEditorOpen(true);
  };

  const openEdit = (plan: PlanItem) => {
    setEditingId(plan.id);
    setTitle(plan.title || '');
    setContent(plan.content || '');
    setSummary(plan.summary || '');
    setLabel(plan.label || '');
    setStartTime(plan.startTime ? plan.startTime.slice(0, 10) : '');
    setEndTime(plan.endTime ? plan.endTime.slice(0, 10) : '');
    setErrors({});
    setEditorOpen(true);
  };

  const savePlan = async () => {
    if (saving) return;
    const nextErrors: FieldErrors = {};
    if (!title.trim()) {
      nextErrors.title = '请填写计划标题';
    }
    if (startTime && endTime && endTime < startTime) {
      nextErrors.endTime = '结束日期不能早于开始日期';
    }
    setErrors(nextErrors);
    if (hasErrors(nextErrors)) {
      return;
    }
    setSaving(true);
    try {
      const body = { title: title.trim(), content, summary, label, startTime, endTime };
      const response = editingId ? await api.updatePlan(editingId, body) : await api.createPlan(body);
      if (!response.success) {
        toast(response.message || '保存失败', 'error');
        return;
      }
      toast('计划已保存', 'success');
      setEditorOpen(false);
      load();
    } catch (error: any) {
      toast(error?.message || '保存失败', 'error');
    } finally {
      setSaving(false);
    }
  };

  const changeStatus = async (plan: PlanItem, statusId: number) => {
    try {
      await api.planStatus(plan.id, statusId);
      toast(statusId === 18 ? '计划已完成' : statusId === 19 ? '计划已取消' : '已恢复为未完成', 'success');
      load();
    } catch (error: any) {
      toast(error?.message || '操作失败', 'error');
    }
  };

  const removePlan = async (plan: PlanItem) => {
    try {
      await api.deletePlan(plan.id);
      toast('计划已删除', 'success');
      load();
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">计划</h1>
          <div className="page-desc">周计划、月计划与阶段目标，跟踪完成进度</div>
        </div>
        <div className="row">
          <button className="btn" onClick={() => load()} disabled={loading}>
            <RefreshCw size={14} className={loading ? 'spin' : ''} /> 刷新
          </button>
          <button className="btn btn-primary" onClick={openCreate}>
            <Plus size={14} /> 新建计划
          </button>
        </div>
      </div>

      <div className="tabs">
        {FILTERS.map((filter) => (
          <button
            key={String(filter.key)}
            className={`tab ${statusFilter === filter.key ? 'active' : ''}`}
            onClick={() => {
              setStatusFilter(filter.key);
              load(filter.key);
            }}
          >
            {filter.label}
          </button>
        ))}
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <ListChecks size={15} /> 我的计划
            <span className="badge badge-gray">{plans.length} 条</span>
          </div>
        </div>
        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 64 }} />
            <div className="skeleton" style={{ height: 64 }} />
          </div>
        ) : plans.length === 0 ? (
          <div className="empty">
            <div className="empty-icon">
              <CalendarRange size={20} />
            </div>
            <div className="empty-title">还没有计划</div>
            <div className="empty-desc">点击「新建计划」规划下一阶段的工作</div>
          </div>
        ) : (
          <div className="list">
            {plans.map((plan) => (
              <div className="list-item" key={plan.id}>
                <div className="list-main">
                  <div className="list-title">
                    {plan.title}
                    <span className={`badge ${STATUS_BADGE[plan.statusId || 17] || 'badge-gray'}`}>{plan.statusName || '未完成'}</span>
                    {plan.label && <span className="badge badge-blue">{plan.label}</span>}
                  </div>
                  <div className="list-meta">
                    <span className="row">
                      <Clock size={12} /> {plan.startTime} ~ {plan.endTime}
                    </span>
                  </div>
                  {plan.content && <div className="list-desc">{plan.content}</div>}
                  {plan.summary && <div className="list-desc">总结：{plan.summary}</div>}
                </div>
                <div className="list-actions">
                  {plan.statusId !== 18 && (
                    <button className="btn btn-sm btn-success" onClick={() => changeStatus(plan, 18)}>
                      <CheckCircle2 size={13} /> 完成
                    </button>
                  )}
                  {plan.statusId === 18 && (
                    <button className="btn btn-sm" onClick={() => changeStatus(plan, 17)}>
                      <RotateCcw size={13} /> 恢复
                    </button>
                  )}
                  {plan.statusId !== 19 && (
                    <button className="btn btn-sm" onClick={() => changeStatus(plan, 19)}>
                      <XCircle size={13} /> 取消
                    </button>
                  )}
                  <button className="icon-btn" onClick={() => openEdit(plan)} aria-label="编辑计划">
                    <Pencil size={15} />
                  </button>
                  <button className="icon-btn" onClick={() => removePlan(plan)} aria-label="删除计划">
                    <Trash2 size={15} />
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {editorOpen && (
        <Modal
          title={editingId ? '编辑计划' : '新建计划'}
          onClose={() => setEditorOpen(false)}
          footer={
            <>
              <button className="btn" onClick={() => setEditorOpen(false)} disabled={saving}>
                取消
              </button>
              <button className="btn btn-primary" onClick={savePlan} disabled={saving}>
                {saving ? <Loader2 size={14} className="spin" /> : null} 保存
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
            <div className="row" style={{ gap: 12 }}>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">开始日期</label>
                <input className="input" type="date" value={startTime} onChange={(event) => setStartTime(event.target.value)} />
              </div>
              <Field label="结束日期" error={errors.endTime} style={{ flex: 1 }}>
                <input
                  className={`input${errors.endTime ? ' is-invalid' : ''}`}
                  type="date"
                  min={startTime || undefined}
                  value={endTime}
                  aria-invalid={!!errors.endTime}
                  onChange={(event) => {
                    setEndTime(event.target.value);
                    if (errors.endTime) setErrors((prev) => ({ ...prev, endTime: '' }));
                  }}
                />
              </Field>
            </div>
            <div className="field">
              <label className="field-label">标签</label>
              <input className="input" placeholder="例如：季度目标 / 学习 / 项目" value={label} onChange={(event) => setLabel(event.target.value)} />
            </div>
            <div className="field">
              <label className="field-label">计划内容</label>
              <textarea className="textarea" rows={6} value={content} onChange={(event) => setContent(event.target.value)} />
            </div>
            {editingId && (
              <div className="field">
                <label className="field-label">计划总结</label>
                <textarea className="textarea" rows={3} value={summary} onChange={(event) => setSummary(event.target.value)} />
              </div>
            )}
          </div>
        </Modal>
      )}
    </div>
  );
}
