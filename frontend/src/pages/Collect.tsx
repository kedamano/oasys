import { useCallback, useEffect, useState } from 'react';
import {
  BellRing,
  ExternalLink,
  Globe,
  Loader2,
  Newspaper,
  Plus,
  RefreshCw,
  Rss,
  Search,
  Trash2,
  Zap,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Field } from '../components/Field';
import { hasErrors, isHttpUrl, type FieldErrors } from '../utils/validate';
import type { CollectItem, CollectSource } from '../types';

const CATEGORIES = ['行业资讯', '政策法规', '竞品动态', '技术前沿', '客户动态'];

export function Collect() {
  const { toast } = useToast();
  const [tab, setTab] = useState<'sources' | 'items'>('sources');
  const [loading, setLoading] = useState(true);
  const [sources, setSources] = useState<CollectSource[]>([]);
  const [items, setItems] = useState<CollectItem[]>([]);

  const [name, setName] = useState('');
  const [url, setUrl] = useState('');
  const [category, setCategory] = useState('行业资讯');
  const [saving, setSaving] = useState(false);
  const [errors, setErrors] = useState<FieldErrors>({});

  const [fetching, setFetching] = useState<number | 'all' | null>(null);
  const [keyword, setKeyword] = useState('');
  const [sourceFilter, setSourceFilter] = useState('');
  const [pushingId, setPushingId] = useState<number | null>(null);

  const loadItems = useCallback(async (kw?: string, sid?: string) => {
    const res = await api.collectItems(kw ?? keyword, sid ?? sourceFilter ? Number(sid ?? sourceFilter) : undefined);
    setItems(res.items || []);
  }, [keyword, sourceFilter]);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [srcRes, itemRes] = await Promise.all([api.collectSources(), api.collectItems(keyword, sourceFilter ? Number(sourceFilter) : undefined)]);
      setSources(srcRes.sources || []);
      setItems(itemRes.items || []);
    } catch (error: any) {
      toast(error?.message || '加载采集数据失败', 'error');
    } finally {
      setLoading(false);
    }
  }, [toast, keyword, sourceFilter]);

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const createSource = async () => {
    if (saving) return;
    const nextErrors: FieldErrors = {};
    if (!name.trim()) {
      nextErrors.name = '请填写采集源名称';
    }
    if (!url.trim()) {
      nextErrors.url = '请填写 RSS / Atom 地址';
    } else if (!isHttpUrl(url)) {
      nextErrors.url = '地址需以 http:// 或 https:// 开头';
    }
    setErrors(nextErrors);
    if (hasErrors(nextErrors)) {
      return;
    }
    setSaving(true);
    try {
      const res = await api.createCollectSource({ name: name.trim(), url: url.trim(), category });
      if (!res.success) {
        toast(res.message || '新增失败', 'error');
        return;
      }
      toast('采集源已添加', 'success');
      setSources(res.sources || []);
      setName('');
      setUrl('');
    } catch (error: any) {
      toast(error?.message || '新增失败', 'error');
    } finally {
      setSaving(false);
    }
  };

  const removeSource = async (source: CollectSource) => {
    if (!window.confirm(`确定删除采集源「${source.name}」及其已采集资讯吗？`)) return;
    try {
      const res = await api.deleteCollectSource(source.id);
      setSources(res.sources || []);
      toast('采集源已删除', 'success');
      await loadItems();
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const fetchSource = async (sourceId?: number) => {
    if (fetching !== null) return;
    setFetching(sourceId ?? 'all');
    try {
      const res = await api.collectFetch(sourceId);
      if (res.success === false && res.message) {
        toast(res.message, 'error');
      } else {
        toast(`采集完成：抓取 ${res.fetched ?? 0} 条，新增 ${res.inserted ?? 0} 条`, 'success');
      }
      if (res.sources) setSources(res.sources);
      await loadItems();
    } catch (error: any) {
      toast(error?.message || '采集失败', 'error');
    } finally {
      setFetching(null);
    }
  };

  const pushItem = async (item: CollectItem) => {
    if (pushingId !== null) return;
    setPushingId(item.id);
    try {
      const res = await api.collectPush(item.id);
      if (!res.success) {
        toast(res.message || '推送失败', 'error');
        return;
      }
      toast(res.message || '已推送到通知', 'success');
      await loadItems();
    } catch (error: any) {
      toast(error?.message || '推送失败', 'error');
    } finally {
      setPushingId(null);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">智能采集</h1>
          <div className="page-desc">RSS/Atom 行业资讯抓取、定时采集与一键推送到通知</div>
        </div>
        <div className="row">
          <button className="btn btn-primary" onClick={() => fetchSource()} disabled={fetching !== null}>
            {fetching === 'all' ? <Loader2 size={14} className="spin" /> : <Zap size={14} />} 立即采集全部
          </button>
          <button className="btn" onClick={() => load()} disabled={loading}>
            <RefreshCw size={14} /> 刷新
          </button>
        </div>
      </div>

      <div className="tabs mb-16">
        <button className={`tab ${tab === 'sources' ? 'active' : ''}`} onClick={() => setTab('sources')}>
          <Rss size={14} /> 采集源
        </button>
        <button className={`tab ${tab === 'items' ? 'active' : ''}`} onClick={() => setTab('items')}>
          <Newspaper size={14} /> 资讯列表
        </button>
      </div>

      {tab === 'sources' && (
        <div className="grid-2" style={{ alignItems: 'start' }}>
          <div className="card">
            <div className="card-header">
              <div className="card-title">
                <Rss size={15} /> 采集源列表
              </div>
              <span className="badge badge-gray">{sources.length} 个</span>
            </div>
            <div className="card-body stack">
              {loading ? (
                <div className="empty">
                  <Loader2 size={22} className="spin" />
                </div>
              ) : sources.length === 0 ? (
                <div className="empty">
                  <div className="empty-icon">
                    <Globe size={26} />
                  </div>
                  <div className="empty-title">暂无采集源</div>
                  <div className="empty-desc">在右侧添加 RSS/Atom 地址，例如行业媒体或政策发布订阅源</div>
                </div>
              ) : (
                sources.map((source) => (
                  <div key={source.id} style={{ padding: '10px 0', borderBottom: '1px solid var(--border, #e5e7eb)' }}>
                    <div className="row" style={{ justifyContent: 'space-between', alignItems: 'flex-start' }}>
                      <div style={{ flex: 1, minWidth: 0 }}>
                        <div className="row" style={{ gap: 8 }}>
                          <span style={{ fontWeight: 600 }}>{source.name}</span>
                          <span className="badge badge-blue">{source.category}</span>
                          <span className="badge badge-gray">{source.itemCount} 条</span>
                        </div>
                        <div className="muted" style={{ fontSize: 12, marginTop: 4, wordBreak: 'break-all' }}>
                          {source.url}
                        </div>
                        <div className="muted" style={{ fontSize: 12, marginTop: 2 }}>
                          {source.lastFetchAt ? `上次采集：${source.lastFetchAt} · ${source.lastStatus}` : '尚未采集'}
                        </div>
                      </div>
                      <div className="row">
                        <button className="btn btn-sm" onClick={() => fetchSource(source.id)} disabled={fetching !== null}>
                          {fetching === source.id ? <Loader2 size={13} className="spin" /> : <Zap size={13} />} 采集
                        </button>
                        <button className="btn btn-ghost btn-sm" onClick={() => removeSource(source)} title="删除采集源">
                          <Trash2 size={14} />
                        </button>
                      </div>
                    </div>
                  </div>
                ))
              )}
            </div>
          </div>

          <div className="card">
            <div className="card-header">
              <div className="card-title">
                <Plus size={15} /> 新增采集源
              </div>
            </div>
            <div className="card-body stack">
              <Field label="采集源名称" required error={errors.name}>
                <input
                  className={`input${errors.name ? ' is-invalid' : ''}`}
                  value={name}
                  aria-invalid={!!errors.name}
                  onChange={(e) => {
                    setName(e.target.value);
                    if (errors.name) setErrors((prev) => ({ ...prev, name: '' }));
                  }}
                  placeholder="例如：36氪资讯"
                />
              </Field>
              <Field label="RSS / Atom 地址" required error={errors.url} hint="支持标准 RSS 2.0 / Atom 订阅地址">
                <input
                  className={`input${errors.url ? ' is-invalid' : ''}`}
                  type="url"
                  value={url}
                  aria-invalid={!!errors.url}
                  onChange={(e) => {
                    setUrl(e.target.value);
                    if (errors.url) setErrors((prev) => ({ ...prev, url: '' }));
                  }}
                  placeholder="https://example.com/feed.xml"
                />
              </Field>
              <div className="field">
                <label className="field-label">资讯分类</label>
                <select className="select" value={category} onChange={(e) => setCategory(e.target.value)}>
                  {CATEGORIES.map((c) => (
                    <option key={c} value={c}>
                      {c}
                    </option>
                  ))}
                </select>
              </div>
              <div className="row">
                <button className="btn btn-primary" onClick={createSource} disabled={saving}>
                  {saving ? <Loader2 size={14} className="spin" /> : <Plus size={14} />} 添加采集源
                </button>
              </div>
              <div className="muted" style={{ fontSize: 12 }}>
                系统每天 08:30 自动采集启用的采集源；也可随时点击「立即采集」。采集结果可在「资讯列表」中查看并推送到通知。
              </div>
            </div>
          </div>
        </div>
      )}

      {tab === 'items' && (
        <div className="card">
          <div className="card-header">
            <div className="card-title">
              <Newspaper size={15} /> 已采集资讯
            </div>
            <div className="row">
              <select
                className="select"
                style={{ width: 150 }}
                value={sourceFilter}
                onChange={(e) => {
                  setSourceFilter(e.target.value);
                  loadItems(keyword, e.target.value);
                }}
              >
                <option value="">全部来源</option>
                {sources.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.name}
                  </option>
                ))}
              </select>
              <div className="row" style={{ gap: 6 }}>
                <Search size={15} className="muted" />
                <input
                  className="input"
                  style={{ width: 200 }}
                  placeholder="搜索标题或摘要"
                  value={keyword}
                  onChange={(e) => setKeyword(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') loadItems(keyword, sourceFilter);
                  }}
                />
              </div>
              <button className="btn btn-sm" onClick={() => loadItems(keyword, sourceFilter)}>
                搜索
              </button>
            </div>
          </div>
          <div className="card-body stack">
            {loading ? (
              <div className="empty">
                <Loader2 size={22} className="spin" />
              </div>
            ) : items.length === 0 ? (
              <div className="empty">
                <div className="empty-icon">
                  <Newspaper size={26} />
                </div>
                <div className="empty-title">暂无采集资讯</div>
                <div className="empty-desc">先添加采集源并点击「立即采集」，或等待每日定时采集</div>
              </div>
            ) : (
              items.map((item) => (
                <div key={item.id} style={{ padding: '12px 0', borderBottom: '1px solid var(--border, #e5e7eb)' }}>
                  <div className="row" style={{ justifyContent: 'space-between', alignItems: 'flex-start' }}>
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
                        <a
                          href={item.link}
                          target="_blank"
                          rel="noreferrer"
                          style={{ fontWeight: 600, color: 'inherit', textDecoration: 'none' }}
                        >
                          {item.title} <ExternalLink size={12} style={{ verticalAlign: 'middle' }} />
                        </a>
                        <span className="badge badge-blue">{item.category || '资讯'}</span>
                        {item.pushed && <span className="badge badge-green">已推送</span>}
                      </div>
                      <div className="muted" style={{ fontSize: 12, marginTop: 4 }}>
                        {item.sourceName} · {item.publishedAt || item.createdAt}
                      </div>
                      {item.summary && (
                        <div style={{ fontSize: 13, marginTop: 6, lineHeight: 1.6, color: 'var(--text-secondary, #4b5563)' }}>{item.summary}</div>
                      )}
                    </div>
                    <button className="btn btn-sm" onClick={() => pushItem(item)} disabled={pushingId !== null}>
                      {pushingId === item.id ? <Loader2 size={13} className="spin" /> : <BellRing size={13} />} 推送到通知
                    </button>
                  </div>
                </div>
              ))
            )}
          </div>
        </div>
      )}
    </div>
  );
}
