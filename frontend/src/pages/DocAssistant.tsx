import { useCallback, useEffect, useState } from 'react';
import { AlertTriangle, Check, Copy, FileText, Loader2, Plus, Scale, Search, ShieldAlert, Sparkles, Trash2 } from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Field } from '../components/Field';
import { hasErrors, type FieldErrors } from '../utils/validate';
import type { ContractReviewResult, SensitiveCheckResult } from '../types';

const OFFICIAL_TYPES = ['决议', '决定', '命令', '公报', '公告', '通告', '意见', '通知', '通报', '报告', '请示', '批复', '议案', '函', '纪要'];

const RISK_BADGE: Record<string, string> = {
  高: 'badge-red',
  中: 'badge-yellow',
  低: 'badge-gray',
};

const ELEMENT_LABELS: Record<string, string> = {
  partyA: '甲方',
  partyB: '乙方',
  subject: '标的',
  amount: '金额',
  term: '期限',
  signingDate: '签订日期',
};

export function DocAssistant() {
  const { toast } = useToast();
  const [tab, setTab] = useState<'official' | 'contract' | 'words'>('official');

  const [docType, setDocType] = useState('通知');
  const [prompt, setPrompt] = useState('');
  const [tone, setTone] = useState('正式');
  const [draft, setDraft] = useState('');
  const [drafting, setDrafting] = useState(false);
  const [draftSource, setDraftSource] = useState('');
  const [checking, setChecking] = useState(false);
  const [checkResult, setCheckResult] = useState<SensitiveCheckResult | null>(null);

  const [contractText, setContractText] = useState('');
  const [reviewing, setReviewing] = useState(false);
  const [review, setReview] = useState<ContractReviewResult | null>(null);

  const [words, setWords] = useState<{ id: number; word: string; category: string }[]>([]);
  const [newWord, setNewWord] = useState('');
  const [newCategory, setNewCategory] = useState('');
  const [errors, setErrors] = useState<FieldErrors>({});

  const loadWords = useCallback(async () => {
    try {
      const response = await api.sensitiveWords();
      setWords(response.words || []);
    } catch (error: any) {
      toast(error?.message || '加载敏感词失败', 'error');
    }
  }, [toast]);

  useEffect(() => {
    if (tab === 'words') {
      loadWords();
    }
  }, [tab, loadWords]);

  const generateDraft = async () => {
    if (drafting) return;
    if (!prompt.trim()) {
      setErrors({ prompt: '请填写公文主题或要点' });
      return;
    }
    setErrors({});
    setDrafting(true);
    try {
      const response = await api.aiWrite({
        scene: 'official',
        prompt: `文种：${docType}；要点：${prompt.trim()}`,
        tone,
      });
      if (!response.success || !response.text) {
        toast(response.message || '生成失败', 'error');
        return;
      }
      setDraft(response.text.trim());
      setDraftSource(response.generatedBy === 'ai' ? 'AI 生成' : '模板生成');
      setCheckResult(null);
      toast(response.generatedBy === 'ai' ? 'AI 已生成公文初稿' : '已生成公文模板', 'success');
    } catch (error: any) {
      toast(error?.message || '生成失败', 'error');
    } finally {
      setDrafting(false);
    }
  };

  const runSensitiveCheck = async () => {
    if (checking) return;
    if (!draft.trim()) {
      toast('请先生成或填写公文内容', 'error');
      return;
    }
    setChecking(true);
    try {
      const response = await api.sensitiveCheck(draft);
      if (!response.success) {
        toast(response.message || '检测失败', 'error');
        return;
      }
      setCheckResult(response);
      toast(response.total === 0 ? '未发现敏感词' : `发现 ${response.total} 处敏感词`, response.total === 0 ? 'success' : 'error');
    } catch (error: any) {
      toast(error?.message || '检测失败', 'error');
    } finally {
      setChecking(false);
    }
  };

  const copyDraft = async () => {
    if (!draft.trim()) return;
    try {
      await navigator.clipboard.writeText(draft);
      toast('已复制到剪贴板', 'success');
    } catch {
      toast('复制失败，请手动选择复制', 'error');
    }
  };

  const runContractReview = async () => {
    if (reviewing) return;
    if (contractText.trim().length < 20) {
      setErrors({ contractText: '请粘贴完整合同文本（至少 20 字）' });
      return;
    }
    setErrors({});
    setReviewing(true);
    try {
      const response = await api.contractReview(contractText.trim());
      if (!response.success) {
        toast(response.message || '审查失败', 'error');
        return;
      }
      setReview(response);
      toast(response.generatedBy === 'ai' ? 'AI 审查完成' : '规则审查完成', 'success');
    } catch (error: any) {
      toast(error?.message || '审查失败', 'error');
    } finally {
      setReviewing(false);
    }
  };

  const addWord = async () => {
    if (!newWord.trim()) {
      toast('请填写敏感词', 'error');
      return;
    }
    try {
      const response = await api.addSensitiveWord({ word: newWord.trim(), category: newCategory.trim() || undefined });
      if (!response.success) {
        toast(response.message || '添加失败', 'error');
        return;
      }
      toast(response.message || '已添加', 'success');
      setNewWord('');
      setNewCategory('');
      await loadWords();
    } catch (error: any) {
      toast(error?.message || '添加失败', 'error');
    }
  };

  const removeWord = async (id: number) => {
    try {
      const response = await api.deleteSensitiveWord(id);
      if (!response.success) {
        toast(response.message || '删除失败', 'error');
        return;
      }
      await loadWords();
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">公文与合同助手</h1>
          <div className="page-desc">公文拟稿、敏感词检测、合同要素抽取与风险审查</div>
        </div>
      </div>

      <div className="tabs">
        <button className={`tab ${tab === 'official' ? 'active' : ''}`} onClick={() => setTab('official')}>
          <FileText size={13} /> 公文拟稿
        </button>
        <button className={`tab ${tab === 'contract' ? 'active' : ''}`} onClick={() => setTab('contract')}>
          <Scale size={13} /> 合同审查
        </button>
        <button className={`tab ${tab === 'words' ? 'active' : ''}`} onClick={() => setTab('words')}>
          <ShieldAlert size={13} /> 敏感词库
        </button>
      </div>

      {tab === 'official' && (
        <div className="stack">
          <div className="card" style={{ marginBottom: 0 }}>
            <div className="card-header">
              <div className="card-title">公文拟稿</div>
              <span className="badge badge-gray">15 种国标文种</span>
            </div>
            <div className="card-body stack">
              <div className="row" style={{ gap: 8 }}>
                <div className="field" style={{ flex: 1 }}>
                  <label className="field-label">文种</label>
                  <select className="select" value={docType} onChange={(event) => setDocType(event.target.value)}>
                    {OFFICIAL_TYPES.map((type) => (
                      <option key={type} value={type}>
                        {type}
                      </option>
                    ))}
                  </select>
                </div>
                <div className="field" style={{ flex: 1 }}>
                  <label className="field-label">语气</label>
                  <select className="select" value={tone} onChange={(event) => setTone(event.target.value)}>
                    <option value="正式">正式</option>
                    <option value="庄重">庄重</option>
                    <option value="简洁">简洁</option>
                  </select>
                </div>
              </div>
              <Field label="主题与要点" required error={errors.prompt}>
                <textarea
                  className={`textarea${errors.prompt ? ' is-invalid' : ''}`}
                  rows={3}
                  placeholder="例如：关于开展 2026 年度工作总结的通知，要求各部门 12 月 31 日前提交总结材料"
                  value={prompt}
                  aria-invalid={!!errors.prompt}
                  onChange={(event) => {
                    setPrompt(event.target.value);
                    if (errors.prompt) setErrors((prev) => ({ ...prev, prompt: '' }));
                  }}
                />
              </Field>
              <div className="row">
                <button className="btn btn-primary" onClick={generateDraft} disabled={drafting}>
                  {drafting ? <Loader2 size={14} className="spin" /> : <Sparkles size={14} />}
                  {drafting ? '拟稿中...' : 'AI 拟稿'}
                </button>
                <button className="btn" onClick={runSensitiveCheck} disabled={checking || !draft.trim()}>
                  {checking ? <Loader2 size={14} className="spin" /> : <Search size={14} />}
                  {checking ? '检测中...' : '敏感词检测'}
                </button>
                <button className="btn" onClick={copyDraft} disabled={!draft.trim()}>
                  <Copy size={14} /> 复制
                </button>
                {draftSource && <span className="badge badge-purple">{draftSource}</span>}
              </div>
            </div>
          </div>

          {checkResult && (
            <div className="card" style={{ marginBottom: 0 }}>
              <div className="card-header">
                <div className="card-title">
                  <ShieldAlert size={15} /> 敏感词检测结果
                </div>
                <span className={`badge ${checkResult.total === 0 ? 'badge-green' : 'badge-red'}`}>
                  {checkResult.total === 0 ? '未发现敏感词' : `发现 ${checkResult.total} 处`}
                </span>
              </div>
              <div className="card-body">
                {checkResult.hits.length === 0 ? (
                  <div className="muted">文本未命中敏感词库，可以放心使用。</div>
                ) : (
                  <div className="stack" style={{ gap: 8 }}>
                    {checkResult.hits.map((hit) => (
                      <div className="reminder-item reminder-warning" key={hit.word} style={{ cursor: 'default' }}>
                        <div>
                          <div className="reminder-title">
                            {hit.word}
                            <span className="badge badge-gray">{hit.category}</span>
                            <span className="badge badge-red">{hit.count} 处</span>
                          </div>
                          <div className="reminder-desc">{hit.contexts.join(' / ')}</div>
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          )}

          <div className="card" style={{ marginBottom: 0 }}>
            <div className="card-header">
              <div className="card-title">公文正文（可编辑）</div>
            </div>
            <div className="card-body">
              <textarea
                className="textarea"
                rows={14}
                placeholder="AI 拟稿结果会显示在这里，也可以直接粘贴已有公文进行敏感词检测"
                value={draft}
                onChange={(event) => setDraft(event.target.value)}
              />
            </div>
          </div>
        </div>
      )}

      {tab === 'contract' && (
        <div className="stack">
          <div className="card" style={{ marginBottom: 0 }}>
            <div className="card-header">
              <div className="card-title">合同文本</div>
              <span className="badge badge-gray">要素抽取 + 风险审查</span>
            </div>
            <div className="card-body stack">
              <Field label="合同文本" required error={errors.contractText} hint="至少 20 个字，包含甲乙方、标的、金额、期限等要素可获得更准确的审查结果">
                <textarea
                  className={`textarea${errors.contractText ? ' is-invalid' : ''}`}
                  rows={10}
                  placeholder="粘贴合同全文，例如：甲方：某某科技有限公司；乙方：某某服务有限公司；合同金额：人民币 100000 元；服务期限：2026-01-01 至 2026-12-31……"
                  value={contractText}
                  aria-invalid={!!errors.contractText}
                  onChange={(event) => {
                    setContractText(event.target.value);
                    if (errors.contractText) setErrors((prev) => ({ ...prev, contractText: '' }));
                  }}
                />
              </Field>
              <div className="row">
                <button className="btn btn-primary" onClick={runContractReview} disabled={reviewing}>
                  {reviewing ? <Loader2 size={14} className="spin" /> : <Scale size={14} />}
                  {reviewing ? '审查中...' : 'AI 审查合同'}
                </button>
                {review && <span className={`badge ${review.generatedBy === 'ai' ? 'badge-purple' : 'badge-gray'}`}>{review.generatedBy === 'ai' ? 'AI 审查' : '规则审查'}</span>}
              </div>
            </div>
          </div>

          {review?.success && (
            <>
              <div className="card" style={{ marginBottom: 0 }}>
                <div className="card-header">
                  <div className="card-title">审查结论</div>
                  <span className={`badge ${review.recommendation === '建议签署' ? 'badge-green' : review.recommendation === '建议不签署' ? 'badge-red' : 'badge-yellow'}`}>
                    {review.recommendation}
                  </span>
                </div>
                <div className="card-body">
                  <div className="list-desc">{review.summary}</div>
                </div>
              </div>

              <div className="card" style={{ marginBottom: 0 }}>
                <div className="card-header">
                  <div className="card-title">合同要素</div>
                </div>
                <div className="card-body">
                  <div className="smart-form-grid">
                    {Object.keys(ELEMENT_LABELS).map((key) => (
                      <div className="field" key={key}>
                        <label className="field-label">{ELEMENT_LABELS[key]}</label>
                        <div className="confirm-summary" style={{ marginBottom: 0 }}>
                          {(review.elements && review.elements[key]) || '未识别'}
                        </div>
                      </div>
                    ))}
                  </div>
                </div>
              </div>

              <div className="card" style={{ marginBottom: 0 }}>
                <div className="card-header">
                  <div className="card-title">
                    <AlertTriangle size={15} /> 风险点
                  </div>
                  <span className="badge badge-gray">{review.risks?.length || 0} 项</span>
                </div>
                <div className="card-body">
                  {!review.risks?.length ? (
                    <div className="muted">未发现明显风险点</div>
                  ) : (
                    <div className="stack" style={{ gap: 8 }}>
                      {review.risks.map((risk, index) => (
                        <div className="reminder-item reminder-warning" key={index} style={{ cursor: 'default' }}>
                          <div>
                            <div className="reminder-title">
                              <span className={`badge ${RISK_BADGE[risk.level] || 'badge-gray'}`}>{risk.level}风险</span>
                              {risk.issue}
                            </div>
                            <div className="reminder-desc">条款：{risk.clause}</div>
                            <div className="reminder-desc">建议：{risk.suggestion}</div>
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </div>
            </>
          )}
        </div>
      )}

      {tab === 'words' && (
        <div className="stack">
          <div className="card" style={{ marginBottom: 0 }}>
            <div className="card-header">
              <div className="card-title">新增敏感词</div>
            </div>
            <div className="card-body row" style={{ gap: 8 }}>
              <input className="input" style={{ flex: 1 }} placeholder="敏感词" value={newWord} onChange={(event) => setNewWord(event.target.value)} />
              <input className="input" style={{ flex: 1 }} placeholder="分类（可选，例如：涉密 / 合规）" value={newCategory} onChange={(event) => setNewCategory(event.target.value)} />
              <button className="btn btn-primary" onClick={addWord}>
                <Plus size={14} /> 添加
              </button>
            </div>
          </div>
          <div className="card" style={{ marginBottom: 0 }}>
            <div className="card-header">
              <div className="card-title">敏感词库</div>
              <span className="badge badge-gray">{words.length} 个</span>
            </div>
            <div className="card-body">
              {words.length === 0 ? (
                <div className="muted">暂无敏感词</div>
              ) : (
                <div className="stack" style={{ gap: 8 }}>
                  {words.map((item) => (
                    <div className="reminder-item reminder-info" key={item.id} style={{ cursor: 'default' }}>
                      <div>
                        <div className="reminder-title">
                          {item.word}
                          <span className="badge badge-gray">{item.category}</span>
                        </div>
                      </div>
                      <button className="btn btn-sm btn-ghost" onClick={() => removeWord(item.id)}>
                        <Trash2 size={13} /> 删除
                      </button>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
