import { Handle, Position, type Node, type NodeProps } from '@xyflow/react';
import { Copy, Trash2 } from 'lucide-react';
import type { WorkflowNode } from '../../types';
import { NODE_META, approverAvatars, isPillNode, nodeChips, nodeIcon, nodeSummary, nodeTypeLabel } from './meta';

export type WfNodeData = {
  node: WorkflowNode;
  onDelete: (id: string) => void;
  onDuplicate?: (id: string) => void;
};

export type WfFlowNode = Node<WfNodeData, 'wf'>;

export function WorkflowNodeCard({ data, selected }: NodeProps<WfFlowNode>) {
  const node = data.node;
  const meta = NODE_META[node.type] || NODE_META.approve;
  const isGateway = node.type === 'parallel' || node.type === 'join';
  const pill = isPillNode(node.type);
  const chips = nodeChips(node);
  const avatars = approverAvatars(node);
  const hasTarget = node.type !== 'start';
  const hasSource = node.type !== 'end' && node.type !== 'condition';
  const style = { ['--wf-color' as string]: meta.color, ['--wf-bg' as string]: meta.bg };

  if (isGateway) {
    return (
      <div className={`wf-gateway ${selected ? 'is-selected' : ''}`} style={style}>
        {hasTarget && <Handle type="target" position={Position.Left} className="wf-handle wf-handle-target" />}
        <div className="wf-gateway-diamond">
          <span className="wf-gateway-icon">{nodeIcon(node.type, 18)}</span>
        </div>
        <div className="wf-gateway-label">{node.name}</div>
        {hasSource && <Handle type="source" position={Position.Right} className="wf-handle wf-handle-source" />}
      </div>
    );
  }

  return (
    <div className={`wf-node ${pill ? 'wf-node-pill' : ''} ${selected ? 'is-selected' : ''}`} style={style}>
      {hasTarget && <Handle type="target" position={Position.Left} className="wf-handle wf-handle-target" />}
      <div className="wf-node-toolbar nodrag nopan">
        {data.onDuplicate && (
          <button
            type="button"
            title="复制节点 (Ctrl+D)"
            onClick={(event) => {
              event.stopPropagation();
              data.onDuplicate?.(node.id);
            }}
          >
            <Copy size={12} />
          </button>
        )}
        <button
          type="button"
          className="wf-node-toolbar-del"
          title="删除节点 (Delete)"
          onClick={(event) => {
            event.stopPropagation();
            data.onDelete(node.id);
          }}
        >
          <Trash2 size={12} />
        </button>
      </div>
      {pill ? (
        <div className="wf-pill-body">
          <span className="wf-pill-icon">{nodeIcon(node.type, 13)}</span>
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
          </div>
          <div className="wf-node-summary">{nodeSummary(node)}</div>
          {(avatars.length > 0 || chips.length > 0) && (
            <div className="wf-node-foot">
              {avatars.length > 0 && (
                <div className="wf-avatars">
                  {avatars.slice(0, 4).map((avatar, index) => (
                    <span key={index} className="wf-avatar" style={{ background: avatar.bg, color: avatar.color }}>
                      {avatar.label}
                    </span>
                  ))}
                  {avatars.length > 4 && <span className="wf-avatar wf-avatar-more">+{avatars.length - 4}</span>}
                </div>
              )}
              {chips.length > 0 && (
                <div className="wf-node-chips">
                  {chips.map((chip, index) => (
                    <span key={`${chip.label}-${index}`} className={`wf-chip wf-chip-${chip.tone}`}>
                      {chip.label}
                    </span>
                  ))}
                </div>
              )}
            </div>
          )}
        </>
      )}
      {hasSource && <Handle type="source" position={Position.Right} className="wf-handle wf-handle-source" />}
    </div>
  );
}
