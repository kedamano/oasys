import { useEffect, useMemo, useRef, useState } from 'react';
import { Pause, Play, RotateCcw, SkipBack, SkipForward, X } from 'lucide-react';
import type { WorkflowDef, WorkflowNode } from '../types';

const NODE_W = 152;
const NODE_H = 48;

const TYPE_COLORS: Record<string, string> = {
  start: '#1a7f37',
  approve: '#0969da',
  joint: '#8250df',
  condition: '#9a6700',
  message: '#0d9488',
  cc: '#59636e',
  parallel: '#0969da',
  join: '#0969da',
  subprocess: '#8250df',
  auto: '#0d9488',
  timer: '#bc4c00',
  signal: '#bf3989',
  end: '#cf222e',
};

const TYPE_LABELS: Record<string, string> = {
  start: '开始',
  approve: '审批',
  joint: '会审',
  condition: '条件分支',
  message: '消息',
  cc: '抄送',
  parallel: '并行分支',
  join: '汇聚',
  subprocess: '子流程',
  auto: '自动审批',
  timer: '等待延迟',
  signal: '信号捕获',
  end: '结束',
};

export interface ReplayStep {
  nodeId?: string | null;
  nodeName?: string | null;
  action: string;
  detail: string;
  operator?: string;
  createdAt?: string;
}

interface Props {
  title: string;
  workflow: WorkflowDef | null;
  steps: ReplayStep[];
  onClose: () => void;
}

function layoutWorkflow(workflow: WorkflowDef | null): { positions: Map<string, { x: number; y: number }>; width: number; height: number } {
  const positions = new Map<string, { x: number; y: number }>();
  if (!workflow || !workflow.nodes || workflow.nodes.length === 0) {
    return { positions, width: 400, height: 200 };
  }
  const adjacency = new Map<string, string[]>();
  workflow.nodes.forEach((node) => adjacency.set(node.id, []));
  (workflow.edges || []).forEach((edge) => adjacency.get(edge.source)?.push(edge.target));
  workflow.nodes.forEach((node) => {
    if (node.type === 'condition') {
      (node.conditions || []).forEach((cond) => {
        if (cond.target) adjacency.get(node.id)?.push(cond.target);
      });
      if (node.expressionTarget) adjacency.get(node.id)?.push(node.expressionTarget);
      if (node.defaultTarget) adjacency.get(node.id)?.push(node.defaultTarget);
    }
    if (node.boundaryTarget) adjacency.get(node.id)?.push(node.boundaryTarget);
  });
  const start = workflow.nodes.find((node) => node.type === 'start') || workflow.nodes[0];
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
  let maxX = 0;
  let maxY = 0;
  workflow.nodes.forEach((node) => {
    const l = layer.has(node.id) ? (layer.get(node.id) as number) : 0;
    const row = rows.get(l) || 0;
    rows.set(l, row + 1);
    const x = 40 + l * 210;
    const y = 40 + row * 96;
    positions.set(node.id, { x, y });
    maxX = Math.max(maxX, x + NODE_W);
    maxY = Math.max(maxY, y + NODE_H);
  });
  return { positions, width: maxX + 60, height: maxY + 60 };
}

function statusesAt(workflow: WorkflowDef | null, steps: ReplayStep[], index: number): Record<string, string> {
  const statuses: Record<string, string> = {};
  if (!workflow) return statuses;
  workflow.nodes.forEach((node) => {
    statuses[node.id] = node.type === 'start' ? 'done' : 'pending';
  });
  for (let i = 0; i <= index && i < steps.length; i++) {
    const step = steps[i];
    const nodeId = step.nodeId;
    if (!nodeId || !(nodeId in statuses)) continue;
    const action = step.action;
    if (action === 'reject') {
      statuses[nodeId] = 'rejected';
    } else if (action === 'approve' || action === 'condition' || action === 'message' || action === 'cc' || action === 'fork' || action === 'join' || action === 'subprocess_end' || action === 'end' || action === 'branch_end' || action === 'skip' || action === 'auto' || action === 'timer' || action === 'signal' || action === 'boundary' || action === 'seq') {
      statuses[nodeId] = 'done';
    } else if (action === 'enter' || action === 'subprocess' || action === 'timeout' || action === 'urge' || action === 'form_edit' || action === 'timer_wait' || action === 'signal_wait') {
      if (statuses[nodeId] !== 'done' && statuses[nodeId] !== 'rejected') {
        statuses[nodeId] = 'active';
      }
    } else if (action === 'start') {
      statuses[nodeId] = 'done';
    }
  }
  return statuses;
}

export function WorkflowReplay({ title, workflow, steps, onClose }: Props) {
  const [index, setIndex] = useState(steps.length > 0 ? steps.length - 1 : 0);
  const [playing, setPlaying] = useState(false);
  const timerRef = useRef<number | null>(null);

  useEffect(() => {
    setIndex(steps.length > 0 ? steps.length - 1 : 0);
    setPlaying(false);
  }, [steps]);

  useEffect(() => {
    if (!playing) {
      if (timerRef.current) {
        window.clearInterval(timerRef.current);
        timerRef.current = null;
      }
      return;
    }
    timerRef.current = window.setInterval(() => {
      setIndex((prev) => {
        if (prev >= steps.length - 1) {
          setPlaying(false);
          return prev;
        }
        return prev + 1;
      });
    }, 1200);
    return () => {
      if (timerRef.current) {
        window.clearInterval(timerRef.current);
        timerRef.current = null;
      }
    };
  }, [playing, steps.length]);

  const layout = useMemo(() => layoutWorkflow(workflow), [workflow]);
  const statuses = useMemo(() => statusesAt(workflow, steps, index), [workflow, steps, index]);
  const currentStep = steps[index];

  const statusColor = (status: string) => {
    if (status === 'done') return '#1a7f37';
    if (status === 'active') return '#0969da';
    if (status === 'rejected') return '#cf222e';
    return '#818b98';
  };

  const edgePath = (x1: number, y1: number, x2: number, y2: number) => {
    const dx = Math.max(40, Math.abs(x2 - x1) / 2);
    return `M ${x1} ${y1} C ${x1 + dx} ${y1}, ${x2 - dx} ${y2}, ${x2} ${y2}`;
  };

  const nodeById = (id: string): WorkflowNode | undefined => workflow?.nodes.find((node) => node.id === id);

  return (
    <div style={{ position: 'fixed', inset: 0, zIndex: 210, background: 'rgba(31, 35, 40, 0.55)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 20 }}>
      <div
        style={{
          width: 'min(1120px, 96vw)',
          height: 'min(680px, 90vh)',
          background: 'var(--bg-elevated)',
          border: '1px solid var(--border)',
          borderRadius: 12,
          boxShadow: 'var(--shadow-lg)',
          display: 'flex',
          flexDirection: 'column',
          overflow: 'hidden',
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '12px 16px', borderBottom: '1px solid var(--border-muted)' }}>
          <div style={{ fontWeight: 700, fontSize: 15 }}>流程回放</div>
          <span className="badge badge-blue">{title}</span>
          <div style={{ flex: 1 }} />
          <span className="muted" style={{ fontSize: 12 }}>
            第 {steps.length === 0 ? 0 : index + 1} / {steps.length} 步
          </span>
          <button className="btn btn-sm btn-ghost" onClick={onClose}>
            <X size={14} /> 关闭
          </button>
        </div>
        <div style={{ flex: 1, display: 'flex', minHeight: 0 }}>
          <div style={{ flex: 1, overflow: 'auto', background: 'var(--bg)', position: 'relative' }}>
            <div
              style={{
                position: 'relative',
                width: layout.width,
                height: layout.height,
                backgroundImage:
                  'linear-gradient(var(--border-muted) 1px, transparent 1px), linear-gradient(90deg, var(--border-muted) 1px, transparent 1px)',
                backgroundSize: '20px 20px',
              }}
            >
              <svg width={layout.width} height={layout.height} style={{ position: 'absolute', inset: 0, pointerEvents: 'none' }}>
                <defs>
                  <marker id="replay-arrow" markerWidth="10" markerHeight="10" refX="8" refY="3" orient="auto" markerUnits="strokeWidth">
                    <path d="M0,0 L0,6 L9,3 z" fill="#818b98" />
                  </marker>
                </defs>
                {(workflow?.edges || []).map((edge) => {
                  const source = layout.positions.get(edge.source);
                  const target = layout.positions.get(edge.target);
                  if (!source || !target) return null;
                  const done = statuses[edge.source] === 'done';
                  return (
                    <path
                      key={edge.id}
                      d={edgePath(source.x + NODE_W, source.y + NODE_H / 2, target.x, target.y + NODE_H / 2)}
                      fill="none"
                      stroke={done ? '#1a7f37' : '#818b98'}
                      strokeWidth={done ? 2 : 1.5}
                      markerEnd="url(#replay-arrow)"
                    />
                  );
                })}
                {(workflow?.nodes || []).map((node) => {
                  if (node.type !== 'condition') return null;
                  const source = layout.positions.get(node.id);
                  if (!source) return null;
                  const targets = new Set<string>();
                  (node.conditions || []).forEach((cond) => cond.target && targets.add(cond.target));
                  if (node.expressionTarget) targets.add(node.expressionTarget);
                  if (node.defaultTarget) targets.add(node.defaultTarget);
                  return Array.from(targets).map((targetId) => {
                    const target = layout.positions.get(targetId);
                    if (!target) return null;
                    return (
                      <path
                        key={`${node.id}-${targetId}`}
                        d={edgePath(source.x + NODE_W, source.y + NODE_H / 2, target.x, target.y + NODE_H / 2)}
                        fill="none"
                        stroke="#9a6700"
                        strokeWidth={1.5}
                        strokeDasharray="6 4"
                        markerEnd="url(#replay-arrow)"
                      />
                    );
                  });
                })}
              </svg>
              {(workflow?.nodes || []).map((node) => {
                const pos = layout.positions.get(node.id);
                if (!pos) return null;
                const status = statuses[node.id] || 'pending';
                const color = TYPE_COLORS[node.type] || '#59636e';
                const isCurrent = currentStep && currentStep.nodeId === node.id;
                return (
                  <div
                    key={node.id}
                    style={{
                      position: 'absolute',
                      left: pos.x,
                      top: pos.y,
                      width: NODE_W,
                      height: NODE_H,
                      borderRadius: 8,
                      border: `1.5px solid ${isCurrent ? '#0969da' : color + '88'}`,
                      borderLeft: `4px solid ${color}`,
                      background: 'var(--bg-elevated)',
                      boxShadow: isCurrent ? '0 0 0 3px rgba(9, 105, 218, 0.25)' : 'var(--shadow-sm)',
                      padding: '6px 8px',
                      display: 'flex',
                      flexDirection: 'column',
                      justifyContent: 'center',
                      opacity: status === 'pending' ? 0.6 : 1,
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', gap: 4, fontSize: 12, fontWeight: 700 }}>
                      <span style={{ width: 8, height: 8, borderRadius: '50%', background: statusColor(status), flexShrink: 0 }} />
                      <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{node.name}</span>
                    </div>
                    <div style={{ fontSize: 10, color: 'var(--text-muted)', marginTop: 2 }}>
                      {TYPE_LABELS[node.type] || node.type}
                      {status === 'done' ? ' · 已完成' : status === 'active' ? ' · 进行中' : status === 'rejected' ? ' · 已驳回' : ''}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
          <div style={{ width: 320, borderLeft: '1px solid var(--border-muted)', display: 'flex', flexDirection: 'column', minHeight: 0 }}>
            <div style={{ flex: 1, overflow: 'auto', padding: 12 }}>
              {steps.length === 0 && <div className="muted" style={{ fontSize: 12 }}>暂无流转步骤</div>}
              <div className="stack" style={{ gap: 6 }}>
                {steps.map((step, i) => (
                  <div
                    key={i}
                    onClick={() => {
                      setPlaying(false);
                      setIndex(i);
                    }}
                    style={{
                      padding: '8px 10px',
                      borderRadius: 8,
                      border: `1px solid ${i === index ? '#0969da' : 'var(--border-muted)'}`,
                      background: i === index ? 'var(--accent-subtle)' : 'var(--bg-inset)',
                      cursor: 'pointer',
                      fontSize: 12,
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontWeight: 600 }}>
                      <span className="badge badge-gray">{i + 1}</span>
                      {step.nodeName || '流程'}
                      <span className="badge badge-gray">{step.action}</span>
                    </div>
                    <div style={{ color: 'var(--text-secondary)', marginTop: 4, lineHeight: 1.5 }}>{step.detail}</div>
                    {(step.operator || step.createdAt) && (
                      <div style={{ color: 'var(--text-muted)', marginTop: 3, fontSize: 11 }}>
                        {step.operator || ''} {step.createdAt || ''}
                      </div>
                    )}
                  </div>
                ))}
              </div>
            </div>
            <div style={{ borderTop: '1px solid var(--border-muted)', padding: 10, display: 'flex', alignItems: 'center', gap: 6 }}>
              <button className="btn btn-sm" onClick={() => { setPlaying(false); setIndex(0); }} title="回到开始">
                <RotateCcw size={13} />
              </button>
              <button className="btn btn-sm" onClick={() => { setPlaying(false); setIndex((prev) => Math.max(0, prev - 1)); }} disabled={index <= 0}>
                <SkipBack size={13} /> 上一步
              </button>
              <button
                className="btn btn-sm btn-primary"
                onClick={() => {
                  if (index >= steps.length - 1) setIndex(0);
                  setPlaying((prev) => !prev);
                }}
                disabled={steps.length === 0}
              >
                {playing ? <Pause size={13} /> : <Play size={13} />} {playing ? '暂停' : '播放'}
              </button>
              <button
                className="btn btn-sm"
                onClick={() => { setPlaying(false); setIndex((prev) => Math.min(steps.length - 1, prev + 1)); }}
                disabled={index >= steps.length - 1}
              >
                下一步 <SkipForward size={13} />
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
