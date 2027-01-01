import { useCallback, useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import {
  AlertTriangle,
  BarChart3,
  BellRing,
  BookOpen,
  Check,
  CheckSquare,
  ClipboardCheck,
  Clock,
  Download,
  FileText,
  GitBranch,
  History,
  Loader2,
  MessageSquare,
  Send,
  ShieldCheck,
  Sparkles,
  Square,
  Trash2,
  Undo2,
  User,
  UserCog,
  UserPlus,
  X,
} from 'lucide-react';
import { api } from '../api';
import { useWorkspace } from '../context';
import { useToast } from '../components/Toast';
import { Drawer, Modal } from '../components/Modal';
import { Field } from '../components/Field';
import { Markdown } from '../components/Markdown';
import { FlowTimeline } from '../components/FlowTimeline';
import { WorkflowReplay } from '../components/WorkflowReplay';
import { fromDateTimeLocal, hasErrors, isAfter, toDateTimeLocal, type FieldErrors } from '../utils/validate';
import type {
  Approval,
  ApprovalAnalytics,
  ApprovalDelegation,
  CopilotResult,
  FlowDetail,
  ReviewItem,
  SmartFormResult,
  WorkflowFormData,
  WorkflowInstanceDetail,
  WorkflowReplayResult,
  ProcessComment,} from '../types';

const STATUS_BADGE: Record<string, string> = {
  未处理: 'badge-yellow',
  处理中: 'badge-blue',
  已批准: 'badge-green',
  未通过: 'badge-red',
  已撤回: 'badge-gray',
  已转办: 'badge-blue',
  已关闭: 'badge-gray',
};

const RISK_BADGE: Record<string, string> = {
  低: 'badge-green',
  中: 'badge-yellow',
  高: 'badge-red',
};

export function Approvals() {
  const { me, refreshMe } = useWorkspace();
  const { toast } = useToast();
  const [searchParams, setSearchParams] = useSearchParams();
  const focusHandledRef = useRef<string | null>(null);
  const [tab, setTab] = useState<'pending' | 'mine' | 'analytics'>('pending');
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
  const [smartErrors, setSmartErrors] = useState<FieldErrors>({});
  const [actionErrors, setActionErrors] = useState<FieldErrors>({});
  const [delegationErrors, setDelegationErrors] = useState<FieldErrors>({});
  const [selected, setSelected] = useState<number[]>([]);
  const [batchOpen, setBatchOpen] = useState(false);
  const [batchDecision, setBatchDecision] = useState<'批准' | '驳回'>('批准');
  const [batchAdvice, setBatchAdvice] = useState('');
  const [batchSubmitting, setBatchSubmitting] = useState(false);
  const [flowOpen, setFlowOpen] = useState(false);
  const [flowLoading, setFlowLoading] = useState(false);
  const [flowDetail, setFlowDetail] = useState<FlowDetail | null>(null);
  const [workflowDetail, setWorkflowDetail] = useState<WorkflowInstanceDetail | null>(null);
  const [flowForm, setFlowForm] = useState<WorkflowFormData | null>(null);
  const [formValues, setFormValues] = useState<Record<string, string>>({});
  const [flowFormErrors, setFlowFormErrors] = useState<FieldErrors>({});
  const [formSaving, setFormSaving] = useState(false);
  const [replayData, setReplayData] = useState<WorkflowReplayResult | null>(null);
  const [replayLoading, setReplayLoading] = useState(false);
  const [comments, setComments] = useState<ProcessComment[]>([]);
  const [commentCanManage, setCommentCanManage] = useState(false);
  const [commentText, setCommentText] = useState('');
  const [commentPosting, setCommentPosting] = useState(false);
  const [commentBusyId, setCommentBusyId] = useState<number | null>(null);
  const [signalName, setSignalName] = useState('');
  const [signalSending, setSignalSending] = useState(false);
  const [flowReviews, setFlowReviews] = useState<ReviewItem[]>([]);
  const [actionTarget, setActionTarget] = useState<{ approval: Approval; mode: 'transfer' | 'add' } | null>(null);
  const [actionUserName, setActionUserName] = useState('');
  const [actionAdvice, setActionAdvice] = useState('');
  const [actionSubmitting, setActionSubmitting] = useState(false);
  const [delegationOpen, setDelegationOpen] = useState(false);
  const [delegations, setDelegations] = useState<ApprovalDelegation[]>([]);
  const [delegationsToMe, setDelegationsToMe] = useState<ApprovalDelegation[]>([]);
  const [delegationLoading, setDelegationLoading] = useState(false);
  const [delegationSaving, setDelegationSaving] = useState(false);
  const [delegationName, setDelegationName] = useState('');
  const [delegationStart, setDelegationStart] = useState('');
  const [delegationEnd, setDelegationEnd] = useState('');
  const [delegationType, setDelegationType] = useState('');
  const [analytics, setAnalytics] = useState<ApprovalAnalytics | null>(null);
  const [analyticsLoading, setAnalyticsLoading] = useState(false);
  const [aiDraftLoading, setAiDraftLoading] = useState(false);

  const openSmartForm = () => {
    setSmartOpen(true);
    setSmartResult(null);
    setSmartFields({});
    setSmartErrors({});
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
      setSmartErrors({});
    } catch (error: any) {
      toast(error?.message || '智能解析失败', 'error');
    } finally {
      setSmartLoading(false);
    }
  };

  const updateSmartField = (key: string, value: any) => {
    setSmartFields((prev) => ({ ...prev, [key]: value }));
    if (smartErrors[key]) {
      setSmartErrors((prev) => ({ ...prev, [key]: '' }));
    }
  };

  const validateSmartFields = (type: SmartFormResult['type'], fields: Record<string, any>): FieldErrors => {
    const errors: FieldErrors = {};
    const text = (key: string) => String(fields[key] ?? '').trim();
    const num = (key: string) => (fields[key] != null && fields[key] !== '' ? Number(fields[key]) : NaN);
    if (type === 'expense') {
      if (!text('title')) errors.title = '请填写报销标题';
      if (!Number.isFinite(num('amount')) || num('amount') <= 0) errors.amount = '请填写大于 0 的报销金额';
      if (!text('reason')) errors.reason = '请填写报销事由';
    } else if (type === 'leave') {
      if (!text('leave_type')) errors.leave_type = '请选择请假类型';
      if (!Number.isFinite(num('days')) || num('days') <= 0) errors.days = '请假天数需大于 0';
      if (!text('start_time')) errors.start_time = '请选择开始时间';
      if (!text('end_time')) errors.end_time = '请选择结束时间';
      else if (text('start_time') && !isAfter(text('end_time'), text('start_time'))) errors.end_time = '结束时间必须晚于开始时间';
      if (!text('reason')) errors.reason = '请填写请假事由';
    } else if (type === 'task') {
      if (!text('title')) errors.title = '请填写任务标题';
      const assignees = Array.isArray(fields.assignees) ? fields.assignees : String(fields.assignees || '').split(/[,，、\s]+/).filter(Boolean);
      if (assignees.length === 0) errors.assignees = '请填写至少一位接收人';
    } else if (type === 'schedule') {
      if (!text('title')) errors.title = '请填写日程标题';
      if (!text('start_time')) errors.start_time = '请选择开始时间';
      if (!text('end_time')) errors.end_time = '请选择结束时间';
      else if (text('start_time') && !isAfter(text('end_time'), text('start_time'))) errors.end_time = '结束时间必须晚于开始时间';
    }
    return errors;
  };

  const submitSmartForm = async () => {
    if (!smartResult || smartSubmitting) {
      return;
    }
    const nextErrors = validateSmartFields(smartResult.type, smartFields);
    setSmartErrors(nextErrors);
    if (hasErrors(nextErrors)) {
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
            start_time: fromDateTimeLocal(String(fields.start_time || '')),
            end_time: fromDateTimeLocal(String(fields.end_time || '')),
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
            start_time: fromDateTimeLocal(String(fields.start_time || '')),
            end_time: fromDateTimeLocal(String(fields.end_time || '')),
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
      setSmartErrors({});
      await load();
      refreshMe();
    } catch (error: any) {
      toast(error?.message || '提交失败', 'error');
    } finally {
      setSmartSubmitting(false);
    }
  };

  const smartField = (
    key: string,
    label: string,
    type: 'text' | 'number' | 'textarea' | 'select' | 'date' | 'datetime-local' = 'text',
    options?: string[],
    extra?: { required?: boolean; placeholder?: string; min?: number; step?: number; hint?: string },
  ) => {
    const error = smartErrors[key];
    const value = smartFields[key] ?? '';
    const inputType = type === 'number' ? 'number' : type === 'date' ? 'date' : type === 'datetime-local' ? 'datetime-local' : 'text';
    const displayValue = type === 'datetime-local' ? toDateTimeLocal(String(value)) : value;
    return (
      <Field key={key} label={label} required={extra?.required} error={error} hint={extra?.hint}>
        {type === 'textarea' ? (
          <textarea
            className={`textarea${error ? ' is-invalid' : ''}`}
            placeholder={extra?.placeholder}
            value={value}
            aria-invalid={!!error}
            onChange={(event) => updateSmartField(key, event.target.value)}
          />
        ) : type === 'select' ? (
          <select
            className={`select${error ? ' is-invalid' : ''}`}
            value={value}
            aria-invalid={!!error}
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
            className={`input${error ? ' is-invalid' : ''}`}
            type={inputType}
            placeholder={extra?.placeholder}
            min={extra?.min}
            step={extra?.step}
            value={displayValue}
            aria-invalid={!!error}
            onChange={(event) => updateSmartField(key, type === 'datetime-local' ? fromDateTimeLocal(event.target.value) : event.target.value)}
          />
        )}
      </Field>
    );
  };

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

  const postProcessComment = async () => {
    if (!flowDetail || commentPosting) return;
    const content = commentText.trim();
    if (!content) {
      toast('请填写评论内容', 'error');
      return;
    }
    setCommentPosting(true);
    try {
      const response = await api.addProcessComment(flowDetail.id, content);
      if (!response.success) {
        toast(response.message || '发布评论失败', 'error');
        return;
      }
      setComments(response.comments || []);
      setCommentCanManage(!!response.canManage);
      setCommentText('');
      toast(response.message || '评论已发布', 'success');
    } catch (error: any) {
      toast(error?.message || '发布评论失败', 'error');
    } finally {
      setCommentPosting(false);
    }
  };

  const removeProcessComment = async (entry: ProcessComment) => {
    if (!flowDetail || commentBusyId) return;
    if (!window.confirm('确定删除这条评论吗？')) return;
    setCommentBusyId(entry.id);
    try {
      const response = await api.deleteProcessComment(flowDetail.id, entry.id);
      if (!response.success) {
        toast(response.message || '删除评论失败', 'error');
        return;
      }
      setComments(response.comments || []);
      toast(response.message || '评论已删除', 'success');
    } catch (error: any) {
      toast(error?.message || '删除评论失败', 'error');
    } finally {
      setCommentBusyId(null);
    }
  };

  const openFlow = async (approval: Approval) => {
    setFlowOpen(true);
    setFlowLoading(true);
    setFlowDetail(null);
    setFlowReviews([]);
    setWorkflowDetail(null);
    setFlowForm(null);
    setFormValues({});
    setFlowFormErrors({});
    setReplayData(null);
    setComments([]);
    setCommentCanManage(false);
    setCommentText('');
    api
      .processComments(approval.processId)
      .then((res) => {
        if (res.success) {
          setComments(res.comments || []);
          setCommentCanManage(!!res.canManage);
        }
      })
      .catch(() => undefined);
    try {
      const response = await api.flowDetail(approval.processId);
      if (response.success && response.flow) {
        setFlowDetail(response.flow);
        setFlowReviews(response.reviews || []);
      } else {
        toast(response.message || '流程不存在', 'error');
      }
      api
        .processWorkflow(approval.processId)
        .then((wf) => {
          if (wf.success) setWorkflowDetail(wf);
        })
        .catch(() => undefined);
      api
        .processForm(approval.processId)
        .then((form) => {
          if (form.success) {
            setFlowForm(form);
            const values: Record<string, string> = {};
            (form.fields || []).forEach((field) => {
              values[field.key] = field.value || '';
            });
            setFormValues(values);
          }
        })
        .catch(() => undefined);
    } catch (error: any) {
      toast(error?.message || '加载流程失败', 'error');
    } finally {
      setFlowLoading(false);
    }
  };

  useEffect(() => {
    const focus = searchParams.get('focus');
    if (!focus || loading) {
      return;
    }
    if (focusHandledRef.current === focus) {
      return;
    }
    const processId = Number(focus);
    if (!processId) {
      return;
    }
    const pendingItem = pending.find((item) => item.processId === processId);
    if (pendingItem) {
      focusHandledRef.current = focus;
      setTab('pending');
      openDecision(pendingItem, '批准');
      setSearchParams({}, { replace: true });
      return;
    }
    const mineItem = mine.find((item) => item.processId === processId);
    focusHandledRef.current = focus;
    if (mineItem) {
      setTab('mine');
      openFlow(mineItem);
    } else {
      openFlow({ processId, title: '', type: '', applicant: '', applyTime: '' } as Approval);
    }
    setSearchParams({}, { replace: true });
  }, [searchParams, loading, pending, mine, setSearchParams]);

  const sendSignal = async (processId: number) => {
    if (signalSending) return;
    const name = signalName.trim();
    if (!name) {
      toast('请填写信号名称', 'error');
      return;
    }
    setSignalSending(true);
    try {
      const response = await api.signalProcess(processId, name);
      toast(response.message || (response.success ? '信号已发送' : '没有等待该信号的节点'), response.success ? 'success' : 'error');
      if (response.success) {
        setSignalName('');
        const wf = await api.processWorkflow(processId);
        if (wf.success) setWorkflowDetail(wf);
        const detail = await api.flowDetail(processId);
        if (detail.success && detail.flow) {
          setFlowDetail(detail.flow);
          setFlowReviews(detail.reviews || []);
        }
      }
    } catch (error: any) {
      toast(error?.message || '发送信号失败', 'error');
    } finally {
      setSignalSending(false);
    }
  };

  const saveFlowForm = async (processId: number) => {
    if (formSaving) return;
    const nextErrors: FieldErrors = {};
    (flowForm?.fields || []).forEach((field) => {
      if (field.permission === 'required' && !String(formValues[field.key] ?? '').trim()) {
        nextErrors[field.key] = `请填写${field.label}`;
      }
    });
    setFlowFormErrors(nextErrors);
    if (hasErrors(nextErrors)) {
      return;
    }
    setFormSaving(true);
    try {
      const response = await api.saveProcessForm(processId, formValues);
      if (!response.success) {
        toast(response.message || '保存失败', 'error');
        return;
      }
      toast(response.message || '已保存', 'success');
      const form = await api.processForm(processId);
      if (form.success) {
        setFlowForm(form);
        const values: Record<string, string> = {};
        (form.fields || []).forEach((field) => {
          values[field.key] = field.value || '';
        });
        setFormValues(values);
      }
    } catch (error: any) {
      toast(error?.message || '保存失败', 'error');
    } finally {
      setFormSaving(false);
    }
  };

  const openReplay = async (processId: number) => {
    if (replayLoading) return;
    setReplayLoading(true);
    try {
      const response = await api.replayProcess(processId);
      if (!response.success) {
        toast(response.message || '该流程没有可回放的记录', 'error');
        return;
      }
      setReplayData(response);
    } catch (error: any) {
      toast(error?.message || '加载回放失败', 'error');
    } finally {
      setReplayLoading(false);
    }
  };

  const withdrawApproval = async (approval: Approval) => {
    if (!window.confirm(`确定撤回「${approval.title}」吗？撤回后审批人将不再看到这条待办。`)) {
      return;
    }
    try {
      const response = await api.withdrawApproval(approval.processId);
      if (!response.success) {
        toast(response.message || '撤回失败', 'error');
        return;
      }
      toast(response.message || '已撤回申请', 'success');
      await load();
      refreshMe();
    } catch (error: any) {
      toast(error?.message || '撤回失败', 'error');
    }
  };

  const urgeApproval = async (approval: Approval) => {
    try {
      const response = await api.urgeApproval(approval.processId);
      if (!response.success) {
        toast(response.message || '催办失败', 'error');
        return;
      }
      toast(response.message || '已催办', 'success');
    } catch (error: any) {
      toast(error?.message || '催办失败', 'error');
    }
  };

  const openAction = (approval: Approval, mode: 'transfer' | 'add') => {
    setActionTarget({ approval, mode });
    setActionUserName('');
    setActionAdvice('');
    setActionErrors({});
  };

  const submitAction = async () => {
    if (!actionTarget || actionSubmitting) {
      return;
    }
    if (!actionUserName.trim()) {
      setActionErrors({ userName: actionTarget.mode === 'transfer' ? '请填写转办对象' : '请填写加签对象' });
      return;
    }
    setActionErrors({});
    setActionSubmitting(true);
    try {
      const response =
        actionTarget.mode === 'transfer'
          ? await api.transferApproval(actionTarget.approval.processId, {
              toUserName: actionUserName.trim(),
              advice: actionAdvice.trim(),
            })
          : await api.addApprover(actionTarget.approval.processId, {
              userName: actionUserName.trim(),
              advice: actionAdvice.trim(),
            });
      if (!response.success) {
        toast(response.message || '操作失败', 'error');
        return;
      }
      toast(response.message || '操作成功', 'success');
      setActionTarget(null);
      await load();
      refreshMe();
    } catch (error: any) {
      toast(error?.message || '操作失败', 'error');
    } finally {
      setActionSubmitting(false);
    }
  };

  const loadDelegations = useCallback(async () => {
    setDelegationLoading(true);
    try {
      const response = await api.delegations();
      setDelegations(response.delegations || []);
      setDelegationsToMe(response.toMe || []);
    } catch (error: any) {
      toast(error?.message || '加载审批委托失败', 'error');
    } finally {
      setDelegationLoading(false);
    }
  }, [toast]);

  const openDelegations = () => {
    setDelegationOpen(true);
    const now = new Date();
    const pad = (value: number) => String(value).padStart(2, '0');
    const fmt = (date: Date) =>
      `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
    setDelegationStart(fmt(now));
    const end = new Date(now.getTime() + 7 * 24 * 3600 * 1000);
    setDelegationEnd(fmt(end));
    setDelegationName('');
    setDelegationType('');
    setDelegationErrors({});
    loadDelegations();
  };

  const submitDelegation = async () => {
    if (delegationSaving) {
      return;
    }
    const nextErrors: FieldErrors = {};
    if (!delegationName.trim()) {
      nextErrors.name = '请填写代理人账号或姓名';
    }
    if (!delegationStart) {
      nextErrors.start = '请选择开始时间';
    }
    if (!delegationEnd) {
      nextErrors.end = '请选择结束时间';
    } else if (delegationStart && !isAfter(delegationEnd, delegationStart)) {
      nextErrors.end = '结束时间必须晚于开始时间';
    }
    setDelegationErrors(nextErrors);
    if (hasErrors(nextErrors)) {
      return;
    }
    setDelegationSaving(true);
    try {
      const response = await api.createDelegation({
        delegateUserName: delegationName.trim(),
        startTime: fromDateTimeLocal(delegationStart),
        endTime: fromDateTimeLocal(delegationEnd),
        typeName: delegationType.trim() || undefined,
      });
      if (!response.success) {
        toast(response.message || '设置委托失败', 'error');
        return;
      }
      toast(response.message || '已设置审批委托', 'success');
      setDelegationName('');
      setDelegationStart('');
      setDelegationEnd('');
      setDelegationType('');
      await loadDelegations();
      await load();
    } catch (error: any) {
      toast(error?.message || '设置委托失败', 'error');
    } finally {
      setDelegationSaving(false);
    }
  };

  const removeDelegation = async (id: number) => {
    try {
      const response = await api.deleteDelegation(id);
      if (!response.success) {
        toast(response.message || '取消委托失败', 'error');
        return;
      }
      toast(response.message || '已取消委托', 'success');
      await loadDelegations();
      await load();
    } catch (error: any) {
      toast(error?.message || '取消委托失败', 'error');
    }
  };

  const loadAnalytics = useCallback(async () => {
    setAnalyticsLoading(true);
    try {
      const response = await api.approvalAnalytics();
      setAnalytics(response);
    } catch (error: any) {
      toast(error?.message || '加载效率分析失败', 'error');
    } finally {
      setAnalyticsLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    if (tab === 'analytics') {
      loadAnalytics();
    }
  }, [tab, loadAnalytics]);

  const draftAdvice = async () => {
    if (!decisionTarget || aiDraftLoading) {
      return;
    }
    setAiDraftLoading(true);
    try {
      const response = await api.aiWrite({
        scene: 'advice',
        prompt: `申请类型：${decisionTarget.type}；申请人：${decisionTarget.applicant}；事由：${decisionTarget.reason || '无'}；审批决定：${decision}。请写一条 30 字以内的审批意见。`,
        tone: '正式',
      });
      if (!response.success || !response.text) {
        toast(response.message || 'AI 起草失败', 'error');
        return;
      }
      setAdvice(response.text.trim());
      toast(response.generatedBy === 'ai' ? 'AI 已起草审批意见' : '已生成审批意见模板', 'success');
    } catch (error: any) {
      toast(error?.message || 'AI 起草失败', 'error');
    } finally {
      setAiDraftLoading(false);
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
                {approval.delegatedFrom && <span className="badge badge-purple">代 {approval.delegatedFrom} 审批</span>}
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
              <button className="btn btn-sm btn-ghost" onClick={() => openAction(approval, 'transfer')} title="转办给其他人审批">
                <Send size={13} /> 转办
              </button>
              <button className="btn btn-sm btn-ghost" onClick={() => openAction(approval, 'add')} title="加签协办审批人">
                <UserPlus size={13} /> 加签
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
              {(approval.status === '未处理' || approval.status === '处理中') && (
                <button
                  className="btn btn-sm"
                  onClick={(event) => {
                    event.stopPropagation();
                    urgeApproval(approval);
                  }}
                >
                  <BellRing size={13} /> 催办
                </button>
              )}
              {approval.status === '未处理' && (
                <button
                  className="btn btn-sm btn-ghost"
                  onClick={(event) => {
                    event.stopPropagation();
                    withdrawApproval(approval);
                  }}
                >
                  <Undo2 size={13} /> 撤回
                </button>
              )}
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

  const renderAnalytics = () => {
    if (analyticsLoading && !analytics) {
      return (
        <div className="card-body stack">
          <div className="skeleton" style={{ height: 72 }} />
          <div className="skeleton" style={{ height: 160 }} />
        </div>
      );
    }
    if (!analytics || !analytics.success) {
      return <div className="card-body muted">{analytics?.message || '暂无流程效率数据'}</div>;
    }
    const maxTrend = Math.max(1, ...analytics.trend.map((item) => item.count));
    const maxType = Math.max(1, ...analytics.byType.map((item) => item.total));
    return (
      <div className="card-body stack">
        <div className="stat-grid" style={{ marginBottom: 0 }}>
          <div className="stat-card">
            <div className="stat-label">
              <FileText size={13} /> 流程申请总数
            </div>
            <div className="stat-value">{analytics.totals.total}</div>
            <div className="stat-hint">已批准 {analytics.totals.approved} · 未通过 {analytics.totals.rejected} · 已撤回 {analytics.totals.withdrawn}</div>
          </div>
          <div className="stat-card">
            <div className="stat-label">
              <Clock size={13} /> 待处理
            </div>
            <div className="stat-value">{analytics.totals.pending + analytics.totals.processing}</div>
            <div className="stat-hint">其中超 24 小时未处理 {analytics.overduePending} 条</div>
          </div>
          <div className="stat-card">
            <div className="stat-label">
              <BarChart3 size={13} /> 平均审批时长
            </div>
            <div className="stat-value">{analytics.avgApprovalHours}<span style={{ fontSize: 14, fontWeight: 500 }}> 小时</span></div>
            <div className="stat-hint">从提交到最终审批完成</div>
          </div>
          <div className="stat-card">
            <div className="stat-label">
              <AlertTriangle size={13} /> 积压瓶颈
            </div>
            <div className="stat-value">{analytics.bottlenecks.length}</div>
            <div className="stat-hint">等待超过 24 小时的申请</div>
          </div>
        </div>

        <div className="card">
          <div className="card-header">
            <div className="card-title">近 7 天申请趋势</div>
            <span className="badge badge-gray">共 {analytics.trend.reduce((sum, item) => sum + item.count, 0)} 条</span>
          </div>
          <div className="card-body">
            <div className="bar-chart">
              {analytics.trend.map((item) => (
                <div className="bar-row" key={item.day}>
                  <span className="bar-label">{item.day}</span>
                  <div className="bar-track">
                    <div className="bar-fill" style={{ width: `${Math.round((item.count / maxTrend) * 100)}%` }} />
                  </div>
                  <span className="bar-value">{item.count} 条</span>
                </div>
              ))}
            </div>
          </div>
        </div>

        <div className="card">
          <div className="card-header">
            <div className="card-title">按流程类型</div>
          </div>
          <div className="card-body">
            <div className="bar-chart">
              {analytics.byType.map((item) => (
                <div className="bar-row" key={item.type}>
                  <span className="bar-label" title={item.type}>{item.type}</span>
                  <div className="bar-track">
                    <div className="bar-fill" style={{ width: `${Math.round((item.total / maxType) * 100)}%` }} />
                  </div>
                  <span className="bar-value">
                    {item.total} 条 · 均 {item.avgHours} 小时
                  </span>
                </div>
              ))}
            </div>
          </div>
        </div>

        <div className="card">
          <div className="card-header">
            <div className="card-title">审批人处理效率</div>
            <span className="badge badge-gray">已处理 Top 10</span>
          </div>
          <div className="card-body">
            {analytics.byApprover.length === 0 ? (
              <div className="muted">暂无审批记录</div>
            ) : (
              <div className="bar-chart">
                {analytics.byApprover.map((item) => (
                  <div className="bar-row" key={item.name}>
                    <span className="bar-label" title={item.name}>{item.name}</span>
                    <div className="bar-track">
                      <div
                        className="bar-fill"
                        style={{ width: `${Math.round((item.handled / Math.max(1, analytics.byApprover[0].handled)) * 100)}%` }}
                      />
                    </div>
                    <span className="bar-value">
                      {item.handled} 条 · 均 {item.avgHours} 小时
                    </span>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>

        <div className="card">
          <div className="card-header">
            <div className="card-title">待办积压（超 24 小时）</div>
            <span className="badge badge-yellow">{analytics.bottlenecks.length} 条</span>
          </div>
          <div className="card-body">
            {analytics.bottlenecks.length === 0 ? (
              <div className="muted">没有积压的申请，审批流转顺畅</div>
            ) : (
              <div className="stack" style={{ gap: 8 }}>
                {analytics.bottlenecks.map((item) => (
                  <div className="reminder-item reminder-warning" key={item.id} style={{ cursor: 'default' }}>
                    <div>
                      <div className="reminder-title">
                        {item.title} <span className="badge badge-blue">{item.type}</span>
                      </div>
                      <div className="reminder-desc">
                        申请人 {item.applicant || '—'} · 提交于 {item.applyTime} · 已等待 {item.hours} 小时
                        {item.approver ? ` · 当前审批人：${item.approver}` : ''}
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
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
          <a
            className="btn"
            href={`/api/workspace/export/approvals?scope=${tab === 'mine' ? 'mine' : 'pending'}`}
            download
          >
            <Download size={14} /> 导出 CSV
          </a>
          <button className="btn btn-primary" onClick={openSmartForm}>
            <Sparkles size={14} /> 智能填单
          </button>
          <button className="btn" onClick={openDelegations}>
            <UserCog size={14} /> 审批委托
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
        <button className={`tab ${tab === 'analytics' ? 'active' : ''}`} onClick={() => setTab('analytics')}>
          <BarChart3 size={13} /> 效率分析
        </button>
      </div>

      <div className="card">{tab === 'pending' ? renderPending() : tab === 'mine' ? renderMine() : renderAnalytics()}</div>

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
            <div className="row-between" style={{ marginBottom: 6 }}>
              <label className="field-label" style={{ marginBottom: 0 }}>审批意见</label>
              <button className="btn btn-sm btn-ghost" onClick={draftAdvice} disabled={aiDraftLoading}>
                {aiDraftLoading ? <Loader2 size={13} className="spin" /> : <Sparkles size={13} />}
                {aiDraftLoading ? '起草中...' : 'AI 起草'}
              </button>
            </div>
            <div className="quick-advice">
              {(decision === '批准'
                ? ['同意。', '情况属实，同意。', '同意，请按流程执行。']
                : ['请补充相关材料后再提交。', '不符合制度规定，暂不通过。', '信息不完整，请完善后重新提交。']
              ).map((phrase) => (
                <button key={phrase} type="button" onClick={() => setAdvice(phrase)}>
                  {phrase}
                </button>
              ))}
            </div>
            <textarea className="textarea" value={advice} onChange={(event) => setAdvice(event.target.value)} />
          </div>
        </Modal>
      )}

      {actionTarget && (
        <Modal
          title={actionTarget.mode === 'transfer' ? '转办审批' : '加签协办审批人'}
          onClose={() => setActionTarget(null)}
          footer={
            <>
              <button className="btn" onClick={() => setActionTarget(null)} disabled={actionSubmitting}>
                取消
              </button>
              <button className="btn btn-primary" onClick={submitAction} disabled={actionSubmitting}>
                {actionSubmitting ? '提交中...' : actionTarget.mode === 'transfer' ? '确认转办' : '确认加签'}
              </button>
            </>
          }
        >
          <div className="stack">
            <div className="card" style={{ marginBottom: 0 }}>
              <div className="card-body">
                <div className="list-title">{actionTarget.approval.title}</div>
                <div className="list-meta">
                  {actionTarget.approval.type} · 申请人 {actionTarget.approval.applicant} · {actionTarget.approval.applyTime}
                </div>
              </div>
            </div>
            <div className="muted" style={{ fontSize: 12 }}>
              {actionTarget.mode === 'transfer'
                ? '转办后该申请会从你的待办移到对方待办，由对方处理；你的转办记录会保留在流程进度中。'
                : '加签后对方也会收到该申请的待办，任一人处理即完成流程，其余待办自动关闭。'}
            </div>
            <Field
              label={actionTarget.mode === 'transfer' ? '转办给（账号或姓名）' : '加签给（账号或姓名）'}
              required
              error={actionErrors.userName}
            >
              <input
                className={`input${actionErrors.userName ? ' is-invalid' : ''}`}
                placeholder="例如：soli 或 小罗"
                value={actionUserName}
                autoFocus
                aria-invalid={!!actionErrors.userName}
                onChange={(event) => {
                  setActionUserName(event.target.value);
                  if (actionErrors.userName) setActionErrors({});
                }}
              />
            </Field>
            <Field label="说明（可选）">
              <textarea
                className="textarea"
                rows={2}
                placeholder={actionTarget.mode === 'transfer' ? '例如：我出差中，请代为审批' : '例如：请财务同事一起把关'}
                value={actionAdvice}
                onChange={(event) => setActionAdvice(event.target.value)}
              />
            </Field>
          </div>
        </Modal>
      )}

      {delegationOpen && (
        <Modal
          title="审批委托"
          onClose={() => setDelegationOpen(false)}
          footer={
            <button className="btn" onClick={() => setDelegationOpen(false)}>
              关闭
            </button>
          }
        >
          <div className="stack">
            <div className="muted" style={{ fontSize: 12 }}>
              设置委托后，在生效时间段内对方会在「待我审批」中看到并处理你的待审批申请，审批意见自动标注「代 XX 审批」。适合出差、休假期间使用。
            </div>
            <div className="card" style={{ marginBottom: 0 }}>
              <div className="card-body stack">
                <div className="card-title">新增委托</div>
                <Field label="代理人（账号或姓名）" required error={delegationErrors.name}>
                  <input
                    className={`input${delegationErrors.name ? ' is-invalid' : ''}`}
                    placeholder="例如：soli 或 小罗"
                    value={delegationName}
                    aria-invalid={!!delegationErrors.name}
                    onChange={(event) => {
                      setDelegationName(event.target.value);
                      if (delegationErrors.name) setDelegationErrors((prev) => ({ ...prev, name: '' }));
                    }}
                  />
                </Field>
                <div className="row" style={{ gap: 8 }}>
                  <Field label="开始时间" required error={delegationErrors.start} style={{ flex: 1 }}>
                    <input
                      className={`input${delegationErrors.start ? ' is-invalid' : ''}`}
                      type="datetime-local"
                      value={delegationStart}
                      aria-invalid={!!delegationErrors.start}
                      onChange={(event) => {
                        setDelegationStart(event.target.value);
                        if (delegationErrors.start) setDelegationErrors((prev) => ({ ...prev, start: '' }));
                      }}
                    />
                  </Field>
                  <Field label="结束时间" required error={delegationErrors.end} style={{ flex: 1 }}>
                    <input
                      className={`input${delegationErrors.end ? ' is-invalid' : ''}`}
                      type="datetime-local"
                      value={delegationEnd}
                      min={delegationStart || undefined}
                      aria-invalid={!!delegationErrors.end}
                      onChange={(event) => {
                        setDelegationEnd(event.target.value);
                        if (delegationErrors.end) setDelegationErrors((prev) => ({ ...prev, end: '' }));
                      }}
                    />
                  </Field>
                </div>
                <Field label="流程类型（可选，留空表示全部）">
                  <input
                    className="input"
                    placeholder="例如：费用报销 / 请假申请"
                    value={delegationType}
                    onChange={(event) => setDelegationType(event.target.value)}
                  />
                </Field>
                <div className="row">
                  <button className="btn btn-primary" onClick={submitDelegation} disabled={delegationSaving}>
                    {delegationSaving ? <Loader2 size={14} className="spin" /> : <UserCog size={14} />}
                    {delegationSaving ? '保存中...' : '保存委托'}
                  </button>
                </div>
              </div>
            </div>
            <div className="card" style={{ marginBottom: 0 }}>
              <div className="card-header">
                <div className="card-title">我设置的委托</div>
                <span className="badge badge-gray">{delegations.length} 条</span>
              </div>
              <div className="card-body">
                {delegationLoading ? (
                  <div className="muted">加载中...</div>
                ) : delegations.length === 0 ? (
                  <div className="muted">还没有设置审批委托</div>
                ) : (
                  <div className="stack" style={{ gap: 8 }}>
                    {delegations.map((item) => (
                      <div className="reminder-item reminder-info" key={item.id} style={{ cursor: 'default' }}>
                        <div>
                          <div className="reminder-title">
                            {item.name}（{item.username}）
                            {item.active ? <span className="badge badge-green">生效中</span> : <span className="badge badge-gray">未生效</span>}
                          </div>
                          <div className="reminder-desc">
                            {item.startTime} ~ {item.endTime} · {item.typeName || '全部流程类型'}
                          </div>
                        </div>
                        <button className="btn btn-sm btn-ghost" onClick={() => removeDelegation(item.id)}>
                          取消委托
                        </button>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
            {delegationsToMe.length > 0 && (
              <div className="card" style={{ marginBottom: 0 }}>
                <div className="card-header">
                  <div className="card-title">委托给我的</div>
                  <span className="badge badge-gray">{delegationsToMe.length} 条</span>
                </div>
                <div className="card-body">
                  <div className="stack" style={{ gap: 8 }}>
                    {delegationsToMe.map((item) => (
                      <div className="reminder-item reminder-info" key={item.id} style={{ cursor: 'default' }}>
                        <div>
                          <div className="reminder-title">
                            {item.name}（{item.username}）
                            {item.active ? <span className="badge badge-green">生效中</span> : <span className="badge badge-gray">未生效</span>}
                          </div>
                          <div className="reminder-desc">
                            {item.startTime} ~ {item.endTime} · {item.typeName || '全部流程类型'}
                          </div>
                        </div>
                      </div>
                    ))}
                  </div>
                </div>
              </div>
            )}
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
              <div className="quick-advice">
                {(batchDecision === '批准'
                  ? ['同意。', '情况属实，同意。', '批量同意']
                  : ['请补充相关材料后再提交。', '不符合制度规定，暂不通过。']
                ).map((phrase) => (
                  <button key={phrase} type="button" onClick={() => setBatchAdvice(phrase)}>
                    {phrase}
                  </button>
                ))}
              </div>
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
                  {workflowDetail?.success && (
                    <div className="row" style={{ marginTop: 10 }}>
                      <button className="btn btn-sm" onClick={() => openReplay(flowDetail.id)} disabled={replayLoading}>
                        {replayLoading ? <Loader2 size={13} className="spin" /> : <History size={13} />} 回放流程
                      </button>
                    </div>
                  )}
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
              <div className="card">
                <div className="card-header">
                  <div className="card-title">
                    <MessageSquare size={15} /> 讨论
                  </div>
                  <span className="badge badge-gray">{comments.length} 条</span>
                </div>
                <div className="card-body stack">
                  <div className="row" style={{ alignItems: 'flex-start' }}>
                    <textarea
                      className="textarea"
                      style={{ flex: 1 }}
                      rows={2}
                      placeholder="补充说明、询问进度或提醒审批人..."
                      value={commentText}
                      maxLength={500}
                      onChange={(event) => setCommentText(event.target.value)}
                    />
                    <button className="btn btn-primary btn-sm" onClick={postProcessComment} disabled={commentPosting}>
                      {commentPosting ? <Loader2 size={13} className="spin" /> : <Send size={13} />} 发布
                    </button>
                  </div>
                  <div className="stack" style={{ gap: 8 }}>
                    {comments.length === 0 ? (
                      <div className="muted" style={{ fontSize: 13 }}>
                        还没有讨论，发布第一条说明或问题吧，其他参与人会收到站内通知
                      </div>
                    ) : (
                      comments.map((entry) => (
                        <div key={entry.id} className="task-comment">
                          <div className="task-avatar">{(entry.author || '?').slice(0, 1)}</div>
                          <div className="task-comment-main">
                            <div className="row-between">
                              <span className="task-comment-author">
                                {entry.author || '成员'} <span className="muted">{entry.createdAt}</span>
                              </span>
                              {(entry.userId === me?.user?.id || commentCanManage) && (
                                <button
                                  className="icon-btn"
                                  onClick={() => removeProcessComment(entry)}
                                  aria-label="删除评论"
                                  disabled={commentBusyId === entry.id}
                                >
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
              </div>
              {workflowDetail?.success && !!workflowDetail.nodes?.length && (
                <div className="card">
                  <div className="card-header">
                    <div className="card-title">工作流节点</div>
                    <span className="badge badge-purple">{workflowDetail.nodes.length} 个节点</span>
                  </div>
                  <div className="card-body">
                    <div className="stack" style={{ gap: 8 }}>
                      {workflowDetail.nodes.map((node) => {
                        const statusMeta =
                          node.status === 'done'
                            ? { label: '已完成', cls: 'badge-green' }
                            : node.status === 'active'
                              ? { label: '进行中', cls: 'badge-blue' }
                              : node.status === 'rejected'
                                ? { label: '已驳回', cls: 'badge-red' }
                                : { label: '未到达', cls: 'badge-gray' };
                        const typeLabel: Record<string, string> = {
                          start: '开始',
                          approve: '审批',
                          joint: '会审',
                          condition: '条件分支',
                          message: '消息',
                          cc: '抄送',
                          parallel: '并行分支',
                          join: '汇聚',
                          subprocess: '子流程',
                          signal: '信号捕获',
                          end: '结束',
                        };
                        return (
                          <div className="reminder-item reminder-info" key={node.id} style={{ cursor: 'default' }}>
                            <div>
                              <div className="reminder-title">
                                {node.name}
                                <span className="badge badge-gray">{typeLabel[node.type] || node.type}</span>
                                <span className={`badge ${statusMeta.cls}`}>{statusMeta.label}</span>
                              </div>
                              {node.tasks.length > 0 && (
                                <div className="reminder-desc">
                                  {node.tasks
                                    .map(
                                      (task) =>
                                        `${task.assignee || '审批人'}：${
                                          task.status === 'approved'
                                            ? '已批准'
                                            : task.status === 'rejected'
                                              ? '已驳回'
                                              : task.status === 'skipped'
                                                ? '已跳过'
                                                : '待处理'
                                        }${task.advice ? `（${task.advice}）` : ''}`,
                                    )
                                    .join(' · ')}
                                </div>
                              )}
                            </div>
                          </div>
                        );
                      })}
                    </div>
                  </div>
                </div>
              )}
              {workflowDetail?.success &&
                (workflowDetail.nodes || []).some((node) => node.type === 'signal' && node.status === 'active') && (
                  <div className="card">
                    <div className="card-header">
                      <div className="card-title">等待信号</div>
                      <span className="badge badge-purple">流程暂停中</span>
                    </div>
                    <div className="card-body stack">
                      <div className="muted" style={{ fontSize: 12 }}>
                        流程正在等待信号：
                        {(workflowDetail.nodes || [])
                          .filter((node) => node.type === 'signal' && node.status === 'active')
                          .map((node) => node.name)
                          .join('、')}
                        。发送同名信号后流程将继续流转；审批节点配置的边界信号也可在此触发中断跳转。
                      </div>
                      <div className="row" style={{ gap: 8 }}>
                        <input
                          className="input"
                          style={{ flex: 1 }}
                          placeholder="输入信号名称，例如 goods_received"
                          value={signalName}
                          onChange={(event) => setSignalName(event.target.value)}
                          onKeyDown={(event) => {
                            if (event.key === 'Enter' && flowDetail) sendSignal(flowDetail.id);
                          }}
                        />
                        <button className="btn btn-primary" onClick={() => flowDetail && sendSignal(flowDetail.id)} disabled={signalSending}>
                          {signalSending ? <Loader2 size={13} className="spin" /> : <Send size={13} />} 发送信号
                        </button>
                      </div>
                    </div>
                  </div>
                )}
              {workflowDetail?.success && !!workflowDetail.logs?.length && (
                <div className="card">
                  <div className="card-header">
                    <div className="card-title">流转日志</div>
                    <span className="badge badge-gray">{workflowDetail.logs.length} 条</span>
                  </div>
                  <div className="card-body">
                    <div className="stack" style={{ gap: 6 }}>
                      {workflowDetail.logs.map((log) => (
                        <div key={log.id} className="list-meta" style={{ display: 'block' }}>
                          <span className="badge badge-gray">{log.createdAt}</span> {log.detail}
                        </div>
                      ))}
                    </div>
                  </div>
                </div>
              )}
              {flowForm?.success && !!flowForm.fields?.length && (
                <div className="card">
                  <div className="card-header">
                    <div className="card-title">表单字段</div>
                    <span className="badge badge-gray">
                      {flowForm.scope === 'submit'
                        ? '申请人提交'
                        : flowForm.scope?.startsWith('node:')
                          ? `当前节点：${flowForm.nodeName || ''}`
                          : '只读查看'}
                    </span>
                  </div>
                  <div className="card-body">
                    <div className="stack" style={{ gap: 8 }}>
                      {flowForm.fields
                        .filter((field) => field.permission !== 'hidden')
                        .map((field) => {
                          const editable = flowForm.scope?.startsWith('node:') && (field.permission === 'editable' || field.permission === 'required');
                          const permLabel: Record<string, string> = {
                            editable: '可编辑',
                            readonly: '只读',
                            required: '必填',
                            hidden: '隐藏',
                          };
                          const fieldError = flowFormErrors[field.key];
                          const updateValue = (value: string) => {
                            setFormValues((prev) => ({ ...prev, [field.key]: value }));
                            if (flowFormErrors[field.key]) {
                              setFlowFormErrors((prev) => ({ ...prev, [field.key]: '' }));
                            }
                          };
                          return (
                            <div className={`field${fieldError ? ' has-error' : ''}`} key={field.key} style={{ marginBottom: 0 }}>
                              <label className="field-label" style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                                {field.label}
                                <span className={`badge ${field.permission === 'required' ? 'badge-yellow' : field.permission === 'editable' ? 'badge-blue' : 'badge-gray'}`}>
                                  {permLabel[field.permission] || field.permission}
                                </span>
                              </label>
                              {editable ? (
                                field.type === 'textarea' ? (
                                  <textarea
                                    className={`textarea${fieldError ? ' is-invalid' : ''}`}
                                    rows={2}
                                    value={formValues[field.key] || ''}
                                    aria-invalid={!!fieldError}
                                    onChange={(event) => updateValue(event.target.value)}
                                  />
                                ) : field.type === 'select' ? (
                                  <select
                                    className={`select${fieldError ? ' is-invalid' : ''}`}
                                    value={formValues[field.key] || ''}
                                    aria-invalid={!!fieldError}
                                    onChange={(event) => updateValue(event.target.value)}
                                  >
                                    <option value="">请选择</option>
                                    {(field.options || '')
                                      .split(/[,，]/)
                                      .map((item) => item.trim())
                                      .filter(Boolean)
                                      .map((option) => (
                                        <option key={option} value={option}>
                                          {option}
                                        </option>
                                      ))}
                                  </select>
                                ) : (
                                  <input
                                    className={`input${fieldError ? ' is-invalid' : ''}`}
                                    value={formValues[field.key] || ''}
                                    aria-invalid={!!fieldError}
                                    onChange={(event) => updateValue(event.target.value)}
                                  />
                                )
                              ) : (
                                <div className="list-desc" style={{ marginTop: 0 }}>
                                  {field.value || '—'}
                                </div>
                              )}
                              {fieldError && <div className="field-error">{fieldError}</div>}
                            </div>
                          );
                        })}
                      {flowForm.scope?.startsWith('node:') &&
                        flowForm.fields.some((field) => field.permission === 'editable' || field.permission === 'required') && (
                          <div className="row">
                            <button className="btn btn-sm btn-primary" onClick={() => saveFlowForm(flowForm.processId || 0)} disabled={formSaving}>
                              {formSaving ? <Loader2 size={13} className="spin" /> : null} 保存表单修改
                            </button>
                          </div>
                        )}
                    </div>
                  </div>
                </div>
              )}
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
                      {smartField('title', '报销标题', 'text', undefined, { required: true, placeholder: '例如：客户拜访打车费' })}
                      {smartField('amount', '金额（元）', 'number', undefined, { required: true, min: 0, step: 0.01, placeholder: '例如：128.5' })}
                      {smartField('expense_type', '报销方式', 'select', ['现金', '银行卡', '其他'], { required: true })}
                      {smartField('invoices', '票据张数', 'number', undefined, { min: 0, step: 1, placeholder: '例如：1' })}
                      <div style={{ gridColumn: '1 / -1' }}>{smartField('reason', '报销事由', 'textarea', undefined, { required: true, placeholder: '说明费用发生的业务背景' })}</div>
                    </>
                  )}
                  {smartResult.type === 'leave' && (
                    <>
                      {smartField('leave_type', '请假类型', 'select', ['年假', '事假', '病假', '婚假', '产假及哺乳假', '陪产假', '丧假'], { required: true })}
                      {smartField('days', '天数', 'number', undefined, { required: true, min: 0.5, step: 0.5, placeholder: '例如：1' })}
                      {smartField('start_time', '开始时间', 'datetime-local', undefined, { required: true })}
                      {smartField('end_time', '结束时间', 'datetime-local', undefined, { required: true })}
                      <div style={{ gridColumn: '1 / -1' }}>{smartField('reason', '请假事由', 'textarea', undefined, { required: true, placeholder: '说明请假原因与工作交接安排' })}</div>
                    </>
                  )}
                  {smartResult.type === 'task' && (
                    <>
                      {smartField('title', '任务标题', 'text', undefined, { required: true, placeholder: '例如：整理 Q1 客户反馈' })}
                      {smartField('type', '任务类型', 'select', ['公事', '私事'])}
                      {smartField('assignees', '接收人（逗号分隔）', 'text', undefined, { required: true, placeholder: '例如：soli, 红之花' })}
                      {smartField('due_date', '截止日期', 'date')}
                      <div style={{ gridColumn: '1 / -1' }}>{smartField('description', '任务描述', 'textarea', undefined, { placeholder: '补充任务背景、交付标准或注意事项' })}</div>
                    </>
                  )}
                  {smartResult.type === 'schedule' && (
                    <>
                      {smartField('title', '日程标题', 'text', undefined, { required: true, placeholder: '例如：项目周会' })}
                      {smartField('priority', '优先级', 'select', ['一般', '重要', '紧急'])}
                      {smartField('start_time', '开始时间', 'datetime-local', undefined, { required: true })}
                      {smartField('end_time', '结束时间', 'datetime-local', undefined, { required: true })}
                      <div style={{ gridColumn: '1 / -1' }}>{smartField('description', '日程描述', 'textarea', undefined, { placeholder: '会议议程、地点或注意事项' })}</div>
                    </>
                  )}
                </div>
              </>
            )}
          </div>
        </Modal>
      )}
      {replayData && (
        <WorkflowReplay
          title={replayData.instance ? `流程 #${replayData.instance.id}` : '流程回放'}
          workflow={replayData.workflow || null}
          steps={(replayData.steps || []).map((step) => ({
            nodeId: step.nodeId,
            nodeName: step.nodeName,
            action: step.action,
            detail: step.detail,
            operator: step.operator,
            createdAt: step.createdAt,
          }))}
          onClose={() => setReplayData(null)}
        />
      )}
    </div>
  );
}
