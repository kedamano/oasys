import { BaseEdge, EdgeLabelRenderer, getSmoothStepPath, type Edge, type EdgeProps } from '@xyflow/react';

export type WfEdgeData = {
  kind: 'default' | 'condition' | 'boundary';
  label?: string;
};

export type WfFlowEdge = Edge<WfEdgeData, 'wf'>;

export function WorkflowEdge({
  id,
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
  const [path, labelX, labelY] = getSmoothStepPath({
    sourceX,
    sourceY,
    sourcePosition,
    targetX,
    targetY,
    targetPosition,
    borderRadius: 16,
    offset: 24,
  });
  const kind = data?.kind || 'default';
  const color = kind === 'condition' ? '#d29922' : kind === 'boundary' ? '#db61a2' : selected ? '#58a6ff' : '#6e7681';
  return (
    <>
      <BaseEdge
        id={id}
        path={path}
        markerEnd={markerEnd}
        style={{
          stroke: color,
          strokeWidth: selected ? 2.4 : 1.8,
          strokeDasharray: kind === 'default' ? undefined : '7 5',
        }}
      />
      {data?.label && (
        <EdgeLabelRenderer>
          <div
            className={`wf-edge-label wf-edge-label-${kind}`}
            style={{ transform: `translate(-50%, -50%) translate(${labelX}px, ${labelY}px)` }}
          >
            {data.label}
          </div>
        </EdgeLabelRenderer>
      )}
    </>
  );
}
