import { useCallback, useEffect, useState } from 'react';
import { Bell, Search } from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import type { Notice } from '../types';

export function Notices() {
  const { toast } = useToast();
  const [notices, setNotices] = useState<Notice[]>([]);
  const [total, setTotal] = useState(0);
  const [unread, setUnread] = useState(0);
  const [keyword, setKeyword] = useState('');
  const [loading, setLoading] = useState(true);

  const load = useCallback(async (search: string) => {
    setLoading(true);
    try {
      const response = await api.notices(search.trim() || undefined);
      setNotices(response.data?.notices || []);
      setTotal(response.data?.total || 0);
      setUnread(response.data?.unread || 0);
    } catch (error: any) {
      toast(error?.message || '加载通知失败', 'error');
    } finally {
      setLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    load('');
  }, [load]);

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">通知</h1>
          <div className="page-desc">共 {total} 条通知 · 未读 {unread} 条</div>
        </div>
      </div>

      <div className="toolbar">
        <div className="row" style={{ flex: 1 }}>
          <Search size={15} className="muted" />
          <input
            className="input"
            placeholder="搜索通知标题或内容..."
            value={keyword}
            onChange={(event) => setKeyword(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter') {
                load(keyword);
              }
            }}
          />
        </div>
        <button className="btn" onClick={() => load(keyword)} disabled={loading}>
          搜索
        </button>
        {keyword && (
          <button
            className="btn btn-ghost"
            onClick={() => {
              setKeyword('');
              load('');
            }}
          >
            清除
          </button>
        )}
      </div>

      <div className="card">
        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 64 }} />
            <div className="skeleton" style={{ height: 64 }} />
          </div>
        ) : notices.length === 0 ? (
          <div className="empty">
            <div className="empty-icon">
              <Bell size={20} />
            </div>
            <div className="empty-title">没有找到通知</div>
            <div className="empty-desc">换个关键词试试</div>
          </div>
        ) : (
          <div className="list">
            {notices.map((notice) => (
              <div className="list-item" key={notice.noticeId}>
                <div className="list-main">
                  <div className="list-title">
                    {!notice.read && <span className="unread-dot" />}
                    {notice.title}
                    {notice.top && <span className="badge badge-red">置顶</span>}
                    {!notice.read && <span className="badge badge-blue">未读</span>}
                  </div>
                  <div className="list-meta">
                    <span>{notice.time}</span>
                  </div>
                  <div className="list-desc">{notice.content}</div>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
