import { useCallback, useEffect, useState } from 'react';
import {
  Clock,
  FolderPlus,
  Loader2,
  NotebookPen,
  Pencil,
  Plus,
  RefreshCw,
  Search,
  StickyNote,
  Trash2,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import { Field } from '../components/Field';
import { hasErrors, type FieldErrors } from '../utils/validate';
import type { Catalog, NoteItem } from '../types';

export function Notes() {
  const { toast } = useToast();
  const [catalogs, setCatalogs] = useState<Catalog[]>([]);
  const [notes, setNotes] = useState<NoteItem[]>([]);
  const [catalogId, setCatalogId] = useState<number | undefined>(undefined);
  const [query, setQuery] = useState('');
  const [loading, setLoading] = useState(true);
  const [editorOpen, setEditorOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [title, setTitle] = useState('');
  const [content, setContent] = useState('');
  const [noteCatalogId, setNoteCatalogId] = useState<number | ''>('');
  const [statusId, setStatusId] = useState(8);
  const [saving, setSaving] = useState(false);
  const [errors, setErrors] = useState<FieldErrors>({});
  const [catalogOpen, setCatalogOpen] = useState(false);
  const [catalogName, setCatalogName] = useState('');

  const load = useCallback(
    async (nextCatalogId = catalogId, q = query) => {
      setLoading(true);
      try {
        const response = await api.notes(nextCatalogId, q.trim() || undefined);
        setCatalogs(response.catalogs || []);
        setNotes(response.notes || []);
      } catch (error: any) {
        toast(error?.message || '加载便签失败', 'error');
      } finally {
        setLoading(false);
      }
    },
    [catalogId, query, toast],
  );

  useEffect(() => {
    load();
  }, [load]);

  const openCreate = () => {
    setEditingId(null);
    setTitle('');
    setContent('');
    setNoteCatalogId(catalogId || '');
    setStatusId(8);
    setErrors({});
    setEditorOpen(true);
  };

  const openEdit = async (note: NoteItem) => {
    try {
      const response = await api.noteDetail(note.id);
      if (!response.success || !response.note) {
        toast(response.message || '便签不存在', 'error');
        return;
      }
      setEditingId(note.id);
      setTitle(response.note.title || '');
      setContent(response.note.content || '');
      setNoteCatalogId(response.note.catalogId || '');
      setStatusId(response.note.statusId || 8);
      setErrors({});
      setEditorOpen(true);
    } catch (error: any) {
      toast(error?.message || '加载便签失败', 'error');
    }
  };

  const saveNote = async () => {
    if (saving) return;
    if (!title.trim()) {
      setErrors({ title: '请填写便签标题' });
      return;
    }
    setErrors({});
    setSaving(true);
    try {
      const body = {
        title: title.trim(),
        content,
        catalogId: noteCatalogId === '' ? null : Number(noteCatalogId),
        statusId,
      };
      const response = editingId ? await api.updateNote(editingId, body) : await api.createNote(body);
      if (!response.success) {
        toast(response.message || '保存失败', 'error');
        return;
      }
      toast('便签已保存', 'success');
      setEditorOpen(false);
      load();
    } catch (error: any) {
      toast(error?.message || '保存失败', 'error');
    } finally {
      setSaving(false);
    }
  };

  const removeNote = async (note: NoteItem) => {
    try {
      await api.deleteNote(note.id);
      toast('便签已删除', 'success');
      load();
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const createCatalog = async () => {
    if (!catalogName.trim()) return;
    try {
      const response = await api.createCatalog(catalogName.trim());
      if (!response.success) {
        toast(response.message || '创建失败', 'error');
        return;
      }
      toast('分类已创建', 'success');
      setCatalogOpen(false);
      setCatalogName('');
      load();
    } catch (error: any) {
      toast(error?.message || '创建失败', 'error');
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">便签</h1>
          <div className="page-desc">随手记录想法、会议要点与待办清单，支持分类与重要标记</div>
        </div>
        <div className="row">
          <button className="btn" onClick={() => load()} disabled={loading}>
            <RefreshCw size={14} className={loading ? 'spin' : ''} /> 刷新
          </button>
          <button className="btn" onClick={() => setCatalogOpen(true)}>
            <FolderPlus size={14} /> 新建分类
          </button>
          <button className="btn btn-primary" onClick={openCreate}>
            <Plus size={14} /> 新建便签
          </button>
        </div>
      </div>

      <div className="tabs">
        <button
          className={`tab ${catalogId === undefined ? 'active' : ''}`}
          onClick={() => {
            setCatalogId(undefined);
            load(undefined, query);
          }}
        >
          全部
        </button>
        {catalogs.map((catalog) => (
          <button
            key={catalog.id}
            className={`tab ${catalogId === catalog.id ? 'active' : ''}`}
            onClick={() => {
              setCatalogId(catalog.id);
              load(catalog.id, query);
            }}
          >
            {catalog.name}
          </button>
        ))}
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <StickyNote size={15} /> 我的便签
            <span className="badge badge-gray">{notes.length} 条</span>
          </div>
          <div className="conversation-search" style={{ border: '1px solid var(--border)', borderRadius: 6, padding: '4px 8px' }}>
            <Search size={13} />
            <input
              placeholder="搜索便签标题..."
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') load(catalogId, query);
              }}
              style={{ width: 160 }}
            />
          </div>
        </div>
        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 56 }} />
            <div className="skeleton" style={{ height: 56 }} />
          </div>
        ) : notes.length === 0 ? (
          <div className="empty">
            <div className="empty-icon">
              <NotebookPen size={20} />
            </div>
            <div className="empty-title">还没有便签</div>
            <div className="empty-desc">点击「新建便签」记录第一条内容</div>
          </div>
        ) : (
          <div className="list">
            {notes.map((note) => (
              <div className="list-item" key={note.id}>
                <div className="list-main" style={{ cursor: 'pointer' }} onClick={() => openEdit(note)}>
                  <div className="list-title">
                    {note.title}
                    {note.statusId === 9 && <span className="badge badge-red">重要</span>}
                    {note.catalogName && <span className="badge badge-blue">{note.catalogName}</span>}
                  </div>
                  <div className="list-meta">
                    <span className="row">
                      <Clock size={12} /> {note.time}
                    </span>
                  </div>
                  <div className="list-desc">{note.preview}</div>
                </div>
                <div className="list-actions">
                  <button className="icon-btn" onClick={() => openEdit(note)} aria-label="编辑便签">
                    <Pencil size={15} />
                  </button>
                  <button className="icon-btn" onClick={() => removeNote(note)} aria-label="删除便签">
                    <Trash2 size={15} />
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {editorOpen && (
        <Modal
          title={editingId ? '编辑便签' : '新建便签'}
          onClose={() => setEditorOpen(false)}
          footer={
            <>
              <button className="btn" onClick={() => setEditorOpen(false)} disabled={saving}>
                取消
              </button>
              <button className="btn btn-primary" onClick={saveNote} disabled={saving}>
                {saving ? <Loader2 size={14} className="spin" /> : null} 保存
              </button>
            </>
          }
        >
          <div className="stack">
            <Field label="标题" required error={errors.title}>
              <input
                className={`input${errors.title ? ' is-invalid' : ''}`}
                autoFocus
                maxLength={100}
                value={title}
                aria-invalid={!!errors.title}
                onChange={(event) => {
                  setTitle(event.target.value);
                  if (errors.title) setErrors({});
                }}
              />
            </Field>
            <div className="row" style={{ gap: 12 }}>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">分类</label>
                <select
                  className="select"
                  value={noteCatalogId}
                  onChange={(event) => setNoteCatalogId(event.target.value === '' ? '' : Number(event.target.value))}
                >
                  <option value="">未分类</option>
                  {catalogs.map((catalog) => (
                    <option key={catalog.id} value={catalog.id}>
                      {catalog.name}
                    </option>
                  ))}
                </select>
              </div>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">重要程度</label>
                <select className="select" value={statusId} onChange={(event) => setStatusId(Number(event.target.value))}>
                  <option value={8}>一般</option>
                  <option value={9}>重要</option>
                </select>
              </div>
            </div>
            <div className="field">
              <label className="field-label">内容</label>
              <textarea className="textarea" rows={10} value={content} onChange={(event) => setContent(event.target.value)} />
            </div>
          </div>
        </Modal>
      )}

      {catalogOpen && (
        <Modal
          title="新建分类"
          onClose={() => setCatalogOpen(false)}
          footer={
            <>
              <button className="btn" onClick={() => setCatalogOpen(false)}>
                取消
              </button>
              <button className="btn btn-primary" onClick={createCatalog} disabled={!catalogName.trim()}>
                创建
              </button>
            </>
          }
        >
          <div className="field">
            <label className="field-label">分类名称</label>
            <input
              className="input"
              autoFocus
              value={catalogName}
              onChange={(event) => setCatalogName(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') createCatalog();
              }}
            />
          </div>
        </Modal>
      )}
    </div>
  );
}
