import { useCallback, useEffect, useState } from 'react';
import {
  Building2,
  ChevronDown,
  ChevronUp,
  Clock,
  Copy,
  KeyRound,
  Loader2,
  Mail,
  MapPin,
  Phone,
  Plus,
  Save,
  ShieldCheck,
  Sparkles,
  Trash2,
  UserCircle,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Field } from '../components/Field';
import { hasErrors, isEmail, isPhone, type FieldErrors } from '../utils/validate';
import type { ApiToken, LoginRecord, MemoryItem, ProfileData } from '../types';

const LOGIN_PREVIEW_COUNT = 8;

export function Profile() {
  const { toast } = useToast();
  const [user, setUser] = useState<ProfileData | null>(null);
  const [logins, setLogins] = useState<LoginRecord[]>([]);
  const [loading, setLoading] = useState(true);
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [phone, setPhone] = useState('');
  const [address, setAddress] = useState('');
  const [sex, setSex] = useState('男');
  const [sign, setSign] = useState('');
  const [saving, setSaving] = useState(false);
  const [oldPassword, setOldPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [changing, setChanging] = useState(false);
  const [showAllLogins, setShowAllLogins] = useState(false);
  const [errors, setErrors] = useState<FieldErrors>({});
  const [tokens, setTokens] = useState<ApiToken[]>([]);
  const [tokenName, setTokenName] = useState('');
  const [tokenScopes, setTokenScopes] = useState<string[]>(['read']);
  const [tokenExpiry, setTokenExpiry] = useState(90);
  const [creatingToken, setCreatingToken] = useState(false);
  const [newToken, setNewToken] = useState('');
  const [tokenErrors, setTokenErrors] = useState<FieldErrors>({});
  const [memories, setMemories] = useState<MemoryItem[]>([]);
  const [memoryLimit, setMemoryLimit] = useState(50);
  const [memoryInput, setMemoryInput] = useState('');
  const [memorySaving, setMemorySaving] = useState(false);
  const [memoryErrors, setMemoryErrors] = useState<FieldErrors>({});

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const response = await api.profile();
      if (response.success && response.user) {
        setUser(response.user);
        setName(response.user.name || '');
        setEmail(response.user.email || '');
        setPhone(response.user.phone || '');
        setAddress(response.user.address || '');
        setSex(response.user.sex || '男');
        setSign(response.user.sign || '');
        setLogins(response.logins || []);
      }
      api
        .apiTokens()
        .then((tokenResponse) => setTokens(tokenResponse.tokens || []))
        .catch(() => setTokens([]));
      api
        .memories()
        .then((memoryResponse) => {
          setMemories(memoryResponse.memories || []);
          if (memoryResponse.limit) {
            setMemoryLimit(memoryResponse.limit);
          }
        })
        .catch(() => setMemories([]));
    } catch (error: any) {
      toast(error?.message || '加载个人资料失败', 'error');
    } finally {
      setLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    load();
  }, [load]);

  const saveProfile = async () => {
    if (saving) return;
    const nextErrors: FieldErrors = {};
    if (!name.trim()) {
      nextErrors.name = '请填写姓名';
    }
    if (email.trim() && !isEmail(email)) {
      nextErrors.email = '请输入正确的邮箱地址';
    }
    if (phone.trim() && !isPhone(phone)) {
      nextErrors.phone = '请输入 11 位手机号';
    }
    setErrors(nextErrors);
    if (hasErrors(nextErrors)) {
      return;
    }
    setSaving(true);
    try {
      const response = await api.updateProfile({ name, email, phone, address, sex, sign });
      if (!response.success) {
        toast(response.message || '保存失败', 'error');
        return;
      }
      toast('资料已保存', 'success');
      load();
    } catch (error: any) {
      toast(error?.message || '保存失败', 'error');
    } finally {
      setSaving(false);
    }
  };

  const changePassword = async () => {
    if (changing) return;
    if (newPassword !== confirmPassword) {
      toast('两次输入的新密码不一致', 'error');
      return;
    }
    setChanging(true);
    try {
      const response = await api.changePassword(oldPassword, newPassword);
      if (!response.success) {
        toast(response.message || '修改失败', 'error');
        return;
      }
      toast('密码已修改', 'success');
      setOldPassword('');
      setNewPassword('');
      setConfirmPassword('');
    } catch (error: any) {
      toast(error?.message || '修改失败', 'error');
    } finally {
      setChanging(false);
    }
  };

  if (loading) {
    return (
      <div className="stack">
        <div className="skeleton" style={{ height: 120 }} />
        <div className="skeleton" style={{ height: 200 }} />
      </div>
    );
  }

  const visibleLogins = showAllLogins ? logins : logins.slice(0, LOGIN_PREVIEW_COUNT);
  const passwordMismatch = confirmPassword.length > 0 && newPassword !== confirmPassword;

  const toggleTokenScope = (scope: string) => {
    setTokenScopes((prev) => (prev.includes(scope) ? prev.filter((item) => item !== scope) : [...prev, scope]));
    if (tokenErrors.scopes) setTokenErrors((prev) => ({ ...prev, scopes: '' }));
  };

  const createToken = async () => {
    if (creatingToken) return;
    const nextErrors: FieldErrors = {};
    if (!tokenName.trim()) nextErrors.name = '请填写令牌名称';
    if (tokenScopes.length === 0) nextErrors.scopes = '请至少选择一项权限';
    setTokenErrors(nextErrors);
    if (hasErrors(nextErrors)) return;
    setCreatingToken(true);
    try {
      const response = await api.createApiToken({
        name: tokenName.trim(),
        scopes: tokenScopes.join(','),
        expiresInDays: tokenExpiry || undefined,
      });
      if (!response.success) {
        toast(response.message || '创建令牌失败', 'error');
        return;
      }
      setNewToken(response.token || '');
      setTokenName('');
      setTokenScopes(['read']);
      toast('令牌已创建，请立即复制保存', 'success');
      const list = await api.apiTokens();
      setTokens(list.tokens || []);
    } catch (error: any) {
      toast(error?.message || '创建令牌失败', 'error');
    } finally {
      setCreatingToken(false);
    }
  };

  const copyToken = async () => {
    try {
      await navigator.clipboard.writeText(newToken);
      toast('已复制到剪贴板', 'success');
    } catch {
      toast('复制失败，请手动选择复制', 'error');
    }
  };

  const revokeToken = async (token: ApiToken) => {
    if (!window.confirm(`确定吊销令牌「${token.name}」吗？吊销后使用该令牌的集成将立即失效。`)) return;
    try {
      const response = await api.revokeApiToken(token.id);
      if (!response.success) {
        toast(response.message || '吊销失败', 'error');
        return;
      }
      toast('令牌已吊销', 'success');
      const list = await api.apiTokens();
      setTokens(list.tokens || []);
    } catch (error: any) {
      toast(error?.message || '吊销失败', 'error');
    }
  };

  const addMemory = async () => {
    if (memorySaving) return;
    const content = memoryInput.trim();
    if (!content) {
      setMemoryErrors({ content: '请填写要记住的内容' });
      return;
    }
    if (content.length > 200) {
      setMemoryErrors({ content: '记忆内容不能超过 200 个字' });
      return;
    }
    setMemoryErrors({});
    setMemorySaving(true);
    try {
      const response = await api.addMemory(content);
      if (!response.success) {
        toast(response.message || '保存记忆失败', 'error');
        return;
      }
      toast(response.message || '已记住', 'success');
      setMemoryInput('');
      const list = await api.memories();
      setMemories(list.memories || []);
      if (list.limit) {
        setMemoryLimit(list.limit);
      }
    } catch (error: any) {
      toast(error?.message || '保存记忆失败', 'error');
    } finally {
      setMemorySaving(false);
    }
  };

  const deleteMemory = async (id: number) => {
    try {
      const response = await api.deleteMemory(id);
      if (!response.success) {
        toast(response.message || '删除失败', 'error');
        return;
      }
      setMemories((prev) => prev.filter((item) => item.id !== id));
      toast('已删除该记忆', 'success');
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const clearMemories = async () => {
    if (!window.confirm('确定清空全部 AI 记忆吗？清空后 AI 助理将不再参考这些偏好。')) return;
    try {
      const response = await api.clearMemories();
      if (!response.success) {
        toast(response.message || '清空失败', 'error');
        return;
      }
      setMemories([]);
      toast(response.message || '已清空记忆', 'success');
    } catch (error: any) {
      toast(error?.message || '清空失败', 'error');
    }
  };

  return (
    <div className="stack" style={{ gap: 16 }}>
      <div className="page-header">
        <div>
          <h1 className="page-title">个人中心</h1>
          <div className="page-desc">管理个人资料、登录密码与登录记录</div>
        </div>
      </div>

      <div className="card profile-hero">
        <div className="card-body">
          <div className="profile-hero-main">
            <div className="avatar profile-avatar">{(user?.name || 'O').slice(0, 1)}</div>
            <div style={{ flex: 1, minWidth: 180 }}>
              <div className="profile-name-row">
                <span className="profile-name">{user?.name}</span>
                {user?.role && <span className="badge badge-blue">{user.role}</span>}
              </div>
              <div className="profile-sub">
                {user?.username}
                {user?.dept ? ` · ${user.dept}` : ''}
                {user?.position ? ` · ${user.position}` : ''}
              </div>
            </div>
            <div className="profile-facts">
              <div className="profile-fact">
                <span className="profile-fact-label">
                  <Building2 size={13} /> 直属上级
                </span>
                <span className="profile-fact-value">{user?.leader || '—'}</span>
              </div>
              <div className="profile-fact">
                <span className="profile-fact-label">
                  <Clock size={13} /> 入职时间
                </span>
                <span className="profile-fact-value">{user?.hireTime || '—'}</span>
              </div>
              <div className="profile-fact">
                <span className="profile-fact-label">
                  <ShieldCheck size={13} /> 假期余额
                </span>
                <span className="profile-fact-value">{user?.holiday ?? '—'}</span>
              </div>
            </div>
          </div>
        </div>
      </div>

      <div className="profile-grid">
        <div className="card">
          <div className="card-header">
            <div className="card-title">
              <UserCircle size={15} /> 基本资料
            </div>
            <span className="muted" style={{ fontSize: 12 }}>
              修改后将同步到通讯录
            </span>
          </div>
          <div className="card-body stack">
            <div className="field-row">
              <Field label="姓名" required error={errors.name}>
                <input
                  className={`input${errors.name ? ' is-invalid' : ''}`}
                  value={name}
                  maxLength={30}
                  aria-invalid={!!errors.name}
                  onChange={(event) => {
                    setName(event.target.value);
                    if (errors.name) setErrors((prev) => ({ ...prev, name: '' }));
                  }}
                />
              </Field>
              <Field label="性别">
                <select className="select" value={sex} onChange={(event) => setSex(event.target.value)}>
                  <option value="男">男</option>
                  <option value="女">女</option>
                </select>
              </Field>
            </div>
            <div className="field-row">
              <Field label={<><Mail size={12} /> 邮箱</>} error={errors.email}>
                <input
                  className={`input${errors.email ? ' is-invalid' : ''}`}
                  type="email"
                  value={email}
                  aria-invalid={!!errors.email}
                  onChange={(event) => {
                    setEmail(event.target.value);
                    if (errors.email) setErrors((prev) => ({ ...prev, email: '' }));
                  }}
                />
              </Field>
              <Field label={<><Phone size={12} /> 手机号</>} error={errors.phone}>
                <input
                  className={`input${errors.phone ? ' is-invalid' : ''}`}
                  type="tel"
                  value={phone}
                  aria-invalid={!!errors.phone}
                  onChange={(event) => {
                    setPhone(event.target.value);
                    if (errors.phone) setErrors((prev) => ({ ...prev, phone: '' }));
                  }}
                />
              </Field>
            </div>
            <Field label={<><MapPin size={12} /> 地址</>}>
              <input className="input" value={address} onChange={(event) => setAddress(event.target.value)} />
            </Field>
            <Field label="个性签名">
              <textarea className="textarea" rows={2} maxLength={200} value={sign} onChange={(event) => setSign(event.target.value)} />
            </Field>
            <div className="profile-form-footer">
              <button className="btn btn-primary" onClick={saveProfile} disabled={saving}>
                {saving ? <Loader2 size={14} className="spin" /> : <Save size={14} />} 保存资料
              </button>
            </div>
          </div>
        </div>

        <div className="card">
          <div className="card-header">
            <div className="card-title">
              <KeyRound size={15} /> 修改密码
            </div>
          </div>
          <div className="card-body stack">
            <div className="field">
              <label className="field-label">原密码</label>
              <input
                className="input"
                type="password"
                value={oldPassword}
                onChange={(event) => setOldPassword(event.target.value)}
                autoComplete="current-password"
              />
            </div>
            <div className="field">
              <label className="field-label">新密码（至少 6 位）</label>
              <input
                className="input"
                type="password"
                value={newPassword}
                onChange={(event) => setNewPassword(event.target.value)}
                autoComplete="new-password"
              />
            </div>
            <div className={`field${passwordMismatch ? ' has-error' : ''}`}>
              <label className="field-label">确认新密码</label>
              <input
                className={`input${passwordMismatch ? ' is-invalid' : ''}`}
                type="password"
                value={confirmPassword}
                aria-invalid={passwordMismatch}
                onChange={(event) => setConfirmPassword(event.target.value)}
                autoComplete="new-password"
              />
              {passwordMismatch && <div className="field-error">两次输入的新密码不一致</div>}
            </div>
            <div className="profile-form-footer">
              <button
                className="btn btn-primary"
                onClick={changePassword}
                disabled={changing || !oldPassword || newPassword.length < 6 || passwordMismatch}
              >
                {changing ? <Loader2 size={14} className="spin" /> : <KeyRound size={14} />} 修改密码
              </button>
            </div>
          </div>
        </div>
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <Clock size={15} /> 最近登录记录
          </div>
          <div className="row" style={{ gap: 8 }}>
            <span className="badge badge-gray">{logins.length} 条</span>
            {logins.length > LOGIN_PREVIEW_COUNT && (
              <button className="btn btn-sm btn-ghost" onClick={() => setShowAllLogins((value) => !value)}>
                {showAllLogins ? <ChevronUp size={13} /> : <ChevronDown size={13} />}
                {showAllLogins ? '收起' : '展开全部'}
              </button>
            )}
          </div>
        </div>
        <div className="card-body" style={{ padding: 0 }}>
          {logins.length === 0 ? (
            <div className="empty">
              <div className="empty-icon">
                <Clock size={20} />
              </div>
              <div className="empty-title">暂无登录记录</div>
              <div className="empty-desc">登录成功后会自动记录时间、IP 与设备信息</div>
            </div>
          ) : (
            <div className="profile-login-table-wrap">
              <table className="profile-login-table">
                <thead>
                  <tr>
                    <th>登录时间</th>
                    <th>IP 地址</th>
                    <th>设备 / 浏览器</th>
                  </tr>
                </thead>
                <tbody>
                  {visibleLogins.map((login, index) => (
                    <tr key={login.id}>
                      <td>
                        <div className="profile-login-time">
                          <span>{login.time}</span>
                          {index === 0 && <span className="badge badge-green">最近</span>}
                        </div>
                      </td>
                      <td className="profile-login-ip">{login.ip || '—'}</td>
                      <td className="muted">{login.browser || '未知设备'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <KeyRound size={15} /> 个人访问令牌（开放 API）
          </div>
          <span className="badge badge-gray">{tokens.length} 个</span>
        </div>
        <div className="card-body stack">
          <div className="muted" style={{ fontSize: 12, lineHeight: 1.7 }}>
            使用个人访问令牌调用开放接口 <span className="mono">/api/open/v1</span>（请求头 <span className="mono">Authorization: Bearer &lt;令牌&gt;</span>），可用于第三方系统集成与自动化脚本；令牌明文只在创建时显示一次。
          </div>
          <div className="row" style={{ gap: 8, flexWrap: 'wrap', alignItems: 'flex-end' }}>
            <Field label="令牌名称" required error={tokenErrors.name} style={{ flex: 2, minWidth: 180 }}>
              <input
                className={`input${tokenErrors.name ? ' is-invalid' : ''}`}
                placeholder="例如：企业微信集成"
                value={tokenName}
                maxLength={60}
                aria-invalid={!!tokenErrors.name}
                onChange={(event) => {
                  setTokenName(event.target.value);
                  if (tokenErrors.name) setTokenErrors((prev) => ({ ...prev, name: '' }));
                }}
              />
            </Field>
            <div className="field" style={{ flex: 2, minWidth: 210 }}>
              <label className="field-label">权限范围</label>
              <div className="row" style={{ gap: 10, height: 34 }}>
                {[
                  ['read', '读取'],
                  ['write', '写入'],
                  ['approve', '审批'],
                ].map(([value, label]) => (
                  <label key={value} className="row" style={{ gap: 4, fontSize: 12, whiteSpace: 'nowrap' }}>
                    <input type="checkbox" checked={tokenScopes.includes(value)} onChange={() => toggleTokenScope(value)} /> {label}
                  </label>
                ))}
              </div>
              {tokenErrors.scopes && <div className="field-error">{tokenErrors.scopes}</div>}
            </div>
            <div className="field" style={{ flex: 1, minWidth: 120 }}>
              <label className="field-label">有效期</label>
              <select className="select" value={tokenExpiry} onChange={(event) => setTokenExpiry(Number(event.target.value))}>
                <option value={30}>30 天</option>
                <option value={90}>90 天</option>
                <option value={365}>365 天</option>
                <option value={0}>永不过期</option>
              </select>
            </div>
            <button className="btn btn-primary" onClick={createToken} disabled={creatingToken}>
              {creatingToken ? <Loader2 size={14} className="spin" /> : <Plus size={14} />} 创建令牌
            </button>
          </div>
          {newToken && (
            <div className="card" style={{ borderColor: 'var(--success)' }}>
              <div className="card-body stack" style={{ gap: 8 }}>
                <div className="row-between">
                  <div className="field-label" style={{ marginBottom: 0, color: 'var(--success)' }}>
                    新令牌已创建，请立即复制保存（只显示一次）
                  </div>
                  <button className="btn btn-sm" onClick={copyToken}>
                    <Copy size={13} /> 复制
                  </button>
                </div>
                <div
                  className="mono"
                  style={{ wordBreak: 'break-all', padding: '8px 10px', background: 'var(--bg-inset)', borderRadius: 6, fontSize: 12 }}
                >
                  {newToken}
                </div>
              </div>
            </div>
          )}
          {tokens.length === 0 ? (
            <div className="muted" style={{ fontSize: 12 }}>
              还没有创建访问令牌
            </div>
          ) : (
            <div className="profile-login-table-wrap">
              <table className="profile-login-table">
                <thead>
                  <tr>
                    <th>名称</th>
                    <th>令牌前缀</th>
                    <th>权限</th>
                    <th>状态</th>
                    <th>最近使用</th>
                    <th>过期时间</th>
                    <th>操作</th>
                  </tr>
                </thead>
                <tbody>
                  {tokens.map((token) => (
                    <tr key={token.id}>
                      <td>{token.name}</td>
                      <td className="profile-login-ip">{token.prefix}…</td>
                      <td>{token.scopes}</td>
                      <td>
                        <span className={`badge ${token.active ? 'badge-green' : 'badge-gray'}`}>{token.status}</span>
                      </td>
                      <td className="muted">{token.lastUsedAt || '—'}</td>
                      <td className="muted">{token.expiresAt || '永不过期'}</td>
                      <td>
                        {token.active ? (
                          <button className="btn btn-sm" onClick={() => revokeToken(token)}>
                            <Trash2 size={13} /> 吊销
                          </button>
                        ) : (
                          <span className="muted">—</span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>

      <div className="card">
        <div className="card-header">
          <div className="card-title">
            <Sparkles size={15} /> AI 记忆
          </div>
          <span className="badge badge-gray">
            {memories.length} / {memoryLimit} 条
          </span>
        </div>
        <div className="card-body stack">
          <div className="muted" style={{ fontSize: 12, lineHeight: 1.7 }}>
            保存你的工作偏好与背景信息（例如「报销审批时提醒我核对发票抬头」「回复尽量简洁」），AI 助理在每次对话中都会自动参考；也可以在对话中说「记住…」，由助理经确认后保存。
          </div>
          <div className="row" style={{ gap: 8, alignItems: 'flex-end' }}>
            <Field label="新增记忆" required error={memoryErrors.content} style={{ flex: 1 }}>
              <input
                className={`input${memoryErrors.content ? ' is-invalid' : ''}`}
                placeholder="例如：我习惯用要点列表查看每日安排"
                value={memoryInput}
                maxLength={200}
                aria-invalid={!!memoryErrors.content}
                onChange={(event) => {
                  setMemoryInput(event.target.value);
                  if (memoryErrors.content) setMemoryErrors({});
                }}
                onKeyDown={(event) => {
                  if (event.key === 'Enter') {
                    event.preventDefault();
                    addMemory();
                  }
                }}
              />
            </Field>
            <button className="btn btn-primary" onClick={addMemory} disabled={memorySaving}>
              {memorySaving ? <Loader2 size={14} className="spin" /> : <Plus size={14} />} 添加记忆
            </button>
          </div>
          {memories.length === 0 ? (
            <div className="muted" style={{ fontSize: 12 }}>
              还没有保存任何记忆，添加后 AI 助理会立刻在对话中参考
            </div>
          ) : (
            <div className="profile-login-table-wrap">
              <table className="profile-login-table">
                <thead>
                  <tr>
                    <th>记忆内容</th>
                    <th>来源</th>
                    <th>更新时间</th>
                    <th>操作</th>
                  </tr>
                </thead>
                <tbody>
                  {memories.map((memory) => (
                    <tr key={memory.id}>
                      <td style={{ maxWidth: 420 }}>{memory.content}</td>
                      <td>
                        <span className={`badge ${memory.source === 'assistant' ? 'badge-blue' : 'badge-gray'}`}>
                          {memory.sourceLabel}
                        </span>
                      </td>
                      <td className="muted">{memory.updatedAt || '—'}</td>
                      <td>
                        <button className="btn btn-sm" onClick={() => deleteMemory(memory.id)}>
                          <Trash2 size={13} /> 删除
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          {memories.length > 0 && (
            <div className="row" style={{ justifyContent: 'flex-end' }}>
              <button className="btn btn-sm" onClick={clearMemories}>
                <Trash2 size={13} /> 清空全部记忆
              </button>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
