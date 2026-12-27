import { useCallback, useEffect, useState } from 'react';
import {
  AlertTriangle,
  BarChart3,
  CheckCircle2,
  FileSearch,
  Loader2,
  Plus,
  ReceiptText,
  RefreshCw,
  ScanLine,
  ShieldCheck,
  Trash2,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Field } from '../components/Field';
import { hasErrors, type FieldErrors } from '../utils/validate';
import type { ExpenseCheckResult, ExpensePolicy, ExpenseStats, InvoiceRecord } from '../types';

const CATEGORIES = ['差旅住宿', '差旅交通', '业务招待', '办公采购', '交通费', '通讯费', '培训费', '其他'];

const SAMPLE_TEXT = `增值税电子普通发票
发票代码：031002300111
发票号码：12345678
开票日期：2026年12月20日
购买方名称：星辰科技有限公司
销售方名称：锦江之星酒店
货物或应税劳务名称：差旅住宿
价税合计（小写）：¥580.00`;

interface InvoiceDraft {
  invoiceNo: string;
  invoiceCode: string;
  amount: string;
  invoiceDate: string;
  seller: string;
  buyer: string;
  category: string;
}

const EMPTY_DRAFT: InvoiceDraft = {
  invoiceNo: '',
  invoiceCode: '',
  amount: '',
  invoiceDate: '',
  seller: '',
  buyer: '',
  category: '其他',
};

function money(value: number) {
  return `¥${Number(value || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
}

export function ExpenseControl() {
  const { toast } = useToast();
  const [tab, setTab] = useState<'ocr' | 'invoices' | 'policies' | 'stats'>('ocr');
  const [loading, setLoading] = useState(true);

  const [ocrText, setOcrText] = useState('');
  const [parsing, setParsing] = useState(false);
  const [draft, setDraft] = useState<InvoiceDraft>(EMPTY_DRAFT);
  const [checkNos, setCheckNos] = useState('');
  const [checking, setChecking] = useState(false);
  const [checkResult, setCheckResult] = useState<ExpenseCheckResult | null>(null);
  const [savingInvoice, setSavingInvoice] = useState(false);
  const [invoiceErrors, setInvoiceErrors] = useState<FieldErrors>({});

  const [invoices, setInvoices] = useState<InvoiceRecord[]>([]);
  const [keyword, setKeyword] = useState('');

  const [policies, setPolicies] = useState<ExpensePolicy[]>([]);
  const [policyName, setPolicyName] = useState('');
  const [policyCategory, setPolicyCategory] = useState('');
  const [policyLimit, setPolicyLimit] = useState('');
  const [policyPeriod, setPolicyPeriod] = useState('single');
  const [policySaving, setPolicySaving] = useState(false);
  const [policyErrors, setPolicyErrors] = useState<FieldErrors>({});

  const updateDraft = (patch: Partial<InvoiceDraft>) => {
    setDraft((prev) => ({ ...prev, ...patch }));
    const keys = Object.keys(patch) as (keyof InvoiceDraft)[];
    if (keys.some((key) => invoiceErrors[key])) {
      setInvoiceErrors((prev) => {
        const next = { ...prev };
        keys.forEach((key) => delete next[key]);
        return next;
      });
    }
  };

  const [stats, setStats] = useState<ExpenseStats | null>(null);

  const loadInvoices = useCallback(async (kw?: string) => {
    const res = await api.expenseInvoices(kw ?? keyword);
    setInvoices(res.invoices || []);
  }, [keyword]);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [invRes, polRes, statRes] = await Promise.all([
        api.expenseInvoices(keyword),
        api.expensePolicies(),
        api.expenseStats(),
      ]);
      setInvoices(invRes.invoices || []);
      setPolicies(polRes.policies || []);
      setStats(statRes);
    } catch (error: any) {
      toast(error?.message || '加载费控数据失败', 'error');
    } finally {
      setLoading(false);
    }
  }, [toast, keyword]);

  useEffect(() => {
    load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const parse = async () => {
    if (parsing) return;
    if (!ocrText.trim()) {
      toast('请粘贴发票文本内容', 'error');
      return;
    }
    setParsing(true);
    try {
      const res = await api.expenseOcr(ocrText);
      setDraft({
        invoiceNo: res.invoiceNo || '',
        invoiceCode: res.invoiceCode || '',
        amount: res.amount ? String(res.amount) : '',
        invoiceDate: res.invoiceDate || '',
        seller: res.seller || '',
        buyer: res.buyer || '',
        category: res.category || '其他',
      });
      setInvoiceErrors({});
      if (res.invoiceNo || res.amount) {
        setCheckNos(res.invoiceNo || '');
        toast('发票信息识别完成，请核对后保存', 'success');
      } else {
        toast('未识别到发票号码或金额，请检查文本格式', 'error');
      }
    } catch (error: any) {
      toast(error?.message || '识别失败', 'error');
    } finally {
      setParsing(false);
    }
  };

  const check = async () => {
    if (checking) return;
    setChecking(true);
    try {
      const nos = checkNos
        .split(/[,，\s]+/)
        .map((s) => s.trim())
        .filter(Boolean);
      const res = await api.expenseCheck({
        amount: Number(draft.amount || 0),
        category: draft.category,
        invoiceNos: nos,
      });
      setCheckResult(res);
      toast(res.passed ? '费控校验通过' : `费控校验发现 ${res.violations.length} 项风险`, res.passed ? 'success' : 'error');
    } catch (error: any) {
      toast(error?.message || '校验失败', 'error');
    } finally {
      setChecking(false);
    }
  };

  const saveInvoice = async () => {
    if (savingInvoice) return;
    const nextErrors: FieldErrors = {};
    if (!draft.invoiceNo.trim()) {
      nextErrors.invoiceNo = '请填写发票号码';
    }
    if (!draft.amount || Number(draft.amount) <= 0) {
      nextErrors.amount = '请填写大于 0 的发票金额';
    }
    if (!draft.invoiceDate.trim()) {
      nextErrors.invoiceDate = '请选择开票日期';
    } else if (!/^\d{4}-\d{2}-\d{2}$/.test(draft.invoiceDate.trim())) {
      nextErrors.invoiceDate = '开票日期格式应为 yyyy-MM-dd';
    }
    setInvoiceErrors(nextErrors);
    if (hasErrors(nextErrors)) {
      return;
    }
    setSavingInvoice(true);
    try {
      const res = await api.recordInvoices({
        invoices: [
          {
            invoiceNo: draft.invoiceNo.trim(),
            invoiceCode: draft.invoiceCode.trim(),
            amount: Number(draft.amount),
            invoiceDate: draft.invoiceDate.trim(),
            seller: draft.seller.trim(),
            buyer: draft.buyer.trim(),
            category: draft.category,
            source: 'text',
          },
        ],
        source: 'text',
      });
      if (!res.success) {
        toast('保存失败', 'error');
        return;
      }
      toast('发票已登记到台账', 'success');
      setDraft(EMPTY_DRAFT);
      setOcrText('');
      setCheckResult(null);
      setCheckNos('');
      await Promise.all([loadInvoices(), api.expenseStats().then(setStats)]);
    } catch (error: any) {
      toast(error?.message || '保存失败', 'error');
    } finally {
      setSavingInvoice(false);
    }
  };

  const savePolicy = async () => {
    if (policySaving) return;
    const nextErrors: FieldErrors = {};
    if (!policyName.trim()) {
      nextErrors.name = '请填写规则名称';
    }
    if (!policyLimit || Number(policyLimit) <= 0) {
      nextErrors.limit = '请填写大于 0 的限额';
    }
    setPolicyErrors(nextErrors);
    if (hasErrors(nextErrors)) {
      return;
    }
    setPolicySaving(true);
    try {
      const res = await api.saveExpensePolicy({
        name: policyName.trim(),
        category: policyCategory.trim(),
        limitAmount: Number(policyLimit),
        period: policyPeriod,
      });
      if (!res.success) {
        toast(res.message || '保存失败', 'error');
        return;
      }
      toast('费控规则已保存', 'success');
      setPolicies(res.policies || []);
      setPolicyName('');
      setPolicyCategory('');
      setPolicyLimit('');
      setPolicyPeriod('single');
    } catch (error: any) {
      toast(error?.message || '保存失败', 'error');
    } finally {
      setPolicySaving(false);
    }
  };

  const removePolicy = async (policy: ExpensePolicy) => {
    if (!window.confirm(`确定删除费控规则「${policy.name}」吗？`)) return;
    try {
      const res = await api.deleteExpensePolicy(policy.id);
      setPolicies(res.policies || []);
      toast('规则已删除', 'success');
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const maxCategory = Math.max(1, ...(stats?.byCategory || []).map((c) => c.total));
  const maxDept = Math.max(1, ...(stats?.byDept || []).map((d) => d.total));

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">费控中心</h1>
          <div className="page-desc">发票识别、发票台账、费控规则与月度费用分析</div>
        </div>
        <div className="row">
          <button className="btn" onClick={() => load()} disabled={loading}>
            <RefreshCw size={14} /> 刷新
          </button>
        </div>
      </div>

      <div className="tabs mb-16">
        <button className={`tab ${tab === 'ocr' ? 'active' : ''}`} onClick={() => setTab('ocr')}>
          <ScanLine size={14} /> 发票识别
        </button>
        <button className={`tab ${tab === 'invoices' ? 'active' : ''}`} onClick={() => setTab('invoices')}>
          <ReceiptText size={14} /> 发票台账
        </button>
        <button className={`tab ${tab === 'policies' ? 'active' : ''}`} onClick={() => setTab('policies')}>
          <ShieldCheck size={14} /> 费控规则
        </button>
        <button className={`tab ${tab === 'stats' ? 'active' : ''}`} onClick={() => setTab('stats')}>
          <BarChart3 size={14} /> 费用统计
        </button>
      </div>

      {tab === 'ocr' && (
        <div className="grid-2" style={{ alignItems: 'start' }}>
          <div className="card">
            <div className="card-header">
              <div className="card-title">
                <FileSearch size={15} /> 发票文本识别
              </div>
              <button className="btn btn-ghost btn-sm" onClick={() => setOcrText(SAMPLE_TEXT)}>
                填入示例
              </button>
            </div>
            <div className="card-body stack">
              <textarea
                className="textarea"
                rows={9}
                value={ocrText}
                onChange={(e) => setOcrText(e.target.value)}
                placeholder="粘贴发票文本内容（发票号码、发票代码、开票日期、购买方、销售方、金额等）..."
              />
              <div className="row">
                <button className="btn btn-primary" onClick={parse} disabled={parsing}>
                  {parsing ? <Loader2 size={14} className="spin" /> : <ScanLine size={14} />} 识别发票
                </button>
                <span className="muted" style={{ fontSize: 12 }}>
                  文本解析模式；可对接外部 OCR 服务识别图片后填入此处
                </span>
              </div>
              <div className="muted" style={{ fontSize: 12 }}>
                识别结果会自动填入右侧表单，可人工修正后保存到发票台账。
              </div>
            </div>
          </div>

          <div className="card">
            <div className="card-header">
              <div className="card-title">
                <ReceiptText size={15} /> 发票信息与费控校验
              </div>
            </div>
            <div className="card-body stack">
              <div className="field-row">
                <Field label="发票号码" required error={invoiceErrors.invoiceNo} style={{ flex: 1 }}>
                  <input
                    className={`input${invoiceErrors.invoiceNo ? ' is-invalid' : ''}`}
                    value={draft.invoiceNo}
                    aria-invalid={!!invoiceErrors.invoiceNo}
                    onChange={(e) => updateDraft({ invoiceNo: e.target.value })}
                  />
                </Field>
                <Field label="发票代码" style={{ flex: 1 }}>
                  <input className="input" value={draft.invoiceCode} onChange={(e) => updateDraft({ invoiceCode: e.target.value })} />
                </Field>
              </div>
              <div className="field-row">
                <Field label="金额（元）" required error={invoiceErrors.amount} style={{ flex: 1 }}>
                  <input
                    className={`input${invoiceErrors.amount ? ' is-invalid' : ''}`}
                    type="number"
                    min={0}
                    step={0.01}
                    value={draft.amount}
                    aria-invalid={!!invoiceErrors.amount}
                    onChange={(e) => updateDraft({ amount: e.target.value })}
                  />
                </Field>
                <Field label="开票日期" required error={invoiceErrors.invoiceDate} style={{ flex: 1 }}>
                  <input
                    className={`input${invoiceErrors.invoiceDate ? ' is-invalid' : ''}`}
                    type="date"
                    value={draft.invoiceDate}
                    aria-invalid={!!invoiceErrors.invoiceDate}
                    onChange={(e) => updateDraft({ invoiceDate: e.target.value })}
                  />
                </Field>
              </div>
              <div className="field-row">
                <div className="field" style={{ flex: 1 }}>
                  <label className="field-label">销售方</label>
                  <input className="input" value={draft.seller} onChange={(e) => updateDraft({ seller: e.target.value })} />
                </div>
                <div className="field" style={{ flex: 1 }}>
                  <label className="field-label">购买方</label>
                  <input className="input" value={draft.buyer} onChange={(e) => updateDraft({ buyer: e.target.value })} />
                </div>
              </div>
              <div className="field-row">
                <div className="field" style={{ flex: 1 }}>
                  <label className="field-label">费用类别</label>
                  <select className="select" value={draft.category} onChange={(e) => setDraft({ ...draft, category: e.target.value })}>
                    {CATEGORIES.map((c) => (
                      <option key={c} value={c}>
                        {c}
                      </option>
                    ))}
                  </select>
                </div>
                <div className="field" style={{ flex: 1 }}>
                  <label className="field-label">校验用发票号（多个逗号分隔）</label>
                  <input className="input" value={checkNos} onChange={(e) => setCheckNos(e.target.value)} placeholder="例如 12345678,12345679" />
                </div>
              </div>
              <div className="row">
                <button className="btn" onClick={check} disabled={checking}>
                  {checking ? <Loader2 size={14} className="spin" /> : <ShieldCheck size={14} />} 费控校验
                </button>
                <button className="btn btn-primary" onClick={saveInvoice} disabled={savingInvoice}>
                  {savingInvoice ? <Loader2 size={14} className="spin" /> : <Plus size={14} />} 保存到台账
                </button>
              </div>
              {checkResult && (
                <div className="stack" style={{ gap: 8 }}>
                  <div className={`badge ${checkResult.passed ? 'badge-green' : checkResult.level === '高风险' ? 'badge-red' : 'badge-yellow'}`}>
                    {checkResult.passed ? <CheckCircle2 size={13} /> : <AlertTriangle size={13} />} 校验结果：{checkResult.level}
                  </div>
                  {checkResult.violations.map((v, idx) => (
                    <div key={idx} className="row" style={{ gap: 8, alignItems: 'flex-start', fontSize: 13 }}>
                      <span className={`badge ${v.level === '高' ? 'badge-red' : v.level === '中' ? 'badge-yellow' : 'badge-gray'}`}>{v.level}</span>
                      <span>
                        <strong>{v.rule}</strong>：{v.message}
                      </span>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      {tab === 'invoices' && (
        <div className="card">
          <div className="card-header">
            <div className="card-title">
              <ReceiptText size={15} /> 发票台账
            </div>
            <div className="row">
              <input
                className="input"
                style={{ width: 220 }}
                placeholder="搜索发票号 / 销售方 / 类别"
                value={keyword}
                onChange={(e) => setKeyword(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter') loadInvoices(keyword);
                }}
              />
              <button className="btn btn-sm" onClick={() => loadInvoices(keyword)}>
                搜索
              </button>
            </div>
          </div>
          <div className="card-body stack">
            {loading ? (
              <div className="empty">
                <Loader2 size={22} className="spin" />
              </div>
            ) : invoices.length === 0 ? (
              <div className="empty">
                <div className="empty-icon">
                  <ReceiptText size={26} />
                </div>
                <div className="empty-title">暂无发票记录</div>
                <div className="empty-desc">在「发票识别」中识别并保存发票，或通过 AI 报销自动登记</div>
              </div>
            ) : (
              invoices.map((inv) => (
                <div key={inv.id} className="row" style={{ justifyContent: 'space-between', padding: '10px 0', borderBottom: '1px solid var(--border, #e5e7eb)' }}>
                  <div style={{ flex: 1 }}>
                    <div className="row" style={{ gap: 8 }}>
                      <span style={{ fontWeight: 600 }}>{inv.invoiceNo}</span>
                      <span className="badge badge-blue">{inv.category}</span>
                      <span className="badge badge-gray">{inv.source === 'ai' ? 'AI 报销' : inv.source === 'text' ? '文本识别' : '手工登记'}</span>
                      {inv.processId && <span className="badge badge-purple">流程 #{inv.processId}</span>}
                    </div>
                    <div className="muted" style={{ fontSize: 12, marginTop: 4 }}>
                      销售方：{inv.seller || '-'} · 开票日期：{inv.invoiceDate || '-'} · 登记人：{inv.userName || '-'} · {inv.createdAt}
                    </div>
                  </div>
                  <div style={{ fontWeight: 700 }}>{money(inv.amount)}</div>
                </div>
              ))
            )}
          </div>
        </div>
      )}

      {tab === 'policies' && (
        <div className="grid-2" style={{ alignItems: 'start' }}>
          <div className="card">
            <div className="card-header">
              <div className="card-title">
                <ShieldCheck size={15} /> 费控规则
              </div>
              <span className="badge badge-gray">{policies.length} 条</span>
            </div>
            <div className="card-body stack">
              {policies.length === 0 ? (
                <div className="empty">
                  <div className="empty-title">暂无费控规则</div>
                  <div className="empty-desc">在右侧新增单笔限额或月度预算规则</div>
                </div>
              ) : (
                policies.map((p) => (
                  <div key={p.id} className="row" style={{ justifyContent: 'space-between', padding: '10px 0', borderBottom: '1px solid var(--border, #e5e7eb)' }}>
                    <div>
                      <div className="row" style={{ gap: 8 }}>
                        <span style={{ fontWeight: 600 }}>{p.name}</span>
                        <span className={`badge ${p.period === 'monthly' ? 'badge-purple' : 'badge-blue'}`}>
                          {p.period === 'monthly' ? '月度预算' : '单笔限额'}
                        </span>
                        {p.category && <span className="badge badge-gray">{p.category}</span>}
                      </div>
                      <div className="muted" style={{ fontSize: 12, marginTop: 4 }}>
                        限额 {money(p.limitAmount)} · {p.enabled ? '已启用' : '已停用'}
                      </div>
                    </div>
                    <button className="btn btn-ghost btn-sm" onClick={() => removePolicy(p)} title="删除规则">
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
                <Plus size={15} /> 新增规则
              </div>
            </div>
            <div className="card-body stack">
              <Field label="规则名称" required error={policyErrors.name}>
                <input
                  className={`input${policyErrors.name ? ' is-invalid' : ''}`}
                  value={policyName}
                  aria-invalid={!!policyErrors.name}
                  onChange={(e) => {
                    setPolicyName(e.target.value);
                    if (policyErrors.name) setPolicyErrors((prev) => ({ ...prev, name: '' }));
                  }}
                  placeholder="例如：差旅交通单笔上限"
                />
              </Field>
              <div className="field-row">
                <div className="field" style={{ flex: 1 }}>
                  <label className="field-label">适用类别（留空=全部）</label>
                  <select className="select" value={policyCategory} onChange={(e) => setPolicyCategory(e.target.value)}>
                    <option value="">全部类别</option>
                    {CATEGORIES.map((c) => (
                      <option key={c} value={c}>
                        {c}
                      </option>
                    ))}
                  </select>
                </div>
                <div className="field" style={{ flex: 1 }}>
                  <label className="field-label">周期</label>
                  <select className="select" value={policyPeriod} onChange={(e) => setPolicyPeriod(e.target.value)}>
                    <option value="single">单笔限额</option>
                    <option value="monthly">月度预算</option>
                  </select>
                </div>
              </div>
              <Field label="限额（元）" required error={policyErrors.limit}>
                <input
                  className={`input${policyErrors.limit ? ' is-invalid' : ''}`}
                  type="number"
                  min={0}
                  step={0.01}
                  value={policyLimit}
                  aria-invalid={!!policyErrors.limit}
                  onChange={(e) => {
                    setPolicyLimit(e.target.value);
                    if (policyErrors.limit) setPolicyErrors((prev) => ({ ...prev, limit: '' }));
                  }}
                  placeholder="例如 1000"
                />
              </Field>
              <div className="row">
                <button className="btn btn-primary" onClick={savePolicy} disabled={policySaving}>
                  {policySaving ? <Loader2 size={14} className="spin" /> : <Plus size={14} />} 保存规则
                </button>
              </div>
              <div className="muted" style={{ fontSize: 12 }}>
                规则会在 AI 发起报销、审批 Copilot 分析与费控校验时自动生效。
              </div>
            </div>
          </div>
        </div>
      )}

      {tab === 'stats' && (
        <div className="stack">
          {!stats ? (
            <div className="card">
              <div className="card-body empty">
                <Loader2 size={22} className="spin" />
              </div>
            </div>
          ) : (
            <>
              <div className="stat-grid">
                <div className="stat-card">
                  <div className="stat-label">本月报销总额（{stats.month}）</div>
                  <div className="stat-value">{money(stats.monthSpend)}</div>
                  <div className="stat-hint">来自已提交报销流程</div>
                </div>
                <div className="stat-card">
                  <div className="stat-label">本月发票金额</div>
                  <div className="stat-value">{money(stats.invoiceMonth)}</div>
                  <div className="stat-hint">{stats.invoiceCount} 张发票入账</div>
                </div>
                <div className="stat-card">
                  <div className="stat-label">月度预算使用率</div>
                  <div className="stat-value">{stats.budgetUsage}%</div>
                  <div className="stat-hint">
                    预算 {money(stats.budgetLimit)} · {stats.budgetUsage >= 100 ? '已超预算' : stats.budgetUsage >= 80 ? '接近预算上限' : '预算充足'}
                  </div>
                </div>
                <div className="stat-card">
                  <div className="stat-label">风险发票</div>
                  <div className="stat-value">{stats.riskCount}</div>
                  <div className="stat-hint">大额整数发票 · 重复发票号 {stats.duplicateCount} 个</div>
                </div>
              </div>

              <div className="grid-2" style={{ alignItems: 'start' }}>
                <div className="card">
                  <div className="card-header">
                    <div className="card-title">
                      <BarChart3 size={15} /> 按费用类别（本月）
                    </div>
                  </div>
                  <div className="card-body stack">
                    {stats.byCategory.length === 0 ? (
                      <div className="empty">
                        <div className="empty-desc">本月暂无发票数据</div>
                      </div>
                    ) : (
                      stats.byCategory.map((c) => (
                        <div key={c.name}>
                          <div className="row" style={{ justifyContent: 'space-between', fontSize: 13, marginBottom: 4 }}>
                            <span>
                              {c.name} <span className="muted">({c.count} 张)</span>
                            </span>
                            <span style={{ fontWeight: 600 }}>{money(c.total)}</span>
                          </div>
                          <div style={{ height: 8, borderRadius: 4, background: 'var(--bg-inset)', overflow: 'hidden' }}>
                            <div style={{ width: `${Math.max(4, (c.total / maxCategory) * 100)}%`, height: '100%', background: 'var(--accent)' }} />
                          </div>
                        </div>
                      ))
                    )}
                  </div>
                </div>

                <div className="card">
                  <div className="card-header">
                    <div className="card-title">
                      <BarChart3 size={15} /> 按部门（本月报销）
                    </div>
                  </div>
                  <div className="card-body stack">
                    {stats.byDept.length === 0 ? (
                      <div className="empty">
                        <div className="empty-desc">本月暂无报销数据</div>
                      </div>
                    ) : (
                      stats.byDept.map((d) => (
                        <div key={d.name}>
                          <div className="row" style={{ justifyContent: 'space-between', fontSize: 13, marginBottom: 4 }}>
                            <span>
                              {d.name} <span className="muted">({d.count} 笔)</span>
                            </span>
                            <span style={{ fontWeight: 600 }}>{money(d.total)}</span>
                          </div>
                          <div style={{ height: 8, borderRadius: 4, background: 'var(--bg-inset)', overflow: 'hidden' }}>
                            <div style={{ width: `${Math.max(4, (d.total / maxDept) * 100)}%`, height: '100%', background: 'var(--success)' }} />
                          </div>
                        </div>
                      ))
                    )}
                  </div>
                </div>
              </div>

              <div className="card">
                <div className="card-header">
                  <div className="card-title">
                    <ReceiptText size={15} /> 最近登记的发票
                  </div>
                </div>
                <div className="card-body stack">
                  {stats.recentInvoices.length === 0 ? (
                    <div className="empty">
                      <div className="empty-desc">暂无发票记录</div>
                    </div>
                  ) : (
                    stats.recentInvoices.map((inv) => (
                      <div key={inv.id} className="row" style={{ justifyContent: 'space-between', padding: '8px 0', borderBottom: '1px solid var(--border, #e5e7eb)' }}>
                        <div>
                          <span style={{ fontWeight: 600 }}>{inv.invoiceNo}</span>
                          <span className="muted" style={{ fontSize: 12, marginLeft: 8 }}>
                            {inv.category} · {inv.seller || '-'} · {inv.createdAt}
                          </span>
                        </div>
                        <span style={{ fontWeight: 600 }}>{money(inv.amount)}</span>
                      </div>
                    ))
                  )}
                </div>
              </div>
            </>
          )}
        </div>
      )}
    </div>
  );
}
