import { useCallback, useEffect, useState } from 'react';
import { Activity, BellRing, Check, Cpu, Gauge, Pencil, Plus, RefreshCw, Send, ShieldCheck, Sparkles, Target, Trash2, Wallet, X, Zap } from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import type { AiMetrics, AiUsage, AuditRow, PromptGroup, PromptVersion, PushLog, PushSettings } from '../types';

const TOOL_LABELS: Record<string, string> = {
  get_my_profile: '读取个人档案',
  get_my_tasks: '查询我的任务',
  get_my_schedule: '查询我的日程',
  get_my_attendance: '查询我的考勤',
  get_my_processes: '查询我的审批申请',
  get_pending_approvals: '查询待我审批',
  search_contacts: '查询通讯录',
  search_notices: '查询通知公告',
  get_today_briefing: '汇总今日简报',
  search_knowledge: '检索制度知识库',
  query_insights: '数据洞察分析',
  create_leave_request: '发起请假申请',
  create_expense_request: '发起费用报销',
  create_task: '创建任务',
  create_schedule: '创建日程',
  approve_process: '审批流程申请',
  withdraw_process: '撤回流程申请',
  transfer_process: '转办流程申请',
  add_approver: '加签审批人',
  urge_process: '催办流程申请',
  delegate_approval: '设置审批委托',
  cancel_delegation: '取消审批委托',
  get_my_delegations: '查询我的审批委托',
};

const CHANNEL_LABELS: Record<string, string> = {
  inbox: '站内信',
  mail: '邮件',
  webhook: 'IM Webhook',
};

const PUSH_TYPE_LABELS: Record<string, string> = {
  briefing: '每日简报',
  reminder: '待办提醒',
};

const PROVIDER_STATUS: Record<string, { label: string; cls: string }> = {
  ok: { label: '正常', cls: 'badge-green' },
  unconfigured: { label: '未配置', cls: 'badge-yellow' },
  disabled: { label: '已停用', cls: 'badge-gray' },
  rate_limited: { label: '限流中', cls: 'badge-yellow' },
  budget_exceeded: { label: '预算已用完', cls: 'badge-red' },
};

const PUSH_SWITCHES: { key: keyof PushSettings; label: string; hint: string }[] = [
  { key: 'briefing', label: '每日简报', hint: '定时生成并推送今日工作简报' },
  { key: 'reminder', label: '待办提醒', hint: '逾期任务、待审批、日程等提醒' },
  { key: 'inbox', label: '站内信', hint: '写入通知中心' },
  { key: 'mail', label: '邮件', hint: '发送到站内邮箱' },
  { key: 'webhook', label: 'IM Webhook', hint: '推送到钉钉/企业微信/飞书' },
];

export function Audit() {
  const { toast } = useToast();
  const [audits, setAudits] = useState<AuditRow[]>([]);
  const [usage, setUsage] = useState<AiUsage | null>(null);
  const [metrics, setMetrics] = useState<AiMetrics | null>(null);
  const [pushSettings, setPushSettings] = useState<PushSettings | null>(null);
  const [pushLogs, setPushLogs] = useState<PushLog[]>([]);
  const [webhookConfigured, setWebhookConfigured] = useState(false);
  const [webhookType, setWebhookType] = useState('generic');
  const [roleFilter, setRoleFilter] = useState('');
  const [canFilter, setCanFilter] = useState(false);
  const [roles, setRoles] = useState<{ id: number; name: string }[]>([]);
  const [loading, setLoading] = useState(true);
  const [pushing, setPushing] = useState('');
  const [savingSettings, setSavingSettings] = useState(false);
  const [prompts, setPrompts] = useState<PromptGroup[]>([]);
  const [promptKey, setPromptKey] = useState('writing');
  const [promptName, setPromptName] = useState('');
  const [promptContent, setPromptContent] = useState('');
  const [promptWeight, setPromptWeight] = useState('50');
  const [promptSaving, setPromptSaving] = useState(false);
  const [editingPrompt, setEditingPrompt] = useState<PromptVersion | null>(null);

  const loadAudits = useCallback(async (filter: string) => {
    const roleId = filter && filter !== 'all' ? Number(filter) : null;
    const scope = filter === 'all' ? 'all' : undefined;
    const response = await api.audit(roleId, scope);
    setAudits(response.audits || []);
    setCanFilter(!!response.canFilter);
    setRoles(response.roles || []);
  }, []);

  const loadAll = useCallback(
    async (filter: string) => {
      setLoading(true);
      try {
        const [usageResponse, settingsResponse, logsResponse, metricsResponse, promptResponse] = await Promise.all([
          api.aiUsage(),
          api.pushSettings(),
          api.pushLogs(),
          api.aiMetrics(),
          api.prompts(),
          loadAudits(filter),
        ]);
        setUsage(usageResponse);
        setMetrics(metricsResponse);
        setPushSettings(settingsResponse.settings);
        setWebhookConfigured(settingsResponse.webhookConfigured);
        setWebhookType(settingsResponse.webhookType || 'generic');
        setPushLogs(logsResponse.logs || []);
        setPrompts(promptResponse.prompts || []);
      } catch (error: any) {
        toast(error?.message || '加载审计记录失败', 'error');
      } finally {
        setLoading(false);
      }
    },
    [loadAudits, toast],
  );

  useEffect(() => {
    loadAll(roleFilter);
  }, [loadAll, roleFilter]);

  const toggleSetting = async (key: keyof PushSettings) => {
    if (!pushSettings) {
      return;
    }
    const previous = pushSettings;
    const next = { ...pushSettings, [key]: !pushSettings[key] };
    setPushSettings(next);
    setSavingSettings(true);
    try {
      const response = await api.savePushSettings(next);
      setPushSettings(response.settings);
      toast('推送设置已保存', 'success');
    } catch (error: any) {
      setPushSettings(previous);
      toast(error?.message || '保存失败', 'error');
    } finally {
      setSavingSettings(false);
    }
  };

  const runPush = async (type: 'briefing' | 'reminder') => {
    setPushing(type);
    try {
      const response = await api.runPush(type);
      if (response.skipped) {
        toast(response.message || '没有可推送的内容', 'info');
      } else {
        const results = response.results || [];
        const ok = results.filter((item) => item.status === 'success').length;
        const failed = results.filter((item) => item.status === 'failed');
        if (failed.length) {
          toast(
            `已推送 ${ok} 个渠道，${failed.length} 个失败：${failed
              .map((item) => `${CHANNEL_LABELS[item.channel] || item.channel}（${item.message || '失败'}）`)
              .join('；')}`,
            'error',
          );
        } else {
          toast(`已推送到 ${ok} 个渠道`, 'success');
        }
      }
      const logsResponse = await api.pushLogs();
      setPushLogs(logsResponse.logs || []);
    } catch (error: any) {
      toast(error?.message || '推送失败', 'error');
    } finally {
      setPushing('');
    }
  };

  const savePrompt = async () => {
    if (promptSaving) return;
    if (!promptContent.trim()) {
      toast('请填写提示词内容', 'error');
      return;
    }
    setPromptSaving(true);
    try {
      const weight = Number(promptWeight) || 50;
      const response = editingPrompt
        ? await api.updatePrompt(editingPrompt.id, {
            name: promptName.trim() || undefined,
            content: promptContent.trim(),
            weight,
          })
        : await api.createPrompt({
            key: promptKey,
            name: promptName.trim(),
            content: promptContent.trim(),
            weight,
            enabled: true,
          });
      if (!response.success) {
        toast(response.message || '保存失败', 'error');
        return;
      }
      toast(response.message || '提示词已保存', 'success');
      setPrompts(response.prompts || []);
      setEditingPrompt(null);
      setPromptName('');
      setPromptContent('');
      setPromptWeight('50');
    } catch (error: any) {
      toast(error?.message || '保存失败', 'error');
    } finally {
      setPromptSaving(false);
    }
  };

  const togglePrompt = async (item: PromptVersion) => {
    try {
      const response = await api.updatePrompt(item.id, { enabled: !item.enabled });
      if (!response.success) {
        toast(response.message || '操作失败', 'error');
        return;
      }
      setPrompts(response.prompts || []);
    } catch (error: any) {
      toast(error?.message || '操作失败', 'error');
    }
  };

  const removePrompt = async (item: PromptVersion) => {
    if (!window.confirm(`确定删除「${item.name}」v${item.version} 吗？`)) return;
    try {
      const response = await api.deletePrompt(item.id);
      if (!response.success) {
        toast(response.message || '删除失败', 'error');
        return;
      }
      toast('提示词版本已删除', 'success');
      setPrompts(response.prompts || []);
      if (editingPrompt?.id === item.id) {
        setEditingPrompt(null);
        setPromptName('');
        setPromptContent('');
        setPromptWeight('50');
      }
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const startEditPrompt = (item: PromptVersion) => {
    setEditingPrompt(item);
    setPromptKey(item.key);
    setPromptName(item.name);
    setPromptContent(item.content);
    setPromptWeight(String(item.weight));
  };

  const maxTokens = Math.max(1, ...(usage?.models || []).map((model) => model.tokens));

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">AI 审计</h1>
          <div className="page-desc">记录 AI 助理代表你执行的每一次工具调用，以及模型网关的调用量、Token 消耗与主动推送记录</div>
        </div>
        <div className="row" style={{ gap: 8 }}>
          {canFilter && (
            <select className="select" value={roleFilter} onChange={(event) => setRoleFilter(event.target.value)}>
              <option value="">仅我的记录</option>
              <option value="all">全部角色</option>
              {roles.map((role) => (
                <option key={role.id} value={String(role.id)}>
                  {role.name}
                </option>
              ))}
            </select>
          )}
          <button className="btn" onClick={() => loadAll(roleFilter)} disabled={loading}>
            <RefreshCw size={14} className={loading ? 'spin' : ''} /> 刷新
          </button>
        </div>
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <Cpu size={15} /> 模型网关与用量
          </div>
          <span className={`badge ${usage?.configured ? 'badge-green' : 'badge-yellow'}`}>
            {usage?.configured ? '已配置' : '未配置'}
          </span>
        </div>
        <div className="card-body">
          {loading ? (
            <div className="stack">
              <div className="skeleton" style={{ height: 56 }} />
              <div className="skeleton" style={{ height: 56 }} />
            </div>
          ) : (
            <>
              <div className="usage-grid">
                <div className="usage-tile">
                  <div className="usage-label">
                    <Activity size={13} /> 调用次数
                  </div>
                  <div className="usage-value">{usage?.calls ?? 0}</div>
                </div>
                <div className="usage-tile">
                  <div className="usage-label">
                    <Check size={13} /> 成功率
                  </div>
                  <div className="usage-value">{usage?.successRate ?? 0}%</div>
                </div>
                <div className="usage-tile">
                  <div className="usage-label">
                    <Zap size={13} /> Token 总量
                  </div>
                  <div className="usage-value">{Number(usage?.totalTokens ?? 0).toLocaleString('zh-CN')}</div>
                </div>
                <div className="usage-tile">
                  <div className="usage-label">
                    <Gauge size={13} /> 平均耗时
                  </div>
                  <div className="usage-value">{usage?.avgDurationMs ?? 0} ms</div>
                </div>
                <div className="usage-tile">
                  <div className="usage-label">
                    <Wallet size={13} /> 累计成本
                  </div>
                  <div className="usage-value">¥{Number(usage?.totalCost ?? 0).toFixed(4)}</div>
                </div>
              </div>

              {!!usage?.providers?.length && (
                <div className="provider-grid">
                  {(usage.providers || []).map((provider) => {
                    const status = PROVIDER_STATUS[provider.status] || { label: provider.status, cls: 'badge-gray' };
                    const budget = provider.dailyTokenBudget || 0;
                    const percent = budget > 0 ? Math.min(100, Math.round((provider.todayTokens / budget) * 100)) : 0;
                    return (
                      <div className="provider-card" key={provider.id}>
                        <div className="provider-head">
                          <span className="provider-name">{provider.name}</span>
                          <span className={`badge ${status.cls}`}>{status.label}</span>
                        </div>
                        <div className="provider-meta">
                          <div>模型：{(provider.models || []).join(' / ') || '—'}</div>
                          <div>
                            限流：{provider.rpm > 0 ? `${provider.rpm} 次/分钟` : '不限'} · 今日 Token：
                            {Number(provider.todayTokens || 0).toLocaleString('zh-CN')}
                            {budget > 0 ? ` / ${Number(budget).toLocaleString('zh-CN')}` : ''}
                          </div>
                          {budget > 0 && (
                            <div className="bar-track" style={{ marginTop: 6 }}>
                              <div
                                className={`bar-fill ${percent >= 90 ? 'bar-fill-danger' : 'bar-fill-top'}`}
                                style={{ width: `${Math.max(2, percent)}%` }}
                              />
                            </div>
                          )}
                          <div style={{ marginTop: 4 }}>
                            今日成本：¥{Number(provider.todayCost || 0).toFixed(4)}
                            {provider.costPer1kInput > 0 || provider.costPer1kOutput > 0
                              ? ` · 单价 ¥${provider.costPer1kInput}/¥${provider.costPer1kOutput} 每千 Token`
                              : ''}
                          </div>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}

              {!!usage?.candidates?.length && (
                <div className="usage-models">
                  <div className="muted" style={{ fontSize: 12, marginBottom: 8 }}>
                    模型路由（按顺序尝试，失败自动降级）：{usage.candidates.join(' → ')}
                  </div>
                  {(usage.models || []).map((model) => (
                    <div className="bar-row" key={`${model.provider || ''}-${model.model}`}>
                      <div className="bar-label" title={model.model}>
                        {model.provider ? `${model.provider}/${model.model}` : model.model}
                      </div>
                      <div className="bar-track">
                        <div
                          className="bar-fill bar-fill-top"
                          style={{ width: `${Math.max(4, (model.tokens / maxTokens) * 100)}%` }}
                        />
                      </div>
                      <div className="bar-value">
                        {model.calls} 次 · {Number(model.tokens).toLocaleString('zh-CN')} tokens
                        {model.cost ? ` · ¥${Number(model.cost).toFixed(4)}` : ''}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </>
          )}
        </div>
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <Target size={15} /> AI 质量评测
          </div>
          <span className="badge badge-gray">{metrics?.scope === 'all' ? '全局指标' : '我的指标'}</span>
        </div>
        <div className="card-body">
          {loading ? (
            <div className="stack">
              <div className="skeleton" style={{ height: 56 }} />
            </div>
          ) : (
            <>
              <div className="usage-grid">
                <div className="usage-tile">
                  <div className="usage-label">工具调用成功率</div>
                  <div className="usage-value">{metrics?.toolSuccessRate ?? 0}%</div>
                  <div className="muted" style={{ fontSize: 11, marginTop: 4 }}>
                    {metrics?.toolSuccess ?? 0} / {metrics?.toolCalls ?? 0} 次成功
                  </div>
                </div>
                <div className="usage-tile">
                  <div className="usage-label">AI 预审采纳率</div>
                  <div className="usage-value">{metrics?.copilotAdoptionRate ?? 0}%</div>
                  <div className="muted" style={{ fontSize: 11, marginTop: 4 }}>
                    {metrics?.copilotAdopted ?? 0} / {metrics?.copilotDecided ?? 0} 条已决策（共预审 {metrics?.copilotTotal ?? 0} 次）
                  </div>
                </div>
                <div className="usage-tile">
                  <div className="usage-label">任务闭环率</div>
                  <div className="usage-value">{metrics?.taskClosureRate ?? 0}%</div>
                  <div className="muted" style={{ fontSize: 11, marginTop: 4 }}>
                    {metrics?.taskCompleted ?? 0} / {metrics?.taskTotal ?? 0} 项已完成
                  </div>
                </div>
                <div className="usage-tile">
                  <div className="usage-label">用户满意度</div>
                  <div className="usage-value">{metrics?.satisfactionRate ?? 0}%</div>
                  <div className="muted" style={{ fontSize: 11, marginTop: 4 }}>
                    👍 {metrics?.feedbackUp ?? 0} · 👎 {metrics?.feedbackDown ?? 0}
                  </div>
                </div>
              </div>
              <div className="row muted" style={{ gap: 16, flexWrap: 'wrap', fontSize: 12 }}>
                <span>会话数：{metrics?.conversations ?? 0}</span>
                <span>消息数：{metrics?.messages ?? 0}</span>
                <span>工具调用：{metrics?.toolCalls ?? 0} 次</span>
                <span>AI 预审：{metrics?.copilotTotal ?? 0} 次</span>
              </div>
              {!!metrics?.topTools?.length && (
                <div className="usage-models" style={{ marginTop: 12 }}>
                  <div className="muted" style={{ fontSize: 12, marginBottom: 8 }}>
                    工具调用排行
                  </div>
                  {metrics.topTools.map((tool) => (
                    <div className="bar-row" key={tool.name}>
                      <div className="bar-label" title={tool.name}>
                        {TOOL_LABELS[tool.name] || tool.name}
                      </div>
                      <div className="bar-track">
                        <div
                          className="bar-fill bar-fill-top"
                          style={{
                            width: `${Math.max(4, (tool.calls / Math.max(1, metrics.topTools[0].calls)) * 100)}%`,
                          }}
                        />
                      </div>
                      <div className="bar-value">
                        {tool.calls} 次 · 成功 {tool.success}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </>
          )}
        </div>
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <BellRing size={15} /> 主动推送
          </div>
          <div className="row" style={{ gap: 8 }}>
            <button className="btn btn-sm" onClick={() => runPush('briefing')} disabled={pushing !== ''}>
              <Send size={13} className={pushing === 'briefing' ? 'spin' : ''} /> 立即推送简报
            </button>
            <button className="btn btn-sm" onClick={() => runPush('reminder')} disabled={pushing !== ''}>
              <Send size={13} className={pushing === 'reminder' ? 'spin' : ''} /> 立即推送提醒
            </button>
          </div>
        </div>
        <div className="card-body">
          <div className="muted" style={{ fontSize: 12, marginBottom: 10 }}>
            定时任务每天 08:00 生成每日简报、09:00 / 14:00 / 18:00 检查待办提醒，按下方开关推送到站内信、邮件与 IM Webhook。
            {webhookConfigured
              ? ` Webhook 已配置（${webhookType}）。`
              : ' Webhook 未配置（在 application.properties 设置 ai.push.webhook-url 后启用）。'}
          </div>
          <div className="switch-grid">
            {PUSH_SWITCHES.map((item) => (
              <div className="switch-item" key={item.key}>
                <div>
                  <div style={{ fontWeight: 600 }}>{item.label}</div>
                  <div className="muted" style={{ fontSize: 11 }}>
                    {item.hint}
                  </div>
                </div>
                <button
                  type="button"
                  className={`switch ${pushSettings?.[item.key] ? 'on' : ''}`}
                  aria-label={item.label}
                  disabled={savingSettings || !pushSettings}
                  onClick={() => toggleSetting(item.key)}
                />
              </div>
            ))}
          </div>
          {pushLogs.length === 0 ? (
            <div className="muted" style={{ fontSize: 12 }}>
              暂无推送记录，点击「立即推送简报」或「立即推送提醒」体验。
            </div>
          ) : (
            <div>
              {pushLogs.slice(0, 10).map((log) => (
                <div className="audit-row" key={log.id}>
                  <span className={`badge ${log.status === 'success' ? 'badge-green' : 'badge-red'}`}>
                    {log.status === 'success' ? <Check size={11} /> : <X size={11} />}
                    {log.status === 'success' ? '成功' : '失败'}
                  </span>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div className="row" style={{ gap: 8 }}>
                      <span style={{ fontWeight: 600 }}>{PUSH_TYPE_LABELS[log.type] || log.type}</span>
                      <span className="badge badge-gray">{CHANNEL_LABELS[log.channel] || log.channel}</span>
                    </div>
                    <div className="secondary" style={{ fontSize: 12, marginTop: 2 }}>
                      {log.error ? `失败原因：${log.error}` : log.title || '—'}
                    </div>
                  </div>
                  <div className="muted mono" style={{ fontSize: 11, textAlign: 'right', flexShrink: 0 }}>
                    {log.createdAt}
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <ShieldCheck size={15} /> 最近工具调用
          </div>
          <span className="badge badge-gray">{audits.length} 条</span>
        </div>
        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 40 }} />
            <div className="skeleton" style={{ height: 40 }} />
          </div>
        ) : audits.length === 0 ? (
          <div className="empty">
            <div className="empty-icon">
              <ShieldCheck size={20} />
            </div>
            <div className="empty-title">暂无 AI 工具调用记录</div>
            <div className="empty-desc">在 AI 助理中提问或办理业务后，这里会出现审计记录</div>
          </div>
        ) : (
          <div>
            {audits.map((audit) => (
              <div className="audit-row" key={audit.id}>
                <span className={`badge ${audit.success ? 'badge-green' : 'badge-red'}`}>
                  {audit.success ? <Check size={11} /> : <X size={11} />}
                  {audit.success ? '成功' : '失败'}
                </span>
                <div style={{ minWidth: 0, flex: 1 }}>
                  <div className="row" style={{ gap: 8 }}>
                    <span style={{ fontWeight: 600 }}>{TOOL_LABELS[audit.toolName] || audit.toolName}</span>
                    <span className="muted mono" style={{ fontSize: 11 }}>
                      {audit.toolName}
                    </span>
                    {audit.userName && (
                      <span className="badge badge-blue">
                        {audit.userName}
                        {audit.roleName ? ` · ${audit.roleName}` : ''}
                      </span>
                    )}
                  </div>
                  <div className="secondary" style={{ fontSize: 12, marginTop: 2 }}>
                    {audit.summary || '—'}
                  </div>
                </div>
                <div className="muted mono" style={{ fontSize: 11, textAlign: 'right', flexShrink: 0 }}>
                  <div>{audit.createdAt}</div>
                  <div>{audit.durationMs != null ? `${audit.durationMs} ms` : ''}</div>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <Sparkles size={15} /> 提示词版本与 A/B 评测
          </div>
          <span className="badge badge-gray">按权重随机分流 · 记录调用与成功率</span>
        </div>
        <div className="card-body stack">
          {prompts.map((group) => (
            <div key={group.key} style={{ padding: '10px 0', borderBottom: '1px solid var(--border-muted)' }}>
              <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
                <span style={{ fontWeight: 600 }}>{group.label}</span>
                <span className="badge badge-blue mono">{group.key}</span>
                <span className="muted" style={{ fontSize: 12 }}>
                  {group.description}
                </span>
              </div>
              {group.versions.length === 0 ? (
                <div className="muted" style={{ fontSize: 12, marginTop: 6 }}>
                  当前使用内置默认提示词，可在下方为该场景新增版本进行 A/B 测试。
                </div>
              ) : (
                <div className="stack" style={{ gap: 8, marginTop: 8 }}>
                  {group.versions.map((item) => (
                    <div key={item.id} className="row" style={{ justifyContent: 'space-between', alignItems: 'flex-start', gap: 12 }}>
                      <div style={{ flex: 1, minWidth: 0 }}>
                        <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
                          <span style={{ fontWeight: 600 }}>v{item.version}</span>
                          <span>{item.name}</span>
                          <span className={`badge ${item.enabled ? 'badge-green' : 'badge-gray'}`}>{item.enabled ? '启用中' : '已停用'}</span>
                          <span className="badge badge-purple">权重 {item.weight}</span>
                          <span className="badge badge-gray">
                            调用 {item.uses} 次 · 成功率 {item.successRate}%
                          </span>
                        </div>
                        <div className="muted" style={{ fontSize: 12, marginTop: 4, whiteSpace: 'pre-wrap', maxHeight: 54, overflow: 'hidden' }}>
                          {item.content}
                        </div>
                      </div>
                      <div className="row">
                        <button className="btn btn-sm" onClick={() => startEditPrompt(item)}>
                          <Pencil size={13} /> 编辑
                        </button>
                        <button className="btn btn-sm" onClick={() => togglePrompt(item)}>
                          {item.enabled ? '停用' : '启用'}
                        </button>
                        <button className="btn btn-sm btn-ghost" onClick={() => removePrompt(item)}>
                          <Trash2 size={13} />
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          ))}

          <div className="card" style={{ marginBottom: 0 }}>
            <div className="card-header">
              <div className="card-title">
                <Plus size={15} /> {editingPrompt ? `编辑提示词 v${editingPrompt.version}` : '新增提示词版本'}
              </div>
              {editingPrompt && (
                <button
                  className="btn btn-ghost btn-sm"
                  onClick={() => {
                    setEditingPrompt(null);
                    setPromptName('');
                    setPromptContent('');
                    setPromptWeight('50');
                  }}
                >
                  <X size={13} /> 取消编辑
                </button>
              )}
            </div>
            <div className="card-body stack">
              <div className="row" style={{ gap: 8 }}>
                <div className="field" style={{ flex: 1 }}>
                  <label className="field-label">场景</label>
                  <select className="select" value={promptKey} onChange={(event) => setPromptKey(event.target.value)} disabled={!!editingPrompt}>
                    {prompts.map((group) => (
                      <option key={group.key} value={group.key}>
                        {group.label}（{group.key}）
                      </option>
                    ))}
                  </select>
                </div>
                <div className="field" style={{ flex: 1 }}>
                  <label className="field-label">版本名称（可选）</label>
                  <input className="input" placeholder="例如：简洁版 / 严谨版" value={promptName} onChange={(event) => setPromptName(event.target.value)} />
                </div>
                <div className="field" style={{ width: 120 }}>
                  <label className="field-label">权重（1-100）</label>
                  <input className="input" type="number" value={promptWeight} onChange={(event) => setPromptWeight(event.target.value)} />
                </div>
              </div>
              <div className="field">
                <label className="field-label">提示词内容</label>
                <textarea
                  className="textarea"
                  rows={5}
                  placeholder="输入该版本的 System Prompt；writing 场景支持 {label} 与 {tone} 占位符"
                  value={promptContent}
                  onChange={(event) => setPromptContent(event.target.value)}
                />
              </div>
              <div className="row">
                <button className="btn btn-primary" onClick={savePrompt} disabled={promptSaving}>
                  {promptSaving ? <RefreshCw size={14} className="spin" /> : <Plus size={14} />}
                  {editingPrompt ? '保存修改' : '新增版本'}
                </button>
                <span className="muted" style={{ fontSize: 12 }}>
                  同一场景存在多个启用版本时按权重随机选择，调用结果记录在版本上用于对比。
                </span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
