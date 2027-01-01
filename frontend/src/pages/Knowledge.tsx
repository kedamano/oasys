import { useCallback, useEffect, useState, type ChangeEvent } from 'react';
import { BookOpen, Clock, Loader2, Pencil, Plus, Search, ShieldCheck, Trash2, Upload } from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import { Field } from '../components/Field';
import { hasErrors, type FieldErrors } from '../utils/validate';
import type { KnowledgeDoc, KnowledgeHit } from '../types';

export function Knowledge() {
  const { toast } = useToast();
  const [docs, setDocs] = useState<KnowledgeDoc[]>([]);
  const [roles, setRoles] = useState<{ id: number; name: string }[]>([]);
  const [keyword, setKeyword] = useState('');
  const [loading, setLoading] = useState(true);
  const [editorOpen, setEditorOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [form, setForm] = useState({ title: '', category: '', source: '', roleId: '', content: '' });
  const [errors, setErrors] = useState<FieldErrors>({});
  const [saving, setSaving] = useState(false);

  const updateForm = (key: keyof typeof form, value: string) => {
    setForm((prev) => ({ ...prev, [key]: value }));
    if (errors[key]) {
      setErrors((prev) => ({ ...prev, [key]: '' }));
    }
  };
  const [searchQuery, setSearchQuery] = useState('');
  const [searching, setSearching] = useState(false);
  const [hits, setHits] = useState<KnowledgeHit[] | null>(null);

  const load = useCallback(
    async (kw = keyword) => {
      setLoading(true);
      try {
        const [docResponse, roleResponse] = await Promise.all([api.knowledge(kw.trim() || undefined), api.knowledgeRoles()]);
        setDocs(docResponse.docs || []);
        setRoles(roleResponse.roles || []);
      } catch (error: any) {
        toast(error?.message || '加载知识库失败', 'error');
      } finally {
        setLoading(false);
      }
    },
    [keyword, toast],
  );

  useEffect(() => {
    load('');
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const importFile = (event: ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file) {
      return;
    }
    const lower = file.name.toLowerCase();
    if (!/\.(txt|md|markdown|csv)$/.test(lower)) {
      toast('仅支持导入 .txt / .md / .csv 文本文件', 'error');
      return;
    }
    if (file.size > 100 * 1024) {
      toast('文件过大，请导入不超过 100KB 的文本文件', 'error');
      return;
    }
    const reader = new FileReader();
    reader.onerror = () => toast('读取文件失败', 'error');
    reader.onload = () => {
      const text = String(reader.result || '').replace(/\r\n/g, '\n').trim();
      if (!text) {
        toast('文件内容为空，无法导入', 'error');
        return;
      }
      const baseName = file.name.replace(/\.[^.]+$/, '');
      setForm((prev) => ({
        ...prev,
        title: prev.title.trim() ? prev.title : baseName.slice(0, 100),
        source: prev.source.trim() ? prev.source : file.name.slice(0, 60),
        content: text,
      }));
      setErrors((prev) => ({ ...prev, title: '', source: '', content: '' }));
      toast(`已导入「${file.name}」，确认内容后点击保存文档`, 'success');
    };
    reader.readAsText(file, 'utf-8');
  };

  const openCreate = () => {
    setEditingId(null);
    setForm({ title: '', category: '', source: '', roleId: '', content: '' });
    setErrors({});
    setEditorOpen(true);
  };

  const openEdit = async (doc: KnowledgeDoc) => {
    try {
      const response = await api.knowledgeDetail(doc.id);
      if (!response.success || !response.doc) {
        toast(response.message || '加载文档失败', 'error');
        return;
      }
      setEditingId(doc.id);
      setForm({
        title: response.doc.title,
        category: response.doc.category || '',
        source: response.doc.source || '',
        roleId: response.doc.roleId ? String(response.doc.roleId) : '',
        content: response.doc.content || '',
      });
      setErrors({});
      setEditorOpen(true);
    } catch (error: any) {
      toast(error?.message || '加载文档失败', 'error');
    }
  };

  const save = async () => {
    if (saving) return;
    const nextErrors: FieldErrors = {};
    if (!form.title.trim()) {
      nextErrors.title = '请填写文档标题';
    }
    if (!form.content.trim()) {
      nextErrors.content = '请填写文档内容';
    }
    setErrors(nextErrors);
    if (hasErrors(nextErrors)) {
      return;
    }
    setSaving(true);
    try {
      const payload = {
        title: form.title.trim(),
        category: form.category.trim(),
        source: form.source.trim(),
        content: form.content.trim(),
        roleId: form.roleId ? Number(form.roleId) : null,
      };
      const response = editingId ? await api.updateKnowledge(editingId, payload) : await api.createKnowledge(payload);
      if (!response.success) {
        toast(response.message || '保存失败', 'error');
        return;
      }
      toast(response.message || '已保存', 'success');
      setEditorOpen(false);
      await load(keyword);
    } catch (error: any) {
      toast(error?.message || '保存失败', 'error');
    } finally {
      setSaving(false);
    }
  };

  const remove = async (doc: KnowledgeDoc) => {
    if (!window.confirm(`确定删除知识文档「${doc.title}」吗？删除后 AI 将无法检索到该文档。`)) {
      return;
    }
    try {
      const response = await api.deleteKnowledge(doc.id);
      if (!response.success) {
        toast(response.message || '删除失败', 'error');
        return;
      }
      toast(response.message || '已删除', 'success');
      await load(keyword);
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const runSearch = async () => {
    if (searching) return;
    if (!searchQuery.trim()) {
      toast('请输入检索关键词', 'error');
      return;
    }
    setSearching(true);
    try {
      const response = await api.knowledgeSearch(searchQuery.trim());
      if (!response.success) {
        toast(response.message || '检索失败', 'error');
        return;
      }
      setHits(response.hits || []);
    } catch (error: any) {
      toast(error?.message || '检索失败', 'error');
    } finally {
      setSearching(false);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">知识库</h1>
          <div className="page-desc">制度文档管理、角色可见范围与 AI 检索测试</div>
        </div>
        <div className="row">
          <button className="btn btn-primary" onClick={openCreate}>
            <Plus size={14} /> 新增文档
          </button>
          <button className="btn" onClick={() => load(keyword)} disabled={loading}>
            <Clock size={14} /> 刷新
          </button>
        </div>
      </div>

      <div className="toolbar">
        <div className="row" style={{ flex: 1 }}>
          <Search size={15} className="muted" />
          <input
            className="input"
            placeholder="搜索文档标题、分类或内容..."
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

      <div className="card mb-16">
        <div className="card-header">
          <div className="card-title">
            <ShieldCheck size={15} /> AI 检索测试
          </div>
          <span className="badge badge-gray">RAG-lite 关键词/二元组检索</span>
        </div>
        <div className="card-body stack">
          <div className="row">
            <input
              className="input"
              style={{ flex: 1 }}
              placeholder="输入问题或关键词，例如：请假最多几天？"
              value={searchQuery}
              onChange={(event) => setSearchQuery(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') {
                  runSearch();
                }
              }}
            />
            <button className="btn btn-primary" onClick={runSearch} disabled={searching}>
              {searching ? <Loader2 size={14} className="spin" /> : <Search size={14} />}
              {searching ? '检索中...' : '测试检索'}
            </button>
          </div>
          {hits !== null && (
            <div className="stack" style={{ gap: 8 }}>
              {hits.length === 0 ? (
                <div className="muted">没有命中任何知识文档，换个关键词试试</div>
              ) : (
                hits.map((hit) => (
                  <div className="reminder-item reminder-info" key={hit.id} style={{ cursor: 'default' }}>
                    <div>
                      <div className="reminder-title">
                        {hit.title}
                        <span className="badge badge-blue">{hit.category}</span>
                        <span className="badge badge-gray">相关度 {hit.score}</span>
                      </div>
                      <div className="reminder-desc">{hit.snippet}</div>
                    </div>
                  </div>
                ))
              )}
            </div>
          )}
        </div>
      </div>

      <div className="card">
        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 64 }} />
            <div className="skeleton" style={{ height: 64 }} />
          </div>
        ) : docs.length === 0 ? (
          <div className="empty">
            <div className="empty-icon">
              <BookOpen size={20} />
            </div>
            <div className="empty-title">没有找到知识文档</div>
            <div className="empty-desc">点击「新增文档」添加制度、流程说明或操作手册</div>
          </div>
        ) : (
          <div className="list">
            {docs.map((doc) => (
              <div className="list-item" key={doc.id}>
                <div className="list-main">
                  <div className="list-title">
                    {doc.title}
                    {doc.category && <span className="badge badge-blue">{doc.category}</span>}
                    {doc.roleName ? (
                      <span className="badge badge-purple">仅 {doc.roleName} 可见</span>
                    ) : (
                      <span className="badge badge-gray">全部角色可见</span>
                    )}
                  </div>
                  <div className="list-meta">
                    <span className="row">
                      <Clock size={12} /> 更新于 {doc.updatedAt}
                    </span>
                    {doc.source && <span>来源：{doc.source}</span>}
                  </div>
                  <div className="list-desc">{doc.preview}</div>
                </div>
                <div className="list-actions">
                  <button className="btn btn-sm" onClick={() => openEdit(doc)}>
                    <Pencil size={13} /> 编辑
                  </button>
                  <button className="btn btn-sm btn-ghost" onClick={() => remove(doc)}>
                    <Trash2 size={13} /> 删除
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {editorOpen && (
        <Modal
          title={editingId ? '编辑知识文档' : '新增知识文档'}
          onClose={() => setEditorOpen(false)}
          width={720}
          footer={
            <>
              <button className="btn" onClick={() => setEditorOpen(false)} disabled={saving}>
                取消
              </button>
              <button className="btn btn-primary" onClick={save} disabled={saving}>
                {saving ? '保存中...' : '保存文档'}
              </button>
            </>
          }
        >
          <div className="stack">
            <div className="row" style={{ gap: 8 }}>
              <Field label="标题" required error={errors.title} style={{ flex: 2 }}>
                <input
                  className={`input${errors.title ? ' is-invalid' : ''}`}
                  value={form.title}
                  autoFocus
                  maxLength={100}
                  aria-invalid={!!errors.title}
                  onChange={(event) => updateForm('title', event.target.value)}
                />
              </Field>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">分类</label>
                <input className="input" placeholder="例如：人事制度" value={form.category} onChange={(event) => updateForm('category', event.target.value)} />
              </div>
            </div>
            <div className="row" style={{ gap: 8 }}>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">来源</label>
                <input className="input" placeholder="例如：员工手册" value={form.source} onChange={(event) => updateForm('source', event.target.value)} />
              </div>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">可见范围</label>
                <select className="select" value={form.roleId} onChange={(event) => updateForm('roleId', event.target.value)}>
                  <option value="">全部角色可见</option>
                  {roles.map((role) => (
                    <option key={role.id} value={role.id}>
                      仅 {role.name} 可见
                    </option>
                  ))}
                </select>
              </div>
            </div>
            <div className="row" style={{ gap: 8, alignItems: 'center' }}>
              <label className="btn btn-sm" style={{ cursor: 'pointer' }}>
                <Upload size={13} /> 从文件导入
                <input
                  type="file"
                  accept=".txt,.md,.markdown,.csv,text/plain,text/markdown,text/csv"
                  style={{ display: 'none' }}
                  onChange={importFile}
                />
              </label>
              <span className="muted" style={{ fontSize: 12 }}>
                支持 .txt / .md / .csv 文本文件（≤100KB），自动填充标题、来源与正文，可继续编辑后再保存
              </span>
            </div>
            <Field label="内容" required error={errors.content}>
              <textarea
                className={`textarea${errors.content ? ' is-invalid' : ''}`}
                rows={10}
                value={form.content}
                aria-invalid={!!errors.content}
                onChange={(event) => updateForm('content', event.target.value)}
              />
            </Field>
            <div className="muted" style={{ fontSize: 12 }}>
              设置「仅某角色可见」后，AI 检索与知识问答只会对该角色的用户返回该文档。
            </div>
          </div>
        </Modal>
      )}
    </div>
  );
}
