import { useCallback, useEffect, useState } from 'react';
import {
  AlertTriangle,
  BookOpen,
  Check,
  CheckSquare,
  ClipboardCheck,
  Clock,
  FileText,
  GitBranch,
  Loader2,
  ShieldCheck,
  Sparkles,
  Square,
  User,
  X,
} from 'lucide-react';
import { api } from '../api';
import { useWorkspace } from '../context';
import { useToast } from '../components/Toast';
import { Drawer, Modal } from '../components/Modal';
import { Markdown } from '../components/Markdown';
import { FlowTimeline } from '../components/FlowTimeline';
import type { Approval, CopilotResult, FlowDetail, ReviewItem, SmartFormResult } from '../types';

const STATUS_BADGE: Record<string, string> = {
  未处理: 'badge-yellow',
  处理中: 'badge-blue',
  已批准: 'badge-green',
  未通过: 'badge-red',
};

const RISK_BADGE: Record<string, string> = {
  低: 'badge-green',
  中: 'badge-yellow',
  高: 'badge-red',
};

export function Approvals() {
  const { refreshMe } = useWorkspace();
  const { toast } = useToast();
  const [tab, setTab] = useState<'pending' | 'mine'>('pending');
  const [pending, setPending] = useState<Approval[]>([]);
  const [mine, setMine] = useState<Approval[]>([]);
  const [loading, setLoading] = useState(true);
  const [copilotOpen, setCopilotOpen] = useState(false);
  const [copilotLoading, setCopilotLoading] = useState(false);
  const [copilot, setCopilot] = useState<CopilotResult | null>(null);
  const [copilotTarget, setCopilotTarget] = useState<Approval | null>(null);
  const [decisionTarget, setDecisionTarget] = useState<Approval | null>(null);
  const [decision, setDecision] = useState<'批准' | '驳回'>('批准');
  const [advice, setAdvice] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [smartOpen, setSmartOpen] = useState(false);
  const [smartText, setSmartText] = useState('');
  const [smartType, setSmartType] = useState<'auto' | 'expense' | 'leave' | 'task' | 'schedule'>('auto');
  const [smartLoading, setSmartLoading] = useState(false);
  const [smartSubmitting, setSmartSubmitting] = useState(false);
  const [smartResult, setSmartResult] = useState<SmartFormResult | null>(null);
  const [smartFields, setSmartFields] = useState<Record<string, any>>({});
  const [selected, setSelected] = useState<number[]>([]);
  const [batchOpen, setBatchOpen] = useState(false);
  const [batchDecision, setBatchDecision] = useState<'批准' | '驳回'>('批准');
  const [batchAdvice, setBatchAdvice] = useState('');
  const [batchSubmitting, setBatchSubmitting] = useState(false);
  const [flowOpen, setFlowOpen] = useState(false);
  const [flowLoading, setFlowLoading] = useState(false);
  const [flowDetail, setFlowDetail] = useState<FlowDetail | null>(null);
  const [flowReviews, setFlowReviews] = useState<ReviewItem[]>([]);

  const openSmartForm = () => {
    setSmartOpen(true);
    setSmartResult(null);
    setSmartFields({});
  };

  const runSmartExtract = async () => {
    if (!smartText.trim() || smartLoading) {
      return;
    }
    setSmartLoading(true);
    try {
      const response = await api.smartForm(smartText.trim(), smartType);
      setSmartResult(response);
      setSmartFields({ ...(response.fields || {}) });
    } catch (error: any) {
      toast(error?.message || '智能解析失败', 'error');
    } finally {
      setSmartLoading(false);
    }
  };

  const updateSmartField = (key: string, value: any) => {
    setSmartFields((prev) => ({ ...prev, [key]: value }));
  };

  const submitSmartForm = async () => {
    if (!smartResult || smartSubmitting) {
      return;
    }
    setSmartSubmitting(true);
    try {
      let response;
      const fields = smartFields;
      switch (smartResult.type) {
        case 'leave':
          response = await api.leave({
            leave_type: fields.leave_type,
            start_time: fields.start_time,
            end_time: fields.end_time,
            days: fields.days != null && fields.days !== '' ? Number(fields.days) : undefined,
            reason: fields.reason,
          });
          break;
        case 'task':
          response = await api.createTask({
            title: fields.title,
            assignees: Array.isArray(fields.assignees)
              ? fields.assignees
              : String(fields.assignees || '')
                  .split(/[,，、\s]+/)
                  .filter(Boolean),
            description: fields.description,
            due_date: fields.due_date,
            type: fields.type,
          });
          break;
        case 'schedule':
          response = await api.createSchedule({
            title: fields.title,
            start_time: fields.start_time,
            end_time: fields.end_time,
            description: fields.description,
            priority: fields.priority,
            remind: fields.remind !== false,
          });
          break;
        default:
          response = await api.expense({
            title: fields.title,
            amount: fields.amount != null && fields.amount !== '' ? Number(fields.amount) : undefined,
            reason: fields.reason,
            expense_type: fields.expense_type,
            invoices: fields.invoices != null && fields.invoices !== '' ? Number(fields.invoices) : undefined,
          });
          break;
      }
      if (!response.success) {
        toast(response.error || '提交失败', 'error');
        return;
      }
      toast(response.summary || '申请已提交', 'success');
      setSmartOpen(false);
      setSmartText('');
      setSmartResult(null);
      setSmartFields({});
      await load();
      refreshMe();
    } catch (error: any) {
      toast(error?.message || '提交失败', 'error');
    } finally {
      setSmartSubmitting(false);
    }
  };

  const smartField = (key: string, label: string, type: 'text' | 'number' | 'textarea' | 'select' | 'date' = 'text', options?: string[]) => (
    <div className="field" key={key}>
      <label className="field-label">{label}</label>
      {type === 'textarea' ? (
        <textarea
          className="textarea"
          value={smartFields[key] ?? ''}
          onChange={(event) => updateSmartField(key, event.target.value)}
        />
      ) : type === 'select' ? (
        <select
          className="select"
          value={smartFields[key] ?? ''}
          onChange={(event) => updateSmartField(key, event.target.value)}
        >
          {(options || []).map((option) => (
            <option key={option} value={option}>
              {option}
            </option>
          ))}
        </select>
      ) : (
        <input
          className="input"
          type={type === 'number' ? 'number' : type === 'date' ? 'date' : 'text'}
          value={smartFields[key] ?? ''}
          onChange={(event) => updateSmartField(key, event.target.value)}
        />
      )}
    </div>
  );

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [pendingResponse, mineResponse] = await Promise.all([api.approvals('pending'), api.approvals('mine')]);
      const nextPending = (pendingResponse.data as Approval[]) || [];
      setPending(nextPending);
      setSelected((prev) => prev.filter((id) => nextPending.some((item) => item.processId === id)));
      setMine((mineResponse.data?.processes as Approval[]) || []);
    } catch (error: any) {
      toast(error?.message || '加载审批失败', 'error');
    } finally {
      setLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    load();
  }, [load]);

  const openCopilot = async (approval: Approval) => {
    setCopilotTarget(approval);
    setCopilotOpen(true);
    setCopilot(null);
    setCopilotLoading(true);
    try {
      const response = await api.copilot(approval.processId);
      setCopilot(response);
    } catch (error: any) {
      setCopilot({ success: false, processId: approval.processId, message: error?.message || 'AI 预审失败' });
    } finally {
      setCopilotLoading(false);
    }
  };

  const openDecision = (approval: Approval, nextDecision: '批准' | '驳回', draft?: string) => {
    setDecisionTarget(approval);
    setDecision(nextDecision);
    setAdvice(draft || (nextDecision === '批准' ? '同意。' : '请补充相关材料后再提交。'));
    setCopilotOpen(false);
  };

  const submitDecision = async () => {
    if (!decisionTarget) return;
    setSubmitting(true);
    try {
      const response = await api.decide(decisionTarget.processId, decision, advice.trim() || decision);
      if (!response.success) {
        toast(response.error || '审批失败', 'error');
        return;
      }
      toast(response.summary || '审批完成', 'success');
      setDecisionTarget(null);
      await load();
      refreshMe();
    } catch (error: any) {
      toast(error?.message || '审批失败', 'error');
    } finally {
      setSubmitting(false);
    }
  };

  const toggleSelect = (processId: number) => {
    setSelected((prev) => (prev.includes(processId) ? prev.filter((id) => id !== processId) : [...prev, processId]));
  };

  const toggleSelectAll = () => {
    setSelected((prev) => (prev.length === pending.length ? [] : pending.map((item) => item.processId)));
  };

  const openBatch = (nextDecision: '批准' | '驳回') => {
    setBatchDecision(nextDecision);
    setBatchAdvice(nextDecision === '批准' ? '同意。' : '请补充相关材料后再提交。');
    setBatchOpen(true);
  };

  const submitBatch = async () => {
    if (selected.length === 0 || batchSubmitting) {
      return;
    }
    setBatchSubmitting(true);
    try {
      const response = await api.batchDecide(selected, batchDecision, batchAdvice.trim() || batchDecision);
      if (!response.success) {
        toast(response.message || '批量审批失败', 'error');
        return;
      }
      const failed = (response.results || []).filter((item) => !item.success);
      if (failed.length) {
        toast(
          `${response.message}，${failed.length} 条失败：${failed.map((item) => `#${item.processId} ${item.error || ''}`).join('；')}`,
          'error',
        );
      } else {
        toast(response.message || '批量审批完成', 'success');
      }
      setBatchOpen(false);
      setSelected([]);
      await load();
      refreshMe();
    } catch (error: any) {
      toast(error?.message || '批量审批失败', 'error');
    } finally {
      setBatchSubmitting(false);
    }
  };

  const openFlow = async (approval: Approval) => {
    setFlowOpen(true);
    setFlowLoading(true);
    setFlowDetail(null);
    setFlowReviews([]);
    try {
      const response = await api.flowDetail(approval.processId);
      if (response.success && response.flow) {
        setFlowDetail(response.flow);
        setFlowReviews(response.reviews || []);
      } else {
        toast(response.message || '流程不存在', 'error');
      }
    } catch (error: any) {
      toast(error?.message || '加载流程失败', 'error');
    } finally {
      setFlowLoading(false);
    }
  };

  const renderPending = () => {
    if (loading) {
      return (
        <div className="card-body stack">
          <div className="skeleton" style={{ height: 72 }} />
          <div className="skeleton" style={{ height: 72 }} />
        </div>
      );
    }
    if (pending.length === 0) {
      return (
        <div className="empty">
          <div className="empty-icon">
            <ClipboardCheck size={20} />
          </div>
          <div className="empty-title">没有待你审批的申请</div>
          <div className="empty-desc">新的审批会出现在这里，AI 助理也会提醒你</div>
        </div>
      );
    }
    return (
      <>
        <div className="batch-bar">
          <button className="btn btn-sm" onClick={toggleSelectAll}>
            {selected.length === pending.length ? <CheckSquare size={13} /> : <Square size={13} />}
            {selected.length === pending.length ? '取消全选' : '全选'}
          </button>
          <span className="muted" style={{ fontSize: 12 }}>
            已选 {selected.length} / {pending.length} 条
          </span>
          <div style={{ flex: 1 }} />
          <button className="btn btn-sm btn-success" disabled={selected.length === 0} onClick={() => openBatch('批准')}>
            <Check size={13} /> 批量批准
          </button>
          <button className="btn btn-sm" disabled={selected.length === 0} onClick={() => openBatch('驳回')}>
            <X size={13} /> 批量驳回
          </button>
        </div>
        <div className="list">
          {pending.map((approval) => (
            <div className="list-item" key={approval.processId}>
              <button
                type="button"
                className={`select-check ${selected.includes(approval.processId) ? 'checked' : ''}`}
                onClick={() => toggleSelect(approval.processId)}
                aria-label="选择该申请"
              >
                {selected.includes(approval.processId) ? <CheckSquare size={16} /> : <Square size={16} />}
              </button>
              <div className="list-main">
              <div className="list-title">
                {approval.title}
                <span className="badge badge-blue">{approval.type}</span>
                {approval.urgency && <span className="badge badge-gray">{approval.urgency}</span>}
              </div>
              <div className="list-meta">
                <span className="row">
                  <User size={12} /> 申请人：{approval.applicant}
                </span>
                <span className="row">
                  <Clock size={12} /> {approval.applyTime}
                </span>
                {approval.days != null && <span>天数：{approval.days}</span>}
                {approval.startTime && <span>时间：{approval.startTime} ~ {approval.endTime}</span>}
              </div>
              {approval.reason && <div className="list-desc">{approval.reason}</div>}
            </div>
            <div className="list-actions">
              <button className="btn btn-sm" onClick={() => openCopilot(approval)}>
                <Sparkles size={13} /> AI 预审
              </button>
              <button className="btn btn-sm btn-success" onClick={() => openDecision(approval, '批准')}>
                <Check size={13} /> 批准
              </button>
              <button className="btn btn-sm" onClick={() => openDecision(approval, '驳回')}>
                <X size={13} /> 驳回
              </button>
            </div>
          </div>
        ))}
        </div>
      </>
    );
  };

  const renderMine = () => {
    if (loading) {
      return (
        <div className="card-body stack">
          <div className="skeleton" style={{ height: 64 }} />
          <div className="skeleton" style={{ height: 64 }} />
        </div>
      );
    }
    if (mine.length === 0) {
      return (
        <div className="empty">
          <div className="empty-icon">
            <ClipboardCheck size={20} />
          </div>
          <div className="empty-title">你还没有发起过申请</div>
          <div className="empty-desc">可以让 AI 助理帮你发起请假、报销或出差申请</div>
        </div>
      );
    }
    return (
      <div className="list">
        {mine.map((approval) => (
          <div className="list-item" key={approval.processId} style={{ cursor: 'pointer' }} onClick={() => openFlow(approval)}>
            <div className="list-main">
              <div className="list-title">
                {approval.title}
                <span className="badge badge-purple">{approval.type}</span>
                <span className={`badge ${STATUS_BADGE[approval.status || ''] || 'badge-gray'}`}>{approval.status}</span>
              </div>
              <div className="list-meta">
                <span className="row">
                  <Clock size={12} /> 申请于 {approval.applyTime}
                </span>
                {approval.approver && <span>审批人：{approval.approver}</span>}
                {approval.days != null && <span>天数：{approval.days}</span>}
              </div>
              {approval.reason && <div className="list-desc">{approval.reason}</div>}
            </div>
            <div className="list-actions">
              <button
                className="btn btn-sm"
                onClick={(event) => {
                  event.stopPropagation();
                  openFlow(approval);
                }}
              >
                <GitBranch size={13} /> 查看进度
              </button>
            </div>
          </div>
        ))}
      </div>
    );
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">审批</h1>
          <div className="page-desc">待我审批 {pending.length} 条 · 我发起的 {mine.length} 条</div>
        </div>
        <div className="row">
          <button className="btn btn-primary" onClick={openSmartForm}>
            <Sparkles size={14} /> 智能填单
          </button>
          <button className="btn" onClick={load} disabled={loading}>
            <Clock size={14} /> 刷新
          </button>
        </div>
      </div>

      <div className="tabs">
        <button className={`tab ${tab === 'pending' ? 'active' : ''}`} onClick={() => setTab('pending')}>
          待我审批 {pending.length > 0 && <span className="badge badge-yellow">{pending.length}</span>}
        </button>
        <button className={`tab ${tab === 'mine' ? 'active' : ''}`} onClick={() => setTab('mine')}>
          我发起的
        </button>
      </div>

      <div className="card">{tab === 'pending' ? renderPending() : renderMine()}</div>

      {copilotOpen && copilotTarget && (
        <Drawer title="AI 审批预审" onClose={() => setCopilotOpen(false)}>
          <div className="stack">
            <div className="card">
              <div className="card-body">
                <div className="row-between">
                  <div>
                    <div className="list-title">{copilotTarget.title}</div>
                    <div className="list-meta">
                      {copilotTarget.type} · 申请人 {copilotTarget.applicant} · {copilotTarget.applyTime}
                    </div>
                  </div>
                  <span className="badge badge-blue">#{copilotTarget.processId}</span>
                </div>
              </div>
            </div>

            {copilotLoading ? (
              <div className="card">
                <div className="card-body stack">
                  <div className="row muted">
                    <Loader2 size={14} className="spin" /> 正在分析申请、历史记录与制度依据...
                  </div>
                  <div className="skeleton" style={{ height: 16, width: '90%' }} />
                  <div className="skeleton" style={{ height: 16, width: '72%' }} />
                </div>
              </div>
            ) : !copilot?.success ? (
              <div className="card">
                <div className="card-body muted">{copilot?.message || 'AI 预审暂不可用'}</div>
              </div>
            ) : (
              copilot.analysis && (
                <>
                  <div className="card">
                    <div className="card-body">
                      <div className="row-between mb-8">
                        <div className="card-title">
                          <ShieldCheck size={15} /> 风险与建议
                        </div>
                        <span className={`badge ${RISK_BADGE[copilot.analysis.riskLevel] || 'badge-gray'}`}>
                          风险：{copilot.analysis.riskLevel}
                        </span>
                      </div>
                      <div className="mb-8">
                        <span className="badge badge-purple">{copilot.analysis.recommendation}</span>
                        <span className="muted" style={{ fontSize: 11, marginLeft: 8 }}>
                          {copilot.generatedBy === 'ai' ? 'AI 生成' : '规则生成'}
                        </span>
                      </div>
                      <Markdown content={copilot.analysis.summary} />
                    </div>
                  </div>

                  <div className="card">
                    <div className="card-body">
                      <div className="card-title mb-8">
                        <AlertTriangle size={15} /> 风险点
                      </div>
                      <ul style={{ margin: 0, paddingLeft: 18 }}>
                        {copilot.analysis.risks.map((risk, index) => (
                          <li key={index} style={{ marginBottom: 4 }}>
                            {risk}
                          </li>
                        ))}
                      </ul>
                    </div>
                  </div>

                  <div className="card">
                    <div className="card-body">
                      <div className="card-title mb-8">
                        <BookOpen size={15} /> 制度依据
                      </div>
                      <ul style={{ margin: 0, paddingLeft: 18 }}>
                        {copilot.analysis.policyBasis.map((basis, index) => (
                          <li key={index} style={{ marginBottom: 4 }}>
                            {basis}
                          </li>
                        ))}
                      </ul>
                      {!!copilot.policies?.length && (
                        <div className="stack mt-8" style={{ gap: 6 }}>
                          {copilot.policies.map((policy, index) => (
                            <div key={index} className="reminder-item reminder-info" style={{ cursor: 'default' }}>
                              <div>
                                <div className="reminder-title">{policy.title}</div>
                                <div className="reminder-desc">{policy.snippet}</div>
                              </div>
                            </div>
                          ))}
                        </div>
                      )}
                    </div>
                  </div>

                  <div className="card">
                    <div className="card-body">
                      <div className="card-title mb-8">建议审批意见</div>
                      <div className="confirm-card" style={{ marginTop: 0 }}>
                        <div className="confirm-summary" style={{ marginBottom: 0 }}>
                          {copilot.analysis.adviceDraft}
                        </div>
                      </div>
                    </div>
                  </div>

                  <div className="row">
                    <button className="btn btn-success" onClick={() => openDecision(copilotTarget, '批准', copilot.analysis!.adviceDraft)}>
                      <Check size={14} /> 采纳并批准
                    </button>
                    <button className="btn" onClick={() => openDecision(copilotTarget, '驳回', copilot.analysis!.adviceDraft)}>
                      <X size={14} /> 驳回
                    </button>
                  </div>
                </>
              )
            )}
          </div>
        </Drawer>
      )}

      {decisionTarget && (
        <Modal
          title={decision === '批准' ? '批准申请' : '驳回申请'}
          onClose={() => setDecisionTarget(null)}
          footer={
            <>
              <button className="btn" onClick={() => setDecisionTarget(null)} disabled={submitting}>
                取消
              </button>
              <button
                className={`btn ${decision === '批准' ? 'btn-success' : 'btn-danger'}`}
                onClick={submitDecision}
                disabled={submitting}
              >
                {submitting ? '提交中...' : `确认${decision}`}
              </button>
            </>
          }
        >
          <div className="card mb-16">
            <div className="card-body">
              <div className="list-title">{decisionTarget.title}</div>
              <div className="list-meta">
                {decisionTarget.type} · 申请人 {decisionTarget.applicant} · {decisionTarget.applyTime}
              </div>
              {decisionTarget.reason && <div className="list-desc">{decisionTarget.reason}</div>}
            </div>
          </div>
          <div className="field">
            <label className="field-label">审批意见</label>
            <textarea className="textarea" value={advice} onChange={(event) => setAdvice(event.target.value)} />
          </div>
        </Modal>
      )}

      {batchOpen && (
        <Modal
          title={batchDecision === '批准' ? `批量批准 ${selected.length} 条申请` : `批量驳回 ${selected.length} 条申请`}
          onClose={() => setBatchOpen(false)}
          footer={
            <>
              <button className="btn" onClick={() => setBatchOpen(false)} disabled={batchSubmitting}>
                取消
              </button>
              <button
                className={`btn ${batchDecision === '批准' ? 'btn-success' : 'btn-danger'}`}
                onClick={submitBatch}
                disabled={batchSubmitting}
              >
                {batchSubmitting ? '处理中...' : `确认${batchDecision} ${selected.length} 条`}
              </button>
            </>
          }
        >
          <div className="stack">
            <div className="muted" style={{ fontSize: 12 }}>
              将对已选的 {selected.length} 条待审批申请统一执行「{batchDecision}」，审批意见会写入每条申请。
            </div>
            <div className="field">
              <label className="field-label">审批意见</label>
              <textarea className="textarea" value={batchAdvice} onChange={(event) => setBatchAdvice(event.target.value)} />
            </div>
          </div>
        </Modal>
      )}

      {flowOpen && (
        <Drawer title="流程进度" onClose={() => setFlowOpen(false)}>
          {flowLoading ? (
            <div className="stack">
              <div className="skeleton" style={{ height: 24, width: '60%' }} />
              <div className="skeleton" style={{ height: 120 }} />
            </div>
          ) : flowDetail ? (
            <div className="stack">
              <div className="card">
                <div className="card-body">
                  <div className="row-between">
                    <div className="list-title" style={{ fontSize: 16 }}>
                      {flowDetail.title}
                    </div>
                    <span className={`badge ${STATUS_BADGE[flowDetail.statusName || ''] || 'badge-gray'}`}>
                      {flowDetail.statusName}
                    </span>
                  </div>
                  <div className="list-meta" style={{ marginTop: 8 }}>
                    <span>类型：{flowDetail.type}</span>
                    <span>申请人：{flowDetail.applicant || '—'}</span>
                    <span>申请时间：{flowDetail.applyTime}</span>
                  </div>
                  {flowDetail.reason && <div className="list-desc" style={{ marginTop: 8 }}>{flowDetail.reason}</div>}
                </div>
              </div>
              <div className="card">
                <div className="card-header">
                  <div className="card-title">审批进度</div>
                  <span className="badge badge-gray">{flowReviews.length + 1} 个节点</span>
                </div>
                <div className="card-body">
                  <FlowTimeline flow={flowDetail} reviews={flowReviews} />
                </div>
              </div>
            </div>
          ) : (
            <div className="muted">流程不存在</div>
          )}
        </Drawer>
      )}

      {smartOpen && (
        <Modal
          title="智能填单"
          onClose={() => setSmartOpen(false)}
          footer={
            <>
              <button className="btn" onClick={() => setSmartOpen(false)} disabled={smartSubmitting}>
                取消
              </button>
              {smartResult && (
                <button className="btn btn-primary" onClick={submitSmartForm} disabled={smartSubmitting}>
                  {smartSubmitting ? '提交中...' : '提交申请'}
                </button>
              )}
            </>
          }
        >
          <div className="stack">
            <div className="muted" style={{ fontSize: 12 }}>
              粘贴一段话、发票或邮件内容，AI 自动提取字段并填入表单，确认后提交。
            </div>
            <div className="field">
              <label className="field-label">申请类型</label>
              <select
                className="select"
                value={smartType}
                onChange={(event) => setSmartType(event.target.value as typeof smartType)}
              >
                <option value="auto">自动识别</option>
                <option value="expense">费用报销</option>
                <option value="leave">请假申请</option>
                <option value="task">创建任务</option>
                <option value="schedule">创建日程</option>
              </select>
            </div>
            <div className="field">
              <label className="field-label">描述内容</label>
              <textarea
                className="textarea"
                rows={4}
                placeholder="例如：2026-12-20 打车去客户现场，花费 128 元，事由是客户拜访"
                value={smartText}
                onChange={(event) => setSmartText(event.target.value)}
              />
            </div>
            <div className="row">
              <button className="btn btn-primary" onClick={runSmartExtract} disabled={smartLoading || !smartText.trim()}>
                {smartLoading ? <Loader2 size={14} className="spin" /> : <Sparkles size={14} />}
                {smartLoading ? '解析中...' : 'AI 解析'}
              </button>
              {smartResult && (
                <span className={`badge ${smartResult.generatedBy === 'ai' ? 'badge-purple' : 'badge-gray'}`}>
                  {smartResult.generatedBy === 'ai' ? 'AI 解析' : '规则解析'} ·{' '}
                  {smartResult.type === 'expense'
                    ? '费用报销'
                    : smartResult.type === 'leave'
                      ? '请假申请'
                      : smartResult.type === 'task'
                        ? '创建任务'
                        : '创建日程'}
                </span>
              )}
            </div>

            {smartResult && (
              <>
                {smartResult.missing.length > 0 && (
                  <div className="config-banner">
                    <AlertTriangle size={14} /> 还有必填字段未识别，请手动补充：{smartResult.missing.join('、')}
                  </div>
                )}
                <div className="smart-form-grid">
                  {smartResult.type === 'expense' && (
                    <>
                      {smartField('title', '报销标题')}
                      {smartField('amount', '金额（元）', 'number')}
                      {smartField('expense_type', '报销方式', 'select', ['现金', '银行卡', '其他'])}
                      {smartField('invoices', '票据张数', 'number')}
                      <div style={{ gridColumn: '1 / -1' }}>{smartField('reason', '报销事由', 'textarea')}</div>
                    </>
                  )}
                  {smartResult.type === 'leave' && (
                    <>
                      {smartField('leave_type', '请假类型', 'select', ['年假', '事假', '病假', '婚假', '产假及哺乳假', '陪产假', '丧假'])}
                      {smartField('days', '天数', 'number')}
                      {smartField('start_time', '开始时间')}
                      {smartField('end_time', '结束时间')}
                      <div style={{ gridColumn: '1 / -1' }}>{smartField('reason', '请假事由', 'textarea')}</div>
                    </>
                  )}
                  {smartResult.type === 'task' && (
                    <>
                      {smartField('title', '任务标题')}
                      {smartField('type', '任务类型', 'select', ['公事', '私事'])}
                      {smartField('assignees', '接收人（逗号分隔）')}
                      {smartField('due_date', '截止日期', 'date')}
                      <div style={{ gridColumn: '1 / -1' }}>{smartField('description', '任务描述', 'textarea')}</div>
                    </>
                  )}
                  {smartResult.type === 'schedule' && (
                    <>
                      {smartField('title', '日程标题')}
                      {smartField('priority', '优先级', 'select', ['一般', '重要', '紧急'])}
                      {smartField('start_time', '开始时间')}
                      {smartField('end_time', '结束时间')}
                      <div style={{ gridColumn: '1 / -1' }}>{smartField('description', '日程描述', 'textarea')}</div>
                    </>
                  )}
                </div>
              </>
            )}
          </div>
        </Modal>
      )}
    </div>
  );
}
