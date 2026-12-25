import { useCallback, useEffect, useMemo, useState } from 'react';
import { Clock } from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import type { AttendanceData } from '../types';

const STATUS_BADGE: Record<string, string> = {
  正常: 'badge-green',
  迟到: 'badge-yellow',
  早退: 'badge-yellow',
  旷工: 'badge-red',
  请假: 'badge-blue',
  出差: 'badge-purple',
};

function currentMonth() {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`;
}

function monthRange(month: string): [string, string] {
  const [year, mon] = month.split('-').map(Number);
  const lastDay = new Date(year, mon, 0).getDate();
  return [`${month}-01`, `${month}-${String(lastDay).padStart(2, '0')}`];
}

export function Attendance() {
  const { toast } = useToast();
  const [month, setMonth] = useState(currentMonth());
  const [data, setData] = useState<AttendanceData | null>(null);
  const [loading, setLoading] = useState(true);

  const load = useCallback(async (selectedMonth: string) => {
    setLoading(true);
    try {
      const [start, end] = monthRange(selectedMonth);
      const response = await api.attendance(start, end);
      setData(response.data || null);
    } catch (error: any) {
      toast(error?.message || '加载考勤失败', 'error');
    } finally {
      setLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    load(month);
  }, [load, month]);

  const summaryEntries = useMemo(() => {
    const summary = data?.summary || {};
    const order = ['正常', '迟到', '早退', '旷工', '请假', '出差'];
    const keys = Array.from(new Set([...order, ...Object.keys(summary)]));
    return keys.map((key) => ({ key, value: summary[key] || 0 }));
  }, [data]);

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">考勤</h1>
          <div className="page-desc">{data?.range ? `统计范围：${data.range}` : '查看考勤记录与统计'}</div>
        </div>
        <input className="input" type="month" style={{ width: 160 }} value={month} onChange={(event) => setMonth(event.target.value)} />
      </div>

      <div className="stat-grid" style={{ gridTemplateColumns: 'repeat(6, 1fr)' }}>
        {summaryEntries.map((entry) => (
          <div className="card stat-card" key={entry.key} style={{ cursor: 'default' }}>
            <div className="stat-label">{entry.key}</div>
            <div className="stat-value" style={{ fontSize: 24 }}>
              {entry.value}
            </div>
          </div>
        ))}
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <Clock size={15} /> 考勤明细
          </div>
          <span className="badge badge-gray">{data?.records?.length || 0} 条</span>
        </div>
        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 44 }} />
            <div className="skeleton" style={{ height: 44 }} />
          </div>
        ) : !data?.records?.length ? (
          <div className="empty">
            <div className="empty-icon">
              <Clock size={20} />
            </div>
            <div className="empty-title">本月暂无考勤记录</div>
            <div className="empty-desc">切换月份查看其他时间的考勤</div>
          </div>
        ) : (
          <div className="list">
            {data.records.map((record, index) => (
              <div className="list-item" key={index}>
                <div className="list-main">
                  <div className="list-title">
                    {record.date}
                    <span className={`badge ${STATUS_BADGE[record.status] || 'badge-gray'}`}>{record.status}</span>
                    <span className="badge badge-gray">{record.type}</span>
                  </div>
                  <div className="list-meta">
                    <span>打卡时间：{record.time || '—'}</span>
                    {record.remark && <span>备注：{record.remark}</span>}
                  </div>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
