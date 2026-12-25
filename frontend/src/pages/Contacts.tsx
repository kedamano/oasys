import { useCallback, useEffect, useState } from 'react';
import { Building2, Mail, Phone, Plus, Search, Trash2, Users } from 'lucide-react';
import { api } from '../api';
import { useToast } from '../components/Toast';
import { Modal } from '../components/Modal';
import type { AddressContact, Contact } from '../types';

export function Contacts() {
  const { toast } = useToast();
  const [tab, setTab] = useState<'colleagues' | 'address'>('colleagues');
  const [contacts, setContacts] = useState<Contact[]>([]);
  const [addresses, setAddresses] = useState<AddressContact[]>([]);
  const [keyword, setKeyword] = useState('');
  const [loading, setLoading] = useState(true);
  const [addOpen, setAddOpen] = useState(false);
  const [form, setForm] = useState({ name: '', phone: '', email: '', company: '', address: '', catalog: '默认', remark: '' });
  const [saving, setSaving] = useState(false);

  const load = useCallback(
    async (search: string, nextTab = tab) => {
      setLoading(true);
      try {
        if (nextTab === 'colleagues') {
          const response = await api.contacts(search.trim());
          setContacts((response.data as Contact[]) || []);
        } else {
          const response = await api.address(search.trim() || undefined);
          setAddresses(response.contacts || []);
        }
      } catch (error: any) {
        toast(error?.message || '加载通讯录失败', 'error');
      } finally {
        setLoading(false);
      }
    },
    [tab, toast],
  );

  useEffect(() => {
    load('', tab);
  }, [load, tab]);

  const addAddress = async () => {
    if (!form.name.trim() || saving) return;
    setSaving(true);
    try {
      const response = await api.createAddress(form);
      if (!response.success) {
        toast(response.message || '保存失败', 'error');
        return;
      }
      toast('联系人已添加', 'success');
      setAddOpen(false);
      setForm({ name: '', phone: '', email: '', company: '', address: '', catalog: '默认', remark: '' });
      load('', 'address');
    } catch (error: any) {
      toast(error?.message || '保存失败', 'error');
    } finally {
      setSaving(false);
    }
  };

  const removeAddress = async (id: number) => {
    try {
      await api.deleteAddress(id);
      toast('联系人已删除', 'success');
      load('', 'address');
    } catch (error: any) {
      toast(error?.message || '删除失败', 'error');
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">通讯录</h1>
          <div className="page-desc">同事通讯录与个人地址簿</div>
        </div>
        {tab === 'address' && (
          <button className="btn btn-primary" onClick={() => setAddOpen(true)}>
            <Plus size={14} /> 添加联系人
          </button>
        )}
      </div>

      <div className="tabs">
        <button
          className={`tab ${tab === 'colleagues' ? 'active' : ''}`}
          onClick={() => {
            setTab('colleagues');
            setKeyword('');
          }}
        >
          <Users size={13} style={{ marginRight: 4 }} /> 同事通讯录
        </button>
        <button
          className={`tab ${tab === 'address' ? 'active' : ''}`}
          onClick={() => {
            setTab('address');
            setKeyword('');
          }}
        >
          <Building2 size={13} style={{ marginRight: 4 }} /> 地址簿
        </button>
      </div>

      <div className="toolbar">
        <div className="row" style={{ flex: 1 }}>
          <Search size={15} className="muted" />
          <input
            className="input"
            placeholder={tab === 'colleagues' ? '输入姓名、部门、职位或电话...' : '输入姓名、公司或电话...'}
            value={keyword}
            onChange={(event) => setKeyword(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter') {
                load(keyword);
              }
            }}
          />
        </div>
        <button className="btn btn-primary" onClick={() => load(keyword)} disabled={loading}>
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

      {tab === 'colleagues' ? (
        loading ? (
          <div className="grid-3">
            <div className="skeleton" style={{ height: 76 }} />
            <div className="skeleton" style={{ height: 76 }} />
            <div className="skeleton" style={{ height: 76 }} />
          </div>
        ) : contacts.length === 0 ? (
          <div className="card">
            <div className="empty">
              <div className="empty-icon">
                <Users size={20} />
              </div>
              <div className="empty-title">没有找到匹配的同事</div>
              <div className="empty-desc">换个关键词试试</div>
            </div>
          </div>
        ) : (
          <div className="grid-3">
            {contacts.map((contact) => (
              <div className="card contact-card" key={contact.username}>
                <div className="avatar">{contact.name?.slice(0, 1) || '?'}</div>
                <div style={{ minWidth: 0 }}>
                  <div className="contact-name">{contact.name}</div>
                  <div className="contact-meta">
                    {contact.dept}
                    {contact.position ? ` · ${contact.position}` : ''}
                  </div>
                  <div className="contact-meta row" style={{ marginTop: 4, gap: 10 }}>
                    {contact.phone && (
                      <span className="row" style={{ gap: 4 }}>
                        <Phone size={11} /> {contact.phone}
                      </span>
                    )}
                    {contact.email && (
                      <span className="row" style={{ gap: 4, minWidth: 0 }}>
                        <Mail size={11} />
                        <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{contact.email}</span>
                      </span>
                    )}
                  </div>
                </div>
              </div>
            ))}
          </div>
        )
      ) : loading ? (
        <div className="grid-3">
          <div className="skeleton" style={{ height: 76 }} />
          <div className="skeleton" style={{ height: 76 }} />
        </div>
      ) : addresses.length === 0 ? (
        <div className="card">
          <div className="empty">
            <div className="empty-icon">
              <Building2 size={20} />
            </div>
            <div className="empty-title">地址簿还是空的</div>
            <div className="empty-desc">点击「添加联系人」保存外部联系人信息</div>
          </div>
        </div>
      ) : (
        <div className="grid-3">
          {addresses.map((contact) => (
            <div className="card contact-card" key={contact.id}>
              <div className="avatar">{contact.name?.slice(0, 1) || '?'}</div>
              <div style={{ minWidth: 0, flex: 1 }}>
                <div className="contact-name">
                  {contact.name}
                  {contact.catalog && <span className="badge badge-gray" style={{ marginLeft: 6 }}>{contact.catalog}</span>}
                </div>
                <div className="contact-meta">{contact.company || '—'}</div>
                <div className="contact-meta row" style={{ marginTop: 4, gap: 10 }}>
                  {contact.phone && (
                    <span className="row" style={{ gap: 4 }}>
                      <Phone size={11} /> {contact.phone}
                    </span>
                  )}
                  {contact.email && (
                    <span className="row" style={{ gap: 4, minWidth: 0 }}>
                      <Mail size={11} />
                      <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{contact.email}</span>
                    </span>
                  )}
                </div>
              </div>
              <button className="icon-btn" onClick={() => removeAddress(contact.id)} aria-label="删除联系人">
                <Trash2 size={15} />
              </button>
            </div>
          ))}
        </div>
      )}

      {addOpen && (
        <Modal
          title="添加联系人"
          onClose={() => setAddOpen(false)}
          footer={
            <>
              <button className="btn" onClick={() => setAddOpen(false)} disabled={saving}>
                取消
              </button>
              <button className="btn btn-primary" onClick={addAddress} disabled={saving || !form.name.trim()}>
                保存
              </button>
            </>
          }
        >
          <div className="stack">
            <div className="row" style={{ gap: 12 }}>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">姓名</label>
                <input className="input" value={form.name} onChange={(event) => setForm({ ...form, name: event.target.value })} />
              </div>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">电话</label>
                <input className="input" value={form.phone} onChange={(event) => setForm({ ...form, phone: event.target.value })} />
              </div>
            </div>
            <div className="field">
              <label className="field-label">邮箱</label>
              <input className="input" value={form.email} onChange={(event) => setForm({ ...form, email: event.target.value })} />
            </div>
            <div className="row" style={{ gap: 12 }}>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">公司</label>
                <input className="input" value={form.company} onChange={(event) => setForm({ ...form, company: event.target.value })} />
              </div>
              <div className="field" style={{ flex: 1 }}>
                <label className="field-label">分类</label>
                <input className="input" value={form.catalog} onChange={(event) => setForm({ ...form, catalog: event.target.value })} />
              </div>
            </div>
            <div className="field">
              <label className="field-label">地址</label>
              <input className="input" value={form.address} onChange={(event) => setForm({ ...form, address: event.target.value })} />
            </div>
            <div className="field">
              <label className="field-label">备注</label>
              <input className="input" value={form.remark} onChange={(event) => setForm({ ...form, remark: event.target.value })} />
            </div>
          </div>
        </Modal>
      )}
    </div>
  );
}
