import { useCallback, useEffect, useState } from 'react';
import {
  Building2,
  ChevronDown,
  ChevronUp,
  Clock,
  KeyRound,
  Loader2,
  Mail,
  MapPin,
  Phone,
  Save,
  ShieldCheck,
  UserCircle,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Field } from '../components/Field';
import { hasErrors, isEmail, isPhone, type FieldErrors } from '../utils/validate';
import type { LoginRecord, ProfileData } from '../types';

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
    </div>
  );
}
