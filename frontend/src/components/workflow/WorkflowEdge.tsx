import { useState } from 'react';
import { BaseEdge, EdgeLabelRenderer, getSmoothStepPath, useStore, type Edge, type EdgeProps } from '@xyflow/react';
import { GitBranch, Plus, Radio, Trash2 } from 'lucide-react';

export type WfEdgeData = {
  kind: 'default' | 'condition' | 'boundary';
  label?: string;
  onDelete?: (id: string) => void;
  onInsert?: (id: string, source: string, target: string) => void;
};

export type WfFlowEdge = Edge<WfEdgeData, 'wf'>;

export function WorkflowEdge({
  id,
  source,
  target,
  sourceX,
  sourceY,
  targetX,
  targetY,
  sourcePosition,
  targetPosition,
  data,
  selected,
  markerEnd,
}: EdgeProps<WfFlowEdge>) {
  const [hovered, setHovered] = useState(false);
  const zoom = useStore((state) => state.transform[2]);
  const uiScale = Math.min(1.8, Math.max(1, 1 / (zoom || 1)));
  const [path, labelX, labelY] = getSmoothStepPath({
    sourceX,
    sourceY,
    sourcePosition,
    targetX,
    targetY,
    targetPosition,
    borderRadius: 18,
    offset: 26,
  });
  const kind = data?.kind || 'default';
  const color = kind === 'condition' ? '#d29922' : kind === 'boundary' ? '#db61a2' : selected ? '#58a6ff' : hovered ? '#8b949e' : '#6e7681';
  const showActions = kind === 'default' && !!data?.onDelete && (hovered || selected);

  return (
    <>
      <g onMouseEnter={() => setHovered(true)} onMouseLeave={() => setHovered(false)}>
        <BaseEdge
          id={id}
          path={path}
          markerEnd={markerEnd}
          interactionWidth={24}
          style={{
            stroke: color,
            strokeWidth: selected ? 2.6 : hovered ? 2.2 : 1.8,
            strokeDasharray: kind === 'default' ? undefined : '7 5',
            transition: 'stroke 0.15s, stroke-width 0.15s',
          }}
        />
        {selected && (
          <path
            d={path}
            fill="none"
            stroke={color}
            strokeWidth={2.4}
            strokeDasharray="3 9"
            strokeLinecap="round"
            className="wf-edge-flow"
          />
        )}
      </g>
      {data?.label && (
        <EdgeLabelRenderer>
          <div
            className={`wf-edge-label wf-edge-label-${kind}`}
            style={{ transform: `translate(${labelX}px, ${labelY}px) scale(${uiScale}) translate(-50%, -50%)` }}
          >
            {kind === 'condition' ? <GitBranch size={10} /> : kind === 'boundary' ? <Radio size={10} /> : null}
            <span>{data.label}</span>
          </div>
        </EdgeLabelRenderer>
      )}
      {showActions && (
        <EdgeLabelRenderer>
          <div
            className="wf-edge-actions nodrag nopan"
            style={{
              transform: `translate(${labelX}px, ${labelY + (data?.label ? 26 * uiScale : 0)}px) scale(${uiScale}) translate(-50%, -50%)`,
            }}
          >
            {data?.onInsert && (
              <button
                type="button"
                className="wf-edge-btn wf-edge-btn-add"
                title="在此连线中插入审批节点"
                onClick={(event) => {
                  event.stopPropagation();
                  data.onInsert?.(id, source, target);
                }}
              >
                <Plus size={12} />
              </button>
            )}
            <button
              type="button"
              className="wf-edge-btn wf-edge-btn-del"
              title="删除连线"
              onClick={(event) => {
                event.stopPropagation();
                data.onDelete?.(id);
              }}
            >
              <Trash2 size={12} />
            </button>
          </div>
        </EdgeLabelRenderer>
      )}
    </>
  );
}
