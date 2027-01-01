import { useCallback, useEffect, useMemo, useState } from 'react';
import { CalendarClock, Check, Clock, Loader2, Plus, RefreshCw, X } from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import { Field } from '../components/Field';
import { hasErrors, type FieldErrors } from '../utils/validate';
import type { AttendanceData, AttendanceFixItem, AttendanceFixResponse } from '../types';

const STATUS_BADGE: Record<string, string> = {
  正常: 'badge-green',
  迟到: 'badge-yellow',
  早退: 'badge-yellow',
  旷工: 'badge-red',
  请假: 'badge-blue',
  出差: 'badge-purple',
};

const FIX_STATUS_BADGE: Record<string, string> = {
  pending: 'badge-yellow',
  approved: 'badge-green',
  rejected: 'badge-red',
};

function currentMonth() {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`;
}

function monthRange(month: string): [string, string] {
  const [year, mon] = month.split('-').map(Number);
  const lastDay = new Date(year, mon, 0).getDate();
  return [`${month}-01`, `${month}-${String(lastDay).padStart(2, '0')}`];
}

function toDateStr(date: Date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

export function Attendance() {
  const { toast } = useToast();
  const [month, setMonth] = useState(currentMonth());
  const [data, setData] = useState<AttendanceData | null>(null);
  const [loading, setLoading] = useState(true);
  const [fixes, setFixes] = useState<AttendanceFixResponse | null>(null);
  const [fixesLoading, setFixesLoading] = useState(true);
  const [modalOpen, setModalOpen] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [form, setForm] = useState({
    fixDate: toDateStr(new Date(Date.now() - 24 * 3600 * 1000)),
    fixTime: '09:00',
    fixType: '上班',
    reason: '',
  });
  const [errors, setErrors] = useState<FieldErrors>({});
  const [approving, setApproving] = useState<{ item: AttendanceFixItem; pass: boolean } | null>(null);
  const [approveComment, setApproveComment] = useState('');
  const [approvingBusy, setApprovingBusy] = useState(false);
  const [busyId, setBusyId] = useState<number | null>(null);

  const load = useCallback(async (selectedMonth: string) => {
    setLoading(true);
    try {
      const [start, end] = monthRange(selectedMonth);
      const response = await api.attendance(start, end);
      setData(response.data || null);
    } catch (error: any) {
      toast(error?.message || '加载考勤失败', 'error');
    } finally {
      setLoading(false);
    }
  }, [toast]);

  const loadFixes = useCallback(async (silent = false) => {
    if (!silent) {
      setFixesLoading(true);
    }
    try {
      const response = await api.attendanceFixes();
      if (response.success) {
        setFixes(response);
      }
    } catch (error: any) {
      if (!silent) {
        toast(error?.message || '加载补卡申请失败', 'error');
      }
    } finally {
      if (!silent) {
        setFixesLoading(false);
      }
    }
  }, [toast]);

  useEffect(() => {
    load(month);
  }, [load, month]);

  useEffect(() => {
    loadFixes();
  }, [loadFixes]);

  const summaryEntries = useMemo(() => {
    const summary = data?.summary || {};
    const order = ['正常', '迟到', '早退', '旷工', '请假', '出差'];
    const keys = Array.from(new Set([...order, ...Object.keys(summary)]));
    return keys.map((key) => ({ key, value: summary[key] || 0 }));
  }, [data]);

  const openModal = () => {
    setForm({ fixDate: toDateStr(new Date(Date.now() - 24 * 3600 * 1000)), fixTime: '09:00', fixType: '上班', reason: '' });
    setErrors({});
    setModalOpen(true);
  };

  const updateForm = (patch: Partial<typeof form>) => {
    setForm((prev) => ({ ...prev, ...patch }));
    const keys = Object.keys(patch) as (keyof typeof form)[];
    if (keys.some((key) => errors[key])) {
      setErrors((prev) => {
        const next = { ...prev };
        keys.forEach((key) => delete next[key]);
        return next;
      });
    }
  };

  const submitFix = async () => {
    if (submitting) return;
    const today = toDateStr(new Date());
    const minDate = toDateStr(new Date(Date.now() - 30 * 24 * 3600 * 1000));
    const nextErrors: FieldErrors = {};
    if (!form.fixDate) {
      nextErrors.fixDate = '请选择补卡日期';
    } else if (form.fixDate > today) {
      nextErrors.fixDate = '补卡日期不能晚于今天';
    } else if (form.fixDate < minDate) {
      nextErrors.fixDate = '只能为最近 30 天内的日期补卡';
    }
    if (!form.fixTime) {
      nextErrors.fixTime = '请选择补卡时间';
    }
    if (!form.reason.trim()) {
      nextErrors.reason = '请填写补卡原因';
    } else if (form.reason.trim().length > 500) {
      nextErrors.reason = '补卡原因不能超过 500 个字';
    }
    setErrors(nextErrors);
    if (hasErrors(nextErrors)) {
      return;
    }
    setSubmitting(true);
    try {
      const response = await api.submitAttendanceFix({
        fixDate: form.fixDate,
        fixTime: form.fixTime,
        fixType: form.fixType,
        reason: form.reason.trim(),
      });
      if (!response.success) {
        toast(response.message || '提交补卡申请失败', 'error');
        return;
      }
      toast(response.message || '补卡申请已提交', 'success');
      setModalOpen(false);
      await loadFixes(true);
    } catch (error: any) {
      toast(error?.message || '提交补卡申请失败', 'error');
    } finally {
      setSubmitting(false);
    }
  };

  const cancelFix = async (item: AttendanceFixItem) => {
    if (!window.confirm(`确定撤回 ${item.fixDate} ${item.fixType} 的补卡申请吗？`)) {
      return;
    }
    setBusyId(item.id);
    try {
      const response = await api.cancelAttendanceFix(item.id);
      if (!response.success) {
        toast(response.message || '撤回失败', 'error');
        return;
      }
      toast(response.message || '补卡申请已撤回', 'success');
      await loadFixes(true);
    } catch (error: any) {
      toast(error?.message || '撤回失败', 'error');
    } finally {
      setBusyId(null);
    }
  };

  const openApprove = (item: AttendanceFixItem, pass: boolean) => {
    setApproving({ item, pass });
    setApproveComment('');
  };

  const confirmApprove = async () => {
    if (!approving || approvingBusy) return;
    setApprovingBusy(true);
    try {
      const response = await api.approveAttendanceFix(approving.item.id, approving.pass, approveComment.trim());
      if (!response.success) {
        toast(response.message || '审批失败', 'error');
        return;
      }
      toast(response.message || (approving.pass ? '已通过补卡申请' : '已驳回补卡申请'), 'success');
      setApproving(null);
      await loadFixes(true);
    } catch (error: any) {
      toast(error?.message || '审批失败', 'error');
    } finally {
      setApprovingBusy(false);
    }
  };

  const myItems = fixes?.items || [];
  const pendingApprovals = fixes?.pendingApprovals || [];
  const processedApprovals = fixes?.processedApprovals || [];

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">考勤</h1>
          <div className="page-desc">{data?.range ? `统计范围：${data.range}` : '查看考勤记录与统计'}</div>
        </div>
        <div className="row">
          <input className="input" type="month" style={{ width: 160 }} value={month} onChange={(event) => setMonth(event.target.value)} />
          <button className="btn" onClick={() => Promise.all([load(month), loadFixes()])} disabled={loading || fixesLoading}>
            <RefreshCw size={14} className={loading || fixesLoading ? 'spin' : ''} /> 刷新
          </button>
          <button className="btn btn-primary" onClick={openModal}>
            <Plus size={14} /> 补卡申请
          </button>
        </div>
      </div>

      <div className="stat-grid" style={{ gridTemplateColumns: 'repeat(6, 1fr)' }}>
        {summaryEntries.map((entry) => (
          <div className="card stat-card" key={entry.key} style={{ cursor: 'default' }}>
            <div className="stat-label">{entry.key}</div>
            <div className="stat-value" style={{ fontSize: 24 }}>
              {entry.value}
            </div>
          </div>
        ))}
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <Clock size={15} /> 考勤明细
          </div>
          <span className="badge badge-gray">{data?.records?.length || 0} 条</span>
        </div>
        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 44 }} />
            <div className="skeleton" style={{ height: 44 }} />
          </div>
        ) : !data?.records?.length ? (
          <div className="empty">
            <div className="empty-icon">
              <Clock size={20} />
            </div>
            <div className="empty-title">本月暂无考勤记录</div>
            <div className="empty-desc">切换月份查看其他时间的考勤</div>
          </div>
        ) : (
          <div className="list">
            {data.records.map((record, index) => (
              <div className="list-item" key={index}>
                <div className="list-main">
                  <div className="list-title">
                    {record.date}
                    <span className={`badge ${STATUS_BADGE[record.status] || 'badge-gray'}`}>{record.status}</span>
                    <span className="badge badge-gray">{record.type}</span>
                  </div>
                  <div className="list-meta">
                    <span>打卡时间：{record.time || '—'}</span>
                    {record.remark && <span>备注：{record.remark}</span>}
                  </div>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {fixes?.canApprove && (
        <div className="card mt-16">
          <div className="card-header">
            <div className="card-title">
              <CalendarClock size={15} /> 待我审批的补卡
            </div>
            <span className={`badge ${pendingApprovals.length ? 'badge-yellow' : 'badge-gray'}`}>
              {pendingApprovals.length} 条待处理
            </span>
          </div>
          <div className="card-body stack">
            {pendingApprovals.length === 0 ? (
              <div className="muted">当前没有待审批的补卡申请</div>
            ) : (
              pendingApprovals.map((item) => (
                <div className="report-item" key={item.id}>
                  <div className="row-between">
                    <div className="row" style={{ gap: 6, flexWrap: 'wrap' }}>
                      <span className="report-item-title">{item.applicant || '成员'}</span>
                      {item.dept && <span className="muted">{item.dept}</span>}
                      <span className="badge badge-blue">{item.fixType}</span>
                      <span className="muted">
                        {item.fixDate} {item.fixTime}
                      </span>
                    </div>
                    <div className="row" style={{ gap: 6 }}>
                      <button className="btn btn-sm btn-success" onClick={() => openApprove(item, true)}>
                        <Check size={13} /> 通过
                      </button>
                      <button className="btn btn-sm btn-danger" onClick={() => openApprove(item, false)}>
                        <X size={13} /> 驳回
                      </button>
                    </div>
                  </div>
                  <div className="muted">补卡原因：{item.reason}</div>
                  <div className="muted" style={{ fontSize: 11 }}>
                    提交于 {item.createdAt}
                  </div>
                </div>
              ))
            )}
            {processedApprovals.length > 0 && (
              <>
                <div className="card-title" style={{ marginTop: 8 }}>
                  最近已处理
                </div>
                {processedApprovals.map((item) => (
                  <div className="report-item" key={item.id}>
                    <div className="row-between">
                      <div className="row" style={{ gap: 6, flexWrap: 'wrap' }}>
                        <span className="report-item-title">{item.applicant || '成员'}</span>
                        <span className="badge badge-blue">{item.fixType}</span>
                        <span className="muted">
                          {item.fixDate} {item.fixTime}
                        </span>
                      </div>
                      <span className={`badge ${FIX_STATUS_BADGE[item.status] || 'badge-gray'}`}>{item.statusLabel}</span>
                    </div>
                    <div className="muted">
                      审批人 {item.approverName || '—'}
                      {item.approvedAt ? ` · ${item.approvedAt}` : ''}
                      {item.approveComment ? ` · 意见：${item.approveComment}` : ''}
                    </div>
                  </div>
                ))}
              </>
            )}
          </div>
        </div>
      )}

      <div className="card mt-16">
        <div className="card-header">
          <div className="card-title">
            <CalendarClock size={15} /> 我的补卡申请
          </div>
          <span className="badge badge-gray">
            {myItems.length} 条{fixes?.pendingCount ? ` · ${fixes.pendingCount} 条待审批` : ''}
          </span>
        </div>
        <div className="card-body stack">
          {fixesLoading ? (
            <div className="skeleton" style={{ height: 56 }} />
          ) : myItems.length === 0 ? (
            <div className="muted">还没有补卡申请，忘记打卡时点击右上角「补卡申请」提交，管理员审批后生效</div>
          ) : (
            myItems.map((item) => (
              <div className="report-item" key={item.id}>
                <div className="row-between">
                  <div className="row" style={{ gap: 6, flexWrap: 'wrap' }}>
                    <span className="report-item-title">
                      {item.fixDate} {item.fixTime}
                    </span>
                    <span className="badge badge-blue">{item.fixType}</span>
                    <span className={`badge ${FIX_STATUS_BADGE[item.status] || 'badge-gray'}`}>{item.statusLabel}</span>
                  </div>
                  {item.status === 'pending' && (
                    <button className="btn btn-sm" onClick={() => cancelFix(item)} disabled={busyId === item.id}>
                      {busyId === item.id ? <Loader2 size={13} className="spin" /> : null} 撤回
                    </button>
                  )}
                </div>
                <div className="muted">原因：{item.reason}</div>
                <div className="muted" style={{ fontSize: 11 }}>
                  提交于 {item.createdAt}
                  {item.approverName ? ` · 审批人 ${item.approverName}${item.approvedAt ? ` · ${item.approvedAt}` : ''}` : ''}
                  {item.approveComment ? ` · 意见：${item.approveComment}` : ''}
                </div>
              </div>
            ))
          )}
        </div>
      </div>

      {modalOpen && (
        <Modal
          title="补卡申请"
          onClose={() => setModalOpen(false)}
          footer={
            <>
              <button className="btn" onClick={() => setModalOpen(false)} disabled={submitting}>
                取消
              </button>
              <button className="btn btn-primary" onClick={submitFix} disabled={submitting}>
                {submitting ? '提交中...' : '提交申请'}
              </button>
            </>
          }
        >
          <div className="field-row">
            <Field label="补卡日期" required error={errors.fixDate} hint="只能为最近 30 天内的日期补卡">
              <input
                className={`input${errors.fixDate ? ' is-invalid' : ''}`}
                type="date"
                max={toDateStr(new Date())}
                value={form.fixDate}
                aria-invalid={!!errors.fixDate}
                onChange={(event) => updateForm({ fixDate: event.target.value })}
              />
            </Field>
            <Field label="补卡时间" required error={errors.fixTime}>
              <input
                className={`input${errors.fixTime ? ' is-invalid' : ''}`}
                type="time"
                value={form.fixTime}
                aria-invalid={!!errors.fixTime}
                onChange={(event) => updateForm({ fixTime: event.target.value })}
              />
            </Field>
          </div>
          <Field label="补卡类型">
            <select className="select" value={form.fixType} onChange={(event) => updateForm({ fixType: event.target.value })}>
              <option value="上班">上班打卡</option>
              <option value="下班">下班打卡</option>
            </select>
          </Field>
          <Field label="补卡原因" required error={errors.reason} hint="例如忘记打卡、设备故障、外出办事">
            <textarea
              className={`textarea${errors.reason ? ' is-invalid' : ''}`}
              placeholder="说明未能打卡的原因，便于管理员审批"
              value={form.reason}
              maxLength={500}
              aria-invalid={!!errors.reason}
              onChange={(event) => updateForm({ reason: event.target.value })}
            />
          </Field>
        </Modal>
      )}

      {approving && (
        <Modal
          title={approving.pass ? '通过补卡申请' : '驳回补卡申请'}
          onClose={() => setApproving(null)}
          footer={
            <>
              <button className="btn" onClick={() => setApproving(null)} disabled={approvingBusy}>
                取消
              </button>
              <button
                className={`btn ${approving.pass ? 'btn-primary' : 'btn-danger'}`}
                onClick={confirmApprove}
                disabled={approvingBusy}
              >
                {approvingBusy ? '提交中...' : approving.pass ? '确认通过' : '确认驳回'}
              </button>
            </>
          }
        >
          <div className="stack">
            <div className="report-item">
              <div className="row" style={{ gap: 6, flexWrap: 'wrap' }}>
                <span className="report-item-title">{approving.item.applicant || '成员'}</span>
                {approving.item.dept && <span className="muted">{approving.item.dept}</span>}
                <span className="badge badge-blue">{approving.item.fixType}</span>
                <span className="muted">
                  {approving.item.fixDate} {approving.item.fixTime}
                </span>
              </div>
              <div className="muted">原因：{approving.item.reason}</div>
            </div>
            <Field label="审批意见（可选）">
              <textarea
                className="textarea"
                placeholder={approving.pass ? '例如：情况属实，同意补卡' : '例如：缺少证明材料，请补充后重新提交'}
                value={approveComment}
                maxLength={255}
                onChange={(event) => setApproveComment(event.target.value)}
              />
            </Field>
          </div>
        </Modal>
      )}
    </div>
  );
}
