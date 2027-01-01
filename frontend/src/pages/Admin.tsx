import { useCallback, useEffect, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  Bell,
  Building2,
  Clock,
  Copy,
  Cpu,
  Database,
  Download,
  History,
  ListTree,
  Loader2,
  Lock,
  Pencil,
  Plus,
  RefreshCw,
  Search,
  Send,
  ShieldCheck,
  Server,
  SlidersHorizontal,
  Tags,
  Timer,
  Trash2,
  Unlock,
  UserCog,
  Users,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import { Field } from '../components/Field';
import { hasErrors, isEmail, isPhone, type FieldErrors } from '../utils/validate';
import type {
  AdminDept,
  AdminLogs,
  AdminMenu,
  AdminPosition,
  AdminRole,
  AdminStatus,
  AdminType,
  AdminUser,
  OperationLogResponse,
  SystemStatus,
  ToolPermissionData,
} from '../types';

type TabKey = 'users' | 'depts' | 'positions' | 'roles' | 'menus' | 'statuses' | 'types' | 'logs' | 'tools' | 'oplogs' | 'sysmon';

const TABS: { key: TabKey; label: string; icon: any }[] = [
  { key: 'users', label: '用户管理', icon: Users },
  { key: 'depts', label: '部门管理', icon: Building2 },
  { key: 'positions', label: '职位管理', icon: UserCog },
  { key: 'roles', label: '角色管理', icon: ShieldCheck },
  { key: 'menus', label: '菜单管理', icon: ListTree },
  { key: 'statuses', label: '状态管理', icon: Tags },
  { key: 'types', label: '类型管理', icon: Tags },
  { key: 'logs', label: '登录日志', icon: Clock },
  { key: 'tools', label: '工具权限', icon: SlidersHorizontal },
  { key: 'oplogs', label: '操作审计', icon: History },
  { key: 'sysmon', label: '系统监控', icon: Activity },
];

export function Admin() {
  const { toast } = useToast();
  const [tab, setTab] = useState<TabKey>('users');
  const [loading, setLoading] = useState(true);
  const [denied, setDenied] = useState('');
  const [query, setQuery] = useState('');

  const [users, setUsers] = useState<AdminUser[]>([]);
  const [depts, setDepts] = useState<AdminDept[]>([]);
  const [positions, setPositions] = useState<AdminPosition[]>([]);
  const [roles, setRoles] = useState<AdminRole[]>([]);
  const [menus, setMenus] = useState<AdminMenu[]>([]);
  const [statuses, setStatuses] = useState<AdminStatus[]>([]);
  const [types, setTypes] = useState<AdminType[]>([]);
  const [logs, setLogs] = useState<AdminLogs>({ logins: [], logs: [] });
  const [toolPerms, setToolPerms] = useState<ToolPermissionData | null>(null);
  const [opLogs, setOpLogs] = useState<OperationLogResponse | null>(null);
  const [sysStatus, setSysStatus] = useState<SystemStatus | null>(null);
  const [alertBusy, setAlertBusy] = useState<'test' | 'check' | null>(null);
  const [opModule, setOpModule] = useState('');
  const [opKeyword, setOpKeyword] = useState('');
  const [opPage, setOpPage] = useState(1);
  const [permRole, setPermRole] = useState<number | null>(null);
  const [permDraft, setPermDraft] = useState<Record<string, boolean>>({});
  const [savingPerm, setSavingPerm] = useState(false);
  const [options, setOptions] = useState<{
    depts: { id: number; name: string }[];
    positions: { id: number; name: string }[];
    roles: { id: number; name: string }[];
  }>({ depts: [], positions: [], roles: [] });

  const [modalOpen, setModalOpen] = useState(false);
  const [modalKind, setModalKind] = useState<'user' | 'dept' | 'position' | 'role'>('user');
  const [editingId, setEditingId] = useState<number | null>(null);
  const [form, setForm] = useState<Record<string, any>>({});
  const [formErrors, setFormErrors] = useState<FieldErrors>({});
  const [saving, setSaving] = useState(false);

  const load = useCallback(
    async (nextTab = tab, q = query) => {
      setLoading(true);
      setDenied('');
      try {
        switch (nextTab) {
          case 'users': {
            const response = await api.adminUsers(q.trim() || undefined);
            if (!response.success) {
              setDenied(response.message || '无权限访问管理后台');
              setUsers([]);
              break;
            }
            setUsers(response.users || []);
            setOptions({ depts: response.depts || [], positions: response.positions || [], roles: response.roles || [] });
            break;
          }
          case 'depts': {
            const response = await api.adminDepts();
            if (!response.success) {
              setDenied(response.message || '无权限访问管理后台');
              setDepts([]);
              break;
            }
            setDepts(response.depts || []);
            break;
          }
          case 'positions': {
            const response = await api.adminPositions();
            if (!response.success) {
              setDenied(response.message || '无权限访问管理后台');
              setPositions([]);
              break;
            }
            setPositions(response.positions || []);
            setOptions((prev) => ({ ...prev, depts: response.depts || [] }));
            break;
          }
          case 'roles': {
            const response = await api.adminRoles();
            if (!response.success) {
              setDenied(response.message || '无权限访问管理后台');
              setRoles([]);
              break;
            }
            setRoles(response.roles || []);
            break;
          }
          case 'menus': {
            const response = await api.adminMenus();
            if (!response.success) {
              setDenied(response.message || '无权限访问管理后台');
              setMenus([]);
              break;
            }
            setMenus(response.menus || []);
            break;
          }
          case 'statuses': {
            const response = await api.adminStatuses();
            if (!response.success) {
              setDenied(response.message || '无权限访问管理后台');
              setStatuses([]);
              break;
            }
            setStatuses(response.statuses || []);
            break;
          }
          case 'types': {
            const response = await api.adminTypes();
            if (!response.success) {
              setDenied(response.message || '无权限访问管理后台');
              setTypes([]);
              break;
            }
            setTypes(response.types || []);
            break;
          }
          case 'logs': {
            const response = await api.adminLogs();
            if (!response.success) {
              setDenied(response.message || '无权限访问管理后台');
              setLogs({ logins: [], logs: [] });
              break;
            }
            setLogs({ logins: response.logins || [], logs: response.logs || [] });
            break;
          }
          case 'oplogs': {
            const response = await api.operationLogs({
              module: opModule || undefined,
              keyword: opKeyword.trim() || undefined,
              page: opPage,
              size: 20,
            });
            if (!response.success) {
              setDenied(response.message || '无权限访问管理后台');
              setOpLogs(null);
              break;
            }
            setOpLogs(response);
            break;
          }
          case 'sysmon': {
            const response = await api.systemStatus();
            if (!response.success) {
              setDenied(response.message || '无权限访问管理后台');
              setSysStatus(null);
              break;
            }
            setSysStatus(response);
            break;
          }
          case 'tools': {
            const response = await api.adminToolPermissions();
            if (!response.success) {
              setDenied(response.message || '无权限访问管理后台');
              setToolPerms(null);
              break;
            }
            setToolPerms(response);
            const nextRole = response.roles?.[0]?.id ?? null;
            setPermRole(nextRole);
            setPermDraft(nextRole != null ? { ...(response.matrix?.[String(nextRole)] || {}) } : {});
            break;
          }
          default:
            break;
        }
      } catch (error: any) {
        toast(error?.message || '加载管理数据失败', 'error');
      } finally {
        setLoading(false);
      }
    },
    [tab, query, opModule, opKeyword, opPage, toast],
  );

  useEffect(() => {
    load();
  }, [load]);

  const openModal = (kind: 'user' | 'dept' | 'position' | 'role', item?: any) => {
    setModalKind(kind);
    setEditingId(item?.id ?? null);
    if (kind === 'user') {
      setForm(
        item
          ? {
              username: item.username,
              name: item.name,
              email: item.email || '',
              phone: item.phone || '',
              deptId: item.deptId || '',
              positionId: item.positionId || '',
              roleId: item.roleId || '',
              leaderId: item.leaderId || '',
              sex: '男',
            }
          : { username: '', name: '', password: '', email: '', phone: '', deptId: '', positionId: '', roleId: '', leaderId: '', sex: '男' },
      );
    } else if (kind === 'dept') {
      setForm(item ? { name: item.name, tel: item.tel || '', fax: item.fax || '', addr: item.addr || '', email: item.email || '' } : { name: '', tel: '', fax: '', addr: '', email: '' });
    } else if (kind === 'position') {
      setForm(item ? { name: item.name, level: item.level ?? 1, description: item.description || '', deptId: item.deptId || '' } : { name: '', level: 1, description: '', deptId: '' });
    } else {
      setForm(item ? { name: item.name, value: item.value || '' } : { name: '', value: '' });
    }
    setFormErrors({});
    setModalOpen(true);
  };

  const updateForm = (key: string, value: any) => {
    setForm((prev) => ({ ...prev, [key]: value }));
    if (formErrors[key]) {
      setFormErrors((prev) => ({ ...prev, [key]: '' }));
    }
  };

  const validateModal = (): FieldErrors => {
    const errors: FieldErrors = {};
    const text = (key: string) => String(form[key] ?? '').trim();
    if (modalKind === 'user') {
      if (!editingId && !text('username')) {
        errors.username = '请填写账号';
      } else if (!editingId && !/^[A-Za-z0-9_.-]{2,30}$/.test(text('username'))) {
        errors.username = '账号需为 2-30 位字母、数字、下划线或点';
      }
      if (!text('name')) errors.name = '请填写姓名';
      if (!editingId && text('password') && text('password').length < 6) {
        errors.password = '初始密码至少 6 位';
      }
      if (text('email') && !isEmail(text('email'))) errors.email = '请输入正确的邮箱地址';
      if (text('phone') && !isPhone(text('phone'))) errors.phone = '请输入 11 位手机号';
    } else if (modalKind === 'dept') {
      if (!text('name')) errors.name = '请填写部门名称';
      if (text('email') && !isEmail(text('email'))) errors.email = '请输入正确的邮箱地址';
    } else if (modalKind === 'position') {
      if (!text('name')) errors.name = '请填写职位名称';
      if (form.level != null && form.level !== '' && (!Number.isFinite(Number(form.level)) || Number(form.level) < 1)) {
        errors.level = '职位等级需为不小于 1 的数字';
      }
    } else if (modalKind === 'role') {
      if (!text('name')) errors.name = '请填写角色名称';
    }
    return errors;
  };

  const saveModal = async () => {
    if (saving) return;
    const nextErrors = validateModal();
    setFormErrors(nextErrors);
    if (hasErrors(nextErrors)) {
      return;
    }
    setSaving(true);
    try {
      let response: { success: boolean; message?: string };
      if (modalKind === 'user') {
        const body = {
          ...form,
          deptId: form.deptId === '' ? null : Number(form.deptId),
          positionId: form.positionId === '' ? null : Number(form.positionId),
          roleId: form.roleId === '' ? null : Number(form.roleId),
          leaderId: form.leaderId === '' ? null : Number(form.leaderId),
        };
        response = editingId ? await api.updateUser(editingId, body) : await api.createUser(body);
      } else if (modalKind === 'dept') {
        response = editingId ? await api.updateDept(editingId, form) : await api.createDept(form);
      } else if (modalKind === 'position') {
        const body = { ...form, level: Number(form.level || 1), deptId: form.deptId === '' ? null : Number(form.deptId) };
        response = editingId ? await api.updatePosition(editingId, body) : await api.createPosition(body);
      } else {
        response = editingId ? await api.updateRole(editingId, form) : await api.createRole(form);
      }
      if (!response.success) {
        toast(response.message || '保存失败', 'error');
        return;
      }
      toast('已保存', 'success');
      setModalOpen(false);
      load();
    } catch (error: any) {
      toast(error?.message || '保存失败', 'error');
    } finally {
      setSaving(false);
    }
  };

  const removeItem = async (kind: 'user' | 'dept' | 'position' | 'role', id: number) => {
    try {
      const response =
        kind === 'user'
          ? await api.deleteUser(id)
          : kind === 'dept'
            ? await api.deleteDept(id)
            : kind === 'position'
              ? await api.deletePosition(id)
              : await api.deleteRole(id);
      if (!response.success) {
        toast(response.message || '删除失败', 'error');
        return;
      }
      toast('已删除', 'success');
      load();
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  const toggleLock = async (user: AdminUser) => {
    try {
      const response = await api.lockUser(user.id, !user.locked);
      if (!response.success) {
        toast(response.message || '操作失败', 'error');
        return;
      }
      toast(response.message || '已更新', 'success');
      load();
    } catch (error: any) {
      toast(error?.message || '操作失败', 'error');
    }
  };

  const renderContent = () => {
    if (loading) {
      return (
        <div className="card-body stack">
          <div className="skeleton" style={{ height: 56 }} />
          <div className="skeleton" style={{ height: 56 }} />
          <div className="skeleton" style={{ height: 56 }} />
        </div>
      );
    }
    if (denied) {
      return (
        <div className="empty">
          <div className="empty-icon">
            <Lock size={20} />
          </div>
          <div className="empty-title">{denied}</div>
          <div className="empty-desc">管理后台仅对部门经理及以上角色开放</div>
        </div>
      );
    }
    switch (tab) {
      case 'tools': {
        if (!toolPerms) {
          return null;
        }
        return (
          <div className="card-body">
            <div className="row" style={{ gap: 10, flexWrap: 'wrap', marginBottom: 12 }}>
              <div className="field" style={{ minWidth: 200 }}>
                <label className="field-label">角色</label>
                <select
                  className="select"
                  value={permRole ?? ''}
                  onChange={(event) => {
                    const roleId = Number(event.target.value);
                    setPermRole(roleId);
                    setPermDraft({ ...(toolPerms.matrix?.[String(roleId)] || {}) });
                  }}
                >
                  {toolPerms.roles.map((role) => (
                    <option key={role.id} value={role.id}>
                      {role.name}（{role.members} 人）
                    </option>
                  ))}
                </select>
              </div>
              <div style={{ flex: 1 }} />
              <button className="btn" onClick={resetPerms} disabled={savingPerm}>
                恢复全部权限
              </button>
              <button className="btn btn-primary" onClick={savePerms} disabled={savingPerm}>
                {savingPerm ? <Loader2 size={14} className="spin" /> : null} 保存权限
              </button>
            </div>
            <div className="muted" style={{ fontSize: 12, marginBottom: 10 }}>
              勾选该角色可用的 AI 工具；未配置过的角色默认拥有全部工具权限。保存后 AI 助理只会看到并执行被允许的工具。
            </div>
            <div className="perm-scroll">
              <table className="perm-table">
                <thead>
                  <tr>
                    <th>工具</th>
                    <th>说明</th>
                    <th>类型</th>
                    <th>允许</th>
                  </tr>
                </thead>
                <tbody>
                  {toolPerms.tools.map((tool) => (
                    <tr key={tool.name}>
                      <td>
                        <div style={{ fontWeight: 600 }}>{tool.label}</div>
                        <div className="muted mono" style={{ fontSize: 11 }}>
                          {tool.name}
                        </div>
                      </td>
                      <td style={{ textAlign: 'left', fontSize: 12 }} className="secondary">
                        {tool.description}
                      </td>
                      <td>
                        {tool.requiresConfirmation ? (
                          <span className="badge badge-yellow">需确认</span>
                        ) : (
                          <span className="badge badge-gray">只读</span>
                        )}
                      </td>
                      <td>
                        <input
                          type="checkbox"
                          checked={!!permDraft[tool.name]}
                          onChange={() => setPermDraft((prev) => ({ ...prev, [tool.name]: !prev[tool.name] }))}
                        />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        );
      }
      case 'users':
        return (
          <div className="list">
            {users.map((user) => (
              <div className="list-item" key={user.id}>
                <div className="list-main">
                  <div className="list-title">
                    {user.name}
                    <span className="muted mono" style={{ fontSize: 11 }}>
                      {user.username}
                    </span>
                    {user.locked && <span className="badge badge-red">已冻结</span>}
                    {user.role && <span className="badge badge-blue">{user.role}</span>}
                  </div>
                  <div className="list-meta">
                    <span>部门：{user.dept || '—'}</span>
                    <span>职位：{user.position || '—'}</span>
                    <span>上级：{user.leader || '—'}</span>
                    {user.phone && <span>电话：{user.phone}</span>}
                  </div>
                </div>
                <div className="list-actions">
                  <button className="btn btn-sm" onClick={() => openModal('user', user)}>
                    <Pencil size={13} /> 编辑
                  </button>
                  <button className="btn btn-sm" onClick={() => toggleLock(user)}>
                    {user.locked ? <Unlock size={13} /> : <Lock size={13} />}
                    {user.locked ? '解冻' : '冻结'}
                  </button>
                  <button className="icon-btn" onClick={() => removeItem('user', user.id)} aria-label="删除用户">
                    <Trash2 size={15} />
                  </button>
                </div>
              </div>
            ))}
          </div>
        );
      case 'depts':
        return (
          <div className="list">
            {depts.map((dept) => (
              <div className="list-item" key={dept.id}>
                <div className="list-main">
                  <div className="list-title">
                    {dept.name}
                    <span className="badge badge-gray">{dept.members} 人</span>
                  </div>
                  <div className="list-meta">
                    <span>负责人：{dept.manager || '—'}</span>
                    {dept.tel && <span>电话：{dept.tel}</span>}
                    {dept.addr && <span>地址：{dept.addr}</span>}
                  </div>
                </div>
                <div className="list-actions">
                  <button className="btn btn-sm" onClick={() => openModal('dept', dept)}>
                    <Pencil size={13} /> 编辑
                  </button>
                  <button className="icon-btn" onClick={() => removeItem('dept', dept.id)} aria-label="删除部门">
                    <Trash2 size={15} />
                  </button>
                </div>
              </div>
            ))}
          </div>
        );
      case 'positions':
        return (
          <div className="list">
            {positions.map((position) => (
              <div className="list-item" key={position.id}>
                <div className="list-main">
                  <div className="list-title">
                    {position.name}
                    <span className="badge badge-gray">{position.members} 人</span>
                  </div>
                  <div className="list-meta">
                    <span>部门：{position.dept || '—'}</span>
                    <span>级别：{position.level ?? '—'}</span>
                    {position.description && <span>{position.description}</span>}
                  </div>
                </div>
                <div className="list-actions">
                  <button className="btn btn-sm" onClick={() => openModal('position', position)}>
                    <Pencil size={13} /> 编辑
                  </button>
                  <button className="icon-btn" onClick={() => removeItem('position', position.id)} aria-label="删除职位">
                    <Trash2 size={15} />
                  </button>
                </div>
              </div>
            ))}
          </div>
        );
      case 'roles':
        return (
          <div className="list">
            {roles.map((role) => (
              <div className="list-item" key={role.id}>
                <div className="list-main">
                  <div className="list-title">
                    {role.name}
                    <span className="badge badge-gray">{role.members} 人</span>
                  </div>
                  <div className="list-meta">{role.value || '—'}</div>
                </div>
                <div className="list-actions">
                  <button className="btn btn-sm" onClick={() => openModal('role', role)}>
                    <Pencil size={13} /> 编辑
                  </button>
                  <button className="icon-btn" onClick={() => removeItem('role', role.id)} aria-label="删除角色">
                    <Trash2 size={15} />
                  </button>
                </div>
              </div>
            ))}
          </div>
        );
      case 'menus':
        return (
          <div className="list">
            {menus.map((menu) => (
              <div className="list-item" key={menu.id}>
                <div className="list-main">
                  <div className="list-title">
                    {menu.name}
                    <span className="badge badge-gray">L{menu.grade ?? 1}</span>
                    {!menu.visible && <span className="badge badge-red">隐藏</span>}
                  </div>
                  <div className="list-meta">
                    <span className="mono">{menu.url || '—'}</span>
                    <span>排序：{menu.sort ?? '—'}</span>
                  </div>
                </div>
              </div>
            ))}
          </div>
        );
      case 'statuses':
        return (
          <div className="list">
            {statuses.map((status) => (
              <div className="list-item" key={status.id}>
                <div className="list-main">
                  <div className="list-title">
                    {status.name}
                    <span className="badge badge-gray">{status.model}</span>
                  </div>
                  <div className="list-meta">
                    <span>ID：{status.id}</span>
                    <span>颜色：{status.color || '—'}</span>
                  </div>
                </div>
              </div>
            ))}
          </div>
        );
      case 'types':
        return (
          <div className="list">
            {types.map((type) => (
              <div className="list-item" key={type.id}>
                <div className="list-main">
                  <div className="list-title">
                    {type.name}
                    <span className="badge badge-gray">{type.model}</span>
                  </div>
                  <div className="list-meta">
                    <span>ID：{type.id}</span>
                    <span>颜色：{type.color || '—'}</span>
                  </div>
                </div>
              </div>
            ))}
          </div>
        );
      case 'logs':
        return (
          <div className="stack">
            <div className="card">
              <div className="card-header">
                <div className="card-title">登录记录</div>
                <span className="badge badge-gray">{logs.logins.length} 条</span>
              </div>
              <div className="card-body stack" style={{ gap: 8 }}>
                {logs.logins.map((login) => (
                  <div key={login.id} className="insight-process-row">
                    <div className="list-meta">
                      <span style={{ fontWeight: 600 }}>{login.name || login.username || '—'}</span>
                      <span>{login.time}</span>
                      <span>IP：{login.ip || '—'}</span>
                    </div>
                    <div className="muted" style={{ fontSize: 12 }}>
                      {login.browser || '未知设备'}
                    </div>
                  </div>
                ))}
              </div>
            </div>
            <div className="card">
              <div className="card-header">
                <div className="card-title">操作日志</div>
                <span className="badge badge-gray">{logs.logs.length} 条</span>
              </div>
              <div className="card-body stack" style={{ gap: 8 }}>
                {logs.logs.map((log) => (
                  <div key={log.id} className="insight-process-row">
                    <div className="list-meta">
                      <span style={{ fontWeight: 600 }}>{log.name || '—'}</span>
                      <span>{log.title || '—'}</span>
                      <span>{log.time}</span>
                    </div>
                    <div className="muted mono" style={{ fontSize: 11 }}>
                      {log.url}
                    </div>
                  </div>
                ))}
              </div>
            </div>
          </div>
        );
      case 'oplogs': {
        if (!opLogs) {
          return null;
        }
        const totalPages = Math.max(1, Math.ceil(opLogs.total / opLogs.size));
        return (
          <div className="card-body stack">
            <div className="row" style={{ gap: 8, flexWrap: 'wrap', alignItems: 'flex-end' }}>
              <div className="field" style={{ minWidth: 160 }}>
                <label className="field-label">模块</label>
                <select
                  className="select"
                  value={opModule}
                  onChange={(event) => {
                    setOpModule(event.target.value);
                    setOpPage(1);
                  }}
                >
                  <option value="">全部模块</option>
                  {opLogs.modules.map((module) => (
                    <option key={module} value={module}>
                      {module}
                    </option>
                  ))}
                </select>
              </div>
              <div className="field" style={{ flex: 1, minWidth: 200 }}>
                <label className="field-label">关键词</label>
                <input
                  className="input"
                  placeholder="操作人、动作、对象或详情"
                  value={opKeyword}
                  onChange={(event) => setOpKeyword(event.target.value)}
                  onKeyDown={(event) => {
                    if (event.key === 'Enter') {
                      setOpPage(1);
                      load('oplogs', '');
                    }
                  }}
                />
              </div>
              <button
                className="btn"
                onClick={() => {
                  setOpPage(1);
                  load('oplogs', '');
                }}
              >
                <Search size={14} /> 查询
              </button>
              <span className="badge badge-gray">共 {opLogs.total} 条</span>
            </div>
            {opLogs.items.length === 0 ? (
              <div className="empty">
                <div className="empty-icon">
                  <History size={20} />
                </div>
                <div className="empty-title">暂无操作记录</div>
                <div className="empty-desc">管理员对用户、部门、角色、工具权限、流程模板与 API 令牌的操作会自动记录在这里</div>
              </div>
            ) : (
              <div className="profile-login-table-wrap">
                <table className="profile-login-table">
                  <thead>
                    <tr>
                      <th>时间</th>
                      <th>操作人</th>
                      <th>模块</th>
                      <th>动作</th>
                      <th>对象</th>
                      <th>详情</th>
                      <th>IP</th>
                    </tr>
                  </thead>
                  <tbody>
                    {opLogs.items.map((item) => (
                      <tr key={item.id}>
                        <td style={{ whiteSpace: 'nowrap' }}>{item.createdAt}</td>
                        <td>{item.userName || '—'}</td>
                        <td>
                          <span className="badge badge-gray">{item.module}</span>
                        </td>
                        <td>{item.action}</td>
                        <td>{item.target || '—'}</td>
                        <td className="muted" style={{ maxWidth: 260 }}>
                          {item.detail || '—'}
                        </td>
                        <td className="profile-login-ip">{item.ip || '—'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            {totalPages > 1 && (
              <div className="row" style={{ gap: 8, justifyContent: 'flex-end' }}>
                <button className="btn btn-sm" disabled={opPage <= 1} onClick={() => setOpPage((page) => Math.max(1, page - 1))}>
                  上一页
                </button>
                <span className="muted" style={{ fontSize: 12 }}>
                  第 {opPage} / {totalPages} 页
                </span>
                <button className="btn btn-sm" disabled={opPage >= totalPages} onClick={() => setOpPage((page) => page + 1)}>
                  下一页
                </button>
              </div>
            )}
          </div>
        );
      }
      case 'sysmon': {
        if (!sysStatus) {
          return null;
        }
        const { app, db, realtime, ai, jobs, logs, alerts } = sysStatus;
        const metricsPath = '/api/metrics/prometheus';
        const scrapeUrl = `${window.location.origin}${metricsPath}`;
        const prometheusConfig = `scrape_configs:\n  - job_name: oasys\n    metrics_path: ${metricsPath}\n    scrape_interval: 30s\n    authorization:\n      type: Bearer\n      credentials: \${METRICS_TOKEN}\n    static_configs:\n      - targets: ['${window.location.host}']`;
        const alertLevelLabel = (level: string) => (level === 'critical' ? '严重' : level === 'warning' ? '警告' : '提示');
        const alertLevelBadge = (level: string) =>
          level === 'critical' ? 'badge-red' : level === 'warning' ? 'badge-yellow' : 'badge-blue';
        const countEntries: { key: string; label: string }[] = [
          { key: 'users', label: '用户' },
          { key: 'processes', label: '流程' },
          { key: 'tasks', label: '任务' },
          { key: 'notices', label: '通知' },
          { key: 'conversations', label: 'AI 会话' },
          { key: 'toolAudits', label: '工具调用' },
        ];
        return (
          <div className="card-body stack">
            <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
              <span className="badge badge-green">
                <Server size={12} style={{ verticalAlign: -2, marginRight: 4 }} /> 服务运行中 · {app.uptimeText}
              </span>
              <span className="badge badge-gray">版本 {app.version}</span>
              <span className="badge badge-gray">{app.os}</span>
              <span className="badge badge-gray">Java {app.javaVersion}</span>
              <span className="badge badge-gray">{app.processors} 核 · {app.threadCount} 线程</span>
              <span className="muted" style={{ fontSize: 12 }}>
                采集时间 {sysStatus.generatedAt}
              </span>
            </div>

            <div className="stat-grid">
              <div className="card stat-card">
                <div className="stat-label">
                  <Cpu size={14} /> 堆内存
                </div>
                <div className="stat-value">
                  {app.heapUsedMb} / {app.heapMaxMb} MB
                </div>
                <div className="stat-hint">
                  已使用 {app.heapUsedPercent}% · 启动于 {app.startedAt}
                </div>
                <div
                  style={{
                    height: 6,
                    borderRadius: 3,
                    background: 'var(--bg-inset)',
                    overflow: 'hidden',
                    marginTop: 8,
                  }}
                >
                  <div
                    style={{
                      width: `${Math.min(100, Math.max(0, app.heapUsedPercent))}%`,
                      height: '100%',
                      background: app.heapUsedPercent >= 85 ? 'var(--danger)' : app.heapUsedPercent >= 65 ? '#d4a72c' : 'var(--success)',
                    }}
                  />
                </div>
              </div>
              <div className="card stat-card">
                <div className="stat-label">
                  <Database size={14} /> 数据库
                </div>
                <div className="stat-value">{db.ok ? `${db.latencyMs} ms` : '异常'}</div>
                <div className="stat-hint">
                  {db.ok ? `连通正常 · 用户 ${db.counts.users ?? '—'} · 流程 ${db.counts.processes ?? '—'}` : db.error || '连接失败'}
                </div>
              </div>
              <div className="card stat-card">
                <div className="stat-label">
                  <Activity size={14} /> 实时连接
                </div>
                <div className="stat-value">{realtime.sseUsers} 人</div>
                <div className="stat-hint">{realtime.sseConnections} 个 SSE 长连接在线</div>
              </div>
              <div className="card stat-card">
                <div className="stat-label">
                  <Timer size={14} /> AI 今日用量
                </div>
                <div className="stat-value">{ai.todayCalls} 次</div>
                <div className="stat-hint">
                  {ai.todayTokens} tokens · 成功率 {ai.todaySuccessRate}% · 累计 {ai.totalCalls} 次
                </div>
              </div>
            </div>

            <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
              {countEntries.map((item) => (
                <span key={item.key} className="badge badge-gray">
                  {item.label} {db.counts[item.key] ?? '—'}
                </span>
              ))}
              {ai.lastCallAt && <span className="badge badge-blue">最近 AI 调用 {ai.lastCallAt}</span>}
            </div>

            <div style={{ border: '1px solid var(--border)', borderRadius: 10, padding: 14 }}>
              <div
                className="row"
                style={{ justifyContent: 'space-between', gap: 10, flexWrap: 'wrap', marginBottom: 10 }}
              >
                <div className="card-title" style={{ marginBottom: 0 }}>
                  <Bell size={15} /> 可观测性与告警
                  {alerts.active.length > 0 ? (
                    <span className="badge badge-red" style={{ marginLeft: 8 }}>
                      {alerts.active.length} 项活跃告警
                    </span>
                  ) : (
                    <span className="badge badge-green" style={{ marginLeft: 8 }}>
                      运行正常
                    </span>
                  )}
                </div>
                <div className="row" style={{ gap: 6, flexWrap: 'wrap' }}>
                  <button className="btn btn-sm" onClick={() => copyText(scrapeUrl, '已复制指标地址')}>
                    <Copy size={13} /> 复制指标地址
                  </button>
                  <button
                    className="btn btn-sm"
                    onClick={() => copyText(prometheusConfig, '已复制 Prometheus 配置')}
                  >
                    <Copy size={13} /> 复制 Prometheus 配置
                  </button>
                  <a
                    className="btn btn-sm"
                    href="/api/workspace/admin/metrics/prometheus"
                    target="_blank"
                    rel="noreferrer"
                  >
                    <Download size={13} /> 查看指标
                  </a>
                  <button
                    className="btn btn-sm"
                    onClick={() => runAlertAction('check')}
                    disabled={alertBusy !== null}
                  >
                    {alertBusy === 'check' ? <Loader2 size={13} className="spin" /> : <RefreshCw size={13} />}{' '}
                    立即检查
                  </button>
                  <button
                    className="btn btn-sm"
                    onClick={() => runAlertAction('test')}
                    disabled={alertBusy !== null}
                  >
                    {alertBusy === 'test' ? <Loader2 size={13} className="spin" /> : <Send size={13} />} 发送测试告警
                  </button>
                </div>
              </div>

              <div className="row" style={{ gap: 8, flexWrap: 'wrap', marginBottom: 10 }}>
                <span className={`badge ${alerts.enabled ? 'badge-blue' : 'badge-gray'}`}>
                  告警检查 {alerts.enabled ? '已启用' : '已停用'}
                </span>
                <span className={`badge ${alerts.webhookConfigured ? 'badge-green' : 'badge-gray'}`}>
                  {alerts.webhookConfigured
                    ? `Webhook 已配置${alerts.webhookUrl ? ` · ${alerts.webhookUrl}` : ''}`
                    : 'Webhook 未配置（仅站内记录）'}
                </span>
                <span className="badge badge-gray">堆内存阈值 {alerts.heapThreshold}%</span>
                <span className="badge badge-gray">冷却 {alerts.cooldownMinutes} 分钟</span>
                <span className="badge badge-gray">累计通知 {alerts.totalAlerts} 条</span>
                <span className="muted" style={{ fontSize: 12 }}>
                  Prometheus 抓取地址 <code>{scrapeUrl}</code>
                </span>
              </div>

              {alerts.active.length > 0 && (
                <div className="stack" style={{ gap: 6, marginBottom: 12 }}>
                  {alerts.active.map((item) => (
                    <div key={item.key} className="row" style={{ gap: 8, alignItems: 'flex-start' }}>
                      <span className={`badge ${alertLevelBadge(item.level)}`}>{alertLevelLabel(item.level)}</span>
                      <div>
                        <div style={{ fontWeight: 600 }}>{item.title}</div>
                        <div className="muted" style={{ fontSize: 12 }}>
                          {item.message}
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              )}

              <div className="muted" style={{ fontSize: 12, marginBottom: 8 }}>
                告警规则：堆内存使用率 ≥ {alerts.heapThreshold}%、数据库不可用、定时任务执行失败、今日 AI 调用 ≥ 5 次且成功率 &lt; 80%；同一告警 {alerts.cooldownMinutes} 分钟内不重复推送。
                外部抓取使用 <code>Authorization: Bearer &lt;METRICS_TOKEN&gt;</code> 或管理员登录态。
              </div>

              {alerts.recent.length === 0 ? (
                <div className="muted" style={{ fontSize: 12 }}>
                  暂无告警通知记录
                </div>
              ) : (
                <>
                  <div className="profile-login-table-wrap">
                    <table className="profile-login-table">
                      <thead>
                        <tr>
                          <th>时间</th>
                          <th>级别</th>
                          <th>标题</th>
                          <th>内容</th>
                          <th>投递</th>
                        </tr>
                      </thead>
                      <tbody>
                        {alerts.recent.slice(0, 10).map((item, index) => (
                          <tr key={`${item.time}-${item.key}-${index}`}>
                            <td className="muted" style={{ whiteSpace: 'nowrap' }}>
                              {item.time}
                            </td>
                            <td>
                              <span className={`badge ${alertLevelBadge(item.level)}`}>
                                {alertLevelLabel(item.level)}
                              </span>
                            </td>
                            <td>{item.title}</td>
                            <td className="muted" style={{ maxWidth: 320 }}>
                              {item.message}
                            </td>
                            <td>
                              {item.webhookConfigured ? (
                                item.delivered ? (
                                  <span className="badge badge-green">已投递</span>
                                ) : (
                                  <span className="badge badge-red" title={item.error}>
                                    投递失败
                                  </span>
                                )
                              ) : (
                                <span className="badge badge-gray">仅站内</span>
                              )}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                  {alerts.recent.length > 10 && (
                    <div className="muted" style={{ fontSize: 12, marginTop: 6 }}>
                      仅显示最近 10 条，共 {alerts.recent.length} 条记录
                    </div>
                  )}
                </>
              )}
            </div>

            <div>
              <div className="card-title" style={{ marginBottom: 8 }}>
                <Timer size={15} /> 定时任务
              </div>
              <div className="profile-login-table-wrap">
                <table className="profile-login-table">
                  <thead>
                    <tr>
                      <th>任务</th>
                      <th>调度</th>
                      <th>最近运行</th>
                      <th>状态</th>
                      <th>结果</th>
                      <th>耗时</th>
                    </tr>
                  </thead>
                  <tbody>
                    {jobs.map((job) => (
                      <tr key={job.name}>
                        <td>
                          <div>{job.name}</div>
                          <div className="muted" style={{ fontSize: 12 }}>
                            {job.description}
                          </div>
                        </td>
                        <td className="muted">{job.schedule}</td>
                        <td className="muted" style={{ whiteSpace: 'nowrap' }}>
                          {job.ran ? job.lastRunAt : '—'}
                        </td>
                        <td>
                          {job.ran ? (
                            <span className={`badge ${job.ok ? 'badge-green' : 'badge-red'}`}>{job.ok ? '成功' : '失败'}</span>
                          ) : (
                            <span className="badge badge-gray">尚未执行</span>
                          )}
                        </td>
                        <td className="muted" style={{ maxWidth: 260 }}>
                          {job.ran ? job.detail || '—' : '—'}
                        </td>
                        <td className="muted" style={{ whiteSpace: 'nowrap' }}>
                          {job.ran && job.durationMs > 0 ? `${job.durationMs} ms` : '—'}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>

            <div>
              <div className="card-title" style={{ marginBottom: 8 }}>
                <AlertTriangle size={15} /> 最近告警日志
                <span className="badge badge-gray" style={{ marginLeft: 8 }}>
                  {logs.length} 条
                </span>
              </div>
              {logs.length === 0 ? (
                <div className="empty">
                  <div className="empty-icon">
                    <AlertTriangle size={20} />
                  </div>
                  <div className="empty-title">暂无告警</div>
                  <div className="empty-desc">服务启动以来的 WARN / ERROR 日志会显示在这里，最多保留最近 50 条</div>
                </div>
              ) : (
                <div className="profile-login-table-wrap">
                  <table className="profile-login-table">
                    <thead>
                      <tr>
                        <th>时间</th>
                        <th>级别</th>
                        <th>来源</th>
                        <th>内容</th>
                      </tr>
                    </thead>
                    <tbody>
                      {logs.map((log, index) => (
                        <tr key={`${log.time}-${index}`}>
                          <td className="muted" style={{ whiteSpace: 'nowrap' }}>
                            {log.time}
                          </td>
                          <td>
                            <span className={`badge ${log.level === 'ERROR' ? 'badge-red' : 'badge-yellow'}`}>{log.level}</span>
                          </td>
                          <td className="muted">{log.logger || '—'}</td>
                          <td className="muted" style={{ maxWidth: 420 }}>
                            {log.message}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          </div>
        );
      }
      default:
        return null;
    }
  };

  const savePerms = async () => {
    if (permRole == null || !toolPerms) {
      return;
    }
    setSavingPerm(true);
    try {
      const tools = toolPerms.tools.filter((tool) => permDraft[tool.name]).map((tool) => tool.name);
      const response = await api.saveToolPermissions(permRole, tools);
      if (!response.success) {
        toast(response.message || '保存失败', 'error');
        return;
      }
      if (response.matrix) {
        setToolPerms({ ...toolPerms, matrix: response.matrix });
      }
      toast('工具权限已保存', 'success');
    } catch (error: any) {
      toast(error?.message || '保存失败', 'error');
    } finally {
      setSavingPerm(false);
    }
  };

  const resetPerms = async () => {
    if (permRole == null || !toolPerms) {
      return;
    }
    setSavingPerm(true);
    try {
      const response = await api.resetToolPermissions(permRole);
      if (!response.success) {
        toast(response.message || '操作失败', 'error');
        return;
      }
      if (response.matrix) {
        setToolPerms({ ...toolPerms, matrix: response.matrix });
        setPermDraft({ ...(response.matrix[String(permRole)] || {}) });
      }
      toast('已恢复该角色的全部工具权限', 'success');
    } catch (error: any) {
      toast(error?.message || '操作失败', 'error');
    } finally {
      setSavingPerm(false);
    }
  };

  const copyText = async (text: string, label: string) => {
    try {
      await navigator.clipboard.writeText(text);
      toast(label, 'success');
    } catch {
      toast('复制失败，请手动复制', 'error');
    }
  };

  const runAlertAction = async (action: 'test' | 'check') => {
    if (alertBusy) {
      return;
    }
    setAlertBusy(action);
    try {
      const response = action === 'test' ? await api.testMonitorAlert() : await api.checkMonitorAlerts();
      if (!response.success) {
        toast(response.message || '操作失败', 'error');
        return;
      }
      toast(response.message || (action === 'test' ? '测试告警已发送' : '检查完成'), 'success');
      const status = await api.systemStatus();
      if (status.success) {
        setSysStatus(status);
      }
    } catch (error: any) {
      toast(error?.message || '操作失败', 'error');
    } finally {
      setAlertBusy(null);
    }
  };

  const canCreate = tab === 'users' || tab === 'depts' || tab === 'positions' || tab === 'roles';

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">系统管理</h1>
          <div className="page-desc">用户、部门、职位、角色与系统配置</div>
        </div>
        <div className="row">
          <button className="btn" onClick={() => load()} disabled={loading}>
            <RefreshCw size={14} className={loading ? 'spin' : ''} /> 刷新
          </button>
          {canCreate && !denied && (
            <button className="btn btn-primary" onClick={() => openModal(tab === 'users' ? 'user' : tab === 'depts' ? 'dept' : tab === 'positions' ? 'position' : 'role')}>
              <Plus size={14} /> 新建
            </button>
          )}
        </div>
      </div>

      <div className="tabs" style={{ flexWrap: 'wrap' }}>
        {TABS.map((item) => (
          <button
            key={item.key}
            className={`tab ${tab === item.key ? 'active' : ''}`}
            onClick={() => {
              setTab(item.key);
              setQuery('');
              load(item.key, '');
            }}
          >
            <item.icon size={13} style={{ marginRight: 4 }} />
            {item.label}
          </button>
        ))}
      </div>

      <div className="card">
        {tab === 'users' && (
          <div className="card-header">
            <div className="card-title">
              <Users size={15} /> 用户列表
              <span className="badge badge-gray">{users.length} 人</span>
            </div>
            <div className="conversation-search" style={{ border: '1px solid var(--border)', borderRadius: 6, padding: '4px 8px' }}>
              <Search size={13} />
              <input
                placeholder="搜索账号或姓名..."
                value={query}
                onChange={(event) => setQuery(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === 'Enter') load('users', query);
                }}
                style={{ width: 160 }}
              />
            </div>
          </div>
        )}
        {renderContent()}
      </div>

      {modalOpen && (
        <Modal
          title={
            (editingId ? '编辑' : '新建') +
            (modalKind === 'user' ? '用户' : modalKind === 'dept' ? '部门' : modalKind === 'position' ? '职位' : '角色')
          }
          onClose={() => setModalOpen(false)}
          footer={
            <>
              <button className="btn" onClick={() => setModalOpen(false)} disabled={saving}>
                取消
              </button>
              <button className="btn btn-primary" onClick={saveModal} disabled={saving}>
                {saving ? <Loader2 size={14} className="spin" /> : null} 保存
              </button>
            </>
          }
        >
          <div className="stack">
            {modalKind === 'user' && (
              <>
                <div className="row" style={{ gap: 12 }}>
                  <Field label="账号" required={!editingId} error={formErrors.username} style={{ flex: 1 }}>
                    <input
                      className={`input${formErrors.username ? ' is-invalid' : ''}`}
                      value={form.username || ''}
                      disabled={!!editingId}
                      autoFocus={!editingId}
                      aria-invalid={!!formErrors.username}
                      onChange={(event) => updateForm('username', event.target.value)}
                    />
                  </Field>
                  <Field label="姓名" required error={formErrors.name} style={{ flex: 1 }}>
                    <input
                      className={`input${formErrors.name ? ' is-invalid' : ''}`}
                      value={form.name || ''}
                      aria-invalid={!!formErrors.name}
                      onChange={(event) => updateForm('name', event.target.value)}
                    />
                  </Field>
                </div>
                {!editingId && (
                  <Field label="初始密码（默认 123456）" error={formErrors.password} hint="留空则使用默认密码 123456，至少 6 位">
                    <input
                      className={`input${formErrors.password ? ' is-invalid' : ''}`}
                      type="password"
                      autoComplete="new-password"
                      value={form.password || ''}
                      aria-invalid={!!formErrors.password}
                      onChange={(event) => updateForm('password', event.target.value)}
                    />
                  </Field>
                )}
                <div className="row" style={{ gap: 12 }}>
                  <div className="field" style={{ flex: 1 }}>
                    <label className="field-label">部门</label>
                    <select className="select" value={form.deptId ?? ''} onChange={(event) => updateForm('deptId', event.target.value)}>
                      <option value="">未分配</option>
                      {options.depts.map((dept) => (
                        <option key={dept.id} value={dept.id}>
                          {dept.name}
                        </option>
                      ))}
                    </select>
                  </div>
                  <div className="field" style={{ flex: 1 }}>
                    <label className="field-label">职位</label>
                    <select className="select" value={form.positionId ?? ''} onChange={(event) => updateForm('positionId', event.target.value)}>
                      <option value="">未分配</option>
                      {options.positions.map((position) => (
                        <option key={position.id} value={position.id}>
                          {position.name}
                        </option>
                      ))}
                    </select>
                  </div>
                </div>
                <div className="row" style={{ gap: 12 }}>
                  <div className="field" style={{ flex: 1 }}>
                    <label className="field-label">角色</label>
                    <select className="select" value={form.roleId ?? ''} onChange={(event) => updateForm('roleId', event.target.value)}>
                      <option value="">未分配</option>
                      {options.roles.map((role) => (
                        <option key={role.id} value={role.id}>
                          {role.name}
                        </option>
                      ))}
                    </select>
                  </div>
                  <div className="field" style={{ flex: 1 }}>
                    <label className="field-label">性别</label>
                    <select className="select" value={form.sex || '男'} onChange={(event) => updateForm('sex', event.target.value)}>
                      <option value="男">男</option>
                      <option value="女">女</option>
                    </select>
                  </div>
                </div>
                <div className="row" style={{ gap: 12 }}>
                  <Field label="邮箱" error={formErrors.email} style={{ flex: 1 }}>
                    <input
                      className={`input${formErrors.email ? ' is-invalid' : ''}`}
                      type="email"
                      value={form.email || ''}
                      aria-invalid={!!formErrors.email}
                      onChange={(event) => updateForm('email', event.target.value)}
                    />
                  </Field>
                  <Field label="手机号" error={formErrors.phone} style={{ flex: 1 }}>
                    <input
                      className={`input${formErrors.phone ? ' is-invalid' : ''}`}
                      type="tel"
                      value={form.phone || ''}
                      aria-invalid={!!formErrors.phone}
                      onChange={(event) => updateForm('phone', event.target.value)}
                    />
                  </Field>
                </div>
              </>
            )}
            {modalKind === 'dept' && (
              <>
                <Field label="部门名称" required error={formErrors.name}>
                  <input
                    className={`input${formErrors.name ? ' is-invalid' : ''}`}
                    value={form.name || ''}
                    autoFocus
                    aria-invalid={!!formErrors.name}
                    onChange={(event) => updateForm('name', event.target.value)}
                  />
                </Field>
                <div className="row" style={{ gap: 12 }}>
                  <div className="field" style={{ flex: 1 }}>
                    <label className="field-label">电话</label>
                    <input className="input" value={form.tel || ''} onChange={(event) => updateForm('tel', event.target.value)} />
                  </div>
                  <div className="field" style={{ flex: 1 }}>
                    <label className="field-label">传真</label>
                    <input className="input" value={form.fax || ''} onChange={(event) => updateForm('fax', event.target.value)} />
                  </div>
                </div>
                <div className="field">
                  <label className="field-label">地址</label>
                  <input className="input" value={form.addr || ''} onChange={(event) => updateForm('addr', event.target.value)} />
                </div>
                <Field label="邮箱" error={formErrors.email}>
                  <input
                    className={`input${formErrors.email ? ' is-invalid' : ''}`}
                    type="email"
                    value={form.email || ''}
                    aria-invalid={!!formErrors.email}
                    onChange={(event) => updateForm('email', event.target.value)}
                  />
                </Field>
              </>
            )}
            {modalKind === 'position' && (
              <>
                <Field label="职位名称" required error={formErrors.name}>
                  <input
                    className={`input${formErrors.name ? ' is-invalid' : ''}`}
                    value={form.name || ''}
                    autoFocus
                    aria-invalid={!!formErrors.name}
                    onChange={(event) => updateForm('name', event.target.value)}
                  />
                </Field>
                <div className="row" style={{ gap: 12 }}>
                  <div className="field" style={{ flex: 1 }}>
                    <label className="field-label">所属部门</label>
                    <select className="select" value={form.deptId ?? ''} onChange={(event) => updateForm('deptId', event.target.value)}>
                      <option value="">未分配</option>
                      {options.depts.map((dept) => (
                        <option key={dept.id} value={dept.id}>
                          {dept.name}
                        </option>
                      ))}
                    </select>
                  </div>
                  <Field label="级别" error={formErrors.level} style={{ flex: 1 }}>
                    <input
                      className={`input${formErrors.level ? ' is-invalid' : ''}`}
                      type="number"
                      min={1}
                      value={form.level ?? 1}
                      aria-invalid={!!formErrors.level}
                      onChange={(event) => updateForm('level', event.target.value)}
                    />
                  </Field>
                </div>
                <div className="field">
                  <label className="field-label">描述</label>
                  <input className="input" value={form.description || ''} onChange={(event) => updateForm('description', event.target.value)} />
                </div>
              </>
            )}
            {modalKind === 'role' && (
              <>
                <Field label="角色名称" required error={formErrors.name}>
                  <input
                    className={`input${formErrors.name ? ' is-invalid' : ''}`}
                    value={form.name || ''}
                    autoFocus
                    aria-invalid={!!formErrors.name}
                    onChange={(event) => updateForm('name', event.target.value)}
                  />
                </Field>
                <div className="field">
                  <label className="field-label">角色值</label>
                  <input className="input" value={form.value || ''} onChange={(event) => updateForm('value', event.target.value)} />
                </div>
              </>
            )}
          </div>
        </Modal>
      )}
    </div>
  );
}
