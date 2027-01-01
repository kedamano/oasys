import { useCallback, useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import {
  CalendarDays,
  ChevronLeft,
  ChevronRight,
  Clock,
  Download,
  List,
  Pencil,
  Plus,
  Sparkles,
  Trash2,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import { Field } from '../components/Field';
import { addHours, hasErrors, isAfter, type FieldErrors } from '../utils/validate';
import type { Schedule as ScheduleItem, ScheduleMonthItem, ScheduleMonthResponse } from '../types';

const WEEKDAYS = ['一', '二', '三', '四', '五', '六', '日'];

const PRIORITY_BADGE: Record<string, string> = {
  一般: 'badge-blue',
  重要: 'badge-yellow',
  紧急: 'badge-red',
};

const PRIORITY_CLASS: Record<string, string> = {
  一般: 'normal',
  重要: 'important',
  紧急: 'urgent',
};

function pad(n: number) {
  return String(n).padStart(2, '0');
}

function toDateStr(date: Date) {
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

function currentMonth() {
  const date = new Date();
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}`;
}

function defaultStart(dateStr?: string) {
  const date = dateStr ? new Date(`${dateStr}T09:00:00`) : new Date();
  if (dateStr) {
    date.setHours(9, 0, 0, 0);
  } else {
    date.setHours(date.getHours() + 1, 0, 0, 0);
  }
  return `${toDateStr(date)}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function defaultEnd(dateStr?: string) {
  const date = dateStr ? new Date(`${dateStr}T10:00:00`) : new Date();
  if (dateStr) {
    date.setHours(10, 0, 0, 0);
  } else {
    date.setHours(date.getHours() + 2, 0, 0, 0);
  }
  return `${toDateStr(date)}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function shiftMonth(month: string, delta: number) {
  const [year, mon] = month.split('-').map((value) => Number(value));
  const date = new Date(year, mon - 1 + delta, 1);
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}`;
}

function weekdayLabel(dateStr: string) {
  const date = new Date(`${dateStr}T00:00:00`);
  if (Number.isNaN(date.getTime())) {
    return '';
  }
  return `周${WEEKDAYS[(date.getDay() + 6) % 7]}`;
}

interface DayCell {
  date: string;
  inMonth: boolean;
  isToday: boolean;
}

function buildMonthCells(monthData: ScheduleMonthResponse | null): DayCell[] {
  if (!monthData || !monthData.firstDay || !monthData.lastDay) {
    return [];
  }
  const first = new Date(`${monthData.firstDay}T00:00:00`);
  const last = new Date(`${monthData.lastDay}T00:00:00`);
  const offset = (first.getDay() + 6) % 7;
  const cursor = new Date(first);
  cursor.setDate(first.getDate() - offset);
  const cells: DayCell[] = [];
  for (let i = 0; i < 42; i++) {
    const day = new Date(cursor);
    day.setDate(cursor.getDate() + i);
    const date = toDateStr(day);
    cells.push({ date, inMonth: day >= first && day <= last, isToday: date === monthData.today });
  }
  while (cells.length > 35 && cells.slice(35).every((cell) => !cell.inMonth)) {
    cells.length = 35;
  }
  return cells;
}

function eventsOnDate(schedules: ScheduleMonthItem[], date: string) {
  return schedules.filter((item) => {
    const start = (item.startTime || '').slice(0, 10);
    const end = (item.endTime || '').slice(0, 10) || start;
    return !!start && date >= start && date <= end;
  });
}

export function Schedule() {
  const { toast } = useToast();
  const [searchParams, setSearchParams] = useSearchParams();
  const [schedules, setSchedules] = useState<ScheduleItem[]>([]);
  const [range, setRange] = useState('');
  const [loading, setLoading] = useState(true);
  const [view, setView] = useState<'calendar' | 'list'>(() =>
    localStorage.getItem('oasys_schedule_view') === 'list' ? 'list' : 'calendar',
  );
  const [month, setMonth] = useState(currentMonth);
  const [monthData, setMonthData] = useState<ScheduleMonthResponse | null>(null);
  const [monthLoading, setMonthLoading] = useState(true);
  const [selectedDate, setSelectedDate] = useState(() => toDateStr(new Date()));
  const [editingId, setEditingId] = useState<number | null>(null);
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

  const openModal = (dateStr?: string) => {
    setEditingId(null);
    setForm({
      title: '',
      start_time: defaultStart(dateStr),
      end_time: defaultEnd(dateStr),
      description: '',
      priority: '一般',
      remind: false,
    });
    setErrors({});
    setModalOpen(true);
  };

  const openEdit = (item: ScheduleMonthItem) => {
    if (!item.editable) {
      return;
    }
    setEditingId(item.id);
    setForm({
      title: item.title || '',
      start_time: item.startTime ? item.startTime.replace(' ', 'T').slice(0, 16) : defaultStart(),
      end_time: item.endTime ? item.endTime.replace(' ', 'T').slice(0, 16) : defaultEnd(),
      description: item.description || '',
      priority: item.priority || '一般',
      remind: !!item.remind,
    });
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

  const loadMonth = useCallback(
    async (targetMonth: string, silent = false) => {
      if (!silent) {
        setMonthLoading(true);
      }
      try {
        const response = await api.scheduleMonth(targetMonth);
        if (!response.success) {
          toast(response.message || '加载月历失败', 'error');
          return;
        }
        setMonthData(response);
        setMonth(response.month);
        setSelectedDate((prev) =>
          prev >= response.firstDay && prev <= response.lastDay
            ? prev
            : response.today >= response.firstDay && response.today <= response.lastDay
              ? response.today
              : response.firstDay,
        );
      } catch (error: any) {
        toast(error?.message || '加载月历失败', 'error');
      } finally {
        if (!silent) {
          setMonthLoading(false);
        }
      }
    },
    [toast],
  );

  useEffect(() => {
    load();
    loadMonth(month);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    localStorage.setItem('oasys_schedule_view', view);
  }, [view]);

  useEffect(() => {
    if (searchParams.get('new') === '1') {
      openModal();
      setSearchParams({}, { replace: true });
    }
  }, [searchParams, setSearchParams]);

  const refresh = async () => {
    await Promise.all([load(), loadMonth(month, true)]);
  };

  const changeMonth = (delta: number) => {
    const next = shiftMonth(month, delta);
    setMonth(next);
    loadMonth(next);
  };

  const goToday = () => {
    const todayMonth = currentMonth();
    setMonth(todayMonth);
    setSelectedDate(toDateStr(new Date()));
    loadMonth(todayMonth);
  };

  const selectCell = (cell: DayCell) => {
    setSelectedDate(cell.date);
    if (!cell.inMonth) {
      const nextMonth = cell.date.slice(0, 7);
      setMonth(nextMonth);
      loadMonth(nextMonth, true);
    }
  };

  const removeSchedule = async (item: ScheduleMonthItem) => {
    if (!window.confirm(`确定删除日程「${item.title}」吗？删除后共享成员也将不再看到该日程。`)) {
      return;
    }
    try {
      const response = await api.deleteSchedule(item.id);
      if (!response.success) {
        toast(response.message || '删除日程失败', 'error');
        return;
      }
      toast(response.message || '日程已删除', 'success');
      await refresh();
    } catch (error: any) {
      toast(error?.message || '删除日程失败', 'error');
    }
  };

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

  const cells = useMemo(() => buildMonthCells(monthData), [monthData]);
  const dayEvents = useMemo(
    () => eventsOnDate(monthData?.schedules || [], selectedDate),
    [monthData, selectedDate],
  );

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
      if (editingId) {
        const response = await api.updateSchedule(editingId, {
          title: form.title.trim(),
          startTime: form.start_time.replace('T', ' '),
          endTime: form.end_time.replace('T', ' '),
          description: form.description.trim(),
          priority: form.priority,
          remind: form.remind,
        });
        if (!response.success) {
          toast(response.message || '保存失败', 'error');
          return;
        }
        toast(response.message || '日程已更新', 'success');
        setModalOpen(false);
        setEditingId(null);
        setSelectedDate(form.start_time.slice(0, 10));
        const targetMonth = form.start_time.slice(0, 7);
        if (targetMonth !== month) {
          setMonth(targetMonth);
          await Promise.all([load(), loadMonth(targetMonth, true)]);
        } else {
          await refresh();
        }
        return;
      }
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
      const targetMonth = form.start_time.slice(0, 7);
      setSelectedDate(form.start_time.slice(0, 10));
      if (targetMonth !== month) {
        setMonth(targetMonth);
        await Promise.all([load(), loadMonth(targetMonth, true)]);
      } else {
        await refresh();
      }
    } catch (error: any) {
      toast(error?.message || '保存失败', 'error');
    } finally {
      setSubmitting(false);
    }
  };

  const closeModal = () => {
    setModalOpen(false);
    setEditingId(null);
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">日程</h1>
          <div className="page-desc">
            {view === 'calendar'
              ? `月历：${monthData?.monthLabel || '...'}，共 ${monthData?.schedules.length ?? 0} 项日程（含共享日程）`
              : range
                ? `当前范围：${range}`
                : '未来 7 天的日程安排'}
          </div>
        </div>
        <div className="row">
          <button className="btn" onClick={openIcs}>
            <CalendarDays size={14} /> 订阅日历
          </button>
          <button className="btn btn-primary" onClick={() => openModal()}>
            <Plus size={14} /> 新建日程
          </button>
        </div>
      </div>

      <div className="toolbar">
        <div className="row" style={{ flex: 1 }}>
          <span className="muted">
            {view === 'calendar' ? '点击日期查看当日日程，点击铅笔图标可编辑或删除日程' : '列表视图展示未来 7 天日程，切换到日历视图可编辑或删除'}
          </span>
        </div>
        <div className="row" style={{ gap: 4 }}>
          <button className={`btn btn-sm${view === 'list' ? ' btn-primary' : ''}`} onClick={() => setView('list')}>
            <List size={14} /> 列表
          </button>
          <button className={`btn btn-sm${view === 'calendar' ? ' btn-primary' : ''}`} onClick={() => setView('calendar')}>
            <CalendarDays size={14} /> 日历
          </button>
        </div>
      </div>

      {view === 'calendar' ? (
        monthLoading && !monthData ? (
          <div className="card">
            <div className="card-body stack">
              <div className="skeleton" style={{ height: 32 }} />
              <div className="skeleton" style={{ height: 360 }} />
            </div>
          </div>
        ) : (
          <>
            <div className="card">
              <div className="card-body">
                <div className="calendar-toolbar">
                  <div className="calendar-nav">
                    <button className="icon-btn" onClick={() => changeMonth(-1)} aria-label="上个月">
                      <ChevronLeft size={16} />
                    </button>
                    <div className="calendar-title">{monthData?.monthLabel || month}</div>
                    <button className="icon-btn" onClick={() => changeMonth(1)} aria-label="下个月">
                      <ChevronRight size={16} />
                    </button>
                    <button className="btn btn-sm" onClick={goToday}>
                      今天
                    </button>
                  </div>
                  <div className="row" style={{ gap: 10 }}>
                    <span className="calendar-legend">
                      <span className="calendar-dot normal" /> 一般
                    </span>
                    <span className="calendar-legend">
                      <span className="calendar-dot important" /> 重要
                    </span>
                    <span className="calendar-legend">
                      <span className="calendar-dot urgent" /> 紧急
                    </span>
                  </div>
                </div>

                <div className="calendar-grid">
                  {WEEKDAYS.map((day) => (
                    <div key={day} className="calendar-weekday">
                      周{day}
                    </div>
                  ))}
                  {cells.map((cell) => {
                    const events = eventsOnDate(monthData?.schedules || [], cell.date);
                    const visible = events.slice(0, 3);
                    return (
                      <div
                        key={cell.date}
                        className={`calendar-cell${cell.inMonth ? '' : ' other'}${cell.date === selectedDate ? ' selected' : ''}`}
                        onClick={() => selectCell(cell)}
                      >
                        <div className="calendar-cell-head">
                          <span className={`calendar-day${cell.isToday ? ' today' : ''}`}>
                            {Number(cell.date.slice(8, 10))}
                          </span>
                          {events.length > 0 && <span className="calendar-more">{events.length}</span>}
                        </div>
                        <div className="calendar-events">
                          {visible.map((item) => (
                            <div
                              key={item.id}
                              className={`calendar-chip priority-${PRIORITY_CLASS[item.priority] || 'normal'}${item.shared ? ' shared' : ''}`}
                              title={`${item.startTime} ~ ${item.endTime} ${item.title}`}
                              onClick={(event) => {
                                event.stopPropagation();
                                setSelectedDate(cell.date);
                              }}
                            >
                              {item.title}
                            </div>
                          ))}
                          {events.length > visible.length && (
                            <div className="calendar-more">+{events.length - visible.length} 更多</div>
                          )}
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>
            </div>

            <div className="card mt-16">
              <div className="card-header">
                <div className="card-title">
                  <CalendarDays size={15} /> {selectedDate} {weekdayLabel(selectedDate)} · {dayEvents.length} 项日程
                </div>
                <button className="btn btn-sm btn-primary" onClick={() => openModal(selectedDate)}>
                  <Plus size={13} /> 在此日新建
                </button>
              </div>
              <div className="card-body stack">
                {dayEvents.length === 0 ? (
                  <div className="muted">这一天还没有日程安排，点击「在此日新建」添加</div>
                ) : (
                  dayEvents.map((item) => (
                    <div className="schedule-day-item" key={item.id}>
                      <div className="schedule-day-time">
                        {item.startTime?.slice(11, 16) || '全天'}
                        {item.endTime && item.endTime.slice(0, 10) === item.startTime.slice(0, 10)
                          ? ` - ${item.endTime.slice(11, 16)}`
                          : ' 起'}
                      </div>
                      <div className="schedule-day-main">
                        <div className="row" style={{ gap: 6, flexWrap: 'wrap' }}>
                          <span className="report-item-title">{item.title}</span>
                          <span className={`badge ${PRIORITY_BADGE[item.priority] || 'badge-gray'}`}>
                            {item.priority || '一般'}
                          </span>
                          {item.shared && <span className="badge badge-purple">共享 · {item.owner}</span>}
                          {item.remind && <span className="badge badge-yellow">提醒</span>}
                        </div>
                        <div className="muted" style={{ fontSize: 12, marginTop: 2 }}>
                          {item.startTime} ~ {item.endTime || '未设置'}
                          {item.description ? ` · ${item.description}` : ''}
                        </div>
                      </div>
                      {item.editable && (
                        <div className="row" style={{ gap: 4 }}>
                          <button className="icon-btn" title="编辑日程" aria-label="编辑日程" onClick={() => openEdit(item)}>
                            <Pencil size={13} />
                          </button>
                          <button
                            className="icon-btn"
                            title="删除日程"
                            aria-label="删除日程"
                            onClick={() => removeSchedule(item)}
                          >
                            <Trash2 size={13} />
                          </button>
                        </div>
                      )}
                    </div>
                  ))
                )}
              </div>
            </div>
          </>
        )
      ) : loading ? (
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
          title={editingId ? '编辑日程' : '新建日程'}
          onClose={closeModal}
          footer={
            <>
              <button className="btn" onClick={closeModal} disabled={submitting}>
                取消
              </button>
              <button className="btn btn-primary" onClick={submit} disabled={submitting}>
                {submitting ? '保存中...' : editingId ? '保存修改' : '创建日程'}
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
