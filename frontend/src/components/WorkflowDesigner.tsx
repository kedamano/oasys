import { useEffect, useMemo, useRef, useState } from 'react';
import {
  Boxes,
  CheckCircle2,
  FlaskConical,
  Flag,
  GitBranch,
  GitMerge,
  History,
  Layers,
  LayoutGrid,
  Link2,
  MessageSquare,
  MousePointer2,
  PlayCircle,
  Plus,
  Radio,
  Save,
  Send,
  Timer,
  Trash2,
  Users,
  X,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from './Toast';
import { WorkflowReplay } from './WorkflowReplay';
import type {
  ProcessTemplate,
  ProcessTemplateField,
  WorkflowCondition,
  WorkflowDef,
  WorkflowEdge,
  WorkflowNode,
  WorkflowSimulationResult,
} from '../types';

const NODE_W = 176;
const NODE_H = 60;
const CANVAS_W = 2400;
const CANVAS_H = 1400;

const NODE_META: Record<string, { label: string; color: string; bg: string; desc: string }> = {
  start: { label: '开始', color: '#1a7f37', bg: 'var(--success-subtle)', desc: '流程入口，唯一' },
  approve: { label: '审批', color: '#0969da', bg: 'var(--accent-subtle)', desc: '指定审批人处理' },
  joint: { label: '会审', color: '#8250df', bg: 'var(--purple-subtle)', desc: '多人会签或或签' },
  condition: { label: '条件分支', color: '#9a6700', bg: 'var(--warning-subtle)', desc: '按表单字段分流' },
  message: { label: '消息', color: '#0d9488', bg: 'rgba(13, 148, 136, 0.12)', desc: '发送站内消息' },
  cc: { label: '抄送', color: '#59636e', bg: 'var(--bg-inset)', desc: '抄送知会相关人员' },
  parallel: { label: '并行分支', color: '#0969da', bg: 'var(--accent-subtle)', desc: '同时进入多条分支' },
  join: { label: '汇聚', color: '#0969da', bg: 'var(--accent-subtle)', desc: '等待所有分支到达' },
  subprocess: { label: '子流程', color: '#8250df', bg: 'var(--purple-subtle)', desc: '嵌套调用其他流程' },
  signal: { label: '信号捕获', color: '#bf3989', bg: 'rgba(191, 57, 137, 0.12)', desc: '等待外部信号触发' },
  end: { label: '结束', color: '#cf222e', bg: 'var(--danger-subtle)', desc: '流程终点' },
};

const PALETTE_TYPES = ['start', 'approve', 'joint', 'condition', 'message', 'cc', 'parallel', 'join', 'subprocess', 'signal', 'end'];

const SLA_ACTIONS = [
  { value: 'notify', label: '提醒审批人' },
  { value: 'escalate', label: '升级给指定审批人' },
  { value: 'approve', label: '自动批准' },
  { value: 'reject', label: '自动驳回' },
];

const CONDITION_FIELDS = [
  { value: 'amount', label: '金额 amount' },
  { value: 'days', label: '天数 days' },
  { value: 'title', label: '标题 title' },
  { value: 'type', label: '类型 type' },
  { value: 'applicant', label: '申请人 applicant' },
];

const CONDITION_OPERATORS = [
  { value: '<=', label: '≤ 小于等于' },
  { value: '<', label: '< 小于' },
  { value: '>=', label: '≥ 大于等于' },
  { value: '>', label: '> 大于' },
  { value: '=', label: '= 等于' },
  { value: '!=', label: '≠ 不等于' },
  { value: 'contains', label: '包含' },
];

function nodeIcon(type: string, size = 14) {
  switch (type) {
    case 'start':
      return <PlayCircle size={size} />;
    case 'approve':
      return <CheckCircle2 size={size} />;
    case 'joint':
      return <Users size={size} />;
    case 'condition':
      return <GitBranch size={size} />;
    case 'message':
      return <MessageSquare size={size} />;
    case 'cc':
      return <Send size={size} />;
    case 'parallel':
      return <GitMerge size={size} />;
    case 'join':
      return <Layers size={size} />;
    case 'subprocess':
      return <Boxes size={size} />;
    case 'signal':
      return <Radio size={size} />;
    default:
      return <Flag size={size} />;
  }
}

function newNode(type: string, x: number, y: number, approversHint: string[]): WorkflowNode {
  const meta = NODE_META[type];
  const id = `${type}_${Date.now().toString(36)}${Math.floor(Math.random() * 1000)}`;
  const node: WorkflowNode = {
    id,
    type: type as WorkflowNode['type'],
    name: meta.label,
    x: Math.max(0, Math.round(x / 10) * 10),
    y: Math.max(0, Math.round(y / 10) * 10),
  };
  if (type === 'approve') {
    node.approvers = approversHint.length > 0 ? [approversHint[0]] : [];
    node.mode = 'single';
  } else if (type === 'joint') {
    node.approvers = approversHint.slice(0, 2);
    node.mode = 'all';
  } else if (type === 'condition') {
    node.conditions = [];
    node.defaultTarget = '';
  } else if (type === 'message' || type === 'cc') {
    node.recipients = ['applicant'];
    node.content = type === 'cc' ? '抄送：{applicant} 的「{title}」' : '您有一条流程消息：{title}';
  } else if (type === 'subprocess') {
    node.templateId = null;
    node.templateName = '';
  } else if (type === 'signal') {
    node.signalName = '';
  }
  return node;
}

export function defaultWorkflow(approversHint: string[] = []): WorkflowDef {
  const start: WorkflowNode = { id: 'start_1', type: 'start', name: '开始', x: 80, y: 180 };
  const approve: WorkflowNode = {
    id: 'approve_1',
    type: 'approve',
    name: '审批',
    x: 360,
    y: 180,
    approvers: approversHint.length > 0 ? [approversHint[0]] : [],
    mode: 'single',
  };
  const end: WorkflowNode = { id: 'end_1', type: 'end', name: '结束', x: 640, y: 180 };
  return {
    nodes: [start, approve, end],
    edges: [
      { id: 'e_1', source: 'start_1', target: 'approve_1' },
      { id: 'e_2', source: 'approve_1', target: 'end_1' },
    ],
  };
}

interface Props {
  title: string;
  workflow: WorkflowDef | null;
  approversHint?: string[];
  templateId?: number | null;
  formFields?: ProcessTemplateField[];
  onSave: (workflow: WorkflowDef) => Promise<boolean>;
  onClose: () => void;
}

export function WorkflowDesigner({ title, workflow, approversHint = [], templateId = null, formFields = [], onSave, onClose }: Props) {
  const { toast } = useToast();
  const [templates, setTemplates] = useState<ProcessTemplate[]>([]);
  const [simOpen, setSimOpen] = useState(false);
  const [simValues, setSimValues] = useState<Record<string, string>>({});
  const [simDecisions, setSimDecisions] = useState<Record<string, string>>({});
  const [simResult, setSimResult] = useState<WorkflowSimulationResult | null>(null);
  const [simRunning, setSimRunning] = useState(false);
  const [replayOpen, setReplayOpen] = useState(false);
  const [nodes, setNodes] = useState<WorkflowNode[]>(() => {
    if (workflow && workflow.nodes && workflow.nodes.length > 0) {
      return workflow.nodes.map((node) => ({ ...node }));
    }
    return defaultWorkflow(approversHint).nodes;
  });
  const [edges, setEdges] = useState<WorkflowEdge[]>(() => {
    if (workflow && workflow.nodes && workflow.nodes.length > 0) {
      return (workflow.edges || []).map((edge) => ({ ...edge }));
    }
    return defaultWorkflow(approversHint).edges;
  });
  const [selectedNodeId, setSelectedNodeId] = useState<string | null>(null);
  const [selectedEdgeId, setSelectedEdgeId] = useState<string | null>(null);
  const [connecting, setConnecting] = useState<{ from: string; x: number; y: number } | null>(null);
  const [approverText, setApproverText] = useState('');
  const [recipientText, setRecipientText] = useState('');
  const [saving, setSaving] = useState(false);

  const innerRef = useRef<HTMLDivElement | null>(null);
  const dragRef = useRef<{ id: string; startX: number; startY: number; origX: number; origY: number } | null>(null);
  const connectingRef = useRef<{ from: string } | null>(null);

  const selectedNode = useMemo(() => nodes.find((node) => node.id === selectedNodeId) || null, [nodes, selectedNodeId]);
  const selectedEdge = useMemo(() => edges.find((edge) => edge.id === selectedEdgeId) || null, [edges, selectedEdgeId]);

  useEffect(() => {
    if (selectedNode) {
      setApproverText((selectedNode.approvers || []).join(', '));
      setRecipientText((selectedNode.recipients || []).join(', '));
    }
  }, [selectedNodeId]);

  useEffect(() => {
    api
      .processTemplates()
      .then((res) => setTemplates(res.templates || []))
      .catch(() => undefined);
  }, []);

  const toCanvasPoint = (clientX: number, clientY: number) => {
    const rect = innerRef.current?.getBoundingClientRect();
    if (!rect) return { x: 0, y: 0 };
    return { x: clientX - rect.left, y: clientY - rect.top };
  };

  const updateNode = (id: string, patch: Partial<WorkflowNode>) => {
    setNodes((prev) => prev.map((node) => (node.id === id ? { ...node, ...patch } : node)));
  };

  const removeNode = (id: string) => {
    setNodes((prev) =>
      prev
        .filter((node) => node.id !== id)
        .map((node) => {
          const next: WorkflowNode = { ...node };
          if (next.type === 'condition') {
            next.conditions = (next.conditions || []).filter((cond) => cond.target !== id);
            if (next.defaultTarget === id) next.defaultTarget = '';
            if (next.expressionTarget === id) next.expressionTarget = '';
          }
          if (next.boundaryTarget === id) next.boundaryTarget = '';
          return next;
        }),
    );
    setEdges((prev) => prev.filter((edge) => edge.source !== id && edge.target !== id));
    if (selectedNodeId === id) setSelectedNodeId(null);
  };

  const removeEdge = (id: string) => {
    setEdges((prev) => prev.filter((edge) => edge.id !== id));
    if (selectedEdgeId === id) setSelectedEdgeId(null);
  };

  const addEdge = (source: string, target: string) => {
    if (source === target) return;
    const sourceNode = nodes.find((node) => node.id === source);
    const targetNode = nodes.find((node) => node.id === target);
    if (!sourceNode || !targetNode) return;
    if (sourceNode.type === 'end') {
      toast('结束节点不能再连线', 'error');
      return;
    }
    if (sourceNode.type === 'condition') {
      toast('条件分支请在右侧属性面板配置分支目标', 'error');
      return;
    }
    if (targetNode.type === 'start') {
      toast('不能连线到开始节点', 'error');
      return;
    }
    if (edges.some((edge) => edge.source === source && edge.target === target)) {
      return;
    }
    const id = `e_${Date.now().toString(36)}${Math.floor(Math.random() * 1000)}`;
    setEdges((prev) => [...prev, { id, source, target }]);
  };

  const startNodeDrag = (event: React.MouseEvent, node: WorkflowNode) => {
    if (event.button !== 0) return;
    event.stopPropagation();
    setSelectedNodeId(node.id);
    setSelectedEdgeId(null);
    dragRef.current = { id: node.id, startX: event.clientX, startY: event.clientY, origX: node.x, origY: node.y };
    const onMove = (moveEvent: MouseEvent) => {
      const drag = dragRef.current;
      if (!drag) return;
      const dx = moveEvent.clientX - drag.startX;
      const dy = moveEvent.clientY - drag.startY;
      const nextX = Math.max(0, Math.min(CANVAS_W - NODE_W, drag.origX + dx));
      const nextY = Math.max(0, Math.min(CANVAS_H - NODE_H, drag.origY + dy));
      setNodes((prev) => prev.map((item) => (item.id === drag.id ? { ...item, x: nextX, y: nextY } : item)));
    };
    const onUp = () => {
      dragRef.current = null;
      window.removeEventListener('mousemove', onMove);
      window.removeEventListener('mouseup', onUp);
    };
    window.addEventListener('mousemove', onMove);
    window.addEventListener('mouseup', onUp);
  };

  const startConnecting = (event: React.MouseEvent, node: WorkflowNode) => {
    if (event.button !== 0) return;
    event.stopPropagation();
    event.preventDefault();
    const point = toCanvasPoint(event.clientX, event.clientY);
    connectingRef.current = { from: node.id };
    setConnecting({ from: node.id, x: point.x, y: point.y });
    const onMove = (moveEvent: MouseEvent) => {
      const p = toCanvasPoint(moveEvent.clientX, moveEvent.clientY);
      setConnecting({ from: node.id, x: p.x, y: p.y });
    };
    const onUp = (upEvent: MouseEvent) => {
      const el = document.elementFromPoint(upEvent.clientX, upEvent.clientY) as HTMLElement | null;
      const targetEl = el?.closest('[data-node-id]') as HTMLElement | null;
      const targetId = targetEl?.getAttribute('data-node-id');
      if (targetId && targetId !== node.id) {
        addEdge(node.id, targetId);
      }
      connectingRef.current = null;
      setConnecting(null);
      window.removeEventListener('mousemove', onMove);
      window.removeEventListener('mouseup', onUp);
    };
    window.addEventListener('mousemove', onMove);
    window.addEventListener('mouseup', onUp);
  };

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      const target = event.target as HTMLElement | null;
      const tag = target?.tagName;
      if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || target?.isContentEditable) return;
      if (event.key !== 'Delete' && event.key !== 'Backspace') return;
      if (selectedNodeId) {
        event.preventDefault();
        removeNode(selectedNodeId);
      } else if (selectedEdgeId) {
        event.preventDefault();
        removeEdge(selectedEdgeId);
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [selectedNodeId, selectedEdgeId, edges, nodes]);

  const onDrop = (event: React.DragEvent) => {
    event.preventDefault();
    const type = event.dataTransfer.getData('text/wf-node');
    if (!type || !NODE_META[type]) return;
    if (type === 'start' && nodes.some((node) => node.type === 'start')) {
      toast('流程图只能有一个开始节点', 'error');
      return;
    }
    const point = toCanvasPoint(event.clientX, event.clientY);
    const node = newNode(type, point.x - NODE_W / 2, point.y - NODE_H / 2, approversHint);
    setNodes((prev) => [...prev, node]);
    setSelectedNodeId(node.id);
    setSelectedEdgeId(null);
  };

  const autoLayout = () => {
    const start = nodes.find((node) => node.type === 'start');
    if (!start) {
      toast('请先添加开始节点', 'error');
      return;
    }
    const adjacency = new Map<string, string[]>();
    nodes.forEach((node) => adjacency.set(node.id, []));
    edges.forEach((edge) => adjacency.get(edge.source)?.push(edge.target));
    nodes.forEach((node) => {
      if (node.type === 'condition') {
        (node.conditions || []).forEach((cond) => {
          if (cond.target && adjacency.has(node.id)) adjacency.get(node.id)!.push(cond.target);
        });
        if (node.defaultTarget && adjacency.has(node.id)) adjacency.get(node.id)!.push(node.defaultTarget);
        if (node.expressionTarget && adjacency.has(node.id)) adjacency.get(node.id)!.push(node.expressionTarget);
      }
      if (node.boundaryTarget && adjacency.has(node.id)) adjacency.get(node.id)!.push(node.boundaryTarget);
    });
    const layer = new Map<string, number>();
    layer.set(start.id, 0);
    const queue = [start.id];
    while (queue.length > 0) {
      const current = queue.shift() as string;
      const currentLayer = layer.get(current) || 0;
      (adjacency.get(current) || []).forEach((next) => {
        if (!layer.has(next)) {
          layer.set(next, currentLayer + 1);
          queue.push(next);
        }
      });
    }
    const rows = new Map<number, number>();
    const positioned = new Map<string, { x: number; y: number }>();
    nodes.forEach((node) => {
      const l = layer.has(node.id) ? (layer.get(node.id) as number) : 0;
      const row = rows.get(l) || 0;
      rows.set(l, row + 1);
      positioned.set(node.id, { x: 60 + l * 250, y: 80 + row * 120 });
    });
    setNodes((prev) => prev.map((node) => ({ ...node, ...(positioned.get(node.id) || {}) })));
  };

  const validate = (): string | null => {
    const startCount = nodes.filter((node) => node.type === 'start').length;
    if (startCount !== 1) return `流程图必须且只能有一个开始节点（当前 ${startCount} 个）`;
    if (!nodes.some((node) => node.type === 'end')) return '流程图至少需要一个结束节点';
    for (const node of nodes) {
      if ((node.type === 'approve' || node.type === 'joint') && (!node.approvers || node.approvers.length === 0)) {
        return `节点「${node.name}」至少需要配置一位审批人`;
      }
      if ((node.type === 'approve' || node.type === 'joint') && node.boundarySignal) {
        if (!node.boundaryTarget) {
          return `节点「${node.name}」配置了边界信号「${node.boundarySignal}」，需要选择中断后跳转的目标节点`;
        }
        if (!nodes.some((item) => item.id === node.boundaryTarget)) {
          return `节点「${node.name}」的边界信号目标节点不存在`;
        }
      }
      if ((node.type === 'approve' || node.type === 'joint') && (node.slaLevels || []).length > 0) {
        let last = 0;
        for (const level of node.slaLevels || []) {
          if (!level.afterHours || level.afterHours <= last) {
            return `节点「${node.name}」的 SLA 级别时间必须逐级递增且大于 0`;
          }
          if (level.action === 'escalate' && !level.user) {
            return `节点「${node.name}」的 SLA 升级级别需要填写升级审批人`;
          }
          last = level.afterHours;
        }
      }
      if (node.type === 'condition') {
        const expression = (node.expression || '').trim();
        if (expression) {
          if (!node.expressionTarget) {
            return `条件分支「${node.name}」配置了表达式，需要选择表达式命中后的目标节点`;
          }
          if (!nodes.some((item) => item.id === node.expressionTarget)) {
            return `条件分支「${node.name}」的表达式目标节点不存在`;
          }
          if ((expression.match(/\(/g) || []).length !== (expression.match(/\)/g) || []).length) {
            return `条件分支「${node.name}」的表达式括号不匹配`;
          }
        } else {
          const validConds = (node.conditions || []).filter((cond) => cond.field && cond.operator && cond.value && cond.target);
          if (validConds.length === 0 && !node.defaultTarget) {
            return `条件分支「${node.name}」至少需要配置一个条件、表达式或默认分支`;
          }
          for (const cond of validConds) {
            if (!nodes.some((item) => item.id === cond.target)) {
              return `条件分支「${node.name}」的目标节点不存在`;
            }
          }
        }
      } else if (node.type === 'signal') {
        if (!(node.signalName || '').trim()) {
          return `信号捕获节点「${node.name}」需要填写信号名称`;
        }
        if (!edges.some((edge) => edge.source === node.id)) {
          return `节点「${node.name}」还没有连线到下一个节点`;
        }
      } else if (node.type === 'parallel') {
        if (edges.filter((edge) => edge.source === node.id).length < 2) {
          return `并行分支「${node.name}」至少需要连接两条分支`;
        }
      } else if (node.type === 'join') {
        const incoming =
          edges.filter((edge) => edge.target === node.id).length +
          nodes.filter(
            (item) =>
              item.type === 'condition' &&
              ((item.conditions || []).some((cond) => cond.target === node.id) || item.defaultTarget === node.id),
          ).length;
        if (incoming < 2) {
          return `汇聚节点「${node.name}」至少需要两条分支汇入`;
        }
        if (!edges.some((edge) => edge.source === node.id)) {
          return `节点「${node.name}」还没有连线到下一个节点`;
        }
      } else if (node.type === 'subprocess') {
        if (!node.templateId) {
          return `子流程节点「${node.name}」需要选择子流程模板`;
        }
        if (!edges.some((edge) => edge.source === node.id)) {
          return `节点「${node.name}」还没有连线到下一个节点`;
        }
      } else if (node.type !== 'end') {
        if (!edges.some((edge) => edge.source === node.id)) {
          return `节点「${node.name}」还没有连线到下一个节点`;
        }
      }
    }
    return null;
  };

  const save = async () => {
    if (saving) return;
    const error = validate();
    if (error) {
      toast(error, 'error');
      return;
    }
    const cleanNodes = nodes.map((node) => {
      const copy: WorkflowNode = { ...node };
      if (copy.type === 'condition') {
        copy.conditions = (copy.conditions || []).filter((cond) => cond.field && cond.operator && cond.value && cond.target);
        copy.defaultTarget = copy.defaultTarget || '';
        copy.expression = (copy.expression || '').trim();
        copy.expressionTarget = copy.expressionTarget || '';
      }
      if (copy.type === 'approve' || copy.type === 'joint') {
        const levels = (copy.slaLevels || []).filter((level) => level.afterHours > 0);
        if (levels.length > 0) {
          copy.slaLevels = levels;
          copy.timeoutHours = levels[0].afterHours;
          copy.timeoutAction = levels[0].action;
          copy.timeoutUser = levels[0].user || '';
        } else {
          copy.slaLevels = [];
        }
        copy.boundarySignal = (copy.boundarySignal || '').trim();
        copy.boundaryTarget = copy.boundaryTarget || '';
      }
      if (copy.type === 'signal') {
        copy.signalName = (copy.signalName || '').trim();
      }
      return copy;
    });
    const cleanEdges = edges.filter((edge) => {
      const source = cleanNodes.find((node) => node.id === edge.source);
      return source && source.type !== 'condition' && source.type !== 'end';
    });
    setSaving(true);
    try {
      const ok = await onSave({ nodes: cleanNodes, edges: cleanEdges });
      if (ok) {
        toast('流程设计已保存', 'success');
      }
    } catch (err: any) {
      toast(err?.message || '保存流程失败', 'error');
    } finally {
      setSaving(false);
    }
  };

  const renderEdgePath = (x1: number, y1: number, x2: number, y2: number) => {
    const dx = Math.max(50, Math.abs(x2 - x1) / 2);
    return `M ${x1} ${y1} C ${x1 + dx} ${y1}, ${x2 - dx} ${y2}, ${x2} ${y2}`;
  };

  const nodeCenter = (node: WorkflowNode) => ({ x: node.x + NODE_W / 2, y: node.y + NODE_H / 2 });

  const renderNodeSummary = (node: WorkflowNode) => {
    if (node.type === 'approve' || node.type === 'joint') {
      const mode = node.type === 'approve' ? (node.mode === 'any' ? '或签' : '单人') : node.mode === 'any' ? '或签' : '会签';
      const levels = (node.slaLevels || []).filter((level) => level.afterHours > 0);
      const sla = levels.length > 0 ? ` · ${levels.length} 级SLA` : (node.timeoutHours || 0) > 0 ? ` · 超时${node.timeoutHours}h` : '';
      const boundary = node.boundarySignal ? ` · 信号「${node.boundarySignal}」` : '';
      return `${(node.approvers || []).join('、') || '未配置审批人'} · ${mode}${sla}${boundary}`;
    }
    if (node.type === 'condition') {
      if ((node.expression || '').trim()) {
        return `表达式：${node.expression}`;
      }
      const count = (node.conditions || []).filter((cond) => cond.target).length;
      return `${count} 个条件${node.defaultTarget ? ' + 默认分支' : ''}`;
    }
    if (node.type === 'signal') {
      return `等待信号：${node.signalName || '未配置'}`;
    }
    if (node.type === 'message' || node.type === 'cc') {
      return `收件人：${(node.recipients || []).join('、') || '未配置'}`;
    }
    if (node.type === 'parallel') {
      return `并行 ${edges.filter((edge) => edge.source === node.id).length} 条分支`;
    }
    if (node.type === 'join') {
      return `汇聚 ${edges.filter((edge) => edge.target === node.id).length} 条分支`;
    }
    if (node.type === 'subprocess') {
      return `子流程：${node.templateName || (node.templateId ? `模板 #${node.templateId}` : '未选择模板')}`;
    }
    if (node.type === 'start') return '流程入口';
    return '流程终点';
  };

  const conditionTargets = (node: WorkflowNode) => {
    if (node.type !== 'condition') return [];
    const list: { target: string; label: string }[] = [];
    (node.conditions || []).forEach((cond) => {
      if (cond.target) list.push({ target: cond.target, label: `${cond.field} ${cond.operator} ${cond.value}` });
    });
    if (node.expressionTarget) list.push({ target: node.expressionTarget, label: '表达式' });
    if (node.defaultTarget) list.push({ target: node.defaultTarget, label: '默认' });
    return list;
  };

  const boundaryTargets = (node: WorkflowNode) => {
    if ((node.type !== 'approve' && node.type !== 'joint') || !node.boundaryTarget) return [];
    return [{ target: node.boundaryTarget, label: `信号「${node.boundarySignal || ''}」` }];
  };

  const targetOptions = selectedNode ? nodes.filter((node) => node.id !== selectedNode.id && node.type !== 'start') : [];

  const updateCondition = (index: number, patch: Partial<WorkflowCondition>) => {
    if (!selectedNode) return;
    const next = (selectedNode.conditions || []).map((cond, i) => (i === index ? { ...cond, ...patch } : cond));
    updateNode(selectedNode.id, { conditions: next });
  };

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 200, background: 'var(--bg)', display: 'flex', flexDirection: 'column' }}>
      <div
        style={{
          height: 56,
          display: 'flex',
          alignItems: 'center',
          gap: 12,
          padding: '0 16px',
          borderBottom: '1px solid var(--border)',
          background: 'var(--bg-elevated)',
          flexShrink: 0,
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontWeight: 700, fontSize: 15 }}>
          <GitBranch size={16} /> 可视化流程设计器
          <span className="badge badge-blue">{title}</span>
        </div>
        <div style={{ flex: 1 }} />
        <span className="muted" style={{ fontSize: 12 }}>
          {nodes.length} 个节点 · {edges.length} 条连线
        </span>
        {templateId && (
          <button className="btn btn-sm" onClick={() => { setSimOpen(true); setSimResult(null); }}>
            <FlaskConical size={13} /> 模拟运行
          </button>
        )}
        <button className="btn btn-sm" onClick={autoLayout}>
          <LayoutGrid size={13} /> 自动布局
        </button>
        <button className="btn btn-sm btn-primary" onClick={save} disabled={saving}>
          <Save size={13} /> {saving ? '保存中...' : '校验并保存'}
        </button>
        <button className="btn btn-sm btn-ghost" onClick={onClose} disabled={saving}>
          <X size={14} /> 关闭
        </button>
      </div>

      <div style={{ flex: 1, display: 'flex', minHeight: 0 }}>
        <div
          style={{
            width: 208,
            borderRight: '1px solid var(--border)',
            background: 'var(--bg-elevated)',
            padding: 12,
            overflow: 'auto',
            flexShrink: 0,
          }}
        >
          <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--text-secondary)', marginBottom: 8 }}>组件库</div>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
            {PALETTE_TYPES.map((type) => {
              const meta = NODE_META[type];
              return (
                <div
                  key={type}
                  draggable
                  onDragStart={(event) => {
                    event.dataTransfer.setData('text/wf-node', type);
                    event.dataTransfer.effectAllowed = 'copy';
                  }}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 8,
                    padding: '8px 10px',
                    border: `1px solid ${meta.color}55`,
                    borderLeft: `3px solid ${meta.color}`,
                    borderRadius: 8,
                    background: meta.bg,
                    cursor: 'grab',
                    userSelect: 'none',
                  }}
                  title="拖拽到画布"
                >
                  <span style={{ color: meta.color, display: 'flex' }}>{nodeIcon(type, 15)}</span>
                  <div style={{ minWidth: 0 }}>
                    <div style={{ fontSize: 13, fontWeight: 600 }}>{meta.label}</div>
                    <div style={{ fontSize: 11, color: 'var(--text-muted)' }}>{meta.desc}</div>
                  </div>
                </div>
              );
            })}
          </div>
          <div
            style={{
              marginTop: 14,
              padding: 10,
              borderRadius: 8,
              background: 'var(--bg-inset)',
              fontSize: 11,
              color: 'var(--text-secondary)',
              lineHeight: 1.7,
            }}
          >
            <div style={{ fontWeight: 700, marginBottom: 4, display: 'flex', alignItems: 'center', gap: 4 }}>
              <MousePointer2 size={12} /> 操作说明
            </div>
            1. 从组件库拖拽节点到画布
            <br />
            2. 拖动节点调整位置
            <br />
            3. 从节点右侧圆点拖到另一节点连线
            <br />
            4. 点击节点/连线后按 Delete 删除
            <br />
            5. 条件分支在右侧面板配置目标
          </div>
        </div>

        <div
          ref={innerRef}
          onClick={() => {
            setSelectedNodeId(null);
            setSelectedEdgeId(null);
          }}
          onDragOver={(event) => {
            event.preventDefault();
            event.dataTransfer.dropEffect = 'copy';
          }}
          onDrop={onDrop}
          style={{
            flex: 1,
            position: 'relative',
            overflow: 'auto',
            background: 'var(--bg)',
          }}
        >
          <div
            style={{
              position: 'relative',
              width: CANVAS_W,
              height: CANVAS_H,
              backgroundImage:
                'linear-gradient(var(--border-muted) 1px, transparent 1px), linear-gradient(90deg, var(--border-muted) 1px, transparent 1px)',
              backgroundSize: '20px 20px',
            }}
          >
            <svg width={CANVAS_W} height={CANVAS_H} style={{ position: 'absolute', inset: 0, pointerEvents: 'none' }}>
              <defs>
                <marker id="wf-arrow" markerWidth="10" markerHeight="10" refX="8" refY="3" orient="auto" markerUnits="strokeWidth">
                  <path d="M0,0 L0,6 L9,3 z" fill="#818b98" />
                </marker>
                <marker id="wf-arrow-sel" markerWidth="10" markerHeight="10" refX="8" refY="3" orient="auto" markerUnits="strokeWidth">
                  <path d="M0,0 L0,6 L9,3 z" fill="#0969da" />
                </marker>
                <marker id="wf-arrow-cond" markerWidth="10" markerHeight="10" refX="8" refY="3" orient="auto" markerUnits="strokeWidth">
                  <path d="M0,0 L0,6 L9,3 z" fill="#9a6700" />
                </marker>
              </defs>
              {edges.map((edge) => {
                const source = nodes.find((node) => node.id === edge.source);
                const target = nodes.find((node) => node.id === edge.target);
                if (!source || !target) return null;
                const x1 = source.x + NODE_W;
                const y1 = source.y + NODE_H / 2;
                const x2 = target.x;
                const y2 = target.y + NODE_H / 2;
                const d = renderEdgePath(x1, y1, x2, y2);
                const selected = selectedEdgeId === edge.id;
                return (
                  <g key={edge.id}>
                    <path
                      d={d}
                      fill="none"
                      stroke="transparent"
                      strokeWidth={16}
                      style={{ pointerEvents: 'stroke', cursor: 'pointer' }}
                      onClick={(event) => {
                        event.stopPropagation();
                        setSelectedEdgeId(edge.id);
                        setSelectedNodeId(null);
                      }}
                    />
                    <path
                      d={d}
                      fill="none"
                      stroke={selected ? '#0969da' : '#818b98'}
                      strokeWidth={selected ? 2.5 : 1.8}
                      markerEnd={selected ? 'url(#wf-arrow-sel)' : 'url(#wf-arrow)'}
                      style={{ pointerEvents: 'none' }}
                    />
                  </g>
                );
              })}
              {nodes.map((node) =>
                conditionTargets(node).map((item, index) => {
                  const target = nodes.find((n) => n.id === item.target);
                  if (!target) return null;
                  const x1 = node.x + NODE_W;
                  const y1 = node.y + NODE_H / 2;
                  const x2 = target.x;
                  const y2 = target.y + NODE_H / 2;
                  const d = renderEdgePath(x1, y1, x2, y2);
                  const midX = (x1 + x2) / 2;
                  const midY = (y1 + y2) / 2 - 6 - index * 2;
                  return (
                    <g key={`${node.id}-cond-${index}`}>
                      <path
                        d={d}
                        fill="none"
                        stroke="#9a6700"
                        strokeWidth={1.5}
                        strokeDasharray="6 4"
                        markerEnd="url(#wf-arrow-cond)"
                        style={{ pointerEvents: 'none' }}
                      />
                      <text
                        x={midX}
                        y={midY}
                        textAnchor="middle"
                        fontSize={11}
                        fill="#9a6700"
                        style={{ pointerEvents: 'none', userSelect: 'none' }}
                      >
                        {item.label}
                      </text>
                    </g>
                  );
                }),
              )}
              {nodes.map((node) =>
                boundaryTargets(node).map((item, index) => {
                  const target = nodes.find((n) => n.id === item.target);
                  if (!target) return null;
                  const x1 = node.x + NODE_W;
                  const y1 = node.y + NODE_H / 2;
                  const x2 = target.x;
                  const y2 = target.y + NODE_H / 2;
                  const d = renderEdgePath(x1, y1, x2, y2);
                  const midX = (x1 + x2) / 2;
                  const midY = (y1 + y2) / 2 + 12 + index * 2;
                  return (
                    <g key={`${node.id}-boundary-${index}`}>
                      <path
                        d={d}
                        fill="none"
                        stroke="#bf3989"
                        strokeWidth={1.5}
                        strokeDasharray="3 4"
                        markerEnd="url(#wf-arrow-cond)"
                        style={{ pointerEvents: 'none' }}
                      />
                      <text
                        x={midX}
                        y={midY}
                        textAnchor="middle"
                        fontSize={11}
                        fill="#bf3989"
                        style={{ pointerEvents: 'none', userSelect: 'none' }}
                      >
                        {item.label}
                      </text>
                    </g>
                  );
                }),
              )}
              {connecting &&
                (() => {
                  const source = nodes.find((node) => node.id === connecting.from);
                  if (!source) return null;
                  const x1 = source.x + NODE_W;
                  const y1 = source.y + NODE_H / 2;
                  return (
                    <path
                      d={renderEdgePath(x1, y1, connecting.x, connecting.y)}
                      fill="none"
                      stroke="#0969da"
                      strokeWidth={2}
                      strokeDasharray="5 4"
                      style={{ pointerEvents: 'none' }}
                    />
                  );
                })()}
            </svg>

            {nodes.map((node) => {
              const meta = NODE_META[node.type] || NODE_META.approve;
              const selected = selectedNodeId === node.id;
              return (
                <div
                  key={node.id}
                  data-node-id={node.id}
                  onMouseDown={(event) => startNodeDrag(event, node)}
                  onClick={(event) => {
                    event.stopPropagation();
                    setSelectedNodeId(node.id);
                    setSelectedEdgeId(null);
                  }}
                  style={{
                    position: 'absolute',
                    left: node.x,
                    top: node.y,
                    width: NODE_W,
                    minHeight: NODE_H,
                    borderRadius: 10,
                    border: `1.5px solid ${selected ? '#0969da' : meta.color + '88'}`,
                    borderLeft: `4px solid ${meta.color}`,
                    background: 'var(--bg-elevated)',
                    boxShadow: selected ? '0 0 0 3px rgba(9, 105, 218, 0.18), var(--shadow-md)' : 'var(--shadow-sm)',
                    padding: '8px 10px',
                    cursor: 'move',
                    userSelect: 'none',
                    zIndex: selected ? 3 : 2,
                  }}
                >
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 13, fontWeight: 700 }}>
                    <span style={{ color: meta.color, display: 'flex' }}>{nodeIcon(node.type, 14)}</span>
                    <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{node.name}</span>
                  </div>
                  <div
                    style={{
                      fontSize: 11,
                      color: 'var(--text-muted)',
                      marginTop: 3,
                      overflow: 'hidden',
                      textOverflow: 'ellipsis',
                      whiteSpace: 'nowrap',
                    }}
                  >
                    {renderNodeSummary(node)}
                  </div>
                  {node.type !== 'start' && (
                    <div
                      style={{
                        position: 'absolute',
                        left: -7,
                        top: NODE_H / 2 - 7,
                        width: 12,
                        height: 12,
                        borderRadius: '50%',
                        background: 'var(--bg-elevated)',
                        border: `2px solid ${meta.color}`,
                      }}
                    />
                  )}
                  {node.type !== 'end' && node.type !== 'condition' && (
                    <div
                      onMouseDown={(event) => startConnecting(event, node)}
                      title="拖动连线到下一个节点"
                      style={{
                        position: 'absolute',
                        right: -8,
                        top: NODE_H / 2 - 8,
                        width: 15,
                        height: 15,
                        borderRadius: '50%',
                        background: meta.color,
                        border: '2px solid var(--bg-elevated)',
                        cursor: 'crosshair',
                        boxShadow: '0 0 0 1px ' + meta.color,
                      }}
                    />
                  )}
                </div>
              );
            })}
          </div>
        </div>

        <div
          style={{
            width: 300,
            borderLeft: '1px solid var(--border)',
            background: 'var(--bg-elevated)',
            padding: 14,
            overflow: 'auto',
            flexShrink: 0,
          }}
        >
          {selectedNode ? (
            <div className="stack" style={{ gap: 12 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <span style={{ color: NODE_META[selectedNode.type]?.color, display: 'flex' }}>{nodeIcon(selectedNode.type, 16)}</span>
                <div style={{ fontWeight: 700, fontSize: 14 }}>节点属性</div>
                <span className="badge badge-gray">{NODE_META[selectedNode.type]?.label}</span>
                <div style={{ flex: 1 }} />
                <button className="btn btn-sm btn-ghost" onClick={() => removeNode(selectedNode.id)} title="删除节点">
                  <Trash2 size={13} />
                </button>
              </div>
              <div className="field">
                <label className="field-label">节点名称</label>
                <input
                  className="input"
                  value={selectedNode.name}
                  onChange={(event) => updateNode(selectedNode.id, { name: event.target.value })}
                />
              </div>

              {(selectedNode.type === 'approve' || selectedNode.type === 'joint') && (
                <>
                  <div className="field">
                    <label className="field-label">审批人（账号或姓名，多个用逗号分隔）</label>
                    <input
                      className="input"
                      placeholder="例如：soli, role:4, deptleader:2, leader, field:manager"
                      value={approverText}
                      onChange={(event) => {
                        setApproverText(event.target.value);
                        const list = event.target.value
                          .split(/[,;，；、\s]+/)
                          .map((item) => item.trim())
                          .filter(Boolean);
                        updateNode(selectedNode.id, { approvers: list });
                      }}
                    />
                    <div className="muted" style={{ fontSize: 11, marginTop: 4, lineHeight: 1.6 }}>
                      支持动态解析：applicant 申请人、leader 直属上级、leader:2 上溯两级、role:4 按角色、dept:2 按部门、deptleader:2 部门负责人、field:字段key 取表单字段；留空回退申请人直属上级
                    </div>
                  </div>
                  <div className="field">
                    <label className="field-label">审批模式</label>
                    <select
                      className="select"
                      value={selectedNode.mode || (selectedNode.type === 'joint' ? 'all' : 'single')}
                      onChange={(event) => updateNode(selectedNode.id, { mode: event.target.value })}
                    >
                      {selectedNode.type === 'approve' ? (
                        <>
                          <option value="single">单人审批（仅第一位审批人）</option>
                          <option value="any">或签（任一审批人通过即可）</option>
                        </>
                      ) : (
                        <>
                          <option value="all">会签（全部审批人通过）</option>
                          <option value="any">或签（任一审批人通过即可）</option>
                        </>
                      )}
                    </select>
                  </div>
                  <div className="field">
                    <div className="row-between" style={{ marginBottom: 6 }}>
                      <label className="field-label" style={{ marginBottom: 0, display: 'flex', alignItems: 'center', gap: 4 }}>
                        <Timer size={12} /> 多级 SLA 超时策略
                      </label>
                      <button
                        className="btn btn-sm btn-ghost"
                        onClick={() => {
                          const levels = selectedNode.slaLevels || [];
                          const last = levels.length > 0 ? levels[levels.length - 1].afterHours : 0;
                          updateNode(selectedNode.id, {
                            slaLevels: [...levels, { afterHours: last + 24, action: 'notify', user: '' }],
                          });
                        }}
                      >
                        <Plus size={12} /> 添加级别
                      </button>
                    </div>
                    <div className="stack" style={{ gap: 8 }}>
                      {(selectedNode.slaLevels || []).length === 0 && (
                        <div className="muted" style={{ fontSize: 12 }}>
                          未配置 SLA，审批人不会收到超时提醒。可按小时逐级配置提醒、升级、自动批准或驳回。
                        </div>
                      )}
                      {(selectedNode.slaLevels || []).map((level, index) => (
                        <div
                          key={index}
                          style={{
                            border: '1px solid var(--border-muted)',
                            borderRadius: 8,
                            padding: 8,
                            display: 'flex',
                            flexDirection: 'column',
                            gap: 6,
                            background: 'var(--bg-inset)',
                          }}
                        >
                          <div className="row" style={{ gap: 6, alignItems: 'center' }}>
                            <span className="badge badge-gray">第 {index + 1} 级</span>
                            <input
                              className="input"
                              type="number"
                              min={1}
                              step={1}
                              style={{ width: 84 }}
                              placeholder="小时"
                              value={level.afterHours || ''}
                              onChange={(event) => {
                                const hours = Number(event.target.value);
                                const next = (selectedNode.slaLevels || []).map((item, i) =>
                                  i === index ? { ...item, afterHours: hours > 0 ? hours : 0 } : item,
                                );
                                updateNode(selectedNode.id, { slaLevels: next });
                              }}
                            />
                            <span className="muted" style={{ fontSize: 11 }}>
                              小时后
                            </span>
                            <div style={{ flex: 1 }} />
                            <button
                              className="btn btn-sm btn-ghost"
                              title="删除级别"
                              onClick={() =>
                                updateNode(selectedNode.id, {
                                  slaLevels: (selectedNode.slaLevels || []).filter((_, i) => i !== index),
                                })
                              }
                            >
                              <Trash2 size={12} />
                            </button>
                          </div>
                          <select
                            className="select"
                            value={level.action || 'notify'}
                            onChange={(event) => {
                              const next = (selectedNode.slaLevels || []).map((item, i) =>
                                i === index ? { ...item, action: event.target.value } : item,
                              );
                              updateNode(selectedNode.id, { slaLevels: next });
                            }}
                          >
                            {SLA_ACTIONS.map((item) => (
                              <option key={item.value} value={item.value}>
                                {item.label}
                              </option>
                            ))}
                          </select>
                          {level.action === 'escalate' && (
                            <input
                              className="input"
                              placeholder="升级审批人（账号/姓名/role:4 等）"
                              value={level.user || ''}
                              onChange={(event) => {
                                const next = (selectedNode.slaLevels || []).map((item, i) =>
                                  i === index ? { ...item, user: event.target.value } : item,
                                );
                                updateNode(selectedNode.id, { slaLevels: next });
                              }}
                            />
                          )}
                        </div>
                      ))}
                    </div>
                  </div>
                  <div className="field">
                    <label className="field-label" style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                      <Radio size={12} /> 边界信号（等待审批期间收到该信号则中断当前节点）
                    </label>
                    <input
                      className="input"
                      placeholder="例如：cancel_order"
                      value={selectedNode.boundarySignal || ''}
                      onChange={(event) => updateNode(selectedNode.id, { boundarySignal: event.target.value })}
                    />
                  </div>
                  {selectedNode.boundarySignal && (
                    <div className="field">
                      <label className="field-label">信号中断后跳转到</label>
                      <select
                        className="select"
                        value={selectedNode.boundaryTarget || ''}
                        onChange={(event) => updateNode(selectedNode.id, { boundaryTarget: event.target.value })}
                      >
                        <option value="">选择目标节点</option>
                        {targetOptions.map((node) => (
                          <option key={node.id} value={node.id}>
                            {node.name}（{NODE_META[node.type]?.label}）
                          </option>
                        ))}
                      </select>
                    </div>
                  )}
                </>
              )}

              {selectedNode.type === 'subprocess' && (
                <div className="field">
                  <label className="field-label">子流程模板</label>
                  <select
                    className="select"
                    value={selectedNode.templateId ? String(selectedNode.templateId) : ''}
                    onChange={(event) => {
                      const value = event.target.value;
                      const tpl = templates.find((item) => String(item.id) === value);
                      updateNode(selectedNode.id, {
                        templateId: value ? Number(value) : null,
                        templateName: tpl ? tpl.name : '',
                      });
                    }}
                  >
                    <option value="">请选择子流程模板</option>
                    {templates
                      .filter((item) => item.id !== templateId && item.workflow)
                      .map((item) => (
                        <option key={item.id} value={item.id}>
                          {item.name}（{item.workflow?.nodes?.length || 0} 节点）
                        </option>
                      ))}
                  </select>
                  <div className="muted" style={{ fontSize: 11, marginTop: 4 }}>
                    子流程完成后自动回到当前节点继续流转；子流程被驳回则主流程一并驳回
                  </div>
                </div>
              )}

              {selectedNode.type === 'parallel' && (
                <div className="muted" style={{ fontSize: 12 }}>
                  并行分支节点：从右侧圆点分别连线到至少两个节点，执行时会同时进入所有分支。
                </div>
              )}
              {selectedNode.type === 'join' && (
                <div className="muted" style={{ fontSize: 12 }}>
                  汇聚节点：至少两条分支连入，所有分支到达后才会继续流转到下一节点。
                </div>
              )}

              {selectedNode.type === 'condition' && (
                <>
                  <div className="field">
                    <label className="field-label">组合条件表达式（可选，优先于下方条件列表）</label>
                    <input
                      className="input"
                      placeholder="例如：amount > 5000 && days <= 3 || contains(title, '采购')"
                      value={selectedNode.expression || ''}
                      onChange={(event) => updateNode(selectedNode.id, { expression: event.target.value })}
                    />
                    <div className="muted" style={{ fontSize: 11, marginTop: 4, lineHeight: 1.6 }}>
                      支持 &amp;&amp;、||、!、比较运算、括号，以及 contains / startsWith / endsWith / len / in 函数
                    </div>
                  </div>
                  {(selectedNode.expression || '').trim() && (
                    <div className="field">
                      <label className="field-label">表达式命中时跳转到</label>
                      <select
                        className="select"
                        value={selectedNode.expressionTarget || ''}
                        onChange={(event) => updateNode(selectedNode.id, { expressionTarget: event.target.value })}
                      >
                        <option value="">选择目标节点</option>
                        {targetOptions.map((node) => (
                          <option key={node.id} value={node.id}>
                            {node.name}（{NODE_META[node.type]?.label}）
                          </option>
                        ))}
                      </select>
                    </div>
                  )}
                  <div className="field">
                    <div className="row-between" style={{ marginBottom: 6 }}>
                      <label className="field-label" style={{ marginBottom: 0 }}>
                        条件分支
                      </label>
                      <button
                        className="btn btn-sm btn-ghost"
                        onClick={() =>
                          updateNode(selectedNode.id, {
                            conditions: [
                              ...(selectedNode.conditions || []),
                              { field: 'amount', operator: '>', value: '', target: '' },
                            ],
                          })
                        }
                      >
                        <Plus size={12} /> 添加条件
                      </button>
                    </div>
                    <div className="stack" style={{ gap: 8 }}>
                      {(selectedNode.conditions || []).length === 0 && (
                        <div className="muted" style={{ fontSize: 12 }}>
                          还没有条件，可添加条件或仅配置默认分支。
                        </div>
                      )}
                      {(selectedNode.conditions || []).map((cond, index) => (
                        <div
                          key={index}
                          style={{
                            border: '1px solid var(--border-muted)',
                            borderRadius: 8,
                            padding: 8,
                            display: 'flex',
                            flexDirection: 'column',
                            gap: 6,
                            background: 'var(--bg-inset)',
                          }}
                        >
                          <div className="row" style={{ gap: 6 }}>
                            <select
                              className="select"
                              style={{ flex: 1 }}
                              value={cond.field}
                              onChange={(event) => updateCondition(index, { field: event.target.value })}
                            >
                              {CONDITION_FIELDS.map((item) => (
                                <option key={item.value} value={item.value}>
                                  {item.label}
                                </option>
                              ))}
                            </select>
                            <select
                              className="select"
                              style={{ width: 96 }}
                              value={cond.operator}
                              onChange={(event) => updateCondition(index, { operator: event.target.value })}
                            >
                              {CONDITION_OPERATORS.map((item) => (
                                <option key={item.value} value={item.value}>
                                  {item.label}
                                </option>
                              ))}
                            </select>
                          </div>
                          <div className="row" style={{ gap: 6 }}>
                            <input
                              className="input"
                              style={{ flex: 1 }}
                              placeholder="比较值，如 5000"
                              value={cond.value}
                              onChange={(event) => updateCondition(index, { value: event.target.value })}
                            />
                            <button
                              className="btn btn-sm btn-ghost"
                              onClick={() =>
                                updateNode(selectedNode.id, {
                                  conditions: (selectedNode.conditions || []).filter((_, i) => i !== index),
                                })
                              }
                              title="删除条件"
                            >
                              <Trash2 size={12} />
                            </button>
                          </div>
                          <select
                            className="select"
                            value={cond.target}
                            onChange={(event) => updateCondition(index, { target: event.target.value })}
                          >
                            <option value="">选择目标节点</option>
                            {targetOptions.map((node) => (
                              <option key={node.id} value={node.id}>
                                {node.name}（{NODE_META[node.type]?.label}）
                              </option>
                            ))}
                          </select>
                        </div>
                      ))}
                    </div>
                  </div>
                  <div className="field">
                    <label className="field-label">默认分支（条件都不满足时）</label>
                    <select
                      className="select"
                      value={selectedNode.defaultTarget || ''}
                      onChange={(event) => updateNode(selectedNode.id, { defaultTarget: event.target.value })}
                    >
                      <option value="">无（直接结束流程）</option>
                      {targetOptions.map((node) => (
                        <option key={node.id} value={node.id}>
                          {node.name}（{NODE_META[node.type]?.label}）
                        </option>
                      ))}
                    </select>
                  </div>
                </>
              )}

              {selectedNode.type === 'signal' && (
                <>
                  <div className="field">
                    <label className="field-label">信号名称</label>
                    <input
                      className="input"
                      placeholder="例如：goods_received"
                      value={selectedNode.signalName || ''}
                      onChange={(event) => updateNode(selectedNode.id, { signalName: event.target.value })}
                    />
                    <div className="muted" style={{ fontSize: 11, marginTop: 4, lineHeight: 1.6 }}>
                      流程运行到该节点会暂停等待信号，收到同名信号后继续流转；审批节点也可配置边界信号实现中断跳转
                    </div>
                  </div>
                </>
              )}

              {(selectedNode.type === 'message' || selectedNode.type === 'cc') && (
                <>
                  <div className="field">
                    <label className="field-label">收件人（applicant=申请人，leader=直属上级，或填写账号/姓名）</label>
                    <input
                      className="input"
                      placeholder="例如：applicant, leader, soli"
                      value={recipientText}
                      onChange={(event) => {
                        setRecipientText(event.target.value);
                        const list = event.target.value
                          .split(/[,;，；、\s]+/)
                          .map((item) => item.trim())
                          .filter(Boolean);
                        updateNode(selectedNode.id, { recipients: list });
                      }}
                    />
                  </div>
                  <div className="field">
                    <label className="field-label">消息内容（支持 {'{applicant}'} {'{title}'} {'{type}'} {'{amount}'} 等占位符）</label>
                    <textarea
                      className="textarea"
                      rows={4}
                      value={selectedNode.content || ''}
                      onChange={(event) => updateNode(selectedNode.id, { content: event.target.value })}
                    />
                  </div>
                </>
              )}

              {selectedNode.type === 'start' && (
                <div className="muted" style={{ fontSize: 12 }}>
                  开始节点是流程唯一入口，从右侧圆点拖出连线到第一个节点。
                </div>
              )}
              {selectedNode.type === 'end' && (
                <div className="muted" style={{ fontSize: 12 }}>
                  流程到达结束节点后自动标记为已批准并通知申请人。
                </div>
              )}
            </div>
          ) : selectedEdge ? (
            <div className="stack" style={{ gap: 12 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <Link2 size={16} />
                <div style={{ fontWeight: 700, fontSize: 14 }}>连线属性</div>
              </div>
              <div className="muted" style={{ fontSize: 12 }}>
                {nodes.find((node) => node.id === selectedEdge.source)?.name || selectedEdge.source} →{' '}
                {nodes.find((node) => node.id === selectedEdge.target)?.name || selectedEdge.target}
              </div>
              <button className="btn btn-sm" onClick={() => removeEdge(selectedEdge.id)}>
                <Trash2 size={13} /> 删除连线
              </button>
            </div>
          ) : (
            <div className="stack" style={{ gap: 12 }}>
              <div style={{ fontWeight: 700, fontSize: 14 }}>流程概览</div>
              <div className="muted" style={{ fontSize: 12, lineHeight: 1.8 }}>
                点击画布中的节点或连线查看并编辑属性。
                <br />
                从左侧组件库拖入节点，从节点右侧圆点拖到目标节点即可连线。
              </div>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                {nodes.map((node) => (
                  <div
                    key={node.id}
                    onClick={() => {
                      setSelectedNodeId(node.id);
                      setSelectedEdgeId(null);
                    }}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: 8,
                      padding: '6px 8px',
                      borderRadius: 6,
                      border: '1px solid var(--border-muted)',
                      cursor: 'pointer',
                      fontSize: 12,
                    }}
                  >
                    <span style={{ color: NODE_META[node.type]?.color, display: 'flex' }}>{nodeIcon(node.type, 13)}</span>
                    <span style={{ flex: 1, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{node.name}</span>
                    <span className="badge badge-gray">{NODE_META[node.type]?.label}</span>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      </div>

      <div
        style={{
          height: 34,
          borderTop: '1px solid var(--border)',
          background: 'var(--bg-elevated)',
          display: 'flex',
          alignItems: 'center',
          padding: '0 16px',
          fontSize: 12,
          color: 'var(--text-muted)',
          gap: 16,
          flexShrink: 0,
        }}
      >
        <span>拖拽左侧组件到画布添加节点</span>
        <span>拖动节点调整位置</span>
        <span>从节点右侧圆点拖到另一节点连线</span>
        <span>选中节点或连线后按 Delete 删除</span>
        <span>条件分支在右侧面板配置目标节点</span>
      </div>

      {simOpen && (
        <div style={{ position: 'fixed', inset: 0, zIndex: 205, background: 'rgba(31, 35, 40, 0.5)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 20 }}>
          <div style={{ width: 'min(720px, 94vw)', maxHeight: '88vh', overflow: 'auto', background: 'var(--bg-elevated)', border: '1px solid var(--border)', borderRadius: 12, boxShadow: 'var(--shadow-lg)' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8, padding: '12px 16px', borderBottom: '1px solid var(--border-muted)' }}>
              <FlaskConical size={15} />
              <div style={{ fontWeight: 700 }}>流程模拟运行</div>
              <span className="badge badge-gray">不产生真实待办与通知</span>
              <div style={{ flex: 1 }} />
              <button className="btn btn-sm btn-ghost" onClick={() => setSimOpen(false)}>
                <X size={14} /> 关闭
              </button>
            </div>
            <div style={{ padding: 16 }} className="stack">
              <div className="muted" style={{ fontSize: 12 }}>
                填写模拟表单值并选择各审批节点的模拟决定，系统会按当前画布流程图推演完整路径。
              </div>
              {formFields.length > 0 && (
                <div className="stack" style={{ gap: 8 }}>
                  {formFields.map((field) => (
                    <div className="field" key={field.key}>
                      <label className="field-label">{field.label}</label>
                      <input
                        className="input"
                        placeholder={field.type === 'number' ? '例如：8000' : ''}
                        value={simValues[field.key] || ''}
                        onChange={(event) => setSimValues({ ...simValues, [field.key]: event.target.value })}
                      />
                    </div>
                  ))}
                </div>
              )}
              <div className="field">
                <label className="field-label">审批节点模拟决定</label>
                <div className="stack" style={{ gap: 6 }}>
                  {nodes
                    .filter((node) => node.type === 'approve' || node.type === 'joint')
                    .map((node) => (
                      <div key={node.id} className="row" style={{ gap: 8, alignItems: 'center' }}>
                        <span style={{ flex: 1, fontSize: 13 }}>{node.name}</span>
                        <select
                          className="select"
                          style={{ width: 120 }}
                          value={simDecisions[node.id] || '批准'}
                          onChange={(event) => setSimDecisions({ ...simDecisions, [node.id]: event.target.value })}
                        >
                          <option value="批准">批准</option>
                          <option value="驳回">驳回</option>
                        </select>
                      </div>
                    ))}
                </div>
              </div>
              <div className="row" style={{ gap: 8 }}>
                <button
                  className="btn btn-primary"
                  disabled={simRunning || !templateId}
                  onClick={async () => {
                    if (!templateId || simRunning) return;
                    setSimRunning(true);
                    try {
                      const res = await api.simulateTemplate(templateId, { values: simValues, decisions: simDecisions });
                      setSimResult(res);
                      if (!res.success) {
                        toast(res.message || '模拟失败', 'error');
                      }
                    } catch (error: any) {
                      toast(error?.message || '模拟失败', 'error');
                    } finally {
                      setSimRunning(false);
                    }
                  }}
                >
                  <FlaskConical size={14} /> {simRunning ? '模拟中...' : '开始模拟'}
                </button>
                {simResult?.success && (
                  <button className="btn" onClick={() => setReplayOpen(true)}>
                    <History size={14} /> 图形回放
                  </button>
                )}
                <div className="muted" style={{ fontSize: 12, alignSelf: 'center' }}>
                  模拟使用已保存的流程图，修改后请先点击「校验并保存」
                </div>
              </div>
              {simResult && (
                <div className="card" style={{ marginBottom: 0 }}>
                  <div className="card-header">
                    <div className="card-title">
                      {simResult.success ? (simResult.rejected ? '模拟结果：流程被驳回' : simResult.approved ? '模拟结果：流程通过' : '模拟结果：流程等待处理') : '模拟失败'}
                    </div>
                    {simResult.success && (
                      <span className={`badge ${simResult.rejected ? 'badge-red' : simResult.approved ? 'badge-green' : 'badge-yellow'}`}>
                        {simResult.steps?.length || 0} 步
                      </span>
                    )}
                  </div>
                  <div className="card-body">
                    {!simResult.success ? (
                      <div className="muted">{simResult.message || '模拟失败'}</div>
                    ) : (
                      <div className="stack" style={{ gap: 6 }}>
                        {(simResult.steps || []).map((step, index) => (
                          <div key={index} className="reminder-item reminder-info" style={{ cursor: 'default' }}>
                            <div>
                              <div className="reminder-title">
                                <span className="badge badge-gray">{index + 1}</span> {step.nodeName}
                                <span className="badge badge-blue">{step.action}</span>
                              </div>
                              <div className="reminder-desc">{step.detail}</div>
                            </div>
                          </div>
                        ))}
                        {!!simResult.approvers?.length && (
                          <div className="muted" style={{ fontSize: 12 }}>
                            涉及审批人：{simResult.approvers.join('、')}
                          </div>
                        )}
                      </div>
                    )}
                  </div>
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      {replayOpen && simResult?.success && (
        <WorkflowReplay
          title={`${title} · 模拟回放`}
          workflow={{ nodes, edges }}
          steps={(simResult.steps || []).map((step) => ({
            nodeId: step.nodeId,
            nodeName: step.nodeName,
            action: step.action,
            detail: step.detail,
          }))}
          onClose={() => setReplayOpen(false)}
        />
      )}
    </div>
  );
}
