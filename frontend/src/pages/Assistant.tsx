import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import {
  AlertTriangle,
  Ban,
  Check,
  Clock,
  Download,
  Loader2,
  MessageSquare,
  Pencil,
  Pin,
  Plus,
  Search,
  Send,
  Sparkles,
  ThumbsDown,
  ThumbsUp,
  Trash2,
  X,
} from 'lucide-react';
import { api, streamChat } from '../api';
import { useWorkspace } from '../context';
import type { Conversation } from '../types';
import { Markdown } from '../components/Markdown';
import { useToast } from '../components/Toast';

interface ToolState {
  id: string;
  name: string;
  label: string;
  state: 'running' | 'success' | 'error' | 'waiting' | 'cancelled';
  summary?: string;
}

interface ConfirmationState {
  actionId: number;
  label: string;
  summary: string;
  resolved?: boolean;
  resultText?: string;
  resultKind?: 'success' | 'error' | 'cancelled';
  pending?: boolean;
}

interface UserItem {
  kind: 'user';
  id: string;
  content: string;
}

interface AssistantItem {
  kind: 'assistant';
  id: string;
  content: string;
  status: string;
  tools: ToolState[];
  confirmation?: ConfirmationState;
  error?: string;
  streaming: boolean;
  messageId?: number;
  feedback?: number;
}

type ChatItem = UserItem | AssistantItem;

const PROMPTS = [
  { label: '生成今日简报', text: '生成今日工作简报' },
  { label: '我的待办任务', text: '我有哪些待办任务？' },
  { label: '待我审批', text: '待我审批的有哪些？' },
  { label: '发起请假', text: '帮我请明天上午的假，事由是个人事务' },
  { label: '本月考勤', text: '查一下我本月的考勤情况' },
  { label: '制度问答', text: '报销超过 5000 元需要谁审批？' },
  { label: '查找文件', text: '帮我找一下名称包含「周会」的文件并读取内容' },
  { label: '记个便签', text: '帮我记个便签：标题客户沟通要点，内容确认需求范围，下周三前提交方案' },
];

let idCounter = 0;
function nextId(prefix: string) {
  idCounter += 1;
  return `${prefix}-${Date.now()}-${idCounter}`;
}

export function Assistant() {
  const { me, refreshMe } = useWorkspace();
  const { toast } = useToast();
  const [searchParams, setSearchParams] = useSearchParams();
  const [conversations, setConversations] = useState<Conversation[]>([]);
  const [conversationId, setConversationId] = useState<number | null>(null);
  const [items, setItems] = useState<ChatItem[]>([]);
  const [input, setInput] = useState('');
  const [sending, setSending] = useState(false);
  const [loadingHistory, setLoadingHistory] = useState(false);
  const [convQuery, setConvQuery] = useState('');
  const [editingId, setEditingId] = useState<number | null>(null);
  const [editingTitle, setEditingTitle] = useState('');
  const scrollRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLTextAreaElement>(null);
  const sentQueryRef = useRef(false);

  const refreshConversations = useCallback(async () => {
    try {
      const response = await api.conversations();
      setConversations(response.conversations || []);
    } catch {
      // ignore
    }
  }, []);

  useEffect(() => {
    refreshConversations();
  }, [refreshConversations]);

  useEffect(() => {
    if (scrollRef.current) {
      scrollRef.current.scrollTop = scrollRef.current.scrollHeight;
    }
  }, [items]);

  const updateAssistant = useCallback((id: string, updater: (item: AssistantItem) => AssistantItem) => {
    setItems((prev) => prev.map((item) => (item.kind === 'assistant' && item.id === id ? updater(item) : item)));
  }, []);

  const send = useCallback(
    async (raw: string) => {
      const message = raw.trim();
      if (!message || sending) {
        return;
      }
      setInput('');
      setSending(true);
      const userItem: UserItem = { kind: 'user', id: nextId('u'), content: message };
      const assistantId = nextId('a');
      const assistantItem: AssistantItem = {
        kind: 'assistant',
        id: assistantId,
        content: '',
        status: '正在理解你的问题...',
        tools: [],
        streaming: true,
      };
      setItems((prev) => [...prev, userItem, assistantItem]);

      try {
        await streamChat(message, conversationId, {
          onEvent: (event, payload) => {
            if (event === 'meta') {
              if (payload.conversationId) {
                setConversationId(payload.conversationId);
              }
              return;
            }
            if (event === 'done') {
              if (payload.conversationId) {
                setConversationId(payload.conversationId);
              }
              updateAssistant(assistantId, (item) => ({
                ...item,
                streaming: false,
                status: payload.pending ? '等待你确认上面的操作' : '',
              }));
              refreshConversations();
              refreshMe();
              return;
            }
            updateAssistant(assistantId, (item) => {
              switch (event) {
                case 'status':
                  return { ...item, status: payload.text || '处理中...' };
                case 'tool_call':
                  return {
                    ...item,
                    status: '正在调用工具...',
                    tools: [
                      ...item.tools,
                      { id: payload.id || nextId('t'), name: payload.name, label: payload.label || payload.name, state: 'running' },
                    ],
                  };
                case 'tool_result':
                  return {
                    ...item,
                    tools: item.tools.map((tool) =>
                      tool.id === payload.id
                        ? { ...tool, state: payload.success ? 'success' : 'error', summary: payload.summary }
                        : tool,
                    ),
                  };
                case 'confirmation': {
                  const tools = [...item.tools];
                  for (let i = tools.length - 1; i >= 0; i--) {
                    if (tools[i].state === 'running') {
                      tools[i] = { ...tools[i], state: 'waiting', summary: '等待确认' };
                      break;
                    }
                  }
                  return {
                    ...item,
                    status: '',
                    tools,
                    confirmation: {
                      actionId: payload.actionId,
                      label: payload.label || payload.toolName,
                      summary: payload.summary || '执行该操作',
                    },
                  };
                }
                case 'delta':
                  return { ...item, content: item.content + (payload.content || ''), status: '' };
                case 'message':
                  return {
                    ...item,
                    content: payload.content || '',
                    status: '',
                    messageId: payload.messageId ?? item.messageId,
                  };
                case 'error':
                  return { ...item, error: payload.message || '服务异常', status: '', streaming: false };
                default:
                  return item;
              }
            });
          },
        });
        updateAssistant(assistantId, (item) => ({ ...item, streaming: false }));
      } catch (error: any) {
        if (error?.name === 'AbortError') {
          return;
        }
        updateAssistant(assistantId, (item) => ({
          ...item,
          streaming: false,
          status: '',
          error: error?.message || '请求失败，请稍后重试',
        }));
      } finally {
        setSending(false);
        refreshConversations();
        refreshMe();
      }
    },
    [conversationId, refreshConversations, refreshMe, sending, updateAssistant],
  );

  useEffect(() => {
    const query = searchParams.get('q');
    if (query && !sentQueryRef.current) {
      sentQueryRef.current = true;
      setSearchParams({}, { replace: true });
      send(query);
    }
  }, [searchParams, send, setSearchParams]);

  const sendFeedback = async (item: AssistantItem, rating: number) => {
    if (!item.messageId) {
      return;
    }
    const nextRating = item.feedback === rating ? 0 : rating;
    try {
      if (nextRating === 0) {
        return;
      }
      const response = await api.messageFeedback(item.messageId, nextRating);
      if (!response.success) {
        toast(response.message || '反馈失败', 'error');
        return;
      }
      updateAssistant(item.id, (current) => ({ ...current, feedback: nextRating }));
      toast(nextRating === 1 ? '感谢认可，已记录反馈' : '已记录反馈，我们会持续改进', 'success');
    } catch (error: any) {
      toast(error?.message || '反馈失败', 'error');
    }
  };

  const handleConfirm = async (assistantId: string, actionId: number, confirmed: boolean) => {
    updateAssistant(assistantId, (item) => ({
      ...item,
      confirmation: item.confirmation ? { ...item.confirmation, pending: true } : item.confirmation,
    }));
    try {
      const response = await api.confirm(actionId, confirmed);
      const result = response.result || {};
      updateAssistant(assistantId, (item) => {
        const nextState: ToolState['state'] = result.cancelled ? 'cancelled' : result.success ? 'success' : 'error';
        const tools: ToolState[] = item.tools.map((tool) =>
          tool.state === 'waiting'
            ? {
                ...tool,
                state: nextState,
                summary: result.cancelled ? '已取消' : result.summary || result.error || '',
              }
            : tool,
        );
        const confirmation: ConfirmationState = {
          ...(item.confirmation as ConfirmationState),
          resolved: true,
          pending: false,
          resultKind: result.cancelled ? 'cancelled' : result.success ? 'success' : 'error',
          resultText: result.cancelled
            ? '已取消，不会执行任何操作'
            : result.success
              ? result.summary || '执行成功'
              : result.error || result.summary || '执行失败',
        };
        return {
          ...item,
          tools,
          confirmation,
          content: response.content ? response.content : item.content,
          status: '',
        };
      });
      refreshMe();
    } catch (error: any) {
      updateAssistant(assistantId, (item) => ({
        ...item,
        confirmation: item.confirmation
          ? { ...item.confirmation, pending: false, resolved: true, resultKind: 'error', resultText: error?.message || '操作失败' }
          : item.confirmation,
      }));
    }
  };

  const newConversation = () => {
    setConversationId(null);
    setItems([]);
    setInput('');
    inputRef.current?.focus();
  };

  const openConversation = async (id: number) => {
    setLoadingHistory(true);
    setConversationId(id);
    try {
      const response = await api.conversationMessages(id);
      const next: ChatItem[] = [];
      for (const message of response.messages || []) {
        if (message.role === 'user') {
          next.push({ kind: 'user', id: nextId('u'), content: message.content });
        } else {
          next.push({
            kind: 'assistant',
            id: nextId('a'),
            content: message.content,
            status: '',
            tools: [],
            streaming: false,
            messageId: message.id,
            feedback: message.feedback,
          });
        }
      }
      setItems(next);
    } catch {
      setItems([]);
    } finally {
      setLoadingHistory(false);
    }
  };

  const removeConversation = async (event: React.MouseEvent, id: number) => {
    event.stopPropagation();
    try {
      await api.deleteConversation(id);
      if (conversationId === id) {
        newConversation();
      }
      refreshConversations();
    } catch {
      // ignore
    }
  };

  const togglePin = async (event: React.MouseEvent, conversation: Conversation) => {
    event.stopPropagation();
    try {
      await api.updateConversation(conversation.id, { pinned: !conversation.pinned });
      refreshConversations();
    } catch {
      // ignore
    }
  };

  const startRename = (event: React.MouseEvent, conversation: Conversation) => {
    event.stopPropagation();
    setEditingId(conversation.id);
    setEditingTitle(conversation.title || '');
  };

  const commitRename = async (conversation: Conversation) => {
    const next = editingTitle.trim();
    setEditingId(null);
    if (!next || next === conversation.title) {
      return;
    }
    try {
      await api.updateConversation(conversation.id, { title: next });
      refreshConversations();
    } catch {
      // ignore
    }
  };

  const visibleConversations = conversations.filter((conversation) =>
    (conversation.title || '').toLowerCase().includes(convQuery.trim().toLowerCase()),
  );

  const handleInput = (value: string) => {
    setInput(value);
    if (inputRef.current) {
      inputRef.current.style.height = 'auto';
      inputRef.current.style.height = Math.min(inputRef.current.scrollHeight, 140) + 'px';
    }
  };

  const hasMessages = items.length > 0;
  const aiConfigured = me?.aiConfigured !== false;

  const toolIcon = (state: ToolState['state']) => {
    switch (state) {
      case 'running':
        return <Loader2 size={13} className="spin" />;
      case 'success':
        return <Check size={13} />;
      case 'error':
        return <X size={13} />;
      case 'waiting':
        return <Clock size={13} />;
      case 'cancelled':
        return <Ban size={13} />;
      default:
        return <Clock size={13} />;
    }
  };

  return (
    <div className="chat-layout">
      <aside className="card chat-sidebar">
        <div className="card-header">
          <div className="card-title">
            <MessageSquare size={15} /> 对话历史
          </div>
          <button className="btn btn-sm btn-primary" onClick={newConversation}>
            <Plus size={13} /> 新对话
          </button>
        </div>
        <div className="conversation-search">
          <Search size={13} />
          <input
            placeholder="搜索对话..."
            value={convQuery}
            onChange={(event) => setConvQuery(event.target.value)}
          />
        </div>
        <div className="chat-sidebar-list">
          {visibleConversations.length === 0 ? (
            <div className="empty" style={{ padding: '24px 8px' }}>
              <div className="empty-desc">{convQuery.trim() ? '没有匹配的对话' : '还没有历史对话'}</div>
            </div>
          ) : (
            visibleConversations.map((conversation) =>
              editingId === conversation.id ? (
                <div className="conversation-item active" key={conversation.id}>
                  <input
                    className="input conversation-rename-input"
                    autoFocus
                    value={editingTitle}
                    onChange={(event) => setEditingTitle(event.target.value)}
                    onBlur={() => commitRename(conversation)}
                    onKeyDown={(event) => {
                      if (event.key === 'Enter') {
                        commitRename(conversation);
                      } else if (event.key === 'Escape') {
                        setEditingId(null);
                      }
                    }}
                  />
                </div>
              ) : (
                <button
                  key={conversation.id}
                  className={`conversation-item ${conversationId === conversation.id ? 'active' : ''}`}
                  onClick={() => openConversation(conversation.id)}
                >
                  {conversation.pinned ? (
                    <Pin size={14} style={{ flexShrink: 0 }} />
                  ) : (
                    <MessageSquare size={14} style={{ flexShrink: 0 }} />
                  )}
                  <span className="conversation-title">{conversation.title || '新对话'}</span>
                  <span
                    className="conversation-action"
                    role="button"
                    aria-label={conversation.pinned ? '取消置顶' : '置顶对话'}
                    onClick={(event) => togglePin(event, conversation)}
                  >
                    <Pin size={12} />
                  </span>
                  <span
                    className="conversation-action"
                    role="button"
                    aria-label="重命名对话"
                    onClick={(event) => startRename(event, conversation)}
                  >
                    <Pencil size={12} />
                  </span>
                  <span
                    className="conversation-delete"
                    role="button"
                    aria-label="删除对话"
                    onClick={(event) => removeConversation(event, conversation.id)}
                  >
                    <Trash2 size={13} />
                  </span>
                </button>
              ),
            )
          )}
        </div>
      </aside>

      <section className="card chat-main">
        <div className="card-header">
          <div className="card-title">
            <Sparkles size={15} /> AI 办公助理
            <span className={`badge ${aiConfigured ? 'badge-green' : 'badge-yellow'}`}>
              {aiConfigured ? '在线' : '未配置模型'}
            </span>
          </div>
          <div className="row" style={{ gap: 8 }}>
            {conversationId && (
              <button
                className="btn btn-sm"
                title="导出当前会话为 Markdown"
                onClick={() => {
                  window.location.href = `/ai/conversations/${conversationId}/export?format=md`;
                }}
              >
                <Download size={13} /> 导出
              </button>
            )}
            <div className="muted" style={{ fontSize: 12 }}>
              写操作会先请你确认
            </div>
          </div>
        </div>

        {!aiConfigured && (
          <div className="config-banner">
            <AlertTriangle size={14} />
            AI 服务未配置：请设置环境变量 ZHIPU_API_KEY 后重启应用。今日简报仍可使用规则版。
          </div>
        )}

        <div className="chat-messages" ref={scrollRef}>
          {!hasMessages ? (
            <div className="chat-welcome">
              <div className="chat-welcome-icon">
                <Sparkles size={22} />
              </div>
              <h2>你好，我是 OASYS AI 办公助理</h2>
              <p>我可以直接读取你的任务、日程、考勤、审批和通知，也能帮你发起请假、报销、任务和日程，还能查找文件、搜索便签与记录便签。写操作会先请你确认。</p>
              <div className="prompt-grid">
                {PROMPTS.map((prompt) => (
                  <button key={prompt.label} className="prompt-btn" onClick={() => send(prompt.text)}>
                    {prompt.label}
                    <div className="muted" style={{ fontSize: 11, marginTop: 2 }}>
                      {prompt.text}
                    </div>
                  </button>
                ))}
              </div>
            </div>
          ) : (
            items.map((item) =>
              item.kind === 'user' ? (
                <div className="chat-message user" key={item.id}>
                  <div className="chat-bubble">{item.content}</div>
                </div>
              ) : (
                <div className="chat-message assistant" key={item.id}>
                  <div className="chat-bubble" style={{ minWidth: 120 }}>
                    {item.tools.length > 0 && (
                      <div className="mb-8">
                        {item.tools.map((tool) => (
                          <span key={tool.id} className={`tool-chip ${tool.state}`}>
                            {toolIcon(tool.state)}
                            <span className="tool-chip-text">
                              {tool.label}
                              {tool.summary ? ` · ${tool.summary}` : ''}
                            </span>
                          </span>
                        ))}
                      </div>
                    )}
                    {item.status && !item.content && (
                      <div className="row muted" style={{ fontSize: 12 }}>
                        <Loader2 size={13} className="spin" /> {item.status}
                      </div>
                    )}
                    {item.content && <Markdown content={item.content} />}
                    {item.confirmation && (
                      <div className="confirm-card">
                        <div className="confirm-title">
                          <AlertTriangle size={14} /> 需要你确认后才会执行
                        </div>
                        <div className="confirm-summary">{item.confirmation.summary}</div>
                        {item.confirmation.resolved ? (
                          <div className={`confirm-result ${item.confirmation.resultKind || 'cancelled'}`}>
                            {item.confirmation.resultText}
                          </div>
                        ) : (
                          <div className="confirm-actions">
                            <button
                              className="btn btn-primary btn-sm"
                              disabled={item.confirmation.pending}
                              onClick={() => handleConfirm(item.id, item.confirmation!.actionId, true)}
                            >
                              {item.confirmation.pending ? '处理中...' : '确认执行'}
                            </button>
                            <button
                              className="btn btn-sm"
                              disabled={item.confirmation.pending}
                              onClick={() => handleConfirm(item.id, item.confirmation!.actionId, false)}
                            >
                              取消
                            </button>
                          </div>
                        )}
                      </div>
                    )}
                    {item.error && (
                      <div className="chat-error">
                        <AlertTriangle size={14} /> {item.error}
                      </div>
                    )}
                    {item.streaming && !item.content && !item.status && item.tools.length === 0 && (
                      <div className="typing-dots">
                        <span />
                        <span />
                        <span />
                      </div>
                    )}
                    {!item.streaming && !!item.content && !!item.messageId && (
                      <div className="chat-feedback">
                        <button
                          type="button"
                          className={`feedback-btn ${item.feedback === 1 ? 'active' : ''}`}
                          onClick={() => sendFeedback(item, 1)}
                          aria-label="回答有帮助"
                          title="回答有帮助"
                        >
                          <ThumbsUp size={13} />
                        </button>
                        <button
                          type="button"
                          className={`feedback-btn ${item.feedback === -1 ? 'active' : ''}`}
                          onClick={() => sendFeedback(item, -1)}
                          aria-label="回答需改进"
                          title="回答需改进"
                        >
                          <ThumbsDown size={13} />
                        </button>
                      </div>
                    )}
                  </div>
                </div>
              ),
            )
          )}
          {loadingHistory && <div className="muted">正在加载历史对话...</div>}
        </div>

        <div className="chat-input-area">
          <div className="chat-input-row">
            <textarea
              ref={inputRef}
              className="chat-input"
              rows={1}
              placeholder="试试：帮我请明天上午的假 / 我有哪些待办任务？"
              value={input}
              onChange={(event) => handleInput(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter' && !event.shiftKey) {
                  event.preventDefault();
                  send(input);
                }
              }}
            />
            <button className="chat-send" disabled={!input.trim() || sending} onClick={() => send(input)} aria-label="发送">
              <Send size={17} />
            </button>
          </div>
          <div className="chat-hint">按 Enter 发送，Shift + Enter 换行 · 写操作会先弹出确认卡片</div>
        </div>
      </section>
    </div>
  );
}
