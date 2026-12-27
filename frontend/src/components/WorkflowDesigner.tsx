import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Background,
  BackgroundVariant,
  Controls,
  MarkerType,
  MiniMap,
  ReactFlow,
  ReactFlowProvider,
  useReactFlow,
  useViewport,
  type Connection,
  type EdgeChange,
  type IsValidConnection,
  type NodeChange,
  type OnConnect,
  type OnEdgesChange,
  type OnNodesChange,
} from '@xyflow/react';
import '@xyflow/react/dist/style.css';
import {
  CheckCircle2,
  Clock3,
  Copy,
  FlaskConical,
  GitBranch,
  History,
  LayoutGrid,
  Link2,
  Maximize2,
  PanelLeft,
  PanelRight,
  Plus,
  Radio,
  Redo2,
  Save,
  Search,
  Timer,
  Trash2,
  Undo2,
  Users,
  X,
  Zap,
} from 'lucide-react';
import { api } from '../api';
import { useToast } from './Toast';
import { WorkflowReplay } from './WorkflowReplay';
import { WorkflowNodeCard, type WfFlowNode } from './workflow/WorkflowNodeCard';
import { WorkflowEdge, type WfFlowEdge } from './workflow/WorkflowEdge';
import { NODE_META, nodeIcon, nodeWidth } from './workflow/meta';
import type {
  ProcessTemplate,
  ProcessTemplateField,
  WorkflowCondition,
  WorkflowDef,
  WorkflowEdge as WorkflowEdgeModel,
  WorkflowNode,
  WorkflowSimulationResult,
} from '../types';

const NODE_TYPES = { wf: WorkflowNodeCard };
const EDGE_TYPES = { wf: WorkflowEdge };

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

const SLA_ACTIONS = [
  { value: 'notify', label: '提醒审批人' },
  { value: 'escalate', label: '升级给指定审批人' },
  { value: 'approve', label: '自动批准' },
  { value: 'reject', label: '自动驳回' },
];

const APPROVER_TOKENS = [
  { token: 'applicant', label: '申请人' },
  { token: 'leader', label: '直属上级' },
  { token: 'leader:2', label: '上两级' },
  { token: 'deptleader:2', label: '部门负责人' },
  { token: 'role:4', label: '角色:部门经理' },
  { token: 'dept:2', label: '部门:研发部' },
  { token: 'field:amount', label: '表单字段' },
];

interface HistorySnapshot {
  nodes: WorkflowNode[];
  edges: WorkflowEdgeModel[];
}

interface PaletteItem {
  key: string;
  type: WorkflowNode['type'];
  label: string;
  desc: string;
  iconType: string;
  extra?: Partial<WorkflowNode>;
}

const PALETTE_GROUPS: { title: string; items: PaletteItem[] }[] = [
  {
    title: '审批节点',
    items: [
      { key: 'approve', type: 'approve', label: '审批', desc: '指定审批人处理', iconType: 'approve' },
      { key: 'joint-any', type: 'joint', label: '或签', desc: '任一审批人通过即可', iconType: 'joint', extra: { mode: 'any', name: '或签' } },
      { key: 'joint-all', type: 'joint', label: '会签', desc: '全部审批人通过', iconType: 'joint', extra: { mode: 'all', name: '会签' } },
      { key: 'joint-seq', type: 'joint', label: '依次审批', desc: '按顺序逐人审批', iconType: 'joint', extra: { mode: 'seq', name: '依次审批' } },
      { key: 'auto', type: 'auto', label: '自动审批', desc: '按规则自动通过或驳回', iconType: 'auto' },
    ],
  },
  {
    title: '流程控制',
    items: [
      { key: 'start', type: 'start', label: '开始', desc: '流程入口，唯一', iconType: 'start' },
      { key: 'end', type: 'end', label: '结束', desc: '流程终点', iconType: 'end' },
      { key: 'condition', type: 'condition', label: '条件分支', desc: '按字段或表达式分流', iconType: 'condition' },
      { key: 'parallel', type: 'parallel', label: '并行分支', desc: '同时进入多条分支', iconType: 'parallel' },
      { key: 'join', type: 'join', label: '汇聚', desc: '等待所有分支到达', iconType: 'join' },
      { key: 'timer', type: 'timer', label: '等待延迟', desc: '等待指定时长后继续', iconType: 'timer' },
      { key: 'signal', type: 'signal', label: '信号捕获', desc: '等待外部信号触发', iconType: 'signal' },
      { key: 'subprocess', type: 'subprocess', label: '子流程', desc: '嵌套调用其他流程', iconType: 'subprocess' },
    ],
  },
  {
    title: '通知协作',
    items: [
      { key: 'cc', type: 'cc', label: '抄送', desc: '抄送知会相关人员', iconType: 'cc' },
      { key: 'message', type: 'message', label: '消息', desc: '发送站内消息', iconType: 'message' },
    ],
  },
];

function createNode(type: WorkflowNode['type'], x: number, y: number, approversHint: string[], extra: Partial<WorkflowNode> = {}): WorkflowNode {
  const meta = NODE_META[type] || NODE_META.approve;
  const id = `${type}_${Date.now().toString(36)}${Math.floor(Math.random() * 1000)}`;
  const node: WorkflowNode = {
    id,
    type,
    name: extra.name || meta.label,
    x: Math.max(0, Math.round(x)),
    y: Math.max(0, Math.round(y)),
    ...extra,
  };
  if (type === 'approve') {
    node.approvers = extra.approvers || (approversHint.length > 0 ? [approversHint[0]] : []);
    node.mode = extra.mode || 'single';
  } else if (type === 'joint') {
    node.approvers = extra.approvers || approversHint.slice(0, 2);
    node.mode = extra.mode || 'all';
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
  } else if (type === 'auto') {
    node.autoAction = 'approve';
    node.expression = '';
  } else if (type === 'timer') {
    node.delayHours = 1;
  }
  return node;
}

export function defaultWorkflow(approversHint: string[] = []): WorkflowDef {
  const start: WorkflowNode = { id: 'start_1', type: 'start', name: '开始', x: 80, y: 200 };
  const approve: WorkflowNode = {
    id: 'approve_1',
    type: 'approve',
    name: '审批',
    x: 380,
    y: 200,
    approvers: approversHint.length > 0 ? [approversHint[0]] : [],
    mode: 'single',
  };
  const end: WorkflowNode = { id: 'end_1', type: 'end', name: '结束', x: 680, y: 200 };
  return {
    nodes: [start, approve, end],
    edges: [
      { id: 'e_1', source: 'start_1', target: 'approve_1' },
      { id: 'e_2', source: 'approve_1', target: 'end_1' },
    ],
  };
}

function derivedEdge(id: string, source: string, target: string, kind: 'condition' | 'boundary', label: string): WfFlowEdge {
  return {
    id,
    source,
    target,
    type: 'wf',
    data: { kind, label },
    selectable: false,
    deletable: false,
    focusable: false,
    markerEnd: { type: MarkerType.ArrowClosed, color: kind === 'boundary' ? '#db61a2' : '#d29922', width: 16, height: 16 },
  };
}

function computeLayout(list: WorkflowNode[], edgeList: WorkflowEdgeModel[]): WorkflowNode[] {
  const start = list.find((node) => node.type === 'start') || list[0];
  if (!start) return list;
  const adjacency = new Map<string, string[]>();
  list.forEach((node) => adjacency.set(node.id, []));
  edgeList.forEach((edge) => adjacency.get(edge.source)?.push(edge.target));
  list.forEach((node) => {
    if (node.type === 'condition') {
      (node.conditions || []).forEach((cond) => {
        if (cond.target) adjacency.get(node.id)?.push(cond.target);
      });
      if (node.expressionTarget) adjacency.get(node.id)?.push(node.expressionTarget);
      if (node.defaultTarget) adjacency.get(node.id)?.push(node.defaultTarget);
    }
    if (node.boundaryTarget) adjacency.get(node.id)?.push(node.boundaryTarget);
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
  list.forEach((node) => {
    const l = layer.has(node.id) ? (layer.get(node.id) as number) : 0;
    const row = rows.get(l) || 0;
    rows.set(l, row + 1);
    positioned.set(node.id, { x: 80 + l * 290, y: 120 + row * 140 });
  });
  return list.map((node) => ({ ...node, ...(positioned.get(node.id) || {}) }));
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

export function WorkflowDesigner(props: Props) {
  return (
    <ReactFlowProvider>
      <WorkflowDesignerInner {...props} />
    </ReactFlowProvider>
  );
}

function WorkflowDesignerInner({ title, workflow, approversHint = [], templateId = null, formFields = [], onSave, onClose }: Props) {
  const { toast } = useToast();
  const { screenToFlowPosition, fitView } = useReactFlow();
  const wrapperRef = useRef<HTMLDivElement | null>(null);
  const [templates, setTemplates] = useState<ProcessTemplate[]>([]);
  const [simOpen, setSimOpen] = useState(false);
  const [simValues, setSimValues] = useState<Record<string, string>>({});
  const [simDecisions, setSimDecisions] = useState<Record<string, string>>({});
  const [simResult, setSimResult] = useState<WorkflowSimulationResult | null>(null);
  const [simRunning, setSimRunning] = useState(false);
  const [replayOpen, setReplayOpen] = useState(false);
  const [paletteQuery, setPaletteQuery] = useState('');
  const [paletteOpen, setPaletteOpen] = useState(true);
  const [propsOpen, setPropsOpen] = useState(true);
  const [nodes, setNodes] = useState<WorkflowNode[]>(() => {
    if (workflow && workflow.nodes && workflow.nodes.length > 0) {
      return workflow.nodes.map((node) => ({ ...node }));
    }
    return defaultWorkflow(approversHint).nodes;
  });
  const [edges, setEdges] = useState<WorkflowEdgeModel[]>(() => {
    if (workflow && workflow.nodes && workflow.nodes.length > 0) {
      return (workflow.edges || []).map((edge) => ({ ...edge }));
    }
    return defaultWorkflow(approversHint).edges;
  });
  const [selectedNodeId, setSelectedNodeId] = useState<string | null>(null);
  const [selectedEdgeId, setSelectedEdgeId] = useState<string | null>(null);
  const [approverText, setApproverText] = useState('');
  const [recipientText, setRecipientText] = useState('');
  const [saving, setSaving] = useState(false);
  const { zoom } = useViewport();
  const nodesRef = useRef(nodes);
  nodesRef.current = nodes;
  const edgesRef = useRef(edges);
  edgesRef.current = edges;
  const historyRef = useRef<{ past: HistorySnapshot[]; future: HistorySnapshot[] }>({ past: [], future: [] });
  const dragHistoryRef = useRef(false);
  const [, setHistoryTick] = useState(0);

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

  const fitViewSmart = useCallback(() => {
    fitView({ padding: 0.1, maxZoom: 1, duration: 200 });
  }, [fitView]);

  useEffect(() => {
    const timer = window.setTimeout(() => fitViewSmart(), 120);
    return () => window.clearTimeout(timer);
  }, [fitViewSmart]);

  const snapshot = useCallback(
    (): HistorySnapshot => ({
      nodes: nodesRef.current.map((node) => ({ ...node })),
      edges: edgesRef.current.map((edge) => ({ ...edge })),
    }),
    [],
  );

  const pushHistory = useCallback(() => {
    const history = historyRef.current;
    const snap = snapshot();
    const last = history.past[history.past.length - 1];
    if (last && JSON.stringify(last) === JSON.stringify(snap)) return;
    history.past.push(snap);
    if (history.past.length > 60) history.past.shift();
    history.future = [];
    setHistoryTick((tick) => tick + 1);
  }, [snapshot]);

  const undo = useCallback(() => {
    const history = historyRef.current;
    const prev = history.past.pop();
    if (!prev) return;
    history.future.push(snapshot());
    setNodes(prev.nodes);
    setEdges(prev.edges);
    setSelectedNodeId(null);
    setSelectedEdgeId(null);
    setHistoryTick((tick) => tick + 1);
  }, [snapshot]);

  const redo = useCallback(() => {
    const history = historyRef.current;
    const next = history.future.pop();
    if (!next) return;
    history.past.push(snapshot());
    setNodes(next.nodes);
    setEdges(next.edges);
    setSelectedNodeId(null);
    setSelectedEdgeId(null);
    setHistoryTick((tick) => tick + 1);
  }, [snapshot]);

  const canUndo = historyRef.current.past.length > 0;
  const canRedo = historyRef.current.future.length > 0;

  const updateNode = useCallback(
    (id: string, patch: Partial<WorkflowNode>) => {
      const current = nodesRef.current.find((node) => node.id === id);
      if (!current) return;
      const changed = Object.keys(patch).some(
        (key) =>
          JSON.stringify((current as unknown as Record<string, unknown>)[key]) !==
          JSON.stringify((patch as unknown as Record<string, unknown>)[key]),
      );
      if (!changed) return;
      pushHistory();
      setNodes((prev) => prev.map((node) => (node.id === id ? { ...node, ...patch } : node)));
    },
    [pushHistory],
  );

  const removeNode = useCallback(
    (id: string, record = true) => {
      if (record) pushHistory();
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
      setSelectedNodeId((current) => (current === id ? null : current));
    },
    [pushHistory],
  );

  const removeEdge = useCallback(
    (id: string, record = true) => {
      if (record) pushHistory();
      setEdges((prev) => prev.filter((edge) => edge.id !== id));
      setSelectedEdgeId((current) => (current === id ? null : current));
    },
    [pushHistory],
  );

  const addNodeAt = useCallback(
    (type: WorkflowNode['type'], x: number, y: number, extra: Partial<WorkflowNode> = {}) => {
      const node = createNode(type, x, y, approversHint, extra);
      pushHistory();
      setNodes((prev) => [...prev, node]);
      setSelectedNodeId(node.id);
      setSelectedEdgeId(null);
      return node;
    },
    [approversHint, pushHistory],
  );

  const addNodeAtCenter = useCallback(
    (item: PaletteItem) => {
      if (item.type === 'start' && nodes.some((node) => node.type === 'start')) {
        toast('流程图只能有一个开始节点', 'error');
        return;
      }
      const rect = wrapperRef.current?.getBoundingClientRect();
      if (!rect) return;
      const point = screenToFlowPosition({ x: rect.left + rect.width / 2, y: rect.top + rect.height / 2 });
      const jitter = (nodes.length % 5) * 26;
      addNodeAt(item.type, point.x - nodeWidth(item.type) / 2 + jitter, point.y - 34 + jitter, item.extra || {});
    },
    [nodes, screenToFlowPosition, addNodeAt, toast],
  );

  const onNodesChange: OnNodesChange<WfFlowNode> = useCallback((changes: NodeChange<WfFlowNode>[]) => {
    if (changes.some((change) => change.type === 'remove')) pushHistory();
    if (changes.some((change) => change.type === 'position' && change.dragging) && !dragHistoryRef.current) {
      dragHistoryRef.current = true;
      pushHistory();
    }
    setNodes((prev) => {
      let next = prev;
      for (const change of changes) {
        if (change.type === 'position' && change.position) {
          const position = change.position;
          next = next.map((node) => (node.id === change.id ? { ...node, x: position.x, y: position.y } : node));
        } else if (change.type === 'remove') {
          next = next.filter((node) => node.id !== change.id);
        }
      }
      return next;
    });
  }, [pushHistory]);

  const onEdgesChange: OnEdgesChange<WfFlowEdge> = useCallback((changes: EdgeChange<WfFlowEdge>[]) => {
    const removed = changes.filter((change) => change.type === 'remove').map((change) => change.id);
    if (removed.length > 0) {
      pushHistory();
      setEdges((prev) => prev.filter((edge) => !removed.includes(edge.id)));
    }
  }, [pushHistory]);

  const onNodesDelete = useCallback(
    (deleted: WfFlowNode[]) => {
      deleted.forEach((node) => removeNode(node.id, false));
    },
    [removeNode],
  );

  const onEdgesDelete = useCallback((deleted: WfFlowEdge[]) => {
    const ids = deleted.map((edge) => edge.id);
    setEdges((prev) => prev.filter((edge) => !ids.includes(edge.id)));
  }, []);

  const onConnect: OnConnect = useCallback(
    (connection: Connection) => {
      const { source, target } = connection;
      if (!source || !target || source === target) return;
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
      pushHistory();
      setEdges((prev) => [...prev, { id, source, target }]);
    },
    [nodes, edges, toast, pushHistory],
  );

  const onDrop = useCallback(
    (event: React.DragEvent) => {
      event.preventDefault();
      const raw = event.dataTransfer.getData('application/oasys-node');
      if (!raw) return;
      let payload: { type: WorkflowNode['type']; extra?: Partial<WorkflowNode> };
      try {
        payload = JSON.parse(raw);
      } catch {
        return;
      }
      if (!payload || !NODE_META[payload.type]) return;
      if (payload.type === 'start' && nodes.some((node) => node.type === 'start')) {
        toast('流程图只能有一个开始节点', 'error');
        return;
      }
      const point = screenToFlowPosition({ x: event.clientX, y: event.clientY });
      addNodeAt(payload.type, point.x - nodeWidth(payload.type) / 2, point.y - 34, payload.extra || {});
    },
    [nodes, screenToFlowPosition, addNodeAt, toast],
  );

  const autoLayout = useCallback(() => {
    if (!nodes.some((node) => node.type === 'start')) {
      toast('请先添加开始节点', 'error');
      return;
    }
    pushHistory();
    setNodes((prev) => computeLayout(prev, edges));
    window.setTimeout(() => fitViewSmart(), 60);
  }, [nodes, edges, fitViewSmart, toast, pushHistory]);

  const duplicateNode = useCallback(
    (id: string) => {
      const source = nodesRef.current.find((node) => node.id === id);
      if (!source) return;
      if (source.type === 'start') {
        toast('流程图只能有一个开始节点', 'error');
        return;
      }
      pushHistory();
      const copy = JSON.parse(JSON.stringify(source)) as WorkflowNode;
      copy.id = `${source.type}_${Date.now().toString(36)}${Math.floor(Math.random() * 1000)}`;
      copy.name = `${source.name} 副本`;
      copy.x = source.x + 44;
      copy.y = source.y + 44;
      if (copy.type === 'condition') {
        copy.conditions = [];
        copy.defaultTarget = '';
        copy.expressionTarget = '';
      }
      if (copy.boundaryTarget) copy.boundaryTarget = '';
      setNodes((prev) => [...prev, copy]);
      setSelectedNodeId(copy.id);
      setSelectedEdgeId(null);
    },
    [pushHistory, toast],
  );

  const insertNodeOnEdge = useCallback(
    (edgeId: string, source: string, target: string) => {
      const edge = edgesRef.current.find((item) => item.id === edgeId);
      if (!edge) return;
      const sourceNode = nodesRef.current.find((node) => node.id === source);
      const targetNode = nodesRef.current.find((node) => node.id === target);
      if (!sourceNode || !targetNode) return;
      pushHistory();
      const midX = (sourceNode.x + nodeWidth(sourceNode.type) + targetNode.x - nodeWidth('approve')) / 2;
      const midY = (sourceNode.y + targetNode.y) / 2;
      const node = createNode('approve', midX, midY, approversHint);
      node.name = '审批';
      const stamp = Date.now().toString(36);
      const nextEdges = edgesRef.current.filter((item) => item.id !== edgeId);
      nextEdges.push({ id: `e_${stamp}a${Math.floor(Math.random() * 1000)}`, source, target: node.id });
      nextEdges.push({ id: `e_${stamp}b${Math.floor(Math.random() * 1000)}`, source: node.id, target });
      setNodes((prev) => [...prev, node]);
      setEdges(nextEdges);
      setSelectedNodeId(node.id);
      setSelectedEdgeId(null);
    },
    [approversHint, pushHistory],
  );

  const isValidConnection: IsValidConnection = useCallback((connection) => {
    const { source, target } = connection;
    if (!source || !target || source === target) return false;
    const sourceNode = nodesRef.current.find((node) => node.id === source);
    const targetNode = nodesRef.current.find((node) => node.id === target);
    if (!sourceNode || !targetNode) return false;
    if (sourceNode.type === 'end' || sourceNode.type === 'condition' || targetNode.type === 'start') return false;
    if (edgesRef.current.some((edge) => edge.source === source && edge.target === target)) return false;
    return true;
  }, []);

  useEffect(() => {
    const handler = (event: KeyboardEvent) => {
      const target = event.target as HTMLElement | null;
      if (target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.tagName === 'SELECT' || target.isContentEditable)) {
        return;
      }
      if (!event.ctrlKey && !event.metaKey) return;
      const key = event.key.toLowerCase();
      if (key === 'z') {
        event.preventDefault();
        if (event.shiftKey) redo();
        else undo();
      } else if (key === 'y') {
        event.preventDefault();
        redo();
      } else if (key === 'd') {
        event.preventDefault();
        if (selectedNodeId) duplicateNode(selectedNodeId);
      }
    };
    window.addEventListener('keydown', handler);
    return () => window.removeEventListener('keydown', handler);
  }, [undo, redo, duplicateNode, selectedNodeId]);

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
      if (node.type === 'auto') {
        const expression = (node.expression || '').trim();
        if (expression && (expression.match(/\(/g) || []).length !== (expression.match(/\)/g) || []).length) {
          return `自动审批节点「${node.name}」的表达式括号不匹配`;
        }
        if (!edges.some((edge) => edge.source === node.id)) {
          return `节点「${node.name}」还没有连线到下一个节点`;
        }
      } else if (node.type === 'timer') {
        if (!((node.delayHours || 0) > 0)) {
          return `等待节点「${node.name}」需要填写大于 0 的等待时长`;
        }
        if (!edges.some((edge) => edge.source === node.id)) {
          return `节点「${node.name}」还没有连线到下一个节点`;
        }
      } else if (node.type === 'condition') {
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
              ((item.conditions || []).some((cond) => cond.target === node.id) ||
                item.defaultTarget === node.id ||
                item.expressionTarget === node.id),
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
      const copy: WorkflowNode = { ...node, x: Math.round(node.x), y: Math.round(node.y) };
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
      if (copy.type === 'auto') {
        copy.autoAction = copy.autoAction === 'reject' ? 'reject' : 'approve';
        copy.expression = (copy.expression || '').trim();
      }
      if (copy.type === 'timer') {
        copy.delayHours = copy.delayHours && copy.delayHours > 0 ? copy.delayHours : 1;
      }
      return copy;
    });
    const cleanEdges = edges.filter((edge) => {
      const source = cleanNodes.find((node) => node.id === edge.source);
      const target = cleanNodes.find((node) => node.id === edge.target);
      return source && target && source.type !== 'condition' && source.type !== 'end';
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

  const rfNodes = useMemo<WfFlowNode[]>(
    () =>
      nodes.map((node) => ({
        id: node.id,
        type: 'wf',
        position: { x: node.x, y: node.y },
        data: { node, onDelete: removeNode, onDuplicate: duplicateNode },
        selected: node.id === selectedNodeId,
        draggable: true,
      })),
    [nodes, selectedNodeId, removeNode, duplicateNode],
  );

  const rfEdges = useMemo<WfFlowEdge[]>(() => {
    const list: WfFlowEdge[] = edges.map((edge) => ({
      id: edge.id,
      source: edge.source,
      target: edge.target,
      type: 'wf',
      data: { kind: 'default', onDelete: removeEdge, onInsert: insertNodeOnEdge },
      selected: edge.id === selectedEdgeId,
      markerEnd: {
        type: MarkerType.ArrowClosed,
        color: edge.id === selectedEdgeId ? '#58a6ff' : '#6e7681',
        width: 16,
        height: 16,
      },
    }));
    nodes.forEach((node) => {
      if (node.type === 'condition') {
        (node.conditions || []).forEach((cond, index) => {
          if (cond.target) {
            list.push(derivedEdge(`cond:${node.id}:${index}:${cond.target}`, node.id, cond.target, 'condition', `${cond.field} ${cond.operator} ${cond.value}`));
          }
        });
        if ((node.expression || '').trim() && node.expressionTarget) {
          list.push(derivedEdge(`expr:${node.id}:${node.expressionTarget}`, node.id, node.expressionTarget, 'condition', `表达式：${node.expression}`));
        }
        if (node.defaultTarget) {
          list.push(derivedEdge(`default:${node.id}:${node.defaultTarget}`, node.id, node.defaultTarget, 'condition', '默认'));
        }
      }
      if ((node.type === 'approve' || node.type === 'joint') && node.boundarySignal && node.boundaryTarget) {
        list.push(derivedEdge(`boundary:${node.id}:${node.boundaryTarget}`, node.id, node.boundaryTarget, 'boundary', `信号「${node.boundarySignal}」`));
      }
    });
    return list;
  }, [edges, nodes, selectedEdgeId, removeEdge, insertNodeOnEdge]);

  const targetOptions = selectedNode ? nodes.filter((node) => node.id !== selectedNode.id && node.type !== 'start') : [];

  const updateCondition = (index: number, patch: Partial<WorkflowCondition>) => {
    if (!selectedNode) return;
    const next = (selectedNode.conditions || []).map((cond, i) => (i === index ? { ...cond, ...patch } : cond));
    updateNode(selectedNode.id, { conditions: next });
  };

  const appendApproverToken = (token: string) => {
    if (!selectedNode) return;
    const list = (selectedNode.approvers || []).slice();
    if (!list.includes(token)) list.push(token);
    setApproverText(list.join(', '));
    updateNode(selectedNode.id, { approvers: list });
  };

  const filteredGroups = useMemo(() => {
    const q = paletteQuery.trim().toLowerCase();
    if (!q) return PALETTE_GROUPS;
    return PALETTE_GROUPS.map((group) => ({
      ...group,
      items: group.items.filter((item) => `${item.label} ${item.desc}`.toLowerCase().includes(q)),
    })).filter((group) => group.items.length > 0);
  }, [paletteQuery]);

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 200, background: 'var(--bg)', display: 'flex', flexDirection: 'column' }}>
      <div className="wf-toolbar">
        <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontWeight: 700, fontSize: 15 }}>
          <span className="wf-toolbar-logo">
            <GitBranch size={15} />
          </span>
          可视化流程设计器
          <span className="badge badge-blue">{title}</span>
        </div>
        <div className="wf-history">
          <button className="btn btn-sm btn-ghost" onClick={undo} disabled={!canUndo} title="撤销 (Ctrl+Z)">
            <Undo2 size={14} />
          </button>
          <button className="btn btn-sm btn-ghost" onClick={redo} disabled={!canRedo} title="重做 (Ctrl+Shift+Z)">
            <Redo2 size={14} />
          </button>
        </div>
        <div style={{ flex: 1 }} />
        <span className="wf-zoom" title="当前缩放比例">
          {Math.round(zoom * 100)}%
        </span>
        <span className="muted" style={{ fontSize: 12 }}>
          {nodes.length} 个节点 · {edges.length} 条连线
        </span>
        {templateId && (
          <button
            className="btn btn-sm"
            onClick={() => {
              setSimOpen(true);
              setSimResult(null);
            }}
          >
            <FlaskConical size={13} /> 模拟运行
          </button>
        )}
        <button className="btn btn-sm" onClick={autoLayout}>
          <LayoutGrid size={13} /> 自动布局
        </button>
        <button className="btn btn-sm btn-ghost" onClick={() => setPaletteOpen((v) => !v)} title={paletteOpen ? '收起组件库' : '展开组件库'}>
          <PanelLeft size={14} />
        </button>
        <button className="btn btn-sm btn-ghost" onClick={() => setPropsOpen((v) => !v)} title={propsOpen ? '收起属性面板' : '展开属性面板'}>
          <PanelRight size={14} />
        </button>
        <button className="btn btn-sm" onClick={() => fitView({ padding: 0.12, duration: 300 })}>
          <Maximize2 size={13} /> 适应画布
        </button>
        <button className="btn btn-sm btn-primary" onClick={save} disabled={saving}>
          <Save size={13} /> {saving ? '保存中...' : '校验并保存'}
        </button>
        <button className="btn btn-sm btn-ghost" onClick={onClose} disabled={saving}>
          <X size={14} /> 关闭
        </button>
      </div>

      <div style={{ flex: 1, display: 'flex', minHeight: 0 }}>
        {paletteOpen && (
        <div className="wf-palette">
          <div className="wf-palette-search">
            <Search size={13} />
            <input
              placeholder="搜索节点组件"
              value={paletteQuery}
              onChange={(event) => setPaletteQuery(event.target.value)}
            />
          </div>
          {filteredGroups.map((group) => (
            <div className="wf-palette-section" key={group.title}>
              <div className="wf-palette-title">{group.title}</div>
              <div className="wf-palette-list">
                {group.items.map((item) => {
                  const meta = NODE_META[item.type] || NODE_META.approve;
                  return (
                    <div
                      key={item.key}
                      className="wf-palette-item"
                      draggable
                      onDragStart={(event) => {
                        event.dataTransfer.setData('application/oasys-node', JSON.stringify({ type: item.type, extra: item.extra || {} }));
                        event.dataTransfer.effectAllowed = 'copy';
                      }}
                      onClick={() => addNodeAtCenter(item)}
                      title="拖拽到画布，或点击添加"
                      style={{ ['--wf-color' as string]: meta.color, ['--wf-bg' as string]: meta.bg }}
                    >
                      <span className="wf-palette-icon">{nodeIcon(item.iconType, 15)}</span>
                      <div style={{ minWidth: 0 }}>
                        <div className="wf-palette-label">{item.label}</div>
                        <div className="wf-palette-desc">{item.desc}</div>
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          ))}
          {filteredGroups.length === 0 && (
            <div className="muted" style={{ fontSize: 12, padding: '8px 4px' }}>
              没有匹配的组件
            </div>
          )}
        </div>
        )}

        <div className="wf-canvas" ref={wrapperRef}>
          <ReactFlow
            nodes={rfNodes}
            edges={rfEdges}
            nodeTypes={NODE_TYPES}
            edgeTypes={EDGE_TYPES}
            onNodesChange={onNodesChange}
            onEdgesChange={onEdgesChange}
            onNodesDelete={onNodesDelete}
            onEdgesDelete={onEdgesDelete}
            onConnect={onConnect}
            onNodeDragStop={() => {
              dragHistoryRef.current = false;
            }}
            isValidConnection={isValidConnection}
            snapToGrid
            snapGrid={[10, 10]}
            onNodeClick={(_, node) => {
              setSelectedNodeId(node.id);
              setSelectedEdgeId(null);
            }}
            onEdgeClick={(_, edge) => {
              if (edge.data?.kind === 'default') {
                setSelectedEdgeId(edge.id);
                setSelectedNodeId(null);
              }
            }}
            onPaneClick={() => {
              setSelectedNodeId(null);
              setSelectedEdgeId(null);
            }}
            onDrop={onDrop}
            onDragOver={(event) => {
              event.preventDefault();
              event.dataTransfer.dropEffect = 'copy';
            }}
            fitView
            fitViewOptions={{ padding: 0.12, maxZoom: 1 }}
            minZoom={0.25}
            maxZoom={1.8}
            deleteKeyCode={['Backspace', 'Delete']}
            defaultEdgeOptions={{ type: 'wf' }}
            connectionLineStyle={{ stroke: '#58a6ff', strokeWidth: 2, strokeDasharray: '6 4' }}
            nodesConnectable
            elementsSelectable
            panOnScroll
            zoomOnDoubleClick={false}
          >
            <Background variant={BackgroundVariant.Dots} gap={18} size={1.2} color="var(--border)" />
            <Controls showInteractive={false} position="bottom-left" />
            <MiniMap
              pannable
              zoomable
              position="bottom-right"
              style={{ width: 150, height: 100 }}
              nodeColor={(node) => {
                const data = node.data as { node?: WorkflowNode } | undefined;
                return NODE_META[data?.node?.type || '']?.color || '#6e7681';
              }}
              nodeStrokeWidth={2}
              maskColor="rgba(0, 0, 0, 0.08)"
            />
          </ReactFlow>
        </div>

        {propsOpen && (
        <div className="wf-props">
          {selectedNode ? (
            <div className="stack" style={{ gap: 12 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <span style={{ color: NODE_META[selectedNode.type]?.color, display: 'flex' }}>{nodeIcon(selectedNode.type, 16)}</span>
                <div style={{ fontWeight: 700, fontSize: 14 }}>节点属性</div>
                <span className="badge badge-gray">{NODE_META[selectedNode.type]?.label}</span>
                <div style={{ flex: 1 }} />
                <button className="btn btn-sm btn-ghost" onClick={() => duplicateNode(selectedNode.id)} title="复制节点 (Ctrl+D)">
                  <Copy size={13} />
                </button>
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
                    <label className="field-label">审批人（账号/姓名，或动态令牌，多个用逗号分隔）</label>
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
                    <div className="wf-token-row">
                      {APPROVER_TOKENS.map((item) => (
                        <button
                          key={item.token}
                          type="button"
                          className="wf-token"
                          title={item.token}
                          onClick={() => appendApproverToken(item.token)}
                        >
                          {item.label}
                        </button>
                      ))}
                    </div>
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
                          <option value="seq">依次审批（按顺序逐人审批）</option>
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

              {selectedNode.type === 'auto' && (
                <>
                  <div className="field">
                    <label className="field-label">自动动作</label>
                    <select
                      className="select"
                      value={selectedNode.autoAction || 'approve'}
                      onChange={(event) => updateNode(selectedNode.id, { autoAction: event.target.value })}
                    >
                      <option value="approve">自动通过（继续流转）</option>
                      <option value="reject">自动驳回（终止流程）</option>
                    </select>
                  </div>
                  <div className="field">
                    <label className="field-label">触发条件表达式（可选，留空表示始终执行）</label>
                    <input
                      className="input"
                      placeholder="例如：amount <= 500"
                      value={selectedNode.expression || ''}
                      onChange={(event) => updateNode(selectedNode.id, { expression: event.target.value })}
                    />
                    <div className="muted" style={{ fontSize: 11, marginTop: 4, lineHeight: 1.6 }}>
                      表达式为真时执行自动动作；为假时不执行动作，直接流转到下一节点（可用于「满足条件自动通过，否则人工审批」）
                    </div>
                  </div>
                </>
              )}

              {selectedNode.type === 'timer' && (
                <div className="field">
                  <label className="field-label" style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                    <Clock3 size={12} /> 等待时长（小时，支持小数）
                  </label>
                  <input
                    className="input"
                    type="number"
                    min={0.1}
                    step={0.5}
                    value={selectedNode.delayHours ?? 1}
                    onChange={(event) => updateNode(selectedNode.id, { delayHours: Number(event.target.value) || 0 })}
                  />
                  <div className="muted" style={{ fontSize: 11, marginTop: 4 }}>
                    流程到达该节点后暂停，等待时长到期后自动继续流转（由超时扫描任务处理）
                  </div>
                </div>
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
                从左侧组件库拖入节点，或点击组件快速添加；从节点右侧圆点拖到目标节点即可连线。
                <br />
                悬停连线可插入审批节点或删除连线；Ctrl+Z 撤销，Ctrl+D 复制节点。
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
        )}
      </div>

      <div className="wf-footer">
        <span>
          <CheckCircle2 size={12} /> 拖拽左侧组件到画布添加节点
        </span>
        <span>拖动节点调整位置 · 从右侧圆点拖出连线</span>
        <span>悬停连线可插入审批节点或删除连线</span>
        <span>Ctrl+Z 撤销 · Ctrl+Shift+Z 重做 · Ctrl+D 复制节点</span>
        <span>条件分支在右侧面板配置目标节点</span>
        <span>
          <Users size={12} /> 审批 / 或签 / 会签 / 依次审批 / 自动审批 / 并行 / 子流程 / 等待 / 信号
        </span>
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
