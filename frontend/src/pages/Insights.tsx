import { useCallback, useEffect, useState } from 'react';
import {
  BarChart3,
  Clock,
  FileText,
  Loader2,
  RefreshCw,
  Send,
  Sparkles,
  TrendingUp,
  Wallet,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Markdown } from '../components/Markdown';
import type { ChartData, InsightAnswer, InsightsOverview } from '../types';

const SUGGESTIONS = [
  '本月各部门报销金额排行',
  '流程状态分布',
  '任务完成情况',
  '考勤统计',
  '各部门人数',
  '每月报销金额趋势',
];

function formatValue(value: number, unit: string) {
  if (unit === '元') {
    return `¥${Number(value).toLocaleString('zh-CN', { maximumFractionDigits: 2 })}`;
  }
  return `${Number(value).toLocaleString('zh-CN', { maximumFractionDigits: 2 })} ${unit}`;
}

function BarChart({ chart }: { chart: ChartData }) {
  const items = chart?.items || [];
  const max = Math.max(1, ...items.map((item) => item.value));
  if (items.length === 0) {
    return <div className="muted">暂无数据</div>;
  }
  return (
    <div className="bar-chart">
      {items.map((item, index) => (
        <div className="bar-row" key={`${item.label}-${index}`}>
          <div className="bar-label" title={item.label}>
            {item.label}
          </div>
          <div className="bar-track">
            <div
              className={`bar-fill ${index === 0 ? 'bar-fill-top' : ''}`}
              style={{ width: `${Math.max(4, (item.value / max) * 100)}%` }}
            />
          </div>
          <div className="bar-value">{formatValue(item.value, chart.unit)}</div>
        </div>
      ))}
    </div>
  );
}

export function Insights() {
  const { toast } = useToast();
  const [overview, setOverview] = useState<InsightsOverview | null>(null);
  const [loading, setLoading] = useState(true);
  const [question, setQuestion] = useState('');
  const [asking, setAsking] = useState(false);
  const [answer, setAnswer] = useState<InsightAnswer | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const response = await api.insightsOverview();
      setOverview(response);
    } catch (error: any) {
      toast(error?.message || '加载数据洞察失败', 'error');
    } finally {
      setLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    load();
  }, [load]);

  const ask = async (raw?: string) => {
    const q = (raw ?? question).trim();
    if (!q || asking) {
      return;
    }
    setQuestion(q);
    setAsking(true);
    try {
      const response = await api.insightsAsk(q);
      setAnswer(response);
    } catch (error: any) {
      toast(error?.message || '分析失败，请稍后重试', 'error');
    } finally {
      setAsking(false);
    }
  };

  const kpis = overview?.kpis || {};
  const charts = overview?.charts || {};
  const kpiCards = [
    { label: '流程总数', value: kpis.totalProcesses, hint: `待处理 ${kpis.pendingProcesses ?? 0} 条`, icon: FileText },
    { label: '累计报销金额', value: `¥${Number(kpis.totalExpense ?? 0).toLocaleString('zh-CN', { maximumFractionDigits: 2 })}`, hint: `已批准 ${kpis.approvedProcesses ?? 0} 条流程`, icon: Wallet },
    { label: '任务总数', value: kpis.totalTasks, hint: `已完成 ${kpis.completedTasks ?? 0} · 逾期 ${kpis.overdueTasks ?? 0}`, icon: TrendingUp },
    { label: '考勤记录', value: kpis.attendanceRecords, hint: `未读通知 ${kpis.unreadNotices ?? 0} 条`, icon: Clock },
  ];

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">数据洞察</h1>
          <div className="page-desc">用自然语言问数，基于 OA 真实数据生成图表与结论</div>
        </div>
        <button className="btn" onClick={load} disabled={loading}>
          <RefreshCw size={14} className={loading ? 'spin' : ''} /> 刷新
        </button>
      </div>

      <div className="card ask-card">
        <div className="card-body">
          <div className="ask-header">
            <div className="briefing-icon">
              <Sparkles size={17} />
            </div>
            <div>
              <div className="briefing-title">问数据</div>
              <div className="briefing-meta">例如：本月各部门报销金额排行、流程状态分布、任务完成情况</div>
            </div>
          </div>
          <div className="ask-row">
            <input
              className="input"
              placeholder="输入你想了解的数据问题..."
              value={question}
              onChange={(event) => setQuestion(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') {
                  ask();
                }
              }}
            />
            <button className="btn btn-primary" onClick={() => ask()} disabled={asking || !question.trim()}>
              {asking ? <Loader2 size={14} className="spin" /> : <Send size={14} />}
              {asking ? '分析中...' : '开始分析'}
            </button>
          </div>
          <div className="ask-suggestions">
            {SUGGESTIONS.map((suggestion) => (
              <button key={suggestion} className="chip" onClick={() => ask(suggestion)} disabled={asking}>
                {suggestion}
              </button>
            ))}
          </div>
        </div>
      </div>

      {answer && (
        <div className="card insight-answer">
          <div className="card-header">
            <div className="card-title">
              <BarChart3 size={15} /> {answer.title}
              <span className={`badge ${answer.generatedBy === 'ai' ? 'badge-purple' : 'badge-gray'}`}>
                {answer.generatedBy === 'ai' ? 'AI 分析' : '规则分析'}
              </span>
            </div>
            <span className="muted" style={{ fontSize: 12 }}>
              {answer.question}
            </span>
          </div>
          <div className="card-body insight-answer-body">
            <div className="insight-summary">
              <Markdown content={answer.summary} />
            </div>
            <div className="insight-chart">
              <BarChart chart={answer.chart} />
            </div>
          </div>
        </div>
      )}

      <div className="stat-grid">
        {kpiCards.map((card) => (
          <div className="card stat-card" key={card.label} style={{ cursor: 'default' }}>
            <div className="stat-label">
              <card.icon size={14} /> {card.label}
            </div>
            <div className="stat-value">{loading ? '—' : card.value}</div>
            <div className="stat-hint">{card.hint}</div>
          </div>
        ))}
      </div>

      <div className="insights-grid">
        {Object.entries(charts).map(([key, chart]) => (
          <div className="card" key={key}>
            <div className="card-header">
              <div className="card-title">
                <BarChart3 size={15} /> {chart.title}
              </div>
              <span className="badge badge-gray">{chart.items.length} 项</span>
            </div>
            <div className="card-body">
              {loading ? (
                <div className="stack">
                  <div className="skeleton" style={{ height: 18 }} />
                  <div className="skeleton" style={{ height: 18 }} />
                  <div className="skeleton" style={{ height: 18 }} />
                </div>
              ) : (
                <BarChart chart={chart} />
              )}
            </div>
          </div>
        ))}
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <FileText size={15} /> 最近流程
          </div>
        </div>
        <div className="card-body">
          {loading ? (
            <div className="stack">
              <div className="skeleton" style={{ height: 36 }} />
              <div className="skeleton" style={{ height: 36 }} />
            </div>
          ) : (overview?.recentProcesses || []).length === 0 ? (
            <div className="muted">暂无流程数据</div>
          ) : (
            <div className="stack" style={{ gap: 8 }}>
              {(overview?.recentProcesses || []).map((process) => (
                <div className="insight-process-row" key={process.processId}>
                  <div className="list-title">
                    {process.title}
                    <span className="badge badge-blue">{process.type}</span>
                  </div>
                  <div className="list-meta">
                    <span>申请人：{process.applicant || '—'}</span>
                    <span>{process.applyTime}</span>
                    <span className="badge badge-gray">{process.status}</span>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
