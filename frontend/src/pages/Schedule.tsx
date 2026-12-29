import { useCallback, useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { CalendarDays, Clock, Download, Plus, Sparkles } from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import { Field } from '../components/Field';
import { addHours, hasErrors, isAfter, type FieldErrors } from '../utils/validate';
import type { Schedule as ScheduleItem } from '../types';

function defaultStart() {
  const date = new Date();
  date.setHours(date.getHours() + 1, 0, 0, 0);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function defaultEnd() {
  const date = new Date();
  date.setHours(date.getHours() + 2, 0, 0, 0);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

export function Schedule() {
  const { toast } = useToast();
  const [searchParams, setSearchParams] = useSearchParams();
  const [schedules, setSchedules] = useState<ScheduleItem[]>([]);
  const [range, setRange] = useState('');
  const [loading, setLoading] = useState(true);
  const [modalOpen, setModalOpen] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [form, setForm] = useState({
    title: '',
    start_time: defaultStart(),
    end_time: defaultEnd(),
    description: '',
    priority: '一般',
    remind: false,
  });
  const [errors, setErrors] = useState<FieldErrors>({});
  const [icsOpen, setIcsOpen] = useState(false);
  const [icsLoading, setIcsLoading] = useState(false);
  const [icsUrl, setIcsUrl] = useState('');
  const [icsExpires, setIcsExpires] = useState('');

  const openIcs = () => {
    setIcsUrl('');
    setIcsExpires('');
    setIcsOpen(true);
  };

  const generateIcs = async () => {
    if (icsLoading) return;
    setIcsLoading(true);
    try {
      const response = await api.calendarSubscription();
      if (!response.success) {
        toast(response.message || '生成订阅地址失败', 'error');
        return;
      }
      setIcsUrl(response.url);
      setIcsExpires(response.expiresAt || '');
      toast(response.message || '订阅地址已生成', 'success');
    } catch (error: any) {
      toast(error?.message || '生成订阅地址失败', 'error');
    } finally {
      setIcsLoading(false);
    }
  };

  const copyIcs = async () => {
    if (!icsUrl) return;
    try {
      await navigator.clipboard.writeText(`${window.location.origin}${icsUrl}`);
      toast('订阅地址已复制', 'success');
    } catch {
      toast('复制失败，请手动选择输入框内容复制', 'error');
    }
  };

  const openModal = () => {
    setForm({ title: '', start_time: defaultStart(), end_time: defaultEnd(), description: '', priority: '一般', remind: false });
    setErrors({});
    setModalOpen(true);
  };

  const updateForm = (patch: Partial<typeof form>) => {
    setForm((prev) => {
      const next = { ...prev, ...patch };
      if (patch.start_time && (!next.end_time || !isAfter(next.end_time, next.start_time))) {
        next.end_time = addHours(next.start_time, 1);
      }
      return next;
    });
    const keys = Object.keys(patch) as (keyof typeof form)[];
    if (keys.some((key) => errors[key])) {
      setErrors((prev) => {
        const next = { ...prev };
        keys.forEach((key) => delete next[key]);
        return next;
      });
    }
  };

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const response = await api.schedule();
      setSchedules(response.data?.schedules || []);
      setRange(response.data?.range || '');
    } catch (error: any) {
      toast(error?.message || '加载日程失败', 'error');
    } finally {
      setLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    load();
  }, [load]);

  useEffect(() => {
    if (searchParams.get('new') === '1') {
      openModal();
      setSearchParams({}, { replace: true });
    }
  }, [searchParams, setSearchParams]);

  const grouped = useMemo(() => {
    const map = new Map<string, ScheduleItem[]>();
    for (const schedule of schedules) {
      const date = schedule.startTime?.slice(0, 10) || '未定日期';
      if (!map.has(date)) {
        map.set(date, []);
      }
      map.get(date)!.push(schedule);
    }
    return Array.from(map.entries());
  }, [schedules]);

  const submit = async () => {
    if (submitting) return;
    const nextErrors: FieldErrors = {};
    if (!form.title.trim()) {
      nextErrors.title = '请填写日程标题';
    } else if (form.title.trim().length > 100) {
      nextErrors.title = '日程标题不能超过 100 个字';
    }
    if (!form.start_time) {
      nextErrors.start_time = '请选择开始时间';
    }
    if (!form.end_time) {
      nextErrors.end_time = '请选择结束时间';
    } else if (form.start_time && !isAfter(form.end_time, form.start_time)) {
      nextErrors.end_time = '结束时间必须晚于开始时间';
    }
    setErrors(nextErrors);
    if (hasErrors(nextErrors)) {
      return;
    }
    setSubmitting(true);
    try {
      const response = await api.createSchedule({
        title: form.title.trim(),
        start_time: form.start_time.replace('T', ' '),
        end_time: form.end_time.replace('T', ' '),
        description: form.description.trim(),
        priority: form.priority,
        remind: form.remind,
      });
      if (!response.success) {
        toast(response.error || '创建失败', 'error');
        return;
      }
      toast(response.summary || '日程已创建', 'success');
      setModalOpen(false);
      setForm({ title: '', start_time: defaultStart(), end_time: defaultEnd(), description: '', priority: '一般', remind: false });
      await load();
    } catch (error: any) {
      toast(error?.message || '创建失败', 'error');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">日程</h1>
          <div className="page-desc">{range ? `当前范围：${range}` : '未来 7 天的日程安排'}</div>
        </div>
        <div className="row">
          <button className="btn" onClick={openIcs}>
            <CalendarDays size={14} /> 订阅日历
          </button>
          <button className="btn btn-primary" onClick={openModal}>
            <Plus size={14} /> 新建日程
          </button>
        </div>
      </div>

      {loading ? (
        <div className="card">
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 56 }} />
            <div className="skeleton" style={{ height: 56 }} />
          </div>
        </div>
      ) : grouped.length === 0 ? (
        <div className="card">
          <div className="empty">
            <div className="empty-icon">
              <CalendarDays size={20} />
            </div>
            <div className="empty-title">近期没有日程</div>
            <div className="empty-desc">点击右上角新建日程，或让 AI 助理帮你安排</div>
          </div>
        </div>
      ) : (
        <div className="stack">
          {grouped.map(([date, items]) => (
            <div className="card" key={date}>
              <div className="card-header">
                <div className="card-title">
                  <CalendarDays size={15} /> {date}
                </div>
                <span className="badge badge-gray">{items.length} 项</span>
              </div>
              <div className="card-body">
                <div className="timeline">
                  {items.map((schedule) => (
                    <div className="timeline-item" key={schedule.scheduleId}>
                      <div className="timeline-time">{schedule.startTime?.slice(11, 16) || '全天'}</div>
                      <div className="timeline-dot" />
                      <div style={{ flex: 1 }}>
                        <div className="timeline-title">
                          {schedule.title}
                          <span className="badge badge-gray" style={{ marginLeft: 8 }}>
                            {schedule.status}
                          </span>
                          {schedule.remind && (
                            <span className="badge badge-yellow" style={{ marginLeft: 6 }}>
                              提醒
                            </span>
                          )}
                        </div>
                        <div className="timeline-desc">
                          <Clock size={12} style={{ verticalAlign: -1, marginRight: 4 }} />
                          {schedule.startTime} ~ {schedule.endTime}
                          {schedule.description ? ` · ${schedule.description}` : ''}
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          ))}
        </div>
      )}

      <div className="card mt-16">
        <div className="card-body row-between">
          <div className="row">
            <Sparkles size={15} className="muted" />
            <span className="secondary">想用一句话安排日程？</span>
          </div>
          <a className="btn btn-sm" href={`/workspace/assistant?q=${encodeURIComponent('帮我创建一个明天下午 3 点的项目同步会日程')}`}>
            让 AI 帮我创建
          </a>
        </div>
      </div>

      {modalOpen && (
        <Modal
          title="新建日程"
          onClose={() => setModalOpen(false)}
          footer={
            <>
              <button className="btn" onClick={() => setModalOpen(false)} disabled={submitting}>
                取消
              </button>
              <button className="btn btn-primary" onClick={submit} disabled={submitting}>
                {submitting ? '创建中...' : '创建日程'}
              </button>
            </>
          }
        >
          <Field label="日程标题" required error={errors.title}>
            <input
              className={`input${errors.title ? ' is-invalid' : ''}`}
              placeholder="例如：项目周会"
              value={form.title}
              autoFocus
              maxLength={100}
              aria-invalid={!!errors.title}
              onChange={(event) => updateForm({ title: event.target.value })}
              onKeyDown={(event) => {
                if (event.key === 'Enter') {
                  event.preventDefault();
                  submit();
                }
              }}
            />
          </Field>
          <div className="field-row">
            <Field label="开始时间" required error={errors.start_time}>
              <input
                className={`input${errors.start_time ? ' is-invalid' : ''}`}
                type="datetime-local"
                value={form.start_time}
                aria-invalid={!!errors.start_time}
                onChange={(event) => updateForm({ start_time: event.target.value })}
              />
            </Field>
            <Field label="结束时间" required error={errors.end_time} hint="修改开始时间后会自动顺延结束时间">
              <input
                className={`input${errors.end_time ? ' is-invalid' : ''}`}
                type="datetime-local"
                value={form.end_time}
                min={form.start_time || undefined}
                aria-invalid={!!errors.end_time}
                onChange={(event) => updateForm({ end_time: event.target.value })}
              />
            </Field>
          </div>
          <Field label="描述">
            <textarea
              className="textarea"
              placeholder="会议议程、地点或注意事项"
              value={form.description}
              onChange={(event) => updateForm({ description: event.target.value })}
            />
          </Field>
          <div className="field-row">
            <Field label="优先级">
              <select className="select" value={form.priority} onChange={(event) => updateForm({ priority: event.target.value })}>
                <option value="一般">一般</option>
                <option value="重要">重要</option>
                <option value="紧急">紧急</option>
              </select>
            </Field>
            <Field label="提醒">
              <label className="row" style={{ height: 34 }}>
                <input
                  type="checkbox"
                  checked={form.remind}
                  onChange={(event) => updateForm({ remind: event.target.checked })}
                />
                <span className="secondary">开启日程提醒</span>
              </label>
            </Field>
          </div>
        </Modal>
      )}

      {icsOpen && (
        <Modal
          title="订阅日历（ICS）"
          onClose={() => setIcsOpen(false)}
          footer={
            <button className="btn" onClick={() => setIcsOpen(false)}>
              关闭
            </button>
          }
        >
          <div className="stack">
            <div className="secondary">
              把个人日程、共享日程与会议同步到 Outlook、Apple 日历、Google 日历等客户端。
            </div>
            <div className="row">
              <a className="btn" href="/api/workspace/calendar.ics?download=1" download>
                <Download size={14} /> 下载 .ics 文件
              </a>
              <span className="secondary">下载后可直接导入日历客户端</span>
            </div>
            <div className="card">
              <div className="card-body stack">
                <div className="card-title">订阅地址（自动刷新）</div>
                <div className="secondary">
                  生成只读令牌作为订阅地址，日历客户端会定时拉取最新日程；重新生成后旧地址立即失效。
                </div>
                {icsUrl ? (
                  <>
                    <input
                      className="input"
                      readOnly
                      value={`${window.location.origin}${icsUrl}`}
                      onFocus={(event) => event.target.select()}
                    />
                    <div className="row">
                      <button className="btn btn-primary btn-sm" onClick={copyIcs}>
                        复制订阅地址
                      </button>
                      {icsExpires && <span className="secondary">有效期至 {icsExpires}</span>}
                    </div>
                  </>
                ) : (
                  <div className="row">
                    <button className="btn btn-primary" onClick={generateIcs} disabled={icsLoading}>
                      {icsLoading ? '生成中...' : '生成订阅地址'}
                    </button>
                    <span className="secondary">使用个人访问令牌（只读，365 天有效）</span>
                  </div>
                )}
              </div>
            </div>
          </div>
        </Modal>
      )}
    </div>
  );
}
