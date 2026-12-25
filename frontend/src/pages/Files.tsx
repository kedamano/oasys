import { useCallback, useEffect, useRef, useState } from 'react';
import {
  ChevronRight,
  Download,
  File as FileIcon,
  Folder,
  FolderPlus,
  HardDrive,
  Loader2,
  RefreshCw,
  Trash2,
  Upload,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import type { FilesResponse } from '../types';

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
  const fileInputRef = useRef<HTMLInputElement>(null);

  const load = useCallback(
    async (nextPathId?: number) => {
      setLoading(true);
      try {
        const response = await api.files(nextPathId);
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
    load();
  }, [load]);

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
      load(pathId);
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
      load(pathId);
    } catch (error: any) {
      toast(error?.message || '创建失败', 'error');
    }
  };

  const removeFile = async (id: number) => {
    try {
      await api.deleteFile(id);
      toast('文件已删除', 'success');
      load(pathId);
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const current = data?.current;
  const breadcrumb = data?.breadcrumb || [];

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">文件</h1>
          <div className="page-desc">个人云盘：文件夹、上传、下载与删除</div>
        </div>
        <div className="row">
          <button className="btn" onClick={() => load(pathId)} disabled={loading}>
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

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <HardDrive size={15} /> {current?.name || '我的文件'}
          </div>
          <div className="row" style={{ gap: 4, fontSize: 12 }}>
            <button className="btn btn-ghost btn-sm" onClick={() => load(undefined)}>
              根目录
            </button>
            {breadcrumb.map((crumb) => (
              <span key={crumb.id} className="row" style={{ gap: 4 }}>
                <ChevronRight size={12} className="muted" />
                <button className="btn btn-ghost btn-sm" onClick={() => load(crumb.id)}>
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
        ) : (data?.folders.length || 0) + (data?.files.length || 0) === 0 ? (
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
              <div className="list-item" key={`folder-${folder.id}`} style={{ cursor: 'pointer' }} onClick={() => load(folder.id)}>
                <div className="list-main">
                  <div className="list-title">
                    <Folder size={16} style={{ color: 'var(--accent)' }} /> {folder.name}
                  </div>
                  <div className="list-meta">文件夹</div>
                </div>
                <ChevronRight size={15} className="muted" />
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
                  <a className="btn btn-sm" href={`/api/workspace/files/${file.id}/download`} target="_blank" rel="noreferrer">
                    <Download size={13} /> 下载
                  </a>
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
    </div>
  );
}
