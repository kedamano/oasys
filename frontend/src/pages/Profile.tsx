import { useCallback, useEffect, useState } from 'react';
import {
  Building2,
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
import type { LoginRecord, ProfileData } from '../types';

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
  const [changing, setChanging] = useState(false);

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

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">个人中心</h1>
          <div className="page-desc">管理个人资料、登录密码与登录记录</div>
        </div>
      </div>

      <div className="card">
        <div className="card-body">
          <div className="row" style={{ gap: 16, alignItems: 'center' }}>
            <div className="avatar" style={{ width: 56, height: 56, fontSize: 22 }}>
              {(user?.name || 'O').slice(0, 1)}
            </div>
            <div style={{ flex: 1 }}>
              <div style={{ fontSize: 18, fontWeight: 600 }}>{user?.name}</div>
              <div className="muted" style={{ fontSize: 13 }}>
                {user?.username} · {user?.role} · {user?.dept} {user?.position ? `· ${user.position}` : ''}
              </div>
            </div>
            <div className="stack" style={{ gap: 4, fontSize: 12, color: 'var(--text-secondary)' }}>
              <span className="row">
                <Building2 size={13} /> 直属上级：{user?.leader || '—'}
              </span>
              <span className="row">
                <Clock size={13} /> 入职时间：{user?.hireTime || '—'}
              </span>
              <span className="row">
                <ShieldCheck size={13} /> 假期余额：{user?.holiday ?? '—'}
              </span>
            </div>
          </div>
        </div>
      </div>

      <div className="dashboard-grid">
        <div className="card">
          <div className="card-header">
            <div className="card-title">
              <UserCircle size={15} /> 基本资料
            </div>
          </div>
          <div className="card-body stack">
            <div className="row" style={{ gap: 12 }}>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">姓名</label>
                <input className="input" value={name} onChange={(event) => setName(event.target.value)} />
              </div>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">性别</label>
                <select className="select" value={sex} onChange={(event) => setSex(event.target.value)}>
                  <option value="男">男</option>
                  <option value="女">女</option>
                </select>
              </div>
            </div>
            <div className="field">
              <label className="field-label">
                <Mail size={12} /> 邮箱
              </label>
              <input className="input" value={email} onChange={(event) => setEmail(event.target.value)} />
            </div>
            <div className="field">
              <label className="field-label">
                <Phone size={12} /> 手机号
              </label>
              <input className="input" value={phone} onChange={(event) => setPhone(event.target.value)} />
            </div>
            <div className="field">
              <label className="field-label">
                <MapPin size={12} /> 地址
              </label>
              <input className="input" value={address} onChange={(event) => setAddress(event.target.value)} />
            </div>
            <div className="field">
              <label className="field-label">个性签名</label>
              <textarea className="textarea" rows={2} value={sign} onChange={(event) => setSign(event.target.value)} />
            </div>
            <div className="row">
              <button className="btn btn-primary" onClick={saveProfile} disabled={saving}>
                {saving ? <Loader2 size={14} className="spin" /> : <Save size={14} />} 保存资料
              </button>
            </div>
          </div>
        </div>

        <div className="stack">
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
                />
              </div>
              <div className="field">
                <label className="field-label">新密码（至少 6 位）</label>
                <input
                  className="input"
                  type="password"
                  value={newPassword}
                  onChange={(event) => setNewPassword(event.target.value)}
                />
              </div>
              <div className="row">
                <button
                  className="btn btn-primary"
                  onClick={changePassword}
                  disabled={changing || !oldPassword || newPassword.length < 6}
                >
                  {changing ? <Loader2 size={14} className="spin" /> : <KeyRound size={14} />} 修改密码
                </button>
              </div>
            </div>
          </div>

          <div className="card">
            <div className="card-header">
              <div className="card-title">
                <Clock size={15} /> 最近登录记录
              </div>
              <span className="badge badge-gray">{logins.length} 条</span>
            </div>
            <div className="card-body stack" style={{ gap: 8 }}>
              {logins.length === 0 ? (
                <div className="muted">暂无登录记录</div>
              ) : (
                logins.map((login) => (
                  <div key={login.id} className="insight-process-row">
                    <div className="list-meta">
                      <span>{login.time}</span>
                      <span>IP：{login.ip || '—'}</span>
                    </div>
                    <div className="muted" style={{ fontSize: 12 }}>
                      {login.browser || '未知设备'}
                    </div>
                  </div>
                ))
              )}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
