import {
  Boxes,
  CheckCircle2,
  Clock3,
  Flag,
  GitBranch,
  GitMerge,
  Layers,
  MessageSquare,
  PlayCircle,
  Radio,
  Send,
  UserCheck,
  Users,
  Zap,
} from 'lucide-react';
import type { WorkflowNode } from '../../types';

export interface NodeMeta {
  label: string;
  color: string;
  bg: string;
  desc: string;
  category: 'flow' | 'approval' | 'notify';
}

export const NODE_META: Record<string, NodeMeta> = {
  start: { label: '开始', color: '#1a7f37', bg: 'rgba(26, 127, 55, 0.12)', desc: '流程入口，唯一', category: 'flow' },
  approve: { label: '审批', color: '#0969da', bg: 'rgba(9, 105, 218, 0.12)', desc: '指定审批人处理', category: 'approval' },
  joint: { label: '会审', color: '#8250df', bg: 'rgba(130, 80, 223, 0.12)', desc: '会签 / 或签 / 依次审批', category: 'approval' },
  auto: { label: '自动审批', color: '#0d9488', bg: 'rgba(13, 148, 136, 0.12)', desc: '按规则自动通过或驳回', category: 'approval' },
  condition: { label: '条件分支', color: '#9a6700', bg: 'rgba(154, 103, 0, 0.12)', desc: '按字段或表达式分流', category: 'flow' },
  parallel: { label: '并行分支', color: '#0969da', bg: 'rgba(9, 105, 218, 0.12)', desc: '同时进入多条分支', category: 'flow' },
  join: { label: '汇聚', color: '#0969da', bg: 'rgba(9, 105, 218, 0.12)', desc: '等待所有分支到达', category: 'flow' },
  timer: { label: '等待延迟', color: '#bc4c00', bg: 'rgba(188, 76, 0, 0.12)', desc: '等待指定时长后继续', category: 'flow' },
  signal: { label: '信号捕获', color: '#bf3989', bg: 'rgba(191, 57, 137, 0.12)', desc: '等待外部信号触发', category: 'flow' },
  subprocess: { label: '子流程', color: '#8250df', bg: 'rgba(130, 80, 223, 0.12)', desc: '嵌套调用其他流程', category: 'flow' },
  cc: { label: '抄送', color: '#59636e', bg: 'rgba(89, 99, 110, 0.12)', desc: '抄送知会相关人员', category: 'notify' },
  message: { label: '消息', color: '#0d9488', bg: 'rgba(13, 148, 136, 0.12)', desc: '发送站内消息', category: 'notify' },
  end: { label: '结束', color: '#cf222e', bg: 'rgba(207, 34, 46, 0.12)', desc: '流程终点', category: 'flow' },
};

export const NODE_WIDTH = 244;
export const PILL_WIDTH = 172;

export function nodeIcon(type: string, size = 15) {
  switch (type) {
    case 'start':
      return <PlayCircle size={size} />;
    case 'approve':
      return <CheckCircle2 size={size} />;
    case 'joint':
      return <Users size={size} />;
    case 'auto':
      return <Zap size={size} />;
    case 'condition':
      return <GitBranch size={size} />;
    case 'parallel':
      return <GitMerge size={size} />;
    case 'join':
      return <Layers size={size} />;
    case 'timer':
      return <Clock3 size={size} />;
    case 'signal':
      return <Radio size={size} />;
    case 'subprocess':
      return <Boxes size={size} />;
    case 'message':
      return <MessageSquare size={size} />;
    case 'cc':
      return <Send size={size} />;
    case 'end':
      return <Flag size={size} />;
    default:
      return <UserCheck size={size} />;
  }
}

export function nodeTypeLabel(node: WorkflowNode): string {
  if (node.type === 'joint') {
    if (node.mode === 'seq') return '依次审批';
    if (node.mode === 'any') return '或签';
    return '会签';
  }
  if (node.type === 'approve' && node.mode === 'any') return '或签审批';
  return NODE_META[node.type]?.label || node.type;
}

export function nodeSummary(node: WorkflowNode): string {
  if (node.type === 'approve' || node.type === 'joint') {
    const approvers = (node.approvers || []).join('、') || '未配置审批人';
    const mode = node.type === 'approve' ? (node.mode === 'any' ? '或签' : '单人') : node.mode === 'any' ? '或签' : node.mode === 'seq' ? '依次' : '会签';
    return `${approvers} · ${mode}`;
  }
  if (node.type === 'auto') {
    const action = node.autoAction === 'reject' ? '自动驳回' : '自动通过';
    return node.expression ? `${action} · 条件：${node.expression}` : `${action} · 无条件`;
  }
  if (node.type === 'condition') {
    if ((node.expression || '').trim()) return `表达式：${node.expression}`;
    const count = (node.conditions || []).filter((cond) => cond.target).length;
    return `${count} 个条件${node.defaultTarget ? ' + 默认分支' : ''}`;
  }
  if (node.type === 'timer') {
    const hours = node.delayHours || 1;
    return `等待 ${hours} 小时后继续`;
  }
  if (node.type === 'signal') {
    return `等待信号：${node.signalName || '未配置'}`;
  }
  if (node.type === 'message' || node.type === 'cc') {
    return `收件人：${(node.recipients || []).join('、') || '未配置'}`;
  }
  if (node.type === 'parallel') return '同时进入多条分支';
  if (node.type === 'join') return '等待所有分支到达';
  if (node.type === 'subprocess') {
    return `子流程：${node.templateName || (node.templateId ? `模板 #${node.templateId}` : '未选择模板')}`;
  }
  if (node.type === 'start') return '流程入口';
  return '流程终点';
}

export interface NodeChip {
  label: string;
  tone: 'blue' | 'purple' | 'amber' | 'pink' | 'green' | 'gray';
}

export function nodeChips(node: WorkflowNode): NodeChip[] {
  const chips: NodeChip[] = [];
  if (node.type === 'approve' || node.type === 'joint') {
    const levels = (node.slaLevels || []).filter((level) => level.afterHours > 0);
    if (levels.length > 0) chips.push({ label: `${levels.length} 级 SLA`, tone: 'amber' });
    else if ((node.timeoutHours || 0) > 0) chips.push({ label: `超时 ${node.timeoutHours}h`, tone: 'amber' });
    if (node.boundarySignal) chips.push({ label: `信号 ${node.boundarySignal}`, tone: 'pink' });
  }
  if (node.type === 'condition') {
    if ((node.expression || '').trim()) chips.push({ label: '表达式', tone: 'amber' });
    if ((node.conditions || []).some((cond) => cond.target)) chips.push({ label: `${(node.conditions || []).filter((cond) => cond.target).length} 条件`, tone: 'amber' });
    if (node.defaultTarget) chips.push({ label: '默认分支', tone: 'gray' });
  }
  if (node.type === 'auto') {
    chips.push({ label: node.autoAction === 'reject' ? '驳回' : '通过', tone: node.autoAction === 'reject' ? 'pink' : 'green' });
    if (node.expression) chips.push({ label: '条件触发', tone: 'amber' });
  }
  if (node.type === 'timer') chips.push({ label: `${node.delayHours || 1} 小时`, tone: 'amber' });
  if (node.type === 'signal') chips.push({ label: node.signalName || '未配置', tone: 'pink' });
  if (node.type === 'subprocess') chips.push({ label: node.templateName || '未选择模板', tone: 'purple' });
  return chips;
}

const AVATAR_COLORS = [
  { bg: 'rgba(9, 105, 218, 0.16)', color: '#2f81f7' },
  { bg: 'rgba(130, 80, 223, 0.16)', color: '#a371f7' },
  { bg: 'rgba(13, 148, 136, 0.16)', color: '#2dd4bf' },
  { bg: 'rgba(191, 57, 137, 0.16)', color: '#db61a2' },
  { bg: 'rgba(188, 76, 0, 0.16)', color: '#f0883e' },
];

export interface ApproverAvatar {
  label: string;
  bg: string;
  color: string;
}

export function approverAvatars(node: WorkflowNode): ApproverAvatar[] {
  if (node.type !== 'approve' && node.type !== 'joint') return [];
  return (node.approvers || []).map((raw, index) => {
    const token = String(raw || '').trim();
    let label = token.slice(0, 1).toUpperCase() || '?';
    if (token === 'applicant' || token === 'initiator') label = '申';
    else if (token === 'leader' || token.startsWith('leader:')) label = '上';
    else if (token.startsWith('role:')) label = '角';
    else if (token.startsWith('deptleader:')) label = '部';
    else if (token.startsWith('dept:')) label = '门';
    else if (token.startsWith('field:')) label = '表';
    const palette = AVATAR_COLORS[index % AVATAR_COLORS.length];
    return { label, bg: palette.bg, color: palette.color };
  });
}

export function isPillNode(type: string): boolean {
  return type === 'start' || type === 'end';
}

export function nodeWidth(type: string): number {
  return isPillNode(type) ? PILL_WIDTH : NODE_WIDTH;
}
