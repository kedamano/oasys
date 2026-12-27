import { Handle, Position, type Node, type NodeProps } from '@xyflow/react';
import { Trash2 } from 'lucide-react';
import type { WorkflowNode } from '../../types';
import { NODE_META, isPillNode, nodeChips, nodeIcon, nodeSummary, nodeTypeLabel } from './meta';

export type WfNodeData = {
  node: WorkflowNode;
  onDelete: (id: string) => void;
};

export type WfFlowNode = Node<WfNodeData, 'wf'>;

export function WorkflowNodeCard({ data, selected }: NodeProps<WfFlowNode>) {
  const node = data.node;
  const meta = NODE_META[node.type] || NODE_META.approve;
  const pill = isPillNode(node.type);
  const chips = nodeChips(node);
  const hasTarget = node.type !== 'start';
  const hasSource = node.type !== 'end' && node.type !== 'condition';

  return (
    <div
      className={`wf-node ${pill ? 'wf-node-pill' : ''} ${selected ? 'is-selected' : ''}`}
      style={{ ['--wf-color' as string]: meta.color, ['--wf-bg' as string]: meta.bg }}
    >
      {hasTarget && <Handle type="target" position={Position.Left} className="wf-handle wf-handle-target" />}
      {pill ? (
        <div className="wf-pill-body">
          <span className="wf-pill-icon">{nodeIcon(node.type, 15)}</span>
          <span className="wf-pill-name">{node.name}</span>
        </div>
      ) : (
        <>
          <div className="wf-node-head">
            <span className="wf-node-icon">{nodeIcon(node.type, 15)}</span>
            <div className="wf-node-titles">
              <div className="wf-node-type">{nodeTypeLabel(node)}</div>
              <div className="wf-node-name">{node.name}</div>
            </div>
            {selected && (
              <button
                type="button"
                className="wf-node-del nodrag"
                title="删除节点"
                onClick={(event) => {
                  event.stopPropagation();
                  data.onDelete(node.id);
                }}
              >
                <Trash2 size={12} />
              </button>
            )}
          </div>
          <div className="wf-node-summary">{nodeSummary(node)}</div>
          {chips.length > 0 && (
            <div className="wf-node-chips">
              {chips.map((chip, index) => (
                <span key={`${chip.label}-${index}`} className={`wf-chip wf-chip-${chip.tone}`}>
                  {chip.label}
                </span>
              ))}
            </div>
          )}
        </>
      )}
      {hasSource && <Handle type="source" position={Position.Right} className="wf-handle wf-handle-source" />}
    </div>
  );
}
