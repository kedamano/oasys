import { useCallback, useEffect, useState } from 'react';
import {
  CheckCircle2,
  Clock,
  FileText,
  GitBranch,
  Loader2,
  RefreshCw,
  User,
  XCircle,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Drawer } from '../components/Modal';
import { FlowTimeline } from '../components/FlowTimeline';
import type { FlowDetail, FlowItem, ReviewItem } from '../types';

const STATUS_BADGE: Record<number, string> = {
  23: 'badge-yellow',
  24: 'badge-blue',
  25: 'badge-green',
  26: 'badge-red',
};

const STATUS_FILTERS = [
  { key: undefined, label: '全部状态' },
  { key: 23, label: '未处理' },
  { key: 24, label: '处理中' },
  { key: 25, label: '已批准' },
  { key: 26, label: '未通过' },
];

export function Flows() {
  const { toast } = useToast();
  const [flows, setFlows] = useState<FlowItem[]>([]);
  const [counts, setCounts] = useState<Record<string, number>>({});
  const [types, setTypes] = useState<{ name: string }[]>([]);
  const [typeFilter, setTypeFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState<number | undefined>(undefined);
  const [scope, setScope] = useState('all');
  const [loading, setLoading] = useState(true);
  const [detail, setDetail] = useState<FlowDetail | null>(null);
  const [reviews, setReviews] = useState<ReviewItem[]>([]);
  const [detailLoading, setDetailLoading] = useState(false);

  const load = useCallback(
    async (nextType = typeFilter, nextStatus = statusFilter, nextScope = scope) => {
      setLoading(true);
      try {
        const response = await api.flows({
          type: nextType || undefined,
          statusId: nextStatus,
          scope: nextScope,
        });
        setFlows(response.flows || []);
        setCounts(response.counts || {});
        setTypes(response.types || []);
      } catch (error: any) {
        toast(error?.message || '加载流程失败', 'error');
      } finally {
        setLoading(false);
      }
    },
    [typeFilter, statusFilter, scope, toast],
  );

  useEffect(() => {
    load();
  }, [load]);

  const openDetail = async (flow: FlowItem) => {
    setDetailLoading(true);
    setDetail(null);
    setReviews([]);
    try {
      const response = await api.flowDetail(flow.id);
      if (response.success && response.flow) {
        setDetail(response.flow);
        setReviews(response.reviews || []);
      } else {
        toast(response.message || '流程不存在', 'error');
      }
    } catch (error: any) {
      toast(error?.message || '加载流程失败', 'error');
    } finally {
      setDetailLoading(false);
    }
  };

  const kpiCards = [
    { label: '流程总数', value: counts.total ?? 0, icon: GitBranch },
    { label: '未处理', value: counts.pending ?? 0, icon: Clock },
    { label: '处理中', value: counts.processing ?? 0, icon: Loader2 },
    { label: '已批准', value: counts.approved ?? 0, icon: CheckCircle2 },
    { label: '未通过', value: counts.rejected ?? 0, icon: XCircle },
  ];

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">流程管理</h1>
          <div className="page-desc">查看全部流程申请、审批进度与审批记录</div>
        </div>
        <button className="btn" onClick={() => load()} disabled={loading}>
          <RefreshCw size={14} className={loading ? 'spin' : ''} /> 刷新
        </button>
      </div>

      <div className="stat-grid">
        {kpiCards.map((card) => (
          <div className="card stat-card" key={card.label} style={{ cursor: 'default' }}>
            <div className="stat-label">
              <card.icon size={14} /> {card.label}
            </div>
            <div className="stat-value">{card.value}</div>
          </div>
        ))}
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <FileText size={15} /> 流程列表
            <span className="badge badge-gray">{flows.length} 条</span>
          </div>
          <div className="row" style={{ gap: 8 }}>
            <select
              className="select"
              style={{ width: 140 }}
              value={typeFilter}
              onChange={(event) => {
                setTypeFilter(event.target.value);
                load(event.target.value, statusFilter, scope);
              }}
            >
              <option value="">全部类型</option>
              {types.map((type) => (
                <option key={type.name} value={type.name}>
                  {type.name}
                </option>
              ))}
            </select>
            <select
              className="select"
              style={{ width: 120 }}
              value={statusFilter ?? ''}
              onChange={(event) => {
                const next = event.target.value === '' ? undefined : Number(event.target.value);
                setStatusFilter(next);
                load(typeFilter, next, scope);
              }}
            >
              {STATUS_FILTERS.map((filter) => (
                <option key={String(filter.key)} value={filter.key ?? ''}>
                  {filter.label}
                </option>
              ))}
            </select>
            <select
              className="select"
              style={{ width: 110 }}
              value={scope}
              onChange={(event) => {
                setScope(event.target.value);
                load(typeFilter, statusFilter, event.target.value);
              }}
            >
              <option value="all">全部申请</option>
              <option value="mine">我发起的</option>
            </select>
          </div>
        </div>
        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 64 }} />
            <div className="skeleton" style={{ height: 64 }} />
          </div>
        ) : flows.length === 0 ? (
          <div className="empty">
            <div className="empty-icon">
              <GitBranch size={20} />
            </div>
            <div className="empty-title">没有符合条件的流程</div>
            <div className="empty-desc">调整筛选条件，或通过 AI 助理 / 智能填单发起申请</div>
          </div>
        ) : (
          <div className="list">
            {flows.map((flow) => (
              <div className="list-item" key={flow.id} style={{ cursor: 'pointer' }} onClick={() => openDetail(flow)}>
                <div className="list-main">
                  <div className="list-title">
                    {flow.title}
                    <span className="badge badge-blue">{flow.type}</span>
                    <span className={`badge ${STATUS_BADGE[flow.statusId || 23] || 'badge-gray'}`}>{flow.statusName}</span>
                  </div>
                  <div className="list-meta">
                    <span className="row">
                      <User size={12} /> {flow.applicant || '—'}
                    </span>
                    <span className="row">
                      <Clock size={12} /> {flow.applyTime}
                    </span>
                    {flow.days != null && <span>天数：{flow.days}</span>}
                  </div>
                  {flow.reason && <div className="list-desc">{flow.reason}</div>}
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {(detail || detailLoading) && (
        <Drawer title="流程详情" onClose={() => setDetail(null)}>
          {detailLoading ? (
            <div className="stack">
              <div className="skeleton" style={{ height: 24, width: '60%' }} />
              <div className="skeleton" style={{ height: 100 }} />
            </div>
          ) : detail ? (
            <div className="stack">
              <div className="card">
                <div className="card-body">
                  <div className="row-between">
                    <div className="list-title" style={{ fontSize: 16 }}>
                      {detail.title}
                    </div>
                    <span className={`badge ${STATUS_BADGE[detail.statusId || 23] || 'badge-gray'}`}>{detail.statusName}</span>
                  </div>
                  <div className="list-meta" style={{ marginTop: 8 }}>
                    <span>类型：{detail.type}</span>
                    <span>申请人：{detail.applicant || '—'}</span>
                    <span>申请时间：{detail.applyTime}</span>
                    {detail.approver && <span>审批人：{detail.approver}</span>}
                  </div>
                  {detail.reason && <div className="list-desc" style={{ marginTop: 8 }}>{detail.reason}</div>}
                </div>
              </div>
              <div className="card">
                <div className="card-body">
                  <div className="card-title mb-8">申请信息</div>
                  <div className="stack" style={{ gap: 6 }}>
                    {detail.days != null && <div>天数：{detail.days}</div>}
                    {detail.startTime && <div>开始时间：{detail.startTime}</div>}
                    {detail.endTime && <div>结束时间：{detail.endTime}</div>}
                    {detail.amount != null && <div>报销金额：¥{detail.amount}</div>}
                    {detail.invoices != null && <div>票据张数：{detail.invoices}</div>}
                  </div>
                </div>
              </div>
              <div className="card">
                <div className="card-header">
                  <div className="card-title">审批进度</div>
                  <span className="badge badge-gray">{reviews.length + 1} 个节点</span>
                </div>
                <div className="card-body">
                  <FlowTimeline flow={detail} reviews={reviews} />
                </div>
              </div>
              <div className="card">
                <div className="card-header">
                  <div className="card-title">审批记录</div>
                  <span className="badge badge-gray">{reviews.length} 条</span>
                </div>
                <div className="card-body stack">
                  {reviews.length === 0 ? (
                    <div className="muted">暂无审批记录</div>
                  ) : (
                    reviews.map((review) => (
                      <div key={review.id} className="insight-process-row">
                        <div className="list-meta">
                          <span style={{ fontWeight: 600 }}>{review.reviewer || '—'}</span>
                          <span className={`badge ${STATUS_BADGE[review.statusId || 23] || 'badge-gray'}`}>{review.statusName}</span>
                          <span>{review.time}</span>
                        </div>
                        {review.advice && <div>{review.advice}</div>}
                      </div>
                    ))
                  )}
                </div>
              </div>
            </div>
          ) : null}
        </Drawer>
      )}
    </div>
  );
}
