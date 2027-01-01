import { useCallback, useEffect, useState } from 'react';
import {
  AlertTriangle,
  CalendarClock,
  CalendarDays,
  CheckCircle2,
  ClipboardCheck,
  Clock,
  Copy,
  Download,
  FileText,
  Loader2,
  RefreshCw,
  Sparkles,
  Trash2,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Markdown } from '../components/Markdown';
import type { WeeklyReportPreview, WeeklyReportRecord } from '../types';

function toDateStr(date: Date): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

function mondayOf(dateStr: string): string {
  const date = new Date(`${dateStr}T00:00:00`);
  if (Number.isNaN(date.getTime())) {
    return toDateStr(new Date());
  }
  const day = date.getDay();
  const diff = day === 0 ? -6 : 1 - day;
  date.setDate(date.getDate() + diff);
  return toDateStr(date);
}

function shiftDays(dateStr: string, days: number): string {
  const date = new Date(`${dateStr}T00:00:00`);
  if (Number.isNaN(date.getTime())) {
    return dateStr;
  }
  date.setDate(date.getDate() + days);
  return toDateStr(date);
}

export function WeeklyReport() {
  const { toast } = useToast();
  const today = toDateStr(new Date());
  const thisMonday = mondayOf(today);
  const lastMonday = mondayOf(shiftDays(today, -7));
  const [weekStart, setWeekStart] = useState(thisMonday);
  const [preview, setPreview] = useState<WeeklyReportPreview | null>(null);
  const [history, setHistory] = useState<WeeklyReportRecord[]>([]);
  const [loading, setLoading] = useState(true);
  const [generating, setGenerating] = useState(false);

  const loadPreview = useCallback(
    async (week: string, silent = false) => {
      if (!silent) {
        setLoading(true);
      }
      try {
        const response = await api.weeklyReportPreview(week);
        if (!response.success) {
          toast(response.message || '加载周报数据失败', 'error');
          return;
        }
        setPreview(response);
        setWeekStart(response.weekStart);
      } catch (error: any) {
        toast(error?.message || '加载周报数据失败', 'error');
      } finally {
        if (!silent) {
          setLoading(false);
        }
      }
    },
    [toast],
  );

  const loadHistory = useCallback(async () => {
    try {
      const response = await api.weeklyReports(20);
      if (response.success) {
        setHistory(response.items || []);
      }
    } catch {
      // history is optional, preview already reports load failures
    }
  }, []);

  useEffect(() => {
    loadPreview(weekStart);
    loadHistory();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const selectWeek = (dateStr: string) => {
    const normalized = mondayOf(dateStr);
    if (normalized === weekStart && preview) {
      return;
    }
    loadPreview(normalized);
  };

  const refresh = async () => {
    await Promise.all([loadPreview(weekStart), loadHistory()]);
  };

  const generate = async () => {
    if (generating) {
      return;
    }
    setGenerating(true);
    try {
      const response = await api.generateWeeklyReport(weekStart);
      if (!response.success) {
        toast(response.message || '生成周报失败', 'error');
        return;
      }
      setPreview(response);
      toast(response.report?.generatedBy === 'ai' ? '周报已生成（AI 撰写）' : '周报已生成（规则模板）', 'success');
      await loadHistory();
    } catch (error: any) {
      toast(error?.message || '生成周报失败', 'error');
    } finally {
      setGenerating(false);
    }
  };

  const report = preview?.report || null;
  const content = report?.content || '';
  const stats = preview?.stats;
  const sections = preview?.sections;
  const completed = sections?.completed || [];
  const pending = sections?.pending || [];
  const approvals = sections?.approvals || [];
  const submitted = sections?.submitted || [];
  const meetings = sections?.meetings || [];
  const schedules = sections?.schedules || [];

  const copyContent = async () => {
    if (!content) {
      return;
    }
    try {
      await navigator.clipboard.writeText(content);
      toast('周报已复制到剪贴板', 'success');
    } catch {
      toast('复制失败，请手动选择正文复制', 'error');
    }
  };

  const downloadContent = () => {
    if (!content) {
      return;
    }
    const blob = new Blob([content], { type: 'text/markdown;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `${report?.title || '工作周报'}.md`;
    link.click();
    URL.revokeObjectURL(url);
  };

  const removeReport = async (item: WeeklyReportRecord) => {
    if (!item.id) {
      return;
    }
    if (!window.confirm(`确定删除 ${item.weekStart} ~ ${item.weekEnd} 的周报吗？`)) {
      return;
    }
    try {
      const response = await api.deleteWeeklyReport(item.id);
      if (!response.success) {
        toast(response.message || '删除失败', 'error');
        return;
      }
      toast('周报已删除', 'success');
      setHistory((prev) => prev.filter((entry) => entry.id !== item.id));
      if (report?.id === item.id) {
        await loadPreview(weekStart, true);
      }
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">AI 周报</h1>
          <div className="page-desc">自动汇总本周任务、审批、会议与日程，一键生成可交付的工作周报</div>
        </div>
        <div className="row">
          <button className="btn" onClick={refresh} disabled={loading}>
            <RefreshCw size={14} className={loading ? 'spin' : ''} /> 刷新
          </button>
          <button className="btn btn-primary" onClick={generate} disabled={generating}>
            {generating ? <Loader2 size={14} className="spin" /> : <Sparkles size={14} />}
            {report ? '重新生成周报' : '生成周报'}
          </button>
        </div>
      </div>

      <div className="toolbar">
        <div className="row" style={{ flex: 1, flexWrap: 'wrap' }}>
          <button className={`btn ${weekStart === thisMonday ? 'btn-primary' : ''}`} onClick={() => selectWeek(today)}>
            本周
          </button>
          <button className={`btn ${weekStart === lastMonday ? 'btn-primary' : ''}`} onClick={() => selectWeek(shiftDays(today, -7))}>
            上周
          </button>
          <input
            className="input"
            type="date"
            style={{ maxWidth: 170 }}
            value={weekStart}
            onChange={(event) => selectWeek(event.target.value)}
          />
          <span className="muted">
            周期：{preview?.weekLabel || '...'}
            {preview?.current ? '（本周）' : ''}
          </span>
        </div>
      </div>

      {loading ? (
        <div className="stack">
          <div className="skeleton" style={{ height: 96 }} />
          <div className="skeleton" style={{ height: 240 }} />
          <div className="skeleton" style={{ height: 160 }} />
        </div>
      ) : (
        <div className="report-layout">
          <div className="stack">
            <div className="stat-grid report-stats">
              <div className="stat-card card">
                <div className="stat-label">
                  <CheckCircle2 size={14} /> 完成任务
                </div>
                <div className="stat-value">{stats?.completedTasks ?? 0}</div>
                <div className="stat-hint">我发布的任务 {stats?.publishedTasks ?? 0} 项</div>
              </div>
              <div className="stat-card card">
                <div className="stat-label">
                  <Clock size={14} /> 待办任务
                </div>
                <div className="stat-value">{stats?.pendingTasks ?? 0}</div>
                <div className="stat-hint">
                  逾期 {stats?.overdueTasks ?? 0} 项{(stats?.overdueTasks ?? 0) > 0 ? ' · 需优先处理' : ''}
                </div>
              </div>
              <div className="stat-card card">
                <div className="stat-label">
                  <ClipboardCheck size={14} /> 审批处理
                </div>
                <div className="stat-value">{stats?.approvalsHandled ?? 0}</div>
                <div className="stat-hint">
                  批准 {stats?.approvalsApproved ?? 0} · 驳回 {stats?.approvalsRejected ?? 0}
                </div>
              </div>
              <div className="stat-card card">
                <div className="stat-label">
                  <CalendarDays size={14} /> 会议与日程
                </div>
                <div className="stat-value">{(stats?.meetings ?? 0) + (stats?.schedules ?? 0)}</div>
                <div className="stat-hint">
                  会议 {stats?.meetings ?? 0} 场 · 日程 {stats?.schedules ?? 0} 项
                </div>
              </div>
            </div>

            <div className="card">
              <div className="card-header">
                <div>
                  <div className="card-title">{report?.title || `工作周报（${preview?.weekLabel || ''}）`}</div>
                  <div className="page-desc">
                    {report
                      ? `${report.generatedBy === 'ai' ? 'AI 撰写' : '规则模板生成'} · ${report.createdAt}`
                      : '尚未生成，点击右上角「生成周报」让 AI 汇总本周工作'}
                  </div>
                </div>
                {report && (
                  <div className="row">
                    <span className={`badge ${report.generatedBy === 'ai' ? 'badge-purple' : 'badge-gray'}`}>
                      {report.generatedBy === 'ai' ? 'AI 生成' : '规则模板'}
                    </span>
                    <button className="btn btn-sm" onClick={copyContent}>
                      <Copy size={13} /> 复制
                    </button>
                    <button className="btn btn-sm" onClick={downloadContent}>
                      <Download size={13} /> 下载 Markdown
                    </button>
                  </div>
                )}
              </div>
              <div className="card-body">
                {report ? (
                  <>
                    {report.summary && <div className="report-summary">{report.summary}</div>}
                    <Markdown content={content} />
                  </>
                ) : (
                  <div className="empty">
                    <div className="empty-icon">
                      <FileText size={20} />
                    </div>
                    <div className="empty-title">还没有生成 {preview?.weekLabel} 的周报</div>
                    <div className="empty-desc">
                      左侧已汇总该周期的真实工作数据，点击下方按钮即可生成结构化周报并保存到历史周报
                    </div>
                    <button className="btn btn-primary" onClick={generate} disabled={generating}>
                      {generating ? <Loader2 size={14} className="spin" /> : <Sparkles size={14} />} 生成周报
                    </button>
                  </div>
                )}
              </div>
            </div>

            <div className="grid-2">
              <div className="card">
                <div className="card-header">
                  <div className="card-title">
                    已完成任务 <span className="muted">（{completed.length}）</span>
                  </div>
                </div>
                <div className="card-body stack">
                  {completed.length === 0 ? (
                    <div className="muted">本周暂无已完成任务</div>
                  ) : (
                    completed.map((task) => (
                      <div key={task.taskId} className="report-item">
                        <div className="row-between">
                          <span className="report-item-title">{task.title}</span>
                          <span className="muted">{task.completedAt}</span>
                        </div>
                        <div className="muted">
                          发布人 {task.publisher || '—'}
                          {task.deadline ? ` · 截止 ${task.deadline}` : ''}
                        </div>
                      </div>
                    ))
                  )}
                </div>
              </div>

              <div className="card">
                <div className="card-header">
                  <div className="card-title">
                    待办与逾期 <span className="muted">（{pending.length}）</span>
                  </div>
                </div>
                <div className="card-body stack">
                  {pending.length === 0 ? (
                    <div className="muted">当前没有未完成任务</div>
                  ) : (
                    pending.map((task) => (
                      <div key={task.taskId} className="report-item">
                        <div className="row-between">
                          <span className="report-item-title">{task.title}</span>
                          <span className="row">
                            {task.overdue && (
                              <span className="badge badge-red">
                                <AlertTriangle size={11} /> 已逾期
                              </span>
                            )}
                            <span className="badge badge-blue">{task.status}</span>
                          </span>
                        </div>
                        <div className="muted">截止 {task.deadline || '未设置'}</div>
                      </div>
                    ))
                  )}
                </div>
              </div>
            </div>

            <div className="grid-2">
              <div className="card">
                <div className="card-header">
                  <div className="card-title">
                    审批处理 <span className="muted">（{approvals.length}）</span>
                  </div>
                </div>
                <div className="card-body stack">
                  {approvals.length === 0 ? (
                    <div className="muted">本周没有处理审批</div>
                  ) : (
                    approvals.map((approval) => (
                      <div key={`${approval.processId}-${approval.time}`} className="report-item">
                        <div className="row-between">
                          <span className="report-item-title">{approval.title}</span>
                          <span className={`badge ${approval.result === '已批准' ? 'badge-green' : 'badge-red'}`}>
                            {approval.result}
                          </span>
                        </div>
                        <div className="muted">
                          {approval.type} · 申请人 {approval.applicant} · {approval.time}
                          {approval.advice ? ` · 意见：${approval.advice}` : ''}
                        </div>
                      </div>
                    ))
                  )}
                </div>
              </div>

              <div className="card">
                <div className="card-header">
                  <div className="card-title">
                    会议与日程 <span className="muted">（{meetings.length + schedules.length}）</span>
                  </div>
                </div>
                <div className="card-body stack">
                  {meetings.length === 0 && schedules.length === 0 ? (
                    <div className="muted">本周没有会议与日程</div>
                  ) : (
                    <>
                      {meetings.map((meeting) => (
                        <div key={`meeting-${meeting.id}`} className="report-item">
                          <div className="row-between">
                            <span className="report-item-title">{meeting.title}</span>
                            <span className="badge badge-purple">
                              <CalendarClock size={11} /> 会议
                            </span>
                          </div>
                          <div className="muted">
                            {meeting.startTime}
                            {meeting.room ? ` · ${meeting.room}` : ''}
                            {meeting.organizer ? ` · 组织者 ${meeting.organizer}` : ''}
                          </div>
                        </div>
                      ))}
                      {schedules.map((schedule) => (
                        <div key={`schedule-${schedule.id}`} className="report-item">
                          <div className="row-between">
                            <span className="report-item-title">{schedule.title}</span>
                            <span className="badge badge-blue">
                              <CalendarDays size={11} /> 日程
                            </span>
                          </div>
                          <div className="muted">
                            {schedule.startTime}
                            {schedule.description ? ` · ${schedule.description}` : ''}
                          </div>
                        </div>
                      ))}
                    </>
                  )}
                </div>
              </div>
            </div>

            {submitted.length > 0 && (
              <div className="card">
                <div className="card-header">
                  <div className="card-title">
                    我发起的申请 <span className="muted">（{submitted.length}）</span>
                  </div>
                </div>
                <div className="card-body stack">
                  {submitted.map((process) => (
                    <div key={`${process.processId}-${process.time}`} className="report-item">
                      <div className="row-between">
                        <span className="report-item-title">{process.title}</span>
                        <span className="badge badge-yellow">{process.status || '处理中'}</span>
                      </div>
                      <div className="muted">
                        {process.type} · {process.time}
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            )}
          </div>

          <aside className="stack">
            <div className="card">
              <div className="card-header">
                <div className="card-title">
                  历史周报 <span className="muted">（{history.length}）</span>
                </div>
              </div>
              <div className="card-body stack">
                {history.length === 0 ? (
                  <div className="muted">生成周报后会保存在这里，方便随时回顾与复制</div>
                ) : (
                  history.map((item) => (
                    <div
                      key={item.id}
                      className={`report-history ${item.weekStart === preview?.weekStart ? 'active' : ''}`}
                      onClick={() => selectWeek(item.weekStart)}
                    >
                      <div className="row-between">
                        <span className="report-item-title">
                          {item.weekStart} ~ {item.weekEnd}
                        </span>
                        <button
                          className="icon-btn"
                          title="删除周报"
                          aria-label="删除周报"
                          onClick={(event) => {
                            event.stopPropagation();
                            removeReport(item);
                          }}
                        >
                          <Trash2 size={13} />
                        </button>
                      </div>
                      <div className="muted report-history-summary">{item.summary}</div>
                      <div className="row" style={{ marginTop: 6 }}>
                        <span className={`badge ${item.generatedBy === 'ai' ? 'badge-purple' : 'badge-gray'}`}>
                          {item.generatedBy === 'ai' ? 'AI 生成' : '规则模板'}
                        </span>
                        <span className="muted">{item.createdAt}</span>
                      </div>
                    </div>
                  ))
                )}
              </div>
            </div>
          </aside>
        </div>
      )}
    </div>
  );
}
