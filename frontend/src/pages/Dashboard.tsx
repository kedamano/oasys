import { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  AlertTriangle,
  ArrowRight,
  Bell,
  CalendarDays,
  CheckSquare,
  ChevronRight,
  ClipboardCheck,
  Clock,
  FileText,
  MessageSquare,
  Plus,
  RefreshCw,
  Sparkles,
  Trash2,
} from 'lucide-react';
import { api } from '../api';
import { useWorkspace } from '../context';
import type { BriefingResponse, Reminder, Subscription } from '../types';
import { Markdown } from '../components/Markdown';
import { Modal } from '../components/Modal';
import { useToast } from '../components/Toast';

function greeting(hour: number) {
  if (hour < 6) return '夜深了';
  if (hour < 12) return '早上好';
  if (hour < 14) return '中午好';
  if (hour < 18) return '下午好';
  return '晚上好';
}

function todayLabel() {
  return new Date().toLocaleDateString('zh-CN', { year: 'numeric', month: 'long', day: 'numeric', weekday: 'long' });
}

export function Dashboard() {
  const { me, refreshMe } = useWorkspace();
  const navigate = useNavigate();
  const [briefing, setBriefing] = useState<BriefingResponse | null>(null);
  const [reminders, setReminders] = useState<Reminder[]>([]);
  const [loading, setLoading] = useState(true);
  const [briefingLoading, setBriefingLoading] = useState(false);
  const [subscriptions, setSubscriptions] = useState<Subscription[]>([]);
  const [subOpen, setSubOpen] = useState(false);
  const [subType, setSubType] = useState('approval_type');
  const [subKeyword, setSubKeyword] = useState('');
  const [subSaving, setSubSaving] = useState(false);
  const { toast } = useToast();

  const loadBriefing = useCallback(async (refresh = false) => {
    setBriefingLoading(true);
    try {
      const response = await api.briefing(refresh);
      setBriefing(response);
    } catch {
      setBriefing(null);
    } finally {
      setBriefingLoading(false);
    }
  }, []);

  useEffect(() => {
    api
      .subscriptions()
      .then((response) => setSubscriptions(response.subscriptions || []))
      .catch(() => setSubscriptions([]));
  }, []);

  useEffect(() => {
    let mounted = true;
    setLoading(true);
    Promise.all([api.briefing(), api.reminders()])
      .then(([briefingResponse, reminderResponse]) => {
        if (!mounted) return;
        setBriefing(briefingResponse);
        setReminders(reminderResponse.reminders || []);
      })
      .catch(() => {
        if (!mounted) return;
        setBriefing(null);
        setReminders([]);
      })
      .finally(() => {
        if (mounted) setLoading(false);
      });
    return () => {
      mounted = false;
    };
  }, []);

  const counts = me?.counts;
  const user = me?.user;
  const data = briefing?.data;
  const schedules = data?.schedules || [];
  const notices = data?.notices?.latest || [];

  const refresh = async () => {
    await Promise.all([loadBriefing(), refreshMe()]);
    try {
      const reminderResponse = await api.reminders();
      setReminders(reminderResponse.reminders || []);
    } catch {
      // ignore
    }
    try {
      const subscriptionResponse = await api.subscriptions();
      setSubscriptions(subscriptionResponse.subscriptions || []);
    } catch {
      // ignore
    }
  };

  const addSubscription = async () => {
    if (!subKeyword.trim() || subSaving) {
      return;
    }
    setSubSaving(true);
    try {
      const response = await api.createSubscription(subType, subKeyword.trim());
      if (!response.success) {
        toast(response.message || '添加订阅失败', 'error');
        return;
      }
      toast('已添加订阅提醒', 'success');
      setSubKeyword('');
      const subscriptionResponse = await api.subscriptions();
      setSubscriptions(subscriptionResponse.subscriptions || []);
      try {
        const reminderResponse = await api.reminders();
        setReminders(reminderResponse.reminders || []);
      } catch {
        // ignore reminder refresh failure
      }
    } catch (error: any) {
      toast(error?.message || '添加订阅失败', 'error');
    } finally {
      setSubSaving(false);
    }
  };

  const removeSubscription = async (id: number) => {
    try {
      await api.deleteSubscription(id);
      const subscriptionResponse = await api.subscriptions();
      setSubscriptions(subscriptionResponse.subscriptions || []);
      try {
        const reminderResponse = await api.reminders();
        setReminders(reminderResponse.reminders || []);
      } catch {
        // ignore reminder refresh failure
      }
    } catch (error: any) {
      toast(error?.message || '删除订阅失败', 'error');
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="greeting">
            {greeting(new Date().getHours())}，{user?.name || '同事'}
          </h1>
          <div className="greeting-sub">
            {todayLabel()}
            {user ? ` · ${user.dept}${user.position ? ' · ' + user.position : ''}` : ''}
          </div>
        </div>
        <div className="row">
          <button className="btn" onClick={refresh} disabled={loading || briefingLoading}>
            <RefreshCw size={14} className={briefingLoading ? 'spin' : ''} />
            刷新
          </button>
          <button className="btn btn-primary" onClick={() => navigate('/assistant')}>
            <Sparkles size={14} />
            问 AI 助理
          </button>
        </div>
      </div>

      <div className="stat-grid">
        <button className="card stat-card" onClick={() => navigate('/tasks')}>
          <div className="stat-label">
            <CheckSquare size={14} /> 待办任务
          </div>
          <div className="stat-value">{counts?.pendingTasks ?? '—'}</div>
          <div className="stat-hint">
            {counts?.overdueTasks ? `其中 ${counts.overdueTasks} 项已逾期` : '暂无逾期任务'}
          </div>
        </button>
        <button className="card stat-card" onClick={() => navigate('/approvals')}>
          <div className="stat-label">
            <ClipboardCheck size={14} /> 待我审批
          </div>
          <div className="stat-value">{counts?.pendingApprovals ?? '—'}</div>
          <div className="stat-hint">等待你处理的流程申请</div>
        </button>
        <button className="card stat-card" onClick={() => navigate('/messages')}>
          <div className="stat-label">
            <Bell size={14} /> 未读消息
          </div>
          <div className="stat-value">{counts?.unreadMessages ?? counts?.unreadNotices ?? '—'}</div>
          <div className="stat-hint">共 {data?.notices?.total ?? '—'} 条消息 · 待办 {counts?.pendingTodo ?? '—'} 项</div>
        </button>
        <button className="card stat-card" onClick={() => navigate('/schedule')}>
          <div className="stat-label">
            <CalendarDays size={14} /> 近期日程
          </div>
          <div className="stat-value">{counts?.todaySchedules ?? '—'}</div>
          <div className="stat-hint">未来三天内的安排</div>
        </button>
      </div>

      <div className="card briefing-card">
        <div className="card-body">
          <div className="briefing-header">
            <div className="briefing-icon">
              <Sparkles size={17} />
            </div>
            <div style={{ flex: 1 }}>
              <div className="briefing-title">AI 今日简报</div>
              <div className="briefing-meta">
                {briefingLoading
                  ? '正在汇总任务、审批、日程、通知与考勤...'
                  : briefing?.generatedBy === 'ai'
                    ? `由 AI 根据你的实时工作数据生成${briefing?.cached ? ' · 今日缓存' : ''}`
                    : `规则版简报（配置 AI 服务后由大模型生成）${briefing?.cached ? ' · 今日缓存' : ''}`}
              </div>
            </div>
            <button className="btn btn-sm" onClick={() => loadBriefing(true)} disabled={briefingLoading}>
              <RefreshCw size={13} className={briefingLoading ? 'spin' : ''} />
              重新生成
            </button>
          </div>
          {loading || briefingLoading ? (
            <div className="stack">
              <div className="skeleton" style={{ height: 16, width: '92%' }} />
              <div className="skeleton" style={{ height: 16, width: '78%' }} />
              <div className="skeleton" style={{ height: 16, width: '64%' }} />
            </div>
          ) : briefing?.summary ? (
            <>
              <Markdown content={briefing.summary} />
              <div className="row mt-16">
                <button
                  className="btn btn-sm"
                  onClick={() => navigate(`/assistant?q=${encodeURIComponent('根据今日简报，我接下来最应该做什么？')}`)}
                >
                  <MessageSquare size={13} />
                  继续追问
                </button>
                <button
                  className="btn btn-sm"
                  onClick={() => navigate(`/assistant?q=${encodeURIComponent('帮我查一下待我审批的申请详情')}`)}
                >
                  <ClipboardCheck size={13} />
                  查看待审批
                </button>
              </div>
            </>
          ) : (
            <div className="muted">暂时无法生成简报，请稍后重试。</div>
          )}
        </div>
      </div>

      <div className="dashboard-grid">
        <div className="stack">
          <div className="card">
            <div className="card-header">
              <div className="card-title">
                <CalendarDays size={15} /> 今日与近期日程
              </div>
              <button className="btn btn-ghost btn-sm" onClick={() => navigate('/schedule')}>
                全部 <ArrowRight size={13} />
              </button>
            </div>
            <div className="card-body">
              {loading ? (
                <div className="stack">
                  <div className="skeleton" style={{ height: 40 }} />
                  <div className="skeleton" style={{ height: 40 }} />
                </div>
              ) : schedules.length === 0 ? (
                <div className="empty" style={{ padding: '24px 12px' }}>
                  <div className="empty-icon">
                    <CalendarDays size={20} />
                  </div>
                  <div className="empty-title">近期没有日程</div>
                  <div className="empty-desc">可以创建日程，或让 AI 助理帮你安排</div>
                </div>
              ) : (
                <div className="timeline">
                  {schedules.map((schedule, index) => (
                    <div className="timeline-item" key={index}>
                      <div className="timeline-time">{schedule.startTime?.slice(11, 16) || '全天'}</div>
                      <div className="timeline-dot" />
                      <div>
                        <div className="timeline-title">{schedule.title}</div>
                        <div className="timeline-desc">
                          {schedule.startTime} ~ {schedule.endTime}
                          {schedule.description ? ` · ${schedule.description}` : ''}
                        </div>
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
                <Plus size={15} /> 快捷操作
              </div>
            </div>
            <div className="card-body">
              <div className="quick-actions">
                <button className="quick-action" onClick={() => navigate(`/assistant?q=${encodeURIComponent('帮我发起请假申请')}`)}>
                  <div className="quick-action-icon">
                    <Clock size={16} />
                  </div>
                  <div>
                    <div className="quick-action-title">发起请假</div>
                    <div className="quick-action-desc">AI 填单 + 确认</div>
                  </div>
                </button>
                <button className="quick-action" onClick={() => navigate(`/assistant?q=${encodeURIComponent('帮我发起费用报销')}`)}>
                  <div className="quick-action-icon">
                    <FileText size={16} />
                  </div>
                  <div>
                    <div className="quick-action-title">费用报销</div>
                    <div className="quick-action-desc">AI 填单 + 确认</div>
                  </div>
                </button>
                <button className="quick-action" onClick={() => navigate('/tasks?new=1')}>
                  <div className="quick-action-icon">
                    <CheckSquare size={16} />
                  </div>
                  <div>
                    <div className="quick-action-title">创建任务</div>
                    <div className="quick-action-desc">派发给同事</div>
                  </div>
                </button>
                <button className="quick-action" onClick={() => navigate('/schedule?new=1')}>
                  <div className="quick-action-icon">
                    <CalendarDays size={16} />
                  </div>
                  <div>
                    <div className="quick-action-title">创建日程</div>
                    <div className="quick-action-desc">安排会议或提醒</div>
                  </div>
                </button>
                <button className="quick-action" onClick={() => navigate('/todo')}>
                  <div className="quick-action-icon">
                    <ClipboardCheck size={16} />
                  </div>
                  <div>
                    <div className="quick-action-title">待办中心</div>
                    <div className="quick-action-desc">审批、任务、日程与会议</div>
                  </div>
                </button>
              </div>
            </div>
          </div>
        </div>

        <div className="stack">
          <div className="card">
            <div className="card-header">
              <div className="card-title">
                <AlertTriangle size={15} /> 需要关注
              </div>
              <div className="row" style={{ gap: 6 }}>
                <button className="btn btn-ghost btn-sm" onClick={() => setSubOpen(true)}>
                  <Plus size={13} /> 订阅
                </button>
                <span className="badge badge-gray">{reminders.length}</span>
              </div>
            </div>
            <div className="card-body">
              {loading ? (
                <div className="stack">
                  <div className="skeleton" style={{ height: 44 }} />
                  <div className="skeleton" style={{ height: 44 }} />
                </div>
              ) : reminders.length === 0 ? (
                <div className="empty" style={{ padding: '20px 8px' }}>
                  <div className="empty-title">一切正常</div>
                  <div className="empty-desc">当前没有逾期、待审批或未读提醒</div>
                </div>
              ) : (
                reminders.map((reminder, index) => (
                  <button
                    key={index}
                    className={`reminder-item reminder-${reminder.level}`}
                    onClick={() => navigate(reminder.route)}
                  >
                    <div>
                      <div className="reminder-title">{reminder.title}</div>
                      <div className="reminder-desc">{reminder.description}</div>
                    </div>
                    <ChevronRight size={14} className="muted" style={{ marginLeft: 'auto', flexShrink: 0 }} />
                  </button>
                ))
              )}
            </div>
          </div>

          <div className="card">
            <div className="card-header">
              <div className="card-title">
                <Bell size={15} /> 最近通知
              </div>
              <button className="btn btn-ghost btn-sm" onClick={() => navigate('/notices')}>
                全部 <ArrowRight size={13} />
              </button>
            </div>
            <div className="card-body">
              {loading ? (
                <div className="stack">
                  <div className="skeleton" style={{ height: 36 }} />
                  <div className="skeleton" style={{ height: 36 }} />
                </div>
              ) : notices.length === 0 ? (
                <div className="muted">暂无通知</div>
              ) : (
                <div className="stack" style={{ gap: 8 }}>
                  {notices.map((notice, index) => (
                    <button
                      key={index}
                      className="reminder-item reminder-info"
                      onClick={() => navigate('/notices')}
                    >
                      <div>
                        <div className="reminder-title">
                          {!notice.read && <span className="unread-dot" />}
                          {notice.title}
                        </div>
                        <div className="reminder-desc">{notice.time}</div>
                      </div>
                    </button>
                  ))}
                </div>
              )}
            </div>
          </div>
        </div>
      </div>

      {subOpen && (
        <Modal
          title="订阅提醒"
          onClose={() => setSubOpen(false)}
          footer={
            <button className="btn" onClick={() => setSubOpen(false)}>
              关闭
            </button>
          }
        >
          <div className="stack">
            <div className="muted" style={{ fontSize: 12 }}>
              订阅你关注的事项，满足条件时会在「需要关注」和顶栏提醒中出现。
            </div>
            <div className="field">
              <label className="field-label">关注类型</label>
              <select className="select" value={subType} onChange={(event) => setSubType(event.target.value)}>
                <option value="approval_type">审批类型（如：费用报销）</option>
                <option value="task_keyword">任务关键词（如：报销）</option>
                <option value="notice_keyword">通知关键词（如：考勤）</option>
              </select>
            </div>
            <div className="field">
              <label className="field-label">关键词</label>
              <div className="row">
                <input
                  className="input"
                  placeholder="输入关键词，例如：费用报销"
                  value={subKeyword}
                  onChange={(event) => setSubKeyword(event.target.value)}
                  onKeyDown={(event) => {
                    if (event.key === 'Enter') {
                      addSubscription();
                    }
                  }}
                />
                <button className="btn btn-primary" onClick={addSubscription} disabled={subSaving || !subKeyword.trim()}>
                  {subSaving ? '添加中...' : '添加'}
                </button>
              </div>
            </div>
            {subscriptions.length > 0 && (
              <div className="stack" style={{ gap: 6 }}>
                {subscriptions.map((subscription) => (
                  <div className="subscription-row" key={subscription.id}>
                    <div>
                      <div style={{ fontWeight: 600, fontSize: 13 }}>{subscription.keyword}</div>
                      <div className="muted" style={{ fontSize: 11 }}>
                        {subscription.type === 'approval_type'
                          ? '审批类型'
                          : subscription.type === 'task_keyword'
                            ? '任务关键词'
                            : '通知关键词'}
                        {' · '}
                        {subscription.createdAt}
                      </div>
                    </div>
                    <button className="icon-btn" onClick={() => removeSubscription(subscription.id)} aria-label="删除订阅">
                      <Trash2 size={14} />
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>
        </Modal>
      )}
    </div>
  );
}
