import { useCallback, useEffect, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  ArrowRightLeft,
  BarChart3,
  CheckCircle2,
  Clock,
  FilePlus2,
  GitBranch,
  History,
  Loader2,
  Pencil,
  Play,
  Plus,
  RotateCcw,
  Send,
  ShieldCheck,
  Sparkles,
  Timer,
  Trash2,
  XCircle,
  Zap,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import { WorkflowDesigner } from '../components/WorkflowDesigner';
import { WorkflowReplay } from '../components/WorkflowReplay';
import type {
  ApprovalRule,
  EvidenceChainStatus,
  EvidenceRecord,
  ProcessTemplate,
  WorkflowDef,
  WorkflowImpact,
  WorkflowMiningResult,
  WorkflowMonitorResult,
  WorkflowReplayResult,
  WorkflowVersion,
} from '../types';

const FIELD_TYPES = [
  { value: 'text', label: '单行文本' },
  { value: 'textarea', label: '多行文本' },
  { value: 'number', label: '数字' },
  { value: 'date', label: '日期' },
  { value: 'select', label: '下拉选择' },
];

const OPERATORS = [
  { value: '<=', label: '小于等于' },
  { value: '<', label: '小于' },
  { value: '>=', label: '大于等于' },
  { value: '>', label: '大于' },
  { value: '=', label: '等于' },
  { value: 'contains', label: '包含' },
];

const CONDITION_FIELDS = [
  { value: 'amount', label: '报销金额（元）' },
  { value: 'days', label: '请假/出差天数' },
  { value: 'title', label: '申请标题' },
  { value: 'type', label: '流程类型' },
];

interface FieldDraft {
  key?: string;
  label: string;
  type: string;
  required: boolean;
  options: string;
}

export function ProcessDesigner() {
  const { toast } = useToast();
  const [tab, setTab] = useState<'templates' | 'rules' | 'evidence' | 'monitor'>('templates');
  const [templates, setTemplates] = useState<ProcessTemplate[]>([]);
  const [rules, setRules] = useState<ApprovalRule[]>([]);
  const [records, setRecords] = useState<EvidenceRecord[]>([]);
  const [chain, setChain] = useState<EvidenceChainStatus | null>(null);
  const [loading, setLoading] = useState(true);

  const [editorOpen, setEditorOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [tplName, setTplName] = useState('');
  const [tplCategory, setTplCategory] = useState('');
  const [tplDescription, setTplDescription] = useState('');
  const [tplFields, setTplFields] = useState<FieldDraft[]>([{ label: '', type: 'text', required: true, options: '' }]);
  const [tplApprovers, setTplApprovers] = useState('');
  const [draftWorkflow, setDraftWorkflow] = useState<WorkflowDef | null>(null);
  const [saving, setSaving] = useState(false);
  const [designerFor, setDesignerFor] = useState<{ mode: 'template'; template: ProcessTemplate } | { mode: 'draft' } | null>(null);
  const [tplFieldPerms, setTplFieldPerms] = useState<Record<string, Record<string, string>>>({});
  const [versionTarget, setVersionTarget] = useState<ProcessTemplate | null>(null);
  const [versions, setVersions] = useState<WorkflowVersion[]>([]);
  const [versionsLoading, setVersionsLoading] = useState(false);
  const [grayPercent, setGrayPercent] = useState(100);
  const [publishing, setPublishing] = useState(false);
  const [monitor, setMonitor] = useState<WorkflowMonitorResult | null>(null);
  const [monitorLoading, setMonitorLoading] = useState(false);
  const [monitorStatus, setMonitorStatus] = useState('');
  const [monitorKeyword, setMonitorKeyword] = useState('');
  const [urgeRunning, setUrgeRunning] = useState(false);
  const [replayData, setReplayData] = useState<WorkflowReplayResult | null>(null);
  const [replayLoading, setReplayLoading] = useState<number | null>(null);
  const [selectedInstances, setSelectedInstances] = useState<number[]>([]);
  const [batchTarget, setBatchTarget] = useState('');
  const [batchAdvice, setBatchAdvice] = useState('');
  const [batchBusy, setBatchBusy] = useState(false);
  const [batchModal, setBatchModal] = useState<'transfer' | 'terminate' | null>(null);
  const [mining, setMining] = useState<WorkflowMiningResult | null>(null);
  const [miningLoading, setMiningLoading] = useState(false);
  const [miningDays, setMiningDays] = useState(30);
  const [miningTemplateId, setMiningTemplateId] = useState('');
  const [migrating, setMigrating] = useState(false);

  const [submitTarget, setSubmitTarget] = useState<ProcessTemplate | null>(null);
  const [submitTitle, setSubmitTitle] = useState('');
  const [submitValues, setSubmitValues] = useState<Record<string, string>>({});
  const [submitting, setSubmitting] = useState(false);

  const [aiText, setAiText] = useState('');
  const [aiGenerating, setAiGenerating] = useState(false);
  const [aiHint, setAiHint] = useState('');
  const [ruleText, setRuleText] = useState('');
  const [ruleGenerating, setRuleGenerating] = useState(false);
  const [ruleName, setRuleName] = useState('');
  const [ruleType, setRuleType] = useState('');
  const [ruleField, setRuleField] = useState('amount');
  const [ruleOperator, setRuleOperator] = useState('<=');
  const [ruleValue, setRuleValue] = useState('');
  const [ruleAdvice, setRuleAdvice] = useState('');
  const [ruleSaving, setRuleSaving] = useState(false);
  const [running, setRunning] = useState(false);
  const [verifying, setVerifying] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [tplRes, ruleRes, evRes] = await Promise.all([api.processTemplates(), api.approvalRules(), api.evidence(20)]);
      setTemplates(tplRes.templates || []);
      setRules(ruleRes.rules || []);
      setRecords(evRes.records || []);
      setChain(evRes.chain || null);
    } catch (error: any) {
      toast(error?.message || '加载流程设计数据失败', 'error');
    } finally {
      setLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    load();
  }, [load]);

  const openCreate = () => {
    setEditingId(null);
    setTplName('');
    setTplCategory('');
    setTplDescription('');
    setTplFields([{ label: '', type: 'text', required: true, options: '' }]);
    setTplApprovers('');
    setDraftWorkflow(null);
    setTplFieldPerms({});
    setAiText('');
    setAiHint('');
    setEditorOpen(true);
  };

  const openEdit = (tpl: ProcessTemplate) => {
    setEditingId(tpl.id);
    setTplName(tpl.name);
    setTplCategory(tpl.category || '');
    setTplDescription(tpl.description || '');
    setTplFields(
      (tpl.formFields || []).map((field) => ({
        key: field.key,
        label: field.label,
        type: field.type || 'text',
        required: !!field.required,
        options: field.options || '',
      })),
    );
    setTplApprovers((tpl.approvers || []).join(';'));
    setDraftWorkflow(tpl.workflow || null);
    setTplFieldPerms(tpl.fieldPermissions || {});
    setAiText('');
    setAiHint('');
    setEditorOpen(true);
  };

  const updateField = (index: number, patch: Partial<FieldDraft>) => {
    setTplFields((prev) => prev.map((field, i) => (i === index ? { ...field, ...patch } : field)));
  };

  const generateWorkflowDraft = async () => {
    if (aiGenerating) return;
    if (!aiText.trim()) {
      toast('请用一句话描述审批需求，例如：请假 3 天以上需要部门经理审批', 'error');
      return;
    }
    setAiGenerating(true);
    try {
      const response = await api.generateWorkflow(aiText.trim());
      if (!response.success) {
        toast(response.message || '生成失败', 'error');
        return;
      }
      if (response.name) setTplName(response.name);
      if (response.category !== undefined) setTplCategory(response.category || '');
      if (response.description !== undefined) setTplDescription(response.description || '');
      if (response.formFields && response.formFields.length > 0) {
        setTplFields(
          response.formFields.map((field) => ({
            key: field.key,
            label: field.label,
            type: field.type || 'text',
            required: !!field.required,
            options: field.options || '',
          })),
        );
      }
      if (response.approvers && response.approvers.length > 0) {
        setTplApprovers(response.approvers.join(';'));
      }
      if (response.workflow) {
        setDraftWorkflow(response.workflow);
      }
      setTplFieldPerms({});
      setAiHint(
        `${response.summary || '已生成流程草稿'}${response.generatedBy === 'ai' ? '（AI 生成）' : '（规则生成）'}，可打开流程设计器继续调整`,
      );
      toast(response.message || '已生成流程草稿', 'success');
    } catch (error: any) {
      toast(error?.message || '生成失败', 'error');
    } finally {
      setAiGenerating(false);
    }
  };

  const saveTemplate = async () => {
    if (saving) return;
    if (!tplName.trim()) {
      toast('请填写流程名称', 'error');
      return;
    }
    const usedKeys = new Set<string>();
    const fields = tplFields
      .filter((field) => field.label.trim())
      .map((field, index) => {
        let key = field.key && field.key.trim() ? field.key.trim() : `field_${index + 1}`;
        while (usedKeys.has(key)) {
          key = `${key}_${index + 1}`;
        }
        usedKeys.add(key);
        return {
          key,
          label: field.label.trim(),
          type: field.type,
          required: field.required,
          options: field.options.trim(),
        };
      });
    if (fields.length === 0) {
      toast('请至少配置一个表单字段', 'error');
      return;
    }
    const approvers = tplApprovers
      .split(/[,;，；、\s]+/)
      .map((item) => item.trim())
      .filter(Boolean);
    const wfApprovers = (draftWorkflow?.nodes || []).flatMap((node) =>
      node.type === 'approve' || node.type === 'joint' ? node.approvers || [] : [],
    );
    const finalApprovers = approvers.length > 0 ? approvers : Array.from(new Set(wfApprovers));
    if (finalApprovers.length === 0) {
      toast('请填写至少一位审批人（账号或姓名），或在流程设计中配置审批人', 'error');
      return;
    }
    setSaving(true);
    try {
      const payload = {
        name: tplName.trim(),
        category: tplCategory.trim(),
        description: tplDescription.trim(),
        formFields: fields,
        approvers: finalApprovers,
        workflow: draftWorkflow || undefined,
        fieldPermissions: tplFieldPerms,
      };
      const response = editingId ? await api.updateProcessTemplate(editingId, payload) : await api.createProcessTemplate(payload);
      if (!response.success) {
        toast(response.message || '保存失败', 'error');
        return;
      }
      toast(response.message || '已保存', 'success');
      setEditorOpen(false);
      await load();
    } catch (error: any) {
      toast(error?.message || '保存失败', 'error');
    } finally {
      setSaving(false);
    }
  };

  const removeTemplate = async (tpl: ProcessTemplate) => {
    if (!window.confirm(`确定删除流程模板「${tpl.name}」吗？`)) {
      return;
    }
    try {
      const response = await api.deleteProcessTemplate(tpl.id);
      if (!response.success) {
        toast(response.message || '删除失败', 'error');
        return;
      }
      toast(response.message || '已删除', 'success');
      await load();
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const openSubmit = (tpl: ProcessTemplate) => {
    setSubmitTarget(tpl);
    setSubmitTitle('');
    setSubmitValues({});
  };

  const submitTemplate = async () => {
    if (!submitTarget || submitting) return;
    setSubmitting(true);
    try {
      const response = await api.submitProcessTemplate(submitTarget.id, {
        title: submitTitle.trim() || undefined,
        values: submitValues,
      });
      if (!response.success) {
        toast(response.message || '提交失败', 'error');
        return;
      }
      toast(response.message || '已提交', 'success');
      setSubmitTarget(null);
      await load();
    } catch (error: any) {
      toast(error?.message || '提交失败', 'error');
    } finally {
      setSubmitting(false);
    }
  };

  const createRule = async () => {
    if (ruleSaving) return;
    if (!ruleName.trim() || !ruleValue.trim()) {
      toast('请填写规则名称和条件值', 'error');
      return;
    }
    setRuleSaving(true);
    try {
      const response = await api.createApprovalRule({
        name: ruleName.trim(),
        typeName: ruleType.trim(),
        conditionField: ruleField,
        operator: ruleOperator,
        conditionValue: ruleValue.trim(),
        advice: ruleAdvice.trim(),
      });
      if (!response.success) {
        toast(response.message || '保存失败', 'error');
        return;
      }
      toast(response.message || '已新增规则', 'success');
      setRuleName('');
      setRuleType('');
      setRuleValue('');
      setRuleAdvice('');
      await load();
    } catch (error: any) {
      toast(error?.message || '保存失败', 'error');
    } finally {
      setRuleSaving(false);
    }
  };

  const removeRule = async (rule: ApprovalRule) => {
    if (!window.confirm(`确定删除规则「${rule.name}」吗？`)) {
      return;
    }
    try {
      const response = await api.deleteApprovalRule(rule.id);
      if (!response.success) {
        toast(response.message || '删除失败', 'error');
        return;
      }
      toast(response.message || '已删除', 'success');
      await load();
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const runRules = async () => {
    if (running) return;
    setRunning(true);
    try {
      const response = await api.runApprovalRules();
      if (!response.success) {
        toast(response.message || '执行失败', 'error');
        return;
      }
      toast(response.message || '规则执行完成', 'success');
      await load();
    } catch (error: any) {
      toast(error?.message || '执行失败', 'error');
    } finally {
      setRunning(false);
    }
  };

  const verifyChain = async () => {
    if (verifying) return;
    setVerifying(true);
    try {
      const response = await api.verifyEvidence();
      setChain(response);
      toast(response.valid ? `存证链校验通过，共 ${response.total} 条记录` : `存证链校验失败，第 ${response.brokenAt} 条记录异常`, response.valid ? 'success' : 'error');
    } catch (error: any) {
      toast(error?.message || '校验失败', 'error');
    } finally {
      setVerifying(false);
    }
  };

  const openVersions = async (tpl: ProcessTemplate) => {
    setVersionTarget(tpl);
    setVersions([]);
    setGrayPercent(100);
    setVersionsLoading(true);
    try {
      const response = await api.templateVersions(tpl.id);
      setVersions(response.versions || []);
    } catch (error: any) {
      toast(error?.message || '加载版本失败', 'error');
    } finally {
      setVersionsLoading(false);
    }
  };

  const publishVersion = async () => {
    if (!versionTarget || publishing) return;
    setPublishing(true);
    try {
      const response = await api.publishTemplateVersion(versionTarget.id, grayPercent);
      if (!response.success) {
        toast(response.message || '发布失败', 'error');
        return;
      }
      toast(response.message || '已发布', 'success');
      const list = await api.templateVersions(versionTarget.id);
      setVersions(list.versions || []);
      await load();
    } catch (error: any) {
      toast(error?.message || '发布失败', 'error');
    } finally {
      setPublishing(false);
    }
  };

  const rollbackVersion = async (version: number) => {
    if (!versionTarget) return;
    if (!window.confirm(`确定回滚到版本 v${version} 吗？回滚后该版本将全量生效。`)) return;
    try {
      const response = await api.rollbackTemplateVersion(versionTarget.id, version);
      if (!response.success) {
        toast(response.message || '回滚失败', 'error');
        return;
      }
      toast(response.message || '已回滚', 'success');
      const list = await api.templateVersions(versionTarget.id);
      setVersions(list.versions || []);
      await load();
    } catch (error: any) {
      toast(error?.message || '回滚失败', 'error');
    }
  };

  const loadMonitor = useCallback(async () => {
    setMonitorLoading(true);
    try {
      const response = await api.workflowMonitor({
        status: monitorStatus || undefined,
        keyword: monitorKeyword.trim() || undefined,
      });
      setMonitor(response);
      setSelectedInstances((prev) => prev.filter((id) => (response.instances || []).some((item) => item.processId === id)));
    } catch (error: any) {
      toast(error?.message || '加载流程监控失败', 'error');
    } finally {
      setMonitorLoading(false);
    }
  }, [monitorStatus, monitorKeyword, toast]);

  const loadMining = useCallback(async () => {
    setMiningLoading(true);
    try {
      const response = await api.workflowMining({
        templateId: miningTemplateId ? Number(miningTemplateId) : undefined,
        days: miningDays,
      });
      setMining(response);
    } catch (error: any) {
      toast(error?.message || '加载流程挖掘失败', 'error');
    } finally {
      setMiningLoading(false);
    }
  }, [miningTemplateId, miningDays, toast]);

  useEffect(() => {
    if (tab === 'monitor') {
      loadMonitor();
      loadMining();
    }
  }, [tab, loadMonitor, loadMining]);

  const toggleInstance = (processId: number) => {
    setSelectedInstances((prev) => (prev.includes(processId) ? prev.filter((id) => id !== processId) : [...prev, processId]));
  };

  const toggleAllInstances = () => {
    const running = (monitor?.instances || []).filter((item) => item.status === 'running').map((item) => item.processId);
    setSelectedInstances((prev) => (prev.length >= running.length ? [] : running));
  };

  const submitBatchTerminate = async () => {
    if (batchBusy || selectedInstances.length === 0) return;
    setBatchBusy(true);
    try {
      const response = await api.batchTerminateWorkflow(selectedInstances);
      toast(response.message || `已终止 ${response.terminated || 0} 个流程`, response.success ? 'success' : 'error');
      setBatchModal(null);
      setSelectedInstances([]);
      await loadMonitor();
    } catch (error: any) {
      toast(error?.message || '批量终止失败', 'error');
    } finally {
      setBatchBusy(false);
    }
  };

  const submitBatchTransfer = async () => {
    if (batchBusy || selectedInstances.length === 0) return;
    if (!batchTarget.trim()) {
      toast('请填写转办对象账号或姓名', 'error');
      return;
    }
    setBatchBusy(true);
    try {
      const response = await api.batchTransferWorkflow(selectedInstances, batchTarget.trim(), batchAdvice.trim() || undefined);
      toast(response.message || `已转办 ${response.transferred || 0} 个流程`, response.success ? 'success' : 'error');
      setBatchModal(null);
      setBatchTarget('');
      setBatchAdvice('');
      setSelectedInstances([]);
      await loadMonitor();
    } catch (error: any) {
      toast(error?.message || '批量转办失败', 'error');
    } finally {
      setBatchBusy(false);
    }
  };

  const migrateInstances = async () => {
    if (!versionTarget || migrating) return;
    if (!window.confirm(`确定将「${versionTarget.name}」的运行中实例迁移到当前保存的流程图吗？无法映射到新流程图的实例会被跳过。`)) return;
    setMigrating(true);
    try {
      const response = await api.migrateTemplateInstances(versionTarget.id);
      toast(response.message || `已迁移 ${response.migrated || 0} 个实例`, response.success ? 'success' : 'error');
      await loadMonitor();
    } catch (error: any) {
      toast(error?.message || '迁移失败', 'error');
    } finally {
      setMigrating(false);
    }
  };

  const urgeOverdue = async () => {
    if (urgeRunning) return;
    setUrgeRunning(true);
    try {
      const response = await api.urgeWorkflowOverdue();
      toast(response.message || '已催办', 'success');
      await loadMonitor();
    } catch (error: any) {
      toast(error?.message || '催办失败', 'error');
    } finally {
      setUrgeRunning(false);
    }
  };

  const openReplay = async (processId: number) => {
    if (replayLoading) return;
    setReplayLoading(processId);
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
      setReplayLoading(null);
    }
  };

  const renderTemplates = () => {
    if (loading) {
      return (
        <div className="card-body stack">
          <div className="skeleton" style={{ height: 72 }} />
          <div className="skeleton" style={{ height: 72 }} />
        </div>
      );
    }
    if (templates.length === 0) {
      return (
        <div className="empty">
          <div className="empty-icon">
            <GitBranch size={20} />
          </div>
          <div className="empty-title">还没有流程模板</div>
          <div className="empty-desc">点击「新建流程模板」配置表单字段与审批人，即可让同事按模板发起申请</div>
        </div>
      );
    }
    return (
      <div className="list">
        {templates.map((tpl) => (
          <div className="list-item" key={tpl.id}>
            <div className="list-main">
              <div className="list-title">
                {tpl.name}
                {tpl.category && <span className="badge badge-blue">{tpl.category}</span>}
                <span className="badge badge-gray">{(tpl.formFields || []).length} 个字段</span>
                <span className="badge badge-purple">{(tpl.approvers || []).length} 位审批人</span>
                {tpl.workflow && <span className="badge badge-green">可视化流程 {tpl.workflow.nodes?.length || 0} 节点</span>}
                {tpl.publishedVersion && <span className="badge badge-blue">已发布 v{tpl.publishedVersion}</span>}
              </div>
              <div className="list-meta">
                <span className="row">
                  <Clock size={12} /> 更新于 {tpl.updatedAt}
                </span>
                {tpl.creator && <span>创建人：{tpl.creator}</span>}
                <span>审批人：{(tpl.approvers || []).join('、')}</span>
              </div>
              {tpl.description && <div className="list-desc">{tpl.description}</div>}
              <div className="list-desc">
                字段：{(tpl.formFields || []).map((field) => field.label).join(' / ')}
              </div>
            </div>
            <div className="list-actions">
              <button className="btn btn-sm btn-primary" onClick={() => openSubmit(tpl)}>
                <Send size={13} /> 发起
              </button>
              <button className="btn btn-sm" onClick={() => setDesignerFor({ mode: 'template', template: tpl })}>
                <GitBranch size={13} /> 流程设计
              </button>
              <button className="btn btn-sm" onClick={() => openVersions(tpl)}>
                <History size={13} /> 版本
              </button>
              <button className="btn btn-sm" onClick={() => openEdit(tpl)}>
                <Pencil size={13} /> 编辑
              </button>
              <button className="btn btn-sm btn-ghost" onClick={() => removeTemplate(tpl)}>
                <Trash2 size={13} /> 删除
              </button>
            </div>
          </div>
        ))}
      </div>
    );
  };

  const generateRule = async () => {
    if (ruleGenerating) return;
    if (!ruleText.trim()) {
      toast('请用一句话描述规则，例如：500 元以下的费用报销自动批准', 'error');
      return;
    }
    setRuleGenerating(true);
    try {
      const response = await api.generateApprovalRule(ruleText.trim());
      if (!response.success || !response.rule) {
        toast(response.message || '未能识别规则条件', 'error');
        return;
      }
      setRuleName(response.rule.name);
      setRuleType(response.rule.typeName || '');
      setRuleField(response.rule.conditionField);
      setRuleOperator(response.rule.operator);
      setRuleValue(response.rule.conditionValue);
      setRuleAdvice(response.rule.advice || '');
      toast(response.generatedBy === 'ai' ? 'AI 已生成规则草稿，请确认后保存' : '已生成规则草稿，请确认后保存', 'success');
    } catch (error: any) {
      toast(error?.message || '生成规则失败', 'error');
    } finally {
      setRuleGenerating(false);
    }
  };

  const renderRules = () => (
    <div className="card-body stack">
      <div className="card" style={{ marginBottom: 0 }}>
        <div className="card-header">
          <div className="card-title">
            <Sparkles size={15} /> 用一句话生成规则
          </div>
          <span className="badge badge-gray">自然语言 → 规则草稿</span>
        </div>
        <div className="card-body stack">
          <div className="row" style={{ gap: 8 }}>
            <input
              className="input"
              style={{ flex: 1 }}
              placeholder="例如：500 元以下的费用报销自动批准 / 请假 1 天以内自动批准"
              value={ruleText}
              onChange={(event) => setRuleText(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') {
                  generateRule();
                }
              }}
            />
            <button className="btn btn-primary" onClick={generateRule} disabled={ruleGenerating}>
              {ruleGenerating ? <Loader2 size={14} className="spin" /> : <Sparkles size={14} />} AI 生成规则
            </button>
          </div>
          <div className="muted" style={{ fontSize: 12 }}>
            生成结果会填入下方表单，确认无误后点击「保存规则」生效。
          </div>
        </div>
      </div>

      <div className="card" style={{ marginBottom: 0 }}>
        <div className="card-header">
          <div className="card-title">
            <Zap size={15} /> 新增自动审批规则
          </div>
          <span className="badge badge-gray">命中规则的申请提交后自动批准</span>
        </div>
        <div className="card-body stack">
          <div className="row" style={{ gap: 8 }}>
            <div className="field" style={{ flex: 1 }}>
              <label className="field-label">规则名称</label>
              <input className="input" placeholder="例如：小额报销自动批准" value={ruleName} onChange={(event) => setRuleName(event.target.value)} />
            </div>
            <div className="field" style={{ flex: 1 }}>
              <label className="field-label">流程类型（可选，留空表示全部）</label>
              <input className="input" placeholder="例如：费用报销" value={ruleType} onChange={(event) => setRuleType(event.target.value)} />
            </div>
          </div>
          <div className="row" style={{ gap: 8 }}>
            <div className="field" style={{ flex: 1 }}>
              <label className="field-label">条件字段</label>
              <select className="select" value={ruleField} onChange={(event) => setRuleField(event.target.value)}>
                {CONDITION_FIELDS.map((item) => (
                  <option key={item.value} value={item.value}>
                    {item.label}
                  </option>
                ))}
              </select>
            </div>
            <div className="field" style={{ flex: 1 }}>
              <label className="field-label">运算符</label>
              <select className="select" value={ruleOperator} onChange={(event) => setRuleOperator(event.target.value)}>
                {OPERATORS.map((item) => (
                  <option key={item.value} value={item.value}>
                    {item.label}
                  </option>
                ))}
              </select>
            </div>
            <div className="field" style={{ flex: 1 }}>
              <label className="field-label">条件值</label>
              <input className="input" placeholder="例如：500" value={ruleValue} onChange={(event) => setRuleValue(event.target.value)} />
            </div>
          </div>
          <div className="field">
            <label className="field-label">自动审批意见（可选）</label>
            <input className="input" placeholder="例如：符合小额报销标准，系统自动批准" value={ruleAdvice} onChange={(event) => setRuleAdvice(event.target.value)} />
          </div>
          <div className="row">
            <button className="btn btn-primary" onClick={createRule} disabled={ruleSaving}>
              {ruleSaving ? <Loader2 size={14} className="spin" /> : <Plus size={14} />}
              {ruleSaving ? '保存中...' : '保存规则'}
            </button>
          </div>
        </div>
      </div>

      <div className="card" style={{ marginBottom: 0 }}>
        <div className="card-header">
          <div className="card-title">已配置规则</div>
          <span className="badge badge-gray">{rules.length} 条</span>
        </div>
        <div className="card-body">
          {rules.length === 0 ? (
            <div className="muted">还没有自动审批规则。例如：费用报销金额 ≤ 500 元自动批准、请假天数 ≤ 1 天自动批准。</div>
          ) : (
            <div className="stack" style={{ gap: 8 }}>
              {rules.map((rule) => (
                <div className="reminder-item reminder-info" key={rule.id} style={{ cursor: 'default' }}>
                  <div>
                    <div className="reminder-title">
                      {rule.name}
                      {rule.typeName && <span className="badge badge-blue">{rule.typeName}</span>}
                      <span className="badge badge-green">自动批准</span>
                    </div>
                    <div className="reminder-desc">
                      条件：{CONDITION_FIELDS.find((item) => item.value === rule.conditionField)?.label || rule.conditionField}{' '}
                      {OPERATORS.find((item) => item.value === rule.operator)?.label || rule.operator} {rule.conditionValue}
                      {rule.advice ? ` · 意见：${rule.advice}` : ''}
                    </div>
                  </div>
                  <button className="btn btn-sm btn-ghost" onClick={() => removeRule(rule)}>
                    <Trash2 size={13} /> 删除
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  );

  const renderEvidence = () => (
    <div className="card-body stack">
      <div className="card" style={{ marginBottom: 0 }}>
        <div className="card-header">
          <div className="card-title">
            <ShieldCheck size={15} /> 存证链状态
          </div>
          {chain && (
            <span className={`badge ${chain.valid ? 'badge-green' : 'badge-red'}`}>
              {chain.valid ? '校验通过' : `校验失败（第 ${chain.brokenAt} 条）`}
            </span>
          )}
        </div>
        <div className="card-body stack">
          <div className="muted" style={{ fontSize: 12 }}>
            每次审批决定与撤回都会计算内容哈希并按链式结构写入存证表（chain_hash = SHA-256(prev_hash + content_hash)），任何篡改都会导致校验失败。
          </div>
          <div className="row">
            <span className="badge badge-gray">共 {chain?.total ?? records.length} 条存证</span>
            {chain?.checkedAt && <span className="muted" style={{ fontSize: 12 }}>最近校验：{chain.checkedAt}</span>}
            <div style={{ flex: 1 }} />
            <button className="btn btn-primary" onClick={verifyChain} disabled={verifying}>
              {verifying ? <Loader2 size={14} className="spin" /> : <ShieldCheck size={14} />}
              {verifying ? '校验中...' : '校验存证链'}
            </button>
          </div>
        </div>
      </div>

      <div className="card" style={{ marginBottom: 0 }}>
        <div className="card-header">
          <div className="card-title">最近存证记录</div>
          <span className="badge badge-gray">{records.length} 条</span>
        </div>
        <div className="card-body">
          {records.length === 0 ? (
            <div className="muted">还没有存证记录。审批通过、驳回或撤回后会自动写入存证链。</div>
          ) : (
            <div className="stack" style={{ gap: 8 }}>
              {records.map((record) => (
                <div className="reminder-item reminder-info" key={record.id} style={{ cursor: 'default' }}>
                  <div>
                    <div className="reminder-title">
                      #{record.id} {record.title || `${record.bizType} #${record.bizId}`}
                      <span className="badge badge-gray">{record.bizType}</span>
                    </div>
                    <div className="reminder-desc">
                      {record.createdAt} · 链哈希 {record.chainHash.slice(0, 16)}… · 内容哈希 {record.contentHash.slice(0, 16)}…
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

  const renderMonitor = () => {
    const stats = monitor?.stats;
    const statusMeta: Record<string, { label: string; cls: string }> = {
      running: { label: '运行中', cls: 'badge-blue' },
      approved: { label: '已通过', cls: 'badge-green' },
      rejected: { label: '已驳回', cls: 'badge-red' },
      cancelled: { label: '已撤回', cls: 'badge-gray' },
    };
    return (
      <div className="card-body stack">
        <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
          <select className="select" style={{ width: 140 }} value={monitorStatus} onChange={(event) => setMonitorStatus(event.target.value)}>
            <option value="">全部状态</option>
            <option value="running">运行中</option>
            <option value="approved">已通过</option>
            <option value="rejected">已驳回</option>
            <option value="cancelled">已撤回</option>
          </select>
          <input
            className="input"
            style={{ flex: 1, minWidth: 180 }}
            placeholder="搜索流程标题 / 类型 / 申请人"
            value={monitorKeyword}
            onChange={(event) => setMonitorKeyword(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter') loadMonitor();
            }}
          />
          <button className="btn" onClick={loadMonitor} disabled={monitorLoading}>
            {monitorLoading ? <Loader2 size={14} className="spin" /> : <Activity size={14} />} 查询
          </button>
          <button className="btn btn-primary" onClick={urgeOverdue} disabled={urgeRunning}>
            {urgeRunning ? <Loader2 size={14} className="spin" /> : <Timer size={14} />} 催办超时任务
          </button>
          {selectedInstances.length > 0 && (
            <>
              <button className="btn" onClick={() => setBatchModal('transfer')}>
                <ArrowRightLeft size={14} /> 批量转办（{selectedInstances.length}）
              </button>
              <button className="btn btn-danger" onClick={() => setBatchModal('terminate')}>
                <XCircle size={14} /> 批量终止（{selectedInstances.length}）
              </button>
            </>
          )}
        </div>

        {stats && (
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(130px, 1fr))', gap: 10 }}>
            {[
              { label: '流程实例', value: stats.total, color: 'var(--text)' },
              { label: '运行中', value: stats.running, color: 'var(--accent)' },
              { label: '已通过', value: stats.approved, color: 'var(--success)' },
              { label: '已驳回', value: stats.rejected, color: 'var(--danger)' },
              { label: '待处理任务', value: stats.pendingTasks, color: 'var(--warning)' },
              { label: '超时任务', value: stats.overdueTasks, color: 'var(--danger)' },
              { label: '平均耗时(分)', value: stats.avgDurationMinutes, color: 'var(--text)' },
            ].map((item) => (
              <div key={item.label} className="card" style={{ marginBottom: 0 }}>
                <div className="card-body" style={{ padding: 12 }}>
                  <div className="muted" style={{ fontSize: 12 }}>{item.label}</div>
                  <div style={{ fontSize: 22, fontWeight: 700, color: item.color, marginTop: 4 }}>{item.value}</div>
                </div>
              </div>
            ))}
          </div>
        )}

        {stats && (stats.bottlenecks.length > 0 || stats.byTemplate.length > 0) && (
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(280px, 1fr))', gap: 10 }}>
            <div className="card" style={{ marginBottom: 0 }}>
              <div className="card-header">
                <div className="card-title">节点积压（瓶颈）</div>
                <span className="badge badge-gray">{stats.bottlenecks.length} 个节点</span>
              </div>
              <div className="card-body">
                {stats.bottlenecks.length === 0 ? (
                  <div className="muted" style={{ fontSize: 12 }}>当前没有待处理任务</div>
                ) : (
                  <div className="stack" style={{ gap: 6 }}>
                    {stats.bottlenecks.map((item) => (
                      <div key={item.nodeName} className="row-between" style={{ fontSize: 13 }}>
                        <span>{item.nodeName}</span>
                        <span>
                          <span className="badge badge-yellow">待处理 {item.pending}</span>{' '}
                          {item.overdue > 0 && <span className="badge badge-red">超时 {item.overdue}</span>}
                        </span>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
            <div className="card" style={{ marginBottom: 0 }}>
              <div className="card-header">
                <div className="card-title">按模板统计</div>
                <span className="badge badge-gray">{stats.byTemplate.length} 个模板</span>
              </div>
              <div className="card-body">
                {stats.byTemplate.length === 0 ? (
                  <div className="muted" style={{ fontSize: 12 }}>暂无流程实例</div>
                ) : (
                  <div className="stack" style={{ gap: 6 }}>
                    {stats.byTemplate.map((item) => (
                      <div key={`${item.templateId}-${item.templateName}`} className="row-between" style={{ fontSize: 13 }}>
                        <span>{item.templateName}</span>
                        <span className="muted" style={{ fontSize: 12 }}>
                          共 {item.total} · 运行 {item.running} · 平均 {item.avgMinutes} 分
                        </span>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          </div>
        )}

        <div className="card" style={{ marginBottom: 0 }}>
          <div className="card-header">
            <div className="card-title" style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
              <BarChart3 size={14} /> 流程挖掘（基于流转日志）
            </div>
            <div className="row" style={{ gap: 6 }}>
              <select
                className="select"
                style={{ width: 140 }}
                value={miningTemplateId}
                onChange={(event) => setMiningTemplateId(event.target.value)}
              >
                <option value="">全部模板</option>
                {templates.map((tpl) => (
                  <option key={tpl.id} value={tpl.id}>
                    {tpl.name}
                  </option>
                ))}
              </select>
              <select className="select" style={{ width: 100 }} value={miningDays} onChange={(event) => setMiningDays(Number(event.target.value))}>
                <option value={7}>近 7 天</option>
                <option value={30}>近 30 天</option>
                <option value={90}>近 90 天</option>
              </select>
              <button className="btn btn-sm" onClick={loadMining} disabled={miningLoading}>
                {miningLoading ? <Loader2 size={13} className="spin" /> : <Activity size={13} />} 分析
              </button>
            </div>
          </div>
          <div className="card-body">
            {miningLoading && !mining ? (
              <div className="skeleton" style={{ height: 80 }} />
            ) : !mining || mining.totalInstances === 0 ? (
              <div className="muted">窗口期内暂无流程实例日志。发起并流转流程后，可在此查看路径变体、节点耗时、偏差实例与吞吐趋势。</div>
            ) : (
              <div className="stack" style={{ gap: 12 }}>
                <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
                  <span className="badge badge-gray">近 {mining.windowDays} 天</span>
                  <span className="badge badge-blue">{mining.totalInstances} 个实例</span>
                  <span className="badge badge-purple">{mining.variants.length} 种路径变体</span>
                  <span className={`badge ${mining.deviationCount > 0 ? 'badge-yellow' : 'badge-green'}`}>
                    偏差实例 {mining.deviationCount}
                  </span>
                </div>
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(300px, 1fr))', gap: 12 }}>
                  <div>
                    <div style={{ fontSize: 12, fontWeight: 700, marginBottom: 6 }}>高频路径变体</div>
                    <div className="stack" style={{ gap: 6 }}>
                      {mining.variants.length === 0 && <div className="muted" style={{ fontSize: 12 }}>暂无路径数据</div>}
                      {mining.variants.map((variant, index) => (
                        <div key={index} style={{ fontSize: 12, border: '1px solid var(--border-muted)', borderRadius: 8, padding: '6px 8px' }}>
                          <div style={{ fontWeight: 600 }}>{variant.path}</div>
                          <div className="muted" style={{ marginTop: 2 }}>
                            {variant.count} 次 · 平均 {variant.avgMinutes} 分钟 · 通过 {variant.approved} 次
                          </div>
                        </div>
                      ))}
                    </div>
                  </div>
                  <div>
                    <div style={{ fontSize: 12, fontWeight: 700, marginBottom: 6 }}>节点耗时与驳回</div>
                    <div className="stack" style={{ gap: 6 }}>
                      {mining.nodeStats.length === 0 && <div className="muted" style={{ fontSize: 12 }}>暂无节点数据</div>}
                      {mining.nodeStats.map((item) => (
                        <div key={item.nodeName} className="row-between" style={{ fontSize: 12 }}>
                          <span>{item.nodeName}</span>
                          <span className="muted">
                            到达 {item.visits} · 平均 {item.avgWaitMinutes} 分 · 最长 {item.maxWaitMinutes} 分
                            {item.rejects > 0 ? ` · 驳回 ${item.rejects}` : ''}
                          </span>
                        </div>
                      ))}
                    </div>
                  </div>
                  <div>
                    <div style={{ fontSize: 12, fontWeight: 700, marginBottom: 6 }}>偏差实例（驳回/跳过/超时/信号/撤回/终止/催办）</div>
                    <div className="stack" style={{ gap: 6 }}>
                      {mining.deviations.length === 0 && <div className="muted" style={{ fontSize: 12 }}>窗口期内没有偏差实例</div>}
                      {mining.deviations.map((item) => (
                        <div key={item.instanceId} className="row-between" style={{ fontSize: 12, gap: 8, alignItems: 'flex-start' }}>
                          <span style={{ minWidth: 0, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                            #{item.processId} {item.title}
                          </span>
                          <span className="row" style={{ gap: 4, flexWrap: 'wrap', justifyContent: 'flex-end' }}>
                            {item.actions.slice(0, 3).map((action, index) => (
                              <span key={`${action}-${index}`} className="badge badge-yellow">
                                {action}
                              </span>
                            ))}
                            {item.actions.length > 3 && <span className="badge badge-gray">+{item.actions.length - 3}</span>}
                          </span>
                        </div>
                      ))}
                    </div>
                  </div>
                  <div>
                    <div style={{ fontSize: 12, fontWeight: 700, marginBottom: 6 }}>吞吐趋势（每日完成数）</div>
                    {mining.throughput.length === 0 ? (
                      <div className="muted" style={{ fontSize: 12 }}>暂无完成记录</div>
                    ) : (
                      <div className="row" style={{ alignItems: 'flex-end', gap: 4, height: 90 }}>
                        {(() => {
                          const max = Math.max(1, ...mining.throughput.map((item) => item.finished));
                          return mining.throughput.map((item) => (
                            <div key={item.day} title={`${item.day}：${item.finished} 个`} style={{ flex: 1, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 2 }}>
                              <div
                                style={{
                                  width: '100%',
                                  maxWidth: 26,
                                  height: Math.max(4, Math.round((item.finished / max) * 64)),
                                  background: 'var(--accent)',
                                  borderRadius: '3px 3px 0 0',
                                }}
                              />
                              <span className="muted" style={{ fontSize: 9 }}>
                                {item.day.slice(5)}
                              </span>
                            </div>
                          ));
                        })()}
                      </div>
                    )}
                  </div>
                </div>
              </div>
            )}
          </div>
        </div>

        <div className="card" style={{ marginBottom: 0 }}>
          <div className="card-header">
            <div className="card-title">流程实例</div>
            <div className="row" style={{ gap: 6 }}>
              <button className="btn btn-sm btn-ghost" onClick={toggleAllInstances}>
                {selectedInstances.length > 0 ? '取消全选' : '全选运行中'}
              </button>
              <span className="badge badge-gray">{monitor?.instances.length || 0} 条</span>
            </div>
          </div>
          <div className="card-body">
            {monitorLoading && !monitor ? (
              <div className="stack">
                <div className="skeleton" style={{ height: 56 }} />
                <div className="skeleton" style={{ height: 56 }} />
              </div>
            ) : !monitor || monitor.instances.length === 0 ? (
              <div className="muted">暂无流程实例。按模板发起申请后，可在此监控运行状态、超时任务并回放流转过程。</div>
            ) : (
              <div className="stack" style={{ gap: 8 }}>
                {monitor.instances.map((item) => {
                  const meta = statusMeta[item.status] || { label: item.status, cls: 'badge-gray' };
                  return (
                    <div key={item.instanceId} className="reminder-item reminder-info" style={{ cursor: 'default' }}>
                      <input
                        type="checkbox"
                        style={{ marginTop: 3, flexShrink: 0 }}
                        checked={selectedInstances.includes(item.processId)}
                        disabled={item.status !== 'running'}
                        onChange={() => toggleInstance(item.processId)}
                        title={item.status === 'running' ? '勾选后可批量转办或终止' : '仅运行中的流程可批量操作'}
                      />
                      <div style={{ minWidth: 0, flex: 1 }}>
                        <div className="reminder-title">
                          {item.title || `流程 #${item.processId}`}
                          <span className="badge badge-purple">{item.templateName || '未知模板'}</span>
                          {item.templateVersion && <span className="badge badge-blue">v{item.templateVersion}</span>}
                          <span className={`badge ${meta.cls}`}>{meta.label}</span>
                          {item.overdueTasks > 0 && <span className="badge badge-red">超时 {item.overdueTasks}</span>}
                        </div>
                        <div className="reminder-desc">
                          申请人：{item.applicant || '—'} · 当前节点：{item.currentNodes || '—'} · 待处理 {item.pendingTasks} · 耗时{' '}
                          {item.durationMinutes} 分钟 · 发起于 {item.createdAt}
                          {item.finishedAt ? ` · 结束于 ${item.finishedAt}` : ''}
                        </div>
                      </div>
                      <button className="btn btn-sm" onClick={() => openReplay(item.processId)} disabled={replayLoading === item.processId}>
                        {replayLoading === item.processId ? <Loader2 size={13} className="spin" /> : <History size={13} />} 回放
                      </button>
                    </div>
                  );
                })}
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
          <h1 className="page-title">流程设计</h1>
          <div className="page-desc">低代码流程模板、自动审批规则、数据存证链与实例监控</div>
        </div>
        <div className="row">
          {tab === 'templates' && (
            <button className="btn btn-primary" onClick={openCreate}>
              <FilePlus2 size={14} /> 新建流程模板
            </button>
          )}
          {tab === 'rules' && (
            <button className="btn btn-primary" onClick={runRules} disabled={running}>
              {running ? <Loader2 size={14} className="spin" /> : <Play size={14} />}
              {running ? '执行中...' : '立即执行规则'}
            </button>
          )}
          <button className="btn" onClick={load} disabled={loading}>
            <Clock size={14} /> 刷新
          </button>
        </div>
      </div>

      <div className="tabs">
        <button className={`tab ${tab === 'templates' ? 'active' : ''}`} onClick={() => setTab('templates')}>
          <GitBranch size={13} /> 流程模板
        </button>
        <button className={`tab ${tab === 'rules' ? 'active' : ''}`} onClick={() => setTab('rules')}>
          <Zap size={13} /> 自动审批规则
        </button>
        <button className={`tab ${tab === 'evidence' ? 'active' : ''}`} onClick={() => setTab('evidence')}>
          <ShieldCheck size={13} /> 数据存证链
        </button>
        <button className={`tab ${tab === 'monitor' ? 'active' : ''}`} onClick={() => setTab('monitor')}>
          <Activity size={13} /> 实例监控
        </button>
      </div>

      <div className="card">
        {tab === 'templates'
          ? renderTemplates()
          : tab === 'rules'
            ? renderRules()
            : tab === 'evidence'
              ? renderEvidence()
              : renderMonitor()}
      </div>

      {editorOpen && (
        <Modal
          title={editingId ? '编辑流程模板' : '新建流程模板'}
          onClose={() => setEditorOpen(false)}
          width={760}
          footer={
            <>
              <button className="btn" onClick={() => setEditorOpen(false)} disabled={saving}>
                取消
              </button>
              <button className="btn btn-primary" onClick={saveTemplate} disabled={saving}>
                {saving ? '保存中...' : '保存模板'}
              </button>
            </>
          }
        >
          <div className="stack">
            <div className="field">
              <label className="field-label">AI 一句话生成流程</label>
              <div className="row" style={{ gap: 8, alignItems: 'flex-start' }}>
                <textarea
                  className="textarea"
                  rows={2}
                  style={{ flex: 1 }}
                  placeholder="例如：员工请假 3 天以上需要部门经理审批，超过 5 天加总经理审批；或：采购 1000 元以下由部门经理审批，1000 到 5000 元由财务经理审批，超过 5000 元由总经理审批"
                  value={aiText}
                  onChange={(event) => setAiText(event.target.value)}
                />
                <button className="btn btn-primary" onClick={generateWorkflowDraft} disabled={aiGenerating} style={{ whiteSpace: 'nowrap' }}>
                  {aiGenerating ? <Loader2 size={14} className="spin" /> : <Sparkles size={14} />}
                  {aiGenerating ? '生成中...' : '生成流程草稿'}
                </button>
              </div>
              {aiHint ? (
                <div className="field-hint" style={{ color: 'var(--success)' }}>{aiHint}</div>
              ) : (
                <div className="field-hint">描述审批人、金额/天数阈值与抄送要求，自动生成表单字段、审批节点与条件分支（AI 生成约需 10–20 秒），可在设计器中继续拖拽调整</div>
              )}
            </div>
            <div className="row" style={{ gap: 8 }}>
              <div className="field" style={{ flex: 2 }}>
                <label className="field-label">流程名称</label>
                <input className="input" placeholder="例如：用车申请" value={tplName} onChange={(event) => setTplName(event.target.value)} />
              </div>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">分类</label>
                <input className="input" placeholder="例如：行政流程" value={tplCategory} onChange={(event) => setTplCategory(event.target.value)} />
              </div>
            </div>
            <div className="field">
              <label className="field-label">说明（可选）</label>
              <input className="input" value={tplDescription} onChange={(event) => setTplDescription(event.target.value)} />
            </div>
            <div className="field">
              <div className="row-between" style={{ marginBottom: 6 }}>
                <label className="field-label" style={{ marginBottom: 0 }}>表单字段</label>
                <button
                  className="btn btn-sm btn-ghost"
                  onClick={() => setTplFields((prev) => [...prev, { label: '', type: 'text', required: false, options: '' }])}
                >
                  <Plus size={13} /> 添加字段
                </button>
              </div>
              <div className="stack" style={{ gap: 8 }}>
                {tplFields.map((field, index) => (
                  <div className="row" key={index} style={{ gap: 6, alignItems: 'center' }}>
                    <input
                      className="input"
                      style={{ flex: 2 }}
                      placeholder={`字段 ${index + 1} 名称`}
                      value={field.label}
                      onChange={(event) => updateField(index, { label: event.target.value })}
                    />
                    <select
                      className="select"
                      style={{ flex: 1 }}
                      value={field.type}
                      onChange={(event) => updateField(index, { type: event.target.value })}
                    >
                      {FIELD_TYPES.map((item) => (
                        <option key={item.value} value={item.value}>
                          {item.label}
                        </option>
                      ))}
                    </select>
                    {field.type === 'select' && (
                      <input
                        className="input"
                        style={{ flex: 1 }}
                        placeholder="选项，逗号分隔"
                        value={field.options}
                        onChange={(event) => updateField(index, { options: event.target.value })}
                      />
                    )}
                    <label className="row" style={{ gap: 4, fontSize: 12, whiteSpace: 'nowrap' }}>
                      <input
                        type="checkbox"
                        checked={field.required}
                        onChange={(event) => updateField(index, { required: event.target.checked })}
                      />
                      必填
                    </label>
                    <button
                      className="btn btn-sm btn-ghost"
                      onClick={() => setTplFields((prev) => prev.filter((_, i) => i !== index))}
                      disabled={tplFields.length <= 1}
                      title="删除字段"
                    >
                      <Trash2 size={13} />
                    </button>
                  </div>
                ))}
              </div>
            </div>
            <div className="field">
              <label className="field-label">审批人（账号或姓名，多个用分号分隔，按顺序审批）</label>
              <input
                className="input"
                placeholder="例如：soli;小李父斯基"
                value={tplApprovers}
                onChange={(event) => setTplApprovers(event.target.value)}
              />
            </div>
            <div className="field">
              <label className="field-label">可视化流程设计</label>
              <div
                className="row"
                style={{
                  gap: 10,
                  padding: 10,
                  border: '1px solid var(--border-muted)',
                  borderRadius: 8,
                  background: 'var(--bg-inset)',
                }}
              >
                <div style={{ flex: 1, fontSize: 12, color: 'var(--text-secondary)' }}>
                  {draftWorkflow
                    ? `已配置流程图：${draftWorkflow.nodes?.length || 0} 个节点、${draftWorkflow.edges?.length || 0} 条连线（支持审批、会审、条件分支、消息、抄送等节点）`
                    : '未配置流程图时，将按上方审批人顺序依次审批；打开设计器可拖拽配置审批、会审、条件分支、消息、抄送等节点。'}
                </div>
                <button className="btn btn-sm btn-primary" onClick={() => setDesignerFor({ mode: 'draft' })}>
                  <GitBranch size={13} /> 打开流程设计器
                </button>
              </div>
            </div>
            {(() => {
              const permFields = tplFields
                .filter((field) => field.label.trim())
                .map((field, index) => ({
                  key: field.key && field.key.trim() ? field.key.trim() : `field_${index + 1}`,
                  label: field.label.trim(),
                  required: field.required,
                }));
              const approvalNodes = (draftWorkflow?.nodes || []).filter((node) => node.type === 'approve' || node.type === 'joint');
              const columns = [
                { scope: 'submit', label: '申请人提交' },
                ...approvalNodes.map((node) => ({ scope: `node:${node.id}`, label: node.name })),
              ];
              if (permFields.length === 0) return null;
              const permOptions = [
                { value: 'editable', label: '可编辑' },
                { value: 'readonly', label: '只读' },
                { value: 'hidden', label: '隐藏' },
                { value: 'required', label: '必填' },
              ];
              return (
                <div className="field">
                  <label className="field-label">表单字段权限矩阵（按提交与审批节点控制可见/可编辑/必填）</label>
                  <div style={{ overflowX: 'auto', border: '1px solid var(--border-muted)', borderRadius: 8 }}>
                    <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: 12 }}>
                      <thead>
                        <tr style={{ background: 'var(--bg-inset)' }}>
                          <th style={{ textAlign: 'left', padding: '6px 8px', borderBottom: '1px solid var(--border-muted)' }}>字段</th>
                          {columns.map((col) => (
                            <th key={col.scope} style={{ textAlign: 'left', padding: '6px 8px', borderBottom: '1px solid var(--border-muted)', whiteSpace: 'nowrap' }}>
                              {col.label}
                            </th>
                          ))}
                        </tr>
                      </thead>
                      <tbody>
                        {permFields.map((field) => (
                          <tr key={field.key}>
                            <td style={{ padding: '6px 8px', borderBottom: '1px solid var(--border-muted)', whiteSpace: 'nowrap' }}>{field.label}</td>
                            {columns.map((col) => {
                              const current =
                                tplFieldPerms[col.scope]?.[field.key] ||
                                (col.scope === 'submit' ? (field.required ? 'required' : 'editable') : 'readonly');
                              return (
                                <td key={col.scope} style={{ padding: '4px 6px', borderBottom: '1px solid var(--border-muted)' }}>
                                  <select
                                    className="select"
                                    style={{ minWidth: 86, padding: '4px 6px', fontSize: 12 }}
                                    value={current}
                                    onChange={(event) => {
                                      const value = event.target.value;
                                      setTplFieldPerms((prev) => ({
                                        ...prev,
                                        [col.scope]: { ...(prev[col.scope] || {}), [field.key]: value },
                                      }));
                                    }}
                                  >
                                    {permOptions.map((option) => (
                                      <option key={option.value} value={option.value}>
                                        {option.label}
                                      </option>
                                    ))}
                                  </select>
                                </td>
                              );
                            })}
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                  {approvalNodes.length === 0 && (
                    <div className="muted" style={{ fontSize: 11, marginTop: 4 }}>
                      当前流程图还没有审批/会审节点，打开流程设计器添加后即可为审批节点配置字段权限。
                    </div>
                  )}
                </div>
              );
            })()}
          </div>
        </Modal>
      )}

      {designerFor && (
        <WorkflowDesigner
          title={designerFor.mode === 'template' ? designerFor.template.name : tplName.trim() || '新流程模板'}
          workflow={designerFor.mode === 'template' ? designerFor.template.workflow || null : draftWorkflow}
          approversHint={
            designerFor.mode === 'template'
              ? designerFor.template.approvers || []
              : tplApprovers
                  .split(/[,;，；、\s]+/)
                  .map((item) => item.trim())
                  .filter(Boolean)
          }
          templateId={designerFor.mode === 'template' ? designerFor.template.id : editingId}
          formFields={
            designerFor.mode === 'template'
              ? designerFor.template.formFields || []
              : tplFields
                  .filter((field) => field.label.trim())
                  .map((field, index) => ({
                    key: field.key && field.key.trim() ? field.key.trim() : `field_${index + 1}`,
                    label: field.label.trim(),
                    type: field.type,
                    required: field.required,
                    options: field.options,
                  }))
          }
          onSave={async (workflow) => {
            if (designerFor.mode === 'draft') {
              setDraftWorkflow(workflow);
              setDesignerFor(null);
              return true;
            }
            const tpl = designerFor.template;
            const response = await api.updateProcessTemplate(tpl.id, {
              name: tpl.name,
              category: tpl.category,
              description: tpl.description,
              formFields: tpl.formFields,
              approvers: tpl.approvers,
              workflow,
            });
            if (!response.success) {
              toast(response.message || '保存流程失败', 'error');
              return false;
            }
            const impact = (response as { impact?: WorkflowImpact }).impact;
            if (impact && impact.changed) {
              const parts: string[] = [];
              if (impact.addedNodes.length > 0) parts.push(`新增 ${impact.addedNodes.length} 个节点`);
              if (impact.removedNodes.length > 0) parts.push(`删除 ${impact.removedNodes.length} 个节点`);
              if (impact.changedNodes.length > 0) parts.push(`修改 ${impact.changedNodes.length} 个节点`);
              if (impact.addedEdges.length > 0) parts.push(`新增 ${impact.addedEdges.length} 条连线`);
              if (impact.removedEdges.length > 0) parts.push(`删除 ${impact.removedEdges.length} 条连线`);
              const running = impact.runningInstances || 0;
              toast(
                `流程变更：${parts.join('、')}${running > 0 ? `；当前有 ${running} 个运行中实例，可在「版本」中迁移到新流程图` : ''}`,
                running > 0 ? 'info' : 'success',
              );
            }
            setDesignerFor(null);
            await load();
            return true;
          }}
          onClose={() => setDesignerFor(null)}
        />
      )}

      {submitTarget && (
        <Modal
          title={`发起：${submitTarget.name}`}
          onClose={() => setSubmitTarget(null)}
          footer={
            <>
              <button className="btn" onClick={() => setSubmitTarget(null)} disabled={submitting}>
                取消
              </button>
              <button className="btn btn-primary" onClick={submitTemplate} disabled={submitting}>
                {submitting ? '提交中...' : '提交申请'}
              </button>
            </>
          }
        >
          <div className="stack">
            {submitTarget.description && <div className="muted" style={{ fontSize: 12 }}>{submitTarget.description}</div>}
            <div className="field">
              <label className="field-label">申请标题（可选，默认「{submitTarget.name}（姓名）」）</label>
              <input className="input" value={submitTitle} onChange={(event) => setSubmitTitle(event.target.value)} />
            </div>
            {(submitTarget.formFields || []).map((field) => (
              <div className="field" key={field.key}>
                <label className="field-label">
                  {field.label}
                  {field.required && <span style={{ color: 'var(--danger)' }}> *</span>}
                </label>
                {field.type === 'textarea' ? (
                  <textarea
                    className="textarea"
                    rows={3}
                    value={submitValues[field.key] || ''}
                    onChange={(event) => setSubmitValues({ ...submitValues, [field.key]: event.target.value })}
                  />
                ) : field.type === 'select' ? (
                  <select
                    className="select"
                    value={submitValues[field.key] || ''}
                    onChange={(event) => setSubmitValues({ ...submitValues, [field.key]: event.target.value })}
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
                    className="input"
                    type={field.type === 'number' ? 'number' : 'text'}
                    placeholder={field.type === 'date' ? 'yyyy-MM-dd' : ''}
                    value={submitValues[field.key] || ''}
                    onChange={(event) => setSubmitValues({ ...submitValues, [field.key]: event.target.value })}
                  />
                )}
              </div>
            ))}
            <div className="muted" style={{ fontSize: 12 }}>
              提交后会进入审批流程，审批人：{(submitTarget.approvers || []).join('、')}；若命中自动审批规则将自动批准。
            </div>
          </div>
        </Modal>
      )}
      {versionTarget && (
        <Modal
          title={`版本管理：${versionTarget.name}`}
          onClose={() => setVersionTarget(null)}
          width={720}
          footer={
            <button className="btn" onClick={() => setVersionTarget(null)}>
              关闭
            </button>
          }
        >
          <div className="stack">
            <div className="card" style={{ marginBottom: 0 }}>
              <div className="card-header">
                <div className="card-title">发布当前草稿</div>
                <span className="badge badge-gray">灰度发布</span>
              </div>
              <div className="card-body stack">
                <div className="muted" style={{ fontSize: 12 }}>
                  将当前流程设计器保存的流程图发布为新版本。灰度比例表示新版本承接的申请比例，其余申请继续使用上一个已发布版本；100% 为全量发布。
                </div>
                <div className="row" style={{ gap: 8 }}>
                  <div className="field" style={{ width: 160 }}>
                    <label className="field-label">灰度比例（%）</label>
                    <input
                      className="input"
                      type="number"
                      min={0}
                      max={100}
                      value={grayPercent}
                      onChange={(event) => setGrayPercent(Math.max(0, Math.min(100, Number(event.target.value) || 0)))}
                    />
                  </div>
                  <div style={{ flex: 1 }} />
                  <button className="btn btn-primary" style={{ alignSelf: 'flex-end' }} onClick={publishVersion} disabled={publishing}>
                    {publishing ? <Loader2 size={14} className="spin" /> : <Send size={14} />} 发布新版本
                  </button>
                </div>
              </div>
            </div>
            <div className="card" style={{ marginBottom: 0 }}>
              <div className="card-header">
                <div className="card-title">运行中实例迁移</div>
                <span className="badge badge-gray">变更影响</span>
              </div>
              <div className="card-body stack">
                <div className="muted" style={{ fontSize: 12 }}>
                  将按旧流程图运行中的实例迁移到当前保存的新流程图：按节点 ID 或「名称|类型」匹配，全部节点可映射才迁移，否则跳过并在结果中提示。
                </div>
                <div className="row" style={{ gap: 8 }}>
                  <button className="btn" onClick={migrateInstances} disabled={migrating}>
                    {migrating ? <Loader2 size={14} className="spin" /> : <ArrowRightLeft size={14} />} 迁移运行中实例
                  </button>
                </div>
              </div>
            </div>
            <div className="card" style={{ marginBottom: 0 }}>
              <div className="card-header">
                <div className="card-title">历史版本</div>
                <span className="badge badge-gray">{versions.length} 个版本</span>
              </div>
              <div className="card-body">
                {versionsLoading ? (
                  <div className="skeleton" style={{ height: 60 }} />
                ) : versions.length === 0 ? (
                  <div className="muted">还没有发布过版本。发布后，按模板发起的申请将使用已发布版本（未发布时使用当前草稿）。</div>
                ) : (
                  <div className="stack" style={{ gap: 8 }}>
                    {versions.map((version) => (
                      <div key={version.id} className="reminder-item reminder-info" style={{ cursor: 'default' }}>
                        <div>
                          <div className="reminder-title">
                            v{version.version}
                            <span className={`badge ${version.status === 'published' ? 'badge-green' : 'badge-gray'}`}>
                              {version.status === 'published' ? '已发布' : '已归档'}
                            </span>
                            {version.status === 'published' && (
                              <span className="badge badge-blue">{version.grayPercent >= 100 ? '全量' : `灰度 ${version.grayPercent}%`}</span>
                            )}
                          </div>
                          <div className="reminder-desc">
                            {version.nodeCount} 节点 · {version.edgeCount} 连线 · {version.creator || '系统'} · 发布于 {version.publishedAt || version.createdAt}
                          </div>
                        </div>
                        {version.status === 'published' && version.grayPercent >= 100 ? (
                          <span className="badge badge-green">当前生效</span>
                        ) : (
                          <button className="btn btn-sm" onClick={() => rollbackVersion(version.version)}>
                            <RotateCcw size={13} /> 回滚到此版本
                          </button>
                        )}
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          </div>
        </Modal>
      )}

      {batchModal === 'transfer' && (
        <Modal
          title={`批量转办（${selectedInstances.length} 个流程）`}
          onClose={() => setBatchModal(null)}
          footer={
            <>
              <button className="btn" onClick={() => setBatchModal(null)} disabled={batchBusy}>
                取消
              </button>
              <button className="btn btn-primary" onClick={submitBatchTransfer} disabled={batchBusy}>
                {batchBusy ? '转办中...' : '确认转办'}
              </button>
            </>
          }
        >
          <div className="stack">
            <div className="muted" style={{ fontSize: 12 }}>
              将所选流程当前待办任务统一改派给目标用户，并同步审批记录与通知。
            </div>
            <div className="field">
              <label className="field-label">转办对象（账号或姓名）</label>
              <input className="input" placeholder="例如：soli" value={batchTarget} onChange={(event) => setBatchTarget(event.target.value)} />
            </div>
            <div className="field">
              <label className="field-label">转办说明（可选）</label>
              <textarea className="textarea" rows={2} value={batchAdvice} onChange={(event) => setBatchAdvice(event.target.value)} />
            </div>
          </div>
        </Modal>
      )}
      {batchModal === 'terminate' && (
        <Modal
          title={`批量终止（${selectedInstances.length} 个流程）`}
          onClose={() => setBatchModal(null)}
          footer={
            <>
              <button className="btn" onClick={() => setBatchModal(null)} disabled={batchBusy}>
                取消
              </button>
              <button className="btn btn-danger" onClick={submitBatchTerminate} disabled={batchBusy}>
                {batchBusy ? '终止中...' : '确认终止'}
              </button>
            </>
          }
        >
          <div className="stack">
            <div className="muted" style={{ fontSize: 12 }}>
              终止后所选流程将标记为已撤回，待办任务关闭，并通知申请人。该操作不可恢复。
            </div>
            <div className="muted" style={{ fontSize: 12 }}>
              流程：{selectedInstances.map((id) => `#${id}`).join('、')}
            </div>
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
