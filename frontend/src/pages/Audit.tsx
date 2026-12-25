import { useEffect, useState } from 'react';
import { Activity, Check, Cpu, Gauge, ShieldCheck, X, Zap } from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import type { AiUsage } from '../types';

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
};

export function Audit() {
  const { toast } = useToast();
  const [audits, setAudits] = useState<any[]>([]);
  const [usage, setUsage] = useState<AiUsage | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    Promise.all([api.audit(), api.aiUsage()])
      .then(([auditResponse, usageResponse]) => {
        setAudits(auditResponse.audits || []);
        setUsage(usageResponse);
      })
      .catch((error) => toast(error?.message || '加载审计记录失败', 'error'))
      .finally(() => setLoading(false));
  }, [toast]);

  const maxTokens = Math.max(1, ...(usage?.models || []).map((model) => model.tokens));

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">AI 审计</h1>
          <div className="page-desc">记录 AI 助理代表你执行的每一次工具调用，以及模型网关的调用量与 Token 消耗</div>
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
              </div>

              {!!usage?.candidates?.length && (
                <div className="usage-models">
                  <div className="muted" style={{ fontSize: 12, marginBottom: 8 }}>
                    模型路由（按顺序尝试，失败自动降级）：{usage.candidates.join(' → ')}
                  </div>
                  {(usage.models || []).map((model) => (
                    <div className="bar-row" key={model.model}>
                      <div className="bar-label" title={model.model}>
                        {model.model}
                      </div>
                      <div className="bar-track">
                        <div
                          className="bar-fill bar-fill-top"
                          style={{ width: `${Math.max(4, (model.tokens / maxTokens) * 100)}%` }}
                        />
                      </div>
                      <div className="bar-value">
                        {model.calls} 次 · {Number(model.tokens).toLocaleString('zh-CN')} tokens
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
            <ShieldCheck size={15} /> 最近 50 条工具调用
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
    </div>
  );
}
