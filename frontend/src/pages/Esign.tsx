import { useCallback, useEffect, useState } from 'react';
import {
  BadgeCheck,
  FileSignature,
  Loader2,
  Plus,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
  Stamp,
  Trash2,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import { Field } from '../components/Field';
import { hasErrors, type FieldErrors } from '../utils/validate';
import type { EsignRecord, EsignSeal, EsignVerifyResult } from '../types';

const SEAL_TYPES = ['公章', '合同章', '财务章', '人事章', '个人签名'];
const DOC_TYPES = [
  { value: 'document', label: '通用文档' },
  { value: 'contract', label: '合同协议' },
  { value: 'process', label: '审批单据' },
  { value: 'notice', label: '通知公告' },
];

function SealStamp({ name, color, size = 96 }: { name: string; color: string; size?: number }) {
  return (
    <div
      style={{
        width: size,
        height: size,
        borderRadius: '50%',
        border: `3px solid ${color}`,
        color,
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        textAlign: 'center',
        fontWeight: 700,
        fontSize: size / 5.5,
        lineHeight: 1.15,
        transform: 'rotate(-12deg)',
        boxShadow: `inset 0 0 0 2px ${color}22`,
        padding: 6,
        userSelect: 'none',
      }}
    >
      {name}
    </div>
  );
}

export function Esign() {
  const { toast } = useToast();
  const [tab, setTab] = useState<'sign' | 'seals' | 'records'>('sign');
  const [seals, setSeals] = useState<EsignSeal[]>([]);
  const [records, setRecords] = useState<EsignRecord[]>([]);
  const [loading, setLoading] = useState(true);

  const [sealName, setSealName] = useState('');
  const [sealType, setSealType] = useState('公章');
  const [sealColor, setSealColor] = useState('#c0392b');
  const [sealPersonal, setSealPersonal] = useState(false);
  const [sealSaving, setSealSaving] = useState(false);
  const [sealErrors, setSealErrors] = useState<FieldErrors>({});
  const [signErrors, setSignErrors] = useState<FieldErrors>({});

  const [title, setTitle] = useState('');
  const [docType, setDocType] = useState('document');
  const [bizId, setBizId] = useState('');
  const [content, setContent] = useState('');
  const [sealId, setSealId] = useState('');
  const [signing, setSigning] = useState(false);
  const [signed, setSigned] = useState<EsignRecord | null>(null);

  const [keyword, setKeyword] = useState('');
  const [viewing, setViewing] = useState<EsignRecord | null>(null);
  const [verifyResult, setVerifyResult] = useState<EsignVerifyResult | null>(null);
  const [verifyingId, setVerifyingId] = useState<number | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [sealRes, recRes] = await Promise.all([api.esignSeals(), api.esignRecords(keyword)]);
      setSeals(sealRes.seals || []);
      setRecords(recRes.records || []);
      if (!sealId && sealRes.seals?.length) {
        setSealId(String(sealRes.seals[0].id));
      }
    } catch (error: any) {
      toast(error?.message || '加载电子签章数据失败', 'error');
    } finally {
      setLoading(false);
    }
  }, [toast, keyword, sealId]);

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [keyword]);

  const createSeal = async () => {
    if (sealSaving) return;
    if (!sealName.trim()) {
      setSealErrors({ name: '请填写印章名称' });
      return;
    }
    setSealErrors({});
    setSealSaving(true);
    try {
      const res = await api.createSeal({
        name: sealName.trim(),
        type: sealType,
        color: sealColor,
        personal: sealPersonal,
      });
      if (!res.success) {
        toast(res.message || '创建印章失败', 'error');
        return;
      }
      toast('印章已创建', 'success');
      setSealName('');
      setSealPersonal(false);
      setSeals(res.seals || []);
    } catch (error: any) {
      toast(error?.message || '创建印章失败', 'error');
    } finally {
      setSealSaving(false);
    }
  };

  const removeSeal = async (seal: EsignSeal) => {
    if (!window.confirm(`确定删除印章「${seal.name}」吗？`)) return;
    try {
      const res = await api.deleteSeal(seal.id);
      if (!res.success) {
        toast(res.message || '删除失败', 'error');
        return;
      }
      toast('印章已删除', 'success');
      setSeals(res.seals || []);
      if (String(seal.id) === sealId) {
        setSealId('');
      }
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const sign = async () => {
    if (signing) return;
    const nextErrors: FieldErrors = {};
    if (!title.trim()) {
      nextErrors.title = '请填写文档标题';
    }
    if (!content.trim()) {
      nextErrors.content = '请填写文档正文';
    }
    if (!sealId) {
      nextErrors.sealId = '请选择印章';
    }
    if (bizId.trim() && !/^\d+$/.test(bizId.trim())) {
      nextErrors.bizId = '关联流程 ID 需为数字';
    }
    setSignErrors(nextErrors);
    if (hasErrors(nextErrors)) {
      return;
    }
    setSigning(true);
    try {
      const res = await api.esignSign({
        title: title.trim(),
        docType,
        bizId: bizId.trim() ? Number(bizId) : null,
        content: content.trim(),
        sealId: Number(sealId),
      });
      if (!res.success || !res.record) {
        toast(res.message || '签署失败', 'error');
        return;
      }
      toast('签署成功，已写入存证链', 'success');
      setSigned(res.record);
      setVerifyResult(null);
      setTitle('');
      setBizId('');
      setContent('');
      const recRes = await api.esignRecords(keyword);
      setRecords(recRes.records || []);
    } catch (error: any) {
      toast(error?.message || '签署失败', 'error');
    } finally {
      setSigning(false);
    }
  };

  const verify = async (record: EsignRecord) => {
    setVerifyingId(record.id);
    try {
      const res = await api.esignVerify({ recordId: record.id });
      setVerifyResult(res);
      toast(res.message || (res.valid ? '验签通过' : '验签失败'), res.valid ? 'success' : 'error');
    } catch (error: any) {
      toast(error?.message || '验签失败', 'error');
    } finally {
      setVerifyingId(null);
    }
  };

  const openRecord = async (record: EsignRecord) => {
    try {
      const res = await api.esignRecord(record.id);
      setViewing(res.record || record);
      setVerifyResult(null);
    } catch (error: any) {
      toast(error?.message || '加载文档失败', 'error');
    }
  };

  const sealOf = (record: EsignRecord) => seals.find((s) => s.id === record.sealId);

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">电子签章</h1>
          <div className="page-desc">印章管理、文档签署、哈希验签与存证链锚定</div>
        </div>
        <div className="row">
          <button className="btn" onClick={() => load()} disabled={loading}>
            <RefreshCw size={14} /> 刷新
          </button>
        </div>
      </div>

      <div className="tabs mb-16">
        <button className={`tab ${tab === 'sign' ? 'active' : ''}`} onClick={() => setTab('sign')}>
          <FileSignature size={14} /> 发起签署
        </button>
        <button className={`tab ${tab === 'seals' ? 'active' : ''}`} onClick={() => setTab('seals')}>
          <Stamp size={14} /> 印章管理
        </button>
        <button className={`tab ${tab === 'records' ? 'active' : ''}`} onClick={() => setTab('records')}>
          <ShieldCheck size={14} /> 签署记录
        </button>
      </div>

      {tab === 'sign' && (
        <div className="grid-2" style={{ alignItems: 'start' }}>
          <div className="card">
            <div className="card-header">
              <div className="card-title">
                <FileSignature size={15} /> 签署文档
              </div>
              <span className="badge badge-gray">SHA-256 内容哈希 + 签章绑定</span>
            </div>
            <div className="card-body stack">
              <Field label="文档标题" required error={signErrors.title}>
                <input
                  className={`input${signErrors.title ? ' is-invalid' : ''}`}
                  value={title}
                  maxLength={120}
                  aria-invalid={!!signErrors.title}
                  onChange={(e) => {
                    setTitle(e.target.value);
                    if (signErrors.title) setSignErrors((prev) => ({ ...prev, title: '' }));
                  }}
                  placeholder="例如：2026 年度办公用品采购合同"
                />
              </Field>
              <div className="field-row">
                <div className="field" style={{ flex: 1 }}>
                  <label className="field-label">文档类型</label>
                  <select className="select" value={docType} onChange={(e) => setDocType(e.target.value)}>
                    {DOC_TYPES.map((d) => (
                      <option key={d.value} value={d.value}>
                        {d.label}
                      </option>
                    ))}
                  </select>
                </div>
                <Field label="关联流程 ID（可选）" error={signErrors.bizId} style={{ flex: 1 }}>
                  <input
                    className={`input${signErrors.bizId ? ' is-invalid' : ''}`}
                    value={bizId}
                    aria-invalid={!!signErrors.bizId}
                    onChange={(e) => {
                      setBizId(e.target.value);
                      if (signErrors.bizId) setSignErrors((prev) => ({ ...prev, bizId: '' }));
                    }}
                    placeholder="例如 12"
                  />
                </Field>
              </div>
              <Field label="文档正文" required error={signErrors.content}>
                <textarea
                  className={`textarea${signErrors.content ? ' is-invalid' : ''}`}
                  rows={9}
                  value={content}
                  aria-invalid={!!signErrors.content}
                  onChange={(e) => {
                    setContent(e.target.value);
                    if (signErrors.content) setSignErrors((prev) => ({ ...prev, content: '' }));
                  }}
                  placeholder="粘贴或输入待签署的合同/公文正文内容..."
                />
              </Field>
              <Field label="选择印章" required error={signErrors.sealId}>
                <select
                  className={`select${signErrors.sealId ? ' is-invalid' : ''}`}
                  value={sealId}
                  aria-invalid={!!signErrors.sealId}
                  onChange={(e) => {
                    setSealId(e.target.value);
                    if (signErrors.sealId) setSignErrors((prev) => ({ ...prev, sealId: '' }));
                  }}
                >
                  <option value="">请选择印章</option>
                  {seals.map((s) => (
                    <option key={s.id} value={s.id}>
                      {s.name}（{s.type} · {s.ownerName}）
                    </option>
                  ))}
                </select>
              </Field>
              <div className="row">
                <button className="btn btn-primary" onClick={sign} disabled={signing}>
                  {signing ? <Loader2 size={14} className="spin" /> : <Stamp size={14} />} 立即签署
                </button>
                <span className="muted" style={{ fontSize: 12 }}>
                  签署后将生成验签码并写入数据存证链
                </span>
              </div>
            </div>
          </div>

          <div className="card">
            <div className="card-header">
              <div className="card-title">
                <BadgeCheck size={15} /> 签署结果
              </div>
            </div>
            <div className="card-body">
              {!signed ? (
                <div className="empty">
                  <div className="empty-icon">
                    <Stamp size={26} />
                  </div>
                  <div className="empty-title">尚未签署</div>
                  <div className="empty-desc">在左侧填写文档并选择印章，签署结果会显示在这里</div>
                </div>
              ) : (
                <div className="stack">
                  <div className="row" style={{ justifyContent: 'space-between' }}>
                    <div>
                      <div style={{ fontWeight: 600 }}>{signed.title}</div>
                      <div className="muted" style={{ fontSize: 12 }}>
                        {signed.signerName} · {signed.createdAt}
                      </div>
                    </div>
                    <SealStamp name={signed.sealName || '印章'} color={sealOf(signed)?.color || '#c0392b'} size={84} />
                  </div>
                  <div className="card" style={{ padding: 12, background: 'var(--bg-inset)', border: '1px solid var(--border)' }}>
                    <div className="muted" style={{ fontSize: 12 }}>验签码</div>
                    <div style={{ fontSize: 22, fontWeight: 700, letterSpacing: 2 }}>{signed.verifyCode}</div>
                    <div className="muted" style={{ fontSize: 11, wordBreak: 'break-all', marginTop: 6 }}>
                      内容哈希：{signed.contentHash}
                    </div>
                    <div className="muted" style={{ fontSize: 11, wordBreak: 'break-all', marginTop: 4 }}>
                      签章签名：{signed.signature}
                    </div>
                  </div>
                  <div className="row">
                    <button className="btn" onClick={() => openRecord(signed)}>
                      查看签署文档
                    </button>
                    <button className="btn" onClick={() => verify(signed)} disabled={verifyingId === signed.id}>
                      {verifyingId === signed.id ? <Loader2 size={14} className="spin" /> : <ShieldCheck size={14} />} 验签
                    </button>
                  </div>
                  {verifyResult && (
                    <div className={`badge ${verifyResult.valid ? 'badge-green' : 'badge-red'}`} style={{ whiteSpace: 'normal', padding: '8px 10px' }}>
                      {verifyResult.valid ? <ShieldCheck size={14} /> : <ShieldAlert size={14} />} {verifyResult.message}
                    </div>
                  )}
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      {tab === 'seals' && (
        <div className="grid-2" style={{ alignItems: 'start' }}>
          <div className="card">
            <div className="card-header">
              <div className="card-title">
                <Stamp size={15} /> 印章列表
              </div>
              <span className="badge badge-gray">{seals.length} 枚</span>
            </div>
            <div className="card-body stack">
              {loading ? (
                <div className="empty">
                  <Loader2 size={22} className="spin" />
                </div>
              ) : seals.length === 0 ? (
                <div className="empty">
                  <div className="empty-title">暂无印章</div>
                  <div className="empty-desc">在右侧新增组织印章或个人签名</div>
                </div>
              ) : (
                seals.map((seal) => (
                  <div key={seal.id} className="row" style={{ justifyContent: 'space-between', padding: '8px 0', borderBottom: '1px solid var(--border, #e5e7eb)' }}>
                    <div className="row" style={{ gap: 12 }}>
                      <SealStamp name={seal.name} color={seal.color} size={56} />
                      <div>
                        <div style={{ fontWeight: 600 }}>{seal.name}</div>
                        <div className="muted" style={{ fontSize: 12 }}>
                          {seal.type} · {seal.ownerName} · {seal.createdAt}
                        </div>
                      </div>
                    </div>
                    <button className="btn btn-ghost btn-sm" onClick={() => removeSeal(seal)} title="删除印章">
                      <Trash2 size={14} />
                    </button>
                  </div>
                ))
              )}
            </div>
          </div>

          <div className="card">
            <div className="card-header">
              <div className="card-title">
                <Plus size={15} /> 新增印章
              </div>
            </div>
            <div className="card-body stack">
              <Field label="印章名称" required error={sealErrors.name}>
                <input
                  className={`input${sealErrors.name ? ' is-invalid' : ''}`}
                  value={sealName}
                  maxLength={40}
                  aria-invalid={!!sealErrors.name}
                  onChange={(e) => {
                    setSealName(e.target.value);
                    if (sealErrors.name) setSealErrors({});
                  }}
                  placeholder="例如：合同专用章（二）"
                />
              </Field>
              <div className="field-row">
                <div className="field" style={{ flex: 1 }}>
                  <label className="field-label">印章类型</label>
                  <select className="select" value={sealType} onChange={(e) => setSealType(e.target.value)}>
                    {SEAL_TYPES.map((t) => (
                      <option key={t} value={t}>
                        {t}
                      </option>
                    ))}
                  </select>
                </div>
                <div className="field" style={{ flex: 1 }}>
                  <label className="field-label">印章颜色</label>
                  <input className="input" type="color" value={sealColor} onChange={(e) => setSealColor(e.target.value)} style={{ height: 38, padding: 4 }} />
                </div>
              </div>
              <label className="row" style={{ gap: 8, fontSize: 13 }}>
                <input type="checkbox" checked={sealPersonal} onChange={(e) => setSealPersonal(e.target.checked)} />
                作为个人签名（仅本人可用）
              </label>
              <div className="row">
                <button className="btn btn-primary" onClick={createSeal} disabled={sealSaving}>
                  {sealSaving ? <Loader2 size={14} className="spin" /> : <Plus size={14} />} 创建印章
                </button>
              </div>
              <div className="muted" style={{ fontSize: 12 }}>
                自研签章采用 SHA-256 内容哈希 + 签章绑定签名，并写入数据存证链；生产环境可对接第三方 CA / 电子签章平台。
              </div>
            </div>
          </div>
        </div>
      )}

      {tab === 'records' && (
        <div className="card">
          <div className="card-header">
            <div className="card-title">
              <ShieldCheck size={15} /> 签署记录
            </div>
            <div className="row">
              <input
                className="input"
                style={{ width: 220 }}
                placeholder="搜索标题 / 签署人 / 验签码"
                value={keyword}
                onChange={(e) => setKeyword(e.target.value)}
              />
            </div>
          </div>
          <div className="card-body stack">
            {loading ? (
              <div className="empty">
                <Loader2 size={22} className="spin" />
              </div>
            ) : records.length === 0 ? (
              <div className="empty">
                <div className="empty-icon">
                  <FileSignature size={26} />
                </div>
                <div className="empty-title">暂无签署记录</div>
                <div className="empty-desc">发起签署后可在此查看记录并验签</div>
              </div>
            ) : (
              records.map((record) => (
                <div key={record.id} className="row" style={{ justifyContent: 'space-between', padding: '10px 0', borderBottom: '1px solid var(--border, #e5e7eb)', alignItems: 'flex-start' }}>
                  <div style={{ flex: 1 }}>
                    <div className="row" style={{ gap: 8 }}>
                      <span style={{ fontWeight: 600 }}>{record.title}</span>
                      <span className="badge badge-green">已签署</span>
                      <span className="badge badge-gray">{record.sealName}</span>
                    </div>
                    <div className="muted" style={{ fontSize: 12, marginTop: 4 }}>
                      签署人：{record.signerName} · 时间：{record.createdAt} · 验签码：{record.verifyCode}
                    </div>
                    <div className="muted" style={{ fontSize: 11, marginTop: 2, wordBreak: 'break-all' }}>
                      哈希：{record.contentHash}
                    </div>
                  </div>
                  <div className="row">
                    <button className="btn btn-sm" onClick={() => openRecord(record)}>
                      查看文档
                    </button>
                    <button className="btn btn-sm" onClick={() => verify(record)} disabled={verifyingId === record.id}>
                      {verifyingId === record.id ? <Loader2 size={13} className="spin" /> : <ShieldCheck size={13} />} 验签
                    </button>
                  </div>
                </div>
              ))
            )}
          </div>
        </div>
      )}

      {viewing && (
        <Modal title={`签署文档 · ${viewing.title}`} onClose={() => setViewing(null)} width={720}>
          <div className="stack">
            <div className="card" style={{ padding: 24, background: 'var(--bg-elevated)', color: 'var(--text)', position: 'relative', minHeight: 240 }}>
              <h3 style={{ marginTop: 0 }}>{viewing.title}</h3>
              <div style={{ whiteSpace: 'pre-wrap', lineHeight: 1.8, fontSize: 14 }}>{viewing.content}</div>
              <div style={{ display: 'flex', justifyContent: 'flex-end', alignItems: 'flex-end', gap: 24, marginTop: 32 }}>
                <div style={{ textAlign: 'right', fontSize: 12 }}>
                  <div>签署人：{viewing.signerName}</div>
                  <div>签署时间：{viewing.createdAt}</div>
                  <div>验签码：{viewing.verifyCode}</div>
                </div>
                <SealStamp name={viewing.sealName || '印章'} color={sealOf(viewing)?.color || '#c0392b'} size={110} />
              </div>
            </div>
            <div className="muted" style={{ fontSize: 11, wordBreak: 'break-all' }}>
              内容哈希：{viewing.contentHash}
              <br />
              签章签名：{viewing.signature}
            </div>
            <div className="row">
              <button className="btn btn-primary" onClick={() => verify(viewing)} disabled={verifyingId === viewing.id}>
                {verifyingId === viewing.id ? <Loader2 size={14} className="spin" /> : <ShieldCheck size={14} />} 验签
              </button>
              <button className="btn" onClick={() => window.print()}>
                打印 / 另存为 PDF
              </button>
              <button className="btn btn-ghost" onClick={() => setViewing(null)}>
                关闭
              </button>
            </div>
            {verifyResult && (
              <div className={`badge ${verifyResult.valid ? 'badge-green' : 'badge-red'}`} style={{ whiteSpace: 'normal', padding: '8px 10px' }}>
                {verifyResult.valid ? <ShieldCheck size={14} /> : <ShieldAlert size={14} />} {verifyResult.message}
              </div>
            )}
          </div>
        </Modal>
      )}
    </div>
  );
}
