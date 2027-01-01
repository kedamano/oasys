import { useCallback, useEffect, useRef, useState } from 'react';
import {
  ChevronRight,
  Download,
  Eye,
  File as FileIcon,
  Folder,
  FolderPlus,
  HardDrive,
  Loader2,
  Pencil,
  RefreshCw,
  Search,
  Trash2,
  Upload,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import type { FilePreview, FilesResponse } from '../types';

function formatSize(size: number | null | undefined) {
  if (!size) return '—';
  if (size < 1024) return `${size} B`;
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`;
  if (size < 1024 * 1024 * 1024) return `${(size / 1024 / 1024).toFixed(1)} MB`;
  return `${(size / 1024 / 1024 / 1024).toFixed(2)} GB`;
}

export function Files() {
  const { toast } = useToast();
  const [data, setData] = useState<FilesResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [pathId, setPathId] = useState<number | undefined>(undefined);
  const [uploading, setUploading] = useState(false);
  const [folderOpen, setFolderOpen] = useState(false);
  const [folderName, setFolderName] = useState('');
  const [keywordInput, setKeywordInput] = useState('');
  const [keyword, setKeyword] = useState('');
  const [preview, setPreview] = useState<FilePreview | null>(null);
  const [previewLoading, setPreviewLoading] = useState(false);
  const [renameTarget, setRenameTarget] = useState<{ kind: 'file' | 'folder'; id: number; name: string } | null>(null);
  const [renameValue, setRenameValue] = useState('');
  const [renaming, setRenaming] = useState(false);
  const fileInputRef = useRef<HTMLInputElement>(null);

  const load = useCallback(
    async (nextPathId?: number, kw?: string) => {
      setLoading(true);
      try {
        const response = await api.files(nextPathId, kw);
        setData(response);
        setPathId(response.current.id);
      } catch (error: any) {
        toast(error?.message || '加载文件失败', 'error');
      } finally {
        setLoading(false);
      }
    },
    [toast],
  );

  useEffect(() => {
    load(undefined, '');
  }, [load]);

  const runSearch = (value: string) => {
    const next = value.trim();
    setKeyword(next);
    load(pathId, next);
  };

  const clearSearch = () => {
    setKeywordInput('');
    setKeyword('');
    load(pathId, '');
  };

  const goFolder = (nextPathId?: number) => {
    setKeywordInput('');
    setKeyword('');
    load(nextPathId, '');
  };

  const handleUpload = async (event: React.ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file || !pathId) return;
    setUploading(true);
    try {
      const response = await api.uploadFile(pathId, file);
      if (!response.success) {
        toast(response.message || '上传失败', 'error');
        return;
      }
      toast('上传成功', 'success');
      load(pathId, keyword);
    } catch (error: any) {
      toast(error?.message || '上传失败', 'error');
    } finally {
      setUploading(false);
    }
  };

  const createFolder = async () => {
    if (!folderName.trim() || !pathId) return;
    try {
      const response = await api.createFolder(pathId, folderName.trim());
      if (!response.success) {
        toast(response.message || '创建失败', 'error');
        return;
      }
      toast('文件夹已创建', 'success');
      setFolderOpen(false);
      setFolderName('');
      load(pathId, keyword);
    } catch (error: any) {
      toast(error?.message || '创建失败', 'error');
    }
  };

  const removeFile = async (id: number) => {
    try {
      await api.deleteFile(id);
      toast('文件已删除', 'success');
      load(pathId, keyword);
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const openPreview = async (file: { id: number; name: string }) => {
    setPreview({ success: true, name: file.name });
    setPreviewLoading(true);
    try {
      const response = await api.previewFile(file.id);
      setPreview(response);
      if (!response.success) {
        toast(response.message || '预览失败', 'error');
      }
    } catch (error: any) {
      setPreview({ success: false, name: file.name, message: error?.message || '预览失败' });
      toast(error?.message || '预览失败', 'error');
    } finally {
      setPreviewLoading(false);
    }
  };

  const openRename = (kind: 'file' | 'folder', id: number, name: string) => {
    setRenameTarget({ kind, id, name });
    setRenameValue(name);
  };

  const submitRename = async () => {
    if (!renameTarget || renaming) return;
    const next = renameValue.trim();
    if (!next) {
      toast('请输入新的名称', 'error');
      return;
    }
    setRenaming(true);
    try {
      const response =
        renameTarget.kind === 'file'
          ? await api.renameFile(renameTarget.id, next)
          : await api.renameFolder(renameTarget.id, next);
      if (!response.success) {
        toast(response.message || '重命名失败', 'error');
        return;
      }
      toast(response.message || '已重命名', 'success');
      setRenameTarget(null);
      await load(pathId, keyword);
    } catch (error: any) {
      toast(error?.message || '重命名失败', 'error');
    } finally {
      setRenaming(false);
    }
  };

  const current = data?.current;
  const breadcrumb = data?.breadcrumb || [];
  const searchResult = data?.search;
  const hasItems = (data?.folders.length || 0) + (data?.files.length || 0) > 0;

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">文件</h1>
          <div className="page-desc">个人云盘：搜索、文件夹、上传、在线预览、重命名、下载与删除</div>
        </div>
        <div className="row">
          <button className="btn" onClick={() => load(pathId, keyword)} disabled={loading}>
            <RefreshCw size={14} className={loading ? 'spin' : ''} /> 刷新
          </button>
          <button className="btn" onClick={() => setFolderOpen(true)}>
            <FolderPlus size={14} /> 新建文件夹
          </button>
          <button className="btn btn-primary" onClick={() => fileInputRef.current?.click()} disabled={uploading}>
            {uploading ? <Loader2 size={14} className="spin" /> : <Upload size={14} />} 上传文件
          </button>
          <input ref={fileInputRef} type="file" style={{ display: 'none' }} onChange={handleUpload} />
        </div>
      </div>

      <div className="toolbar" style={{ marginBottom: 12 }}>
        <div className="row" style={{ flex: 1, minWidth: 200 }}>
          <Search size={15} className="muted" />
          <input
            className="input"
            placeholder="搜索我的全部文件名称，例如：制度、周报..."
            value={keywordInput}
            onChange={(event) => setKeywordInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter') runSearch(keywordInput);
            }}
          />
        </div>
        <button className="btn" onClick={() => runSearch(keywordInput)}>
          搜索
        </button>
        {keyword && (
          <button className="btn btn-ghost" onClick={clearSearch}>
            清除搜索
          </button>
        )}
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <HardDrive size={15} /> {current?.name || '我的文件'}
          </div>
          <div className="row" style={{ gap: 4, fontSize: 12 }}>
            <button className="btn btn-ghost btn-sm" onClick={() => goFolder(undefined)}>
              根目录
            </button>
            {breadcrumb.map((crumb) => (
              <span key={crumb.id} className="row" style={{ gap: 4 }}>
                <ChevronRight size={12} className="muted" />
                <button className="btn btn-ghost btn-sm" onClick={() => goFolder(crumb.id)}>
                  {crumb.name}
                </button>
              </span>
            ))}
          </div>
        </div>
        {loading ? (
          <div className="card-body stack">
            <div className="skeleton" style={{ height: 48 }} />
            <div className="skeleton" style={{ height: 48 }} />
          </div>
        ) : keyword ? (
          (searchResult?.items.length || 0) === 0 ? (
            <div className="empty">
              <div className="empty-icon">
                <Search size={20} />
              </div>
              <div className="empty-title">未找到名称包含「{keyword}」的文件</div>
              <div className="empty-desc">试试更换关键词，或清除搜索返回文件夹浏览</div>
            </div>
          ) : (
            <>
              <div className="mc-select-row">
                <span className="muted" style={{ fontSize: 12 }}>
                  搜索「{keyword}」共 {searchResult?.total ?? 0} 个文件
                </span>
              </div>
              <div className="list">
                {searchResult!.items.map((item) => (
                  <div className="list-item" key={`search-${item.id}`}>
                    <div className="list-main">
                      <div className="list-title">
                        <FileIcon size={16} className="muted" /> {item.name}
                      </div>
                      <div className="list-meta">
                        <span>位置：{item.folder || '我的文件'}</span>
                        <span>{formatSize(item.size)}</span>
                        <span>{item.time}</span>
                      </div>
                    </div>
                    <div className="list-actions">
                      <button className="btn btn-sm" onClick={() => openPreview(item)}>
                        <Eye size={13} /> 预览
                      </button>
                      <a className="btn btn-sm" href={`/api/workspace/files/${item.id}/download`} target="_blank" rel="noreferrer">
                        <Download size={13} /> 下载
                      </a>
                    </div>
                  </div>
                ))}
              </div>
            </>
          )
        ) : !hasItems ? (
          <div className="empty">
            <div className="empty-icon">
              <Folder size={20} />
            </div>
            <div className="empty-title">这个文件夹是空的</div>
            <div className="empty-desc">上传文件或新建文件夹开始整理资料</div>
          </div>
        ) : (
          <div className="list">
            {(data?.folders || []).map((folder) => (
              <div className="list-item" key={`folder-${folder.id}`} style={{ cursor: 'pointer' }} onClick={() => goFolder(folder.id)}>
                <div className="list-main">
                  <div className="list-title">
                    <Folder size={16} style={{ color: 'var(--accent)' }} /> {folder.name}
                  </div>
                  <div className="list-meta">文件夹</div>
                </div>
                <div className="list-actions">
                  <button
                    className="icon-btn"
                    onClick={(event) => {
                      event.stopPropagation();
                      openRename('folder', folder.id, folder.name);
                    }}
                    aria-label="重命名文件夹"
                  >
                    <Pencil size={14} />
                  </button>
                  <ChevronRight size={15} className="muted" />
                </div>
              </div>
            ))}
            {(data?.files || []).map((file) => (
              <div className="list-item" key={`file-${file.id}`}>
                <div className="list-main">
                  <div className="list-title">
                    <FileIcon size={16} className="muted" /> {file.name}
                  </div>
                  <div className="list-meta">
                    <span>{formatSize(file.size)}</span>
                    <span>{file.time}</span>
                    {file.share && <span className="badge badge-blue">已分享</span>}
                  </div>
                </div>
                <div className="list-actions">
                  <button className="btn btn-sm" onClick={() => openPreview(file)}>
                    <Eye size={13} /> 预览
                  </button>
                  <a className="btn btn-sm" href={`/api/workspace/files/${file.id}/download`} target="_blank" rel="noreferrer">
                    <Download size={13} /> 下载
                  </a>
                  <button className="icon-btn" onClick={() => openRename('file', file.id, file.name)} aria-label="重命名文件">
                    <Pencil size={14} />
                  </button>
                  <button className="icon-btn" onClick={() => removeFile(file.id)} aria-label="删除文件">
                    <Trash2 size={15} />
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {folderOpen && (
        <Modal
          title="新建文件夹"
          onClose={() => setFolderOpen(false)}
          footer={
            <>
              <button className="btn" onClick={() => setFolderOpen(false)}>
                取消
              </button>
              <button className="btn btn-primary" onClick={createFolder} disabled={!folderName.trim()}>
                创建
              </button>
            </>
          }
        >
          <div className="field">
            <label className="field-label">文件夹名称</label>
            <input
              className="input"
              autoFocus
              value={folderName}
              onChange={(event) => setFolderName(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') createFolder();
              }}
            />
          </div>
        </Modal>
      )}

      {renameTarget && (
        <Modal
          title={renameTarget.kind === 'file' ? '重命名文件' : '重命名文件夹'}
          onClose={() => setRenameTarget(null)}
          footer={
            <>
              <button className="btn" onClick={() => setRenameTarget(null)} disabled={renaming}>
                取消
              </button>
              <button className="btn btn-primary" onClick={submitRename} disabled={renaming || !renameValue.trim()}>
                {renaming ? <Loader2 size={13} className="spin" /> : <Pencil size={13} />} 保存
              </button>
            </>
          }
        >
          <div className="field">
            <label className="field-label">新名称</label>
            <input
              className="input"
              autoFocus
              maxLength={120}
              value={renameValue}
              onChange={(event) => setRenameValue(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') submitRename();
              }}
            />
          </div>
        </Modal>
      )}

      {preview && (
        <Modal
          title={`预览：${preview.name || ''}`}
          onClose={() => setPreview(null)}
          width={820}
          footer={
            <>
              {preview.id && (
                <a
                  className="btn"
                  href={`/api/workspace/files/${preview.id}/download`}
                  target="_blank"
                  rel="noreferrer"
                  style={{ marginRight: 'auto' }}
                >
                  <Download size={13} /> 下载文件
                </a>
              )}
              <button className="btn" onClick={() => setPreview(null)}>
                关闭
              </button>
            </>
          }
        >
          {previewLoading ? (
            <div className="row" style={{ justifyContent: 'center', padding: 32 }}>
              <Loader2 size={18} className="spin" /> <span className="muted">加载中...</span>
            </div>
          ) : !preview.success ? (
            <div className="empty">
              <div className="empty-title">{preview.message || '预览失败'}</div>
            </div>
          ) : preview.kind === 'text' ? (
            <pre
              style={{
                whiteSpace: 'pre-wrap',
                wordBreak: 'break-word',
                maxHeight: '60vh',
                overflow: 'auto',
                background: 'var(--bg-subtle, #f6f8fa)',
                padding: 12,
                borderRadius: 8,
                fontSize: 12,
                margin: 0,
              }}
            >
              {preview.content}
              {preview.truncated ? '\n\n…（内容较长，仅显示前 100KB，完整内容请下载查看）' : ''}
            </pre>
          ) : preview.kind === 'image' ? (
            <div style={{ textAlign: 'center' }}>
              <img src={preview.url} alt={preview.name || '图片预览'} style={{ maxWidth: '100%', borderRadius: 8 }} />
            </div>
          ) : (
            <div className="empty">
              <div className="empty-title">{preview.message || '该文件类型暂不支持在线预览，请下载查看'}</div>
            </div>
          )}
        </Modal>
      )}
    </div>
  );
}
