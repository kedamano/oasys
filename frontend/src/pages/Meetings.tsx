import { useCallback, useEffect, useState } from 'react';
import { CalendarClock, Check, Clock, DoorOpen, Loader2, MapPin, Plus, Sparkles, Trash2, Users, X } from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Drawer, Modal } from '../components/Modal';
import { Markdown } from '../components/Markdown';
import type { Meeting, MeetingMinutesResult, MeetingRoom } from '../types';

const STATUS_BADGE: Record<string, string> = {
  scheduled: 'badge-green',
  cancelled: 'badge-gray',
};

const STATUS_LABEL: Record<string, string> = {
  scheduled: '已预定',
  cancelled: '已取消',
};

function defaultRange() {
  const now = new Date();
  const pad = (value: number) => String(value).padStart(2, '0');
  const fmt = (date: Date) =>
    `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`;
  const start = new Date(now.getTime() + 3600 * 1000);
  start.setMinutes(0, 0, 0);
  const end = new Date(start.getTime() + 3600 * 1000);
  return { start: fmt(start), end: fmt(end) };
}

export function Meetings() {
  const { toast } = useToast();
  const [tab, setTab] = useState<'upcoming' | 'mine' | 'all' | 'rooms'>('upcoming');
  const [meetings, setMeetings] = useState<Meeting[]>([]);
  const [rooms, setRooms] = useState<MeetingRoom[]>([]);
  const [loading, setLoading] = useState(true);
  const [createOpen, setCreateOpen] = useState(false);
  const [form, setForm] = useState({ title: '', roomId: '', startTime: '', endTime: '', attendees: '', agenda: '' });
  const [creating, setCreating] = useState(false);
  const [minutesTarget, setMinutesTarget] = useState<Meeting | null>(null);
  const [minutesNotes, setMinutesNotes] = useState('');
  const [minutesLoading, setMinutesLoading] = useState(false);
  const [minutesResult, setMinutesResult] = useState<MeetingMinutesResult | null>(null);
  const [roomForm, setRoomForm] = useState({ name: '', location: '', capacity: '', equipment: '' });
  const [roomSaving, setRoomSaving] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const scope = tab === 'rooms' ? 'upcoming' : tab;
      const [meetingResponse, roomResponse] = await Promise.all([api.meetings(scope), api.meetingRooms()]);
      setMeetings(meetingResponse.meetings || []);
      setRooms(roomResponse.rooms || []);
    } catch (error: any) {
      toast(error?.message || '加载会议失败', 'error');
    } finally {
      setLoading(false);
    }
  }, [tab, toast]);

  useEffect(() => {
    load();
  }, [load]);

  const openCreate = () => {
    const range = defaultRange();
    setForm({ title: '', roomId: rooms[0] ? String(rooms[0].id) : '', startTime: range.start, endTime: range.end, attendees: '', agenda: '' });
    setCreateOpen(true);
  };

  const submitCreate = async () => {
    if (creating) return;
    if (!form.title.trim()) {
      toast('请填写会议主题', 'error');
      return;
    }
    setCreating(true);
    try {
      const response = await api.createMeeting({
        title: form.title.trim(),
        roomId: form.roomId ? Number(form.roomId) : null,
        startTime: form.startTime,
        endTime: form.endTime,
        attendees: form.attendees.trim(),
        agenda: form.agenda.trim(),
      });
      if (!response.success) {
        toast(response.message || '预定会议失败', 'error');
        return;
      }
      toast(response.message || '已预定会议', 'success');
      setCreateOpen(false);
      await load();
    } catch (error: any) {
      toast(error?.message || '预定会议失败', 'error');
    } finally {
      setCreating(false);
    }
  };

  const cancelMeeting = async (meeting: Meeting) => {
    if (!window.confirm(`确定取消会议「${meeting.title}」吗？参会人会收到取消通知。`)) {
      return;
    }
    try {
      const response = await api.cancelMeeting(meeting.id);
      if (!response.success) {
        toast(response.message || '取消失败', 'error');
        return;
      }
      toast(response.message || '已取消会议', 'success');
      await load();
    } catch (error: any) {
      toast(error?.message || '取消失败', 'error');
    }
  };

  const deleteMeeting = async (meeting: Meeting) => {
    if (!window.confirm(`确定删除会议「${meeting.title}」吗？`)) {
      return;
    }
    try {
      const response = await api.deleteMeeting(meeting.id);
      if (!response.success) {
        toast(response.message || '删除失败', 'error');
        return;
      }
      toast(response.message || '已删除会议', 'success');
      await load();
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const openMinutes = (meeting: Meeting) => {
    setMinutesTarget(meeting);
    setMinutesNotes('');
    setMinutesResult(null);
  };

  const generateMinutes = async (createTasks: boolean) => {
    if (!minutesTarget || minutesLoading) return;
    if (!minutesNotes.trim()) {
      toast('请先填写会议记录或讨论要点', 'error');
      return;
    }
    setMinutesLoading(true);
    try {
      const response = await api.meetingMinutes(minutesTarget.id, { notes: minutesNotes.trim(), createTasks });
      if (!response.success) {
        toast(response.message || '生成纪要失败', 'error');
        return;
      }
      setMinutesResult(response);
      toast(response.message || '会议纪要已生成', 'success');
      await load();
    } catch (error: any) {
      toast(error?.message || '生成纪要失败', 'error');
    } finally {
      setMinutesLoading(false);
    }
  };

  const addRoom = async () => {
    if (roomSaving) return;
    if (!roomForm.name.trim()) {
      toast('请填写会议室名称', 'error');
      return;
    }
    setRoomSaving(true);
    try {
      const response = await api.createMeetingRoom({
        name: roomForm.name.trim(),
        location: roomForm.location.trim(),
        capacity: roomForm.capacity.trim(),
        equipment: roomForm.equipment.trim(),
      });
      if (!response.success) {
        toast(response.message || '添加会议室失败', 'error');
        return;
      }
      toast(response.message || '已添加会议室', 'success');
      setRoomForm({ name: '', location: '', capacity: '', equipment: '' });
      await load();
    } catch (error: any) {
      toast(error?.message || '添加会议室失败', 'error');
    } finally {
      setRoomSaving(false);
    }
  };

  const renderMeetings = () => {
    if (loading) {
      return (
        <div className="card-body stack">
          <div className="skeleton" style={{ height: 72 }} />
          <div className="skeleton" style={{ height: 72 }} />
        </div>
      );
    }
    if (meetings.length === 0) {
      return (
        <div className="empty">
          <div className="empty-icon">
            <CalendarClock size={20} />
          </div>
          <div className="empty-title">{tab === 'upcoming' ? '近期没有会议安排' : '暂无会议记录'}</div>
          <div className="empty-desc">点击右上角「预定会议」创建会议，系统会自动检测会议室冲突并通知参会人</div>
        </div>
      );
    }
    return (
      <div className="list">
        {meetings.map((meeting) => (
          <div className="list-item" key={meeting.id}>
            <div className="list-main">
              <div className="list-title">
                {meeting.title}
                <span className={`badge ${STATUS_BADGE[meeting.status] || 'badge-gray'}`}>
                  {STATUS_LABEL[meeting.status] || meeting.status}
                </span>
                {meeting.hasMinutes && <span className="badge badge-purple">已有纪要</span>}
              </div>
              <div className="list-meta">
                <span className="row">
                  <Clock size={12} /> {meeting.startTime} ~ {meeting.endTime}
                </span>
                <span className="row">
                  <MapPin size={12} /> {meeting.roomName}
                  {meeting.roomLocation ? `（${meeting.roomLocation}）` : ''}
                </span>
                <span className="row">
                  <Users size={12} /> 组织者：{meeting.organizer || '—'}
                </span>
              </div>
              {meeting.attendees && <div className="list-desc">参会人：{meeting.attendees}</div>}
              {meeting.agenda && <div className="list-desc">议题：{meeting.agenda}</div>}
            </div>
            <div className="list-actions">
              <button className="btn btn-sm btn-primary" onClick={() => openMinutes(meeting)}>
                <Sparkles size={13} /> 纪要
              </button>
              {meeting.status === 'scheduled' && (
                <button className="btn btn-sm btn-ghost" onClick={() => cancelMeeting(meeting)}>
                  <X size={13} /> 取消
                </button>
              )}
              <button className="btn btn-sm btn-ghost" onClick={() => deleteMeeting(meeting)} title="删除会议">
                <Trash2 size={13} />
              </button>
            </div>
          </div>
        ))}
      </div>
    );
  };

  const renderRooms = () => (
    <div className="card-body stack">
      <div className="card" style={{ marginBottom: 0 }}>
        <div className="card-header">
          <div className="card-title">会议室列表</div>
          <span className="badge badge-gray">{rooms.length} 间</span>
        </div>
        <div className="card-body">
          {rooms.length === 0 ? (
            <div className="muted">还没有会议室，请在下方添加</div>
          ) : (
            <div className="stack" style={{ gap: 8 }}>
              {rooms.map((room) => (
                <div className="reminder-item reminder-info" key={room.id} style={{ cursor: 'default' }}>
                  <div>
                    <div className="reminder-title">
                      {room.name}
                      {room.capacity != null && <span className="badge badge-gray">可容纳 {room.capacity} 人</span>}
                    </div>
                    <div className="reminder-desc">
                      {room.location || '未填写位置'}
                      {room.equipment ? ` · ${room.equipment}` : ''}
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
      <div className="card" style={{ marginBottom: 0 }}>
        <div className="card-header">
          <div className="card-title">新增会议室</div>
        </div>
        <div className="card-body stack">
          <div className="row" style={{ gap: 8 }}>
            <div className="field" style={{ flex: 1 }}>
              <label className="field-label">名称</label>
              <input className="input" placeholder="例如：六楼会议室" value={roomForm.name} onChange={(event) => setRoomForm({ ...roomForm, name: event.target.value })} />
            </div>
            <div className="field" style={{ flex: 1 }}>
              <label className="field-label">位置</label>
              <input className="input" placeholder="例如：六楼 601" value={roomForm.location} onChange={(event) => setRoomForm({ ...roomForm, location: event.target.value })} />
            </div>
          </div>
          <div className="row" style={{ gap: 8 }}>
            <div className="field" style={{ flex: 1 }}>
              <label className="field-label">容纳人数</label>
              <input className="input" placeholder="例如：10" value={roomForm.capacity} onChange={(event) => setRoomForm({ ...roomForm, capacity: event.target.value })} />
            </div>
            <div className="field" style={{ flex: 1 }}>
              <label className="field-label">设备</label>
              <input className="input" placeholder="例如：投影仪、白板" value={roomForm.equipment} onChange={(event) => setRoomForm({ ...roomForm, equipment: event.target.value })} />
            </div>
          </div>
          <div className="row">
            <button className="btn btn-primary" onClick={addRoom} disabled={roomSaving}>
              {roomSaving ? <Loader2 size={14} className="spin" /> : <Plus size={14} />}
              {roomSaving ? '保存中...' : '添加会议室'}
            </button>
          </div>
        </div>
      </div>
    </div>
  );

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">会议</h1>
          <div className="page-desc">会议室预定、冲突检测与 AI 会议纪要</div>
        </div>
        <div className="row">
          <button className="btn btn-primary" onClick={openCreate}>
            <Plus size={14} /> 预定会议
          </button>
          <button className="btn" onClick={load} disabled={loading}>
            <Clock size={14} /> 刷新
          </button>
        </div>
      </div>

      <div className="tabs">
        <button className={`tab ${tab === 'upcoming' ? 'active' : ''}`} onClick={() => setTab('upcoming')}>
          即将开始
        </button>
        <button className={`tab ${tab === 'mine' ? 'active' : ''}`} onClick={() => setTab('mine')}>
          我的会议
        </button>
        <button className={`tab ${tab === 'all' ? 'active' : ''}`} onClick={() => setTab('all')}>
          全部会议
        </button>
        <button className={`tab ${tab === 'rooms' ? 'active' : ''}`} onClick={() => setTab('rooms')}>
          <DoorOpen size={13} /> 会议室
        </button>
      </div>

      <div className="card">{tab === 'rooms' ? renderRooms() : renderMeetings()}</div>

      {createOpen && (
        <Modal
          title="预定会议"
          onClose={() => setCreateOpen(false)}
          footer={
            <>
              <button className="btn" onClick={() => setCreateOpen(false)} disabled={creating}>
                取消
              </button>
              <button className="btn btn-primary" onClick={submitCreate} disabled={creating}>
                {creating ? '提交中...' : '确认预定'}
              </button>
            </>
          }
        >
          <div className="stack">
            <div className="field">
              <label className="field-label">会议主题</label>
              <input className="input" placeholder="例如：季度总结会" value={form.title} onChange={(event) => setForm({ ...form, title: event.target.value })} />
            </div>
            <div className="field">
              <label className="field-label">会议室</label>
              <select className="select" value={form.roomId} onChange={(event) => setForm({ ...form, roomId: event.target.value })}>
                <option value="">不指定会议室</option>
                {rooms.map((room) => (
                  <option key={room.id} value={room.id}>
                    {room.name}
                    {room.location ? `（${room.location}）` : ''}
                    {room.capacity != null ? ` · ${room.capacity} 人` : ''}
                  </option>
                ))}
              </select>
            </div>
            <div className="row" style={{ gap: 8 }}>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">开始时间</label>
                <input className="input" placeholder="yyyy-MM-dd HH:mm" value={form.startTime} onChange={(event) => setForm({ ...form, startTime: event.target.value })} />
              </div>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">结束时间</label>
                <input className="input" placeholder="yyyy-MM-dd HH:mm" value={form.endTime} onChange={(event) => setForm({ ...form, endTime: event.target.value })} />
              </div>
            </div>
            <div className="field">
              <label className="field-label">参会人（账号或姓名，多个用分号分隔）</label>
              <input className="input" placeholder="例如：soli;小李父斯基" value={form.attendees} onChange={(event) => setForm({ ...form, attendees: event.target.value })} />
            </div>
            <div className="field">
              <label className="field-label">会议议题（可选）</label>
              <textarea className="textarea" rows={3} value={form.agenda} onChange={(event) => setForm({ ...form, agenda: event.target.value })} />
            </div>
            <div className="muted" style={{ fontSize: 12 }}>
              系统会自动检测会议室时间冲突，预定成功后给参会人发送站内通知。
            </div>
          </div>
        </Modal>
      )}

      {minutesTarget && (
        <Drawer title="会议纪要与待办" onClose={() => setMinutesTarget(null)}>
          <div className="stack">
            <div className="card" style={{ marginBottom: 0 }}>
              <div className="card-body">
                <div className="list-title">{minutesTarget.title}</div>
                <div className="list-meta">
                  <span>{minutesTarget.startTime} ~ {minutesTarget.endTime}</span>
                  <span>{minutesTarget.roomName}</span>
                  <span>组织者：{minutesTarget.organizer || '—'}</span>
                </div>
                {minutesTarget.attendees && <div className="list-desc">参会人：{minutesTarget.attendees}</div>}
              </div>
            </div>

            {minutesTarget.minutes && (
              <div className="card" style={{ marginBottom: 0 }}>
                <div className="card-header">
                  <div className="card-title">已保存的会议纪要</div>
                </div>
                <div className="card-body">
                  <Markdown content={minutesTarget.minutes} />
                </div>
              </div>
            )}

            <div className="card" style={{ marginBottom: 0 }}>
              <div className="card-header">
                <div className="card-title">AI 生成纪要</div>
              </div>
              <div className="card-body stack">
                <div className="field">
                  <label className="field-label">会议记录 / 讨论要点</label>
                  <textarea
                    className="textarea"
                    rows={5}
                    placeholder="例如：讨论了 Q4 目标，决定 12 月底前完成客户回访；市场部负责方案，技术部配合评估。"
                    value={minutesNotes}
                    onChange={(event) => setMinutesNotes(event.target.value)}
                  />
                </div>
                <div className="row">
                  <button className="btn btn-primary" onClick={() => generateMinutes(false)} disabled={minutesLoading}>
                    {minutesLoading ? <Loader2 size={14} className="spin" /> : <Sparkles size={14} />}
                    {minutesLoading ? '生成中...' : 'AI 生成纪要'}
                  </button>
                  <button className="btn" onClick={() => generateMinutes(true)} disabled={minutesLoading}>
                    <Check size={14} /> 生成纪要并创建待办
                  </button>
                </div>
                {minutesResult?.success && (
                  <>
                    <div className="row">
                      <span className={`badge ${minutesResult.generatedBy === 'ai' ? 'badge-purple' : 'badge-gray'}`}>
                        {minutesResult.generatedBy === 'ai' ? 'AI 生成' : '模板生成'}
                      </span>
                      {minutesResult.task && (
                        <span className={`badge ${minutesResult.task.success ? 'badge-green' : 'badge-red'}`}>
                          {minutesResult.task.success ? '已创建待办任务' : minutesResult.task.error || '创建待办失败'}
                        </span>
                      )}
                    </div>
                    {minutesResult.task?.summary && <div className="muted" style={{ fontSize: 12 }}>{minutesResult.task.summary}</div>}
                    <div className="card" style={{ marginBottom: 0 }}>
                      <div className="card-body">
                        <Markdown content={minutesResult.minutes || ''} />
                      </div>
                    </div>
                  </>
                )}
              </div>
            </div>
          </div>
        </Drawer>
      )}
    </div>
  );
}
