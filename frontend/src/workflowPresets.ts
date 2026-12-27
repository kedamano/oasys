import type { WorkflowDef, WorkflowEdge, WorkflowNode } from './types';

export interface WorkflowPreset {
  id: string;
  name: string;
  desc: string;
  workflow: WorkflowDef;
}

type NodeExtra = Partial<WorkflowNode>;

function n(id: string, type: WorkflowNode['type'], name: string, x: number, y: number, extra: NodeExtra = {}): WorkflowNode {
  return { id, type, name, x, y, ...extra };
}

function e(source: string, target: string): WorkflowEdge {
  return { id: `e_${source}_${target}`, source, target };
}

function wf(nodes: WorkflowNode[], edges: WorkflowEdge[]): WorkflowDef {
  return { nodes, edges };
}

const approve = (id: string, name: string, x: number, y: number, approvers: string[], extra: NodeExtra = {}) =>
  n(id, 'approve', name, x, y, { approvers, mode: 'single', ...extra });

const joint = (id: string, name: string, x: number, y: number, approvers: string[], mode: string, extra: NodeExtra = {}) =>
  n(id, 'joint', name, x, y, { approvers, mode, ...extra });

const cc = (id: string, name: string, x: number, y: number, recipients: string[], content: string) =>
  n(id, 'cc', name, x, y, { recipients, content });

export const WORKFLOW_PRESETS: WorkflowPreset[] = [
  {
    id: 'leave',
    name: '请假审批',
    desc: '直属上级审批，超过 3 天加签总经理，人事备案',
    workflow: wf(
      [
        n('start', 'start', '开始', 60, 200),
        approve('a1', '直属上级审批', 320, 200, ['leader']),
        n('c1', 'condition', '请假天数判断', 580, 200, {
          conditions: [{ field: 'days', operator: '>', value: '3', target: 'a2' }],
          defaultTarget: 'cc1',
        }),
        approve('a2', '总经理审批', 840, 100, ['role:3']),
        cc('cc1', '人事备案', 1100, 200, ['deptleader:5'], '抄送：{applicant} 的请假申请（{days} 天），请人事备案'),
        n('end', 'end', '结束', 1360, 200),
      ],
      [e('start', 'a1'), e('a1', 'c1'), e('a2', 'cc1'), e('cc1', 'end')],
    ),
  },
  {
    id: 'expense',
    name: '费用报销',
    desc: '部门审批后按金额分流，财务复核、大额总经理审批、出纳付款',
    workflow: wf(
      [
        n('start', 'start', '开始', 60, 200),
        approve('a1', '部门审批', 320, 200, ['role:4']),
        n('c1', 'condition', '报销金额判断', 580, 200, {
          conditions: [{ field: 'amount', operator: '>', value: '5000', target: 'a2' }],
          defaultTarget: 'a3',
        }),
        approve('a2', '财务负责人审批', 840, 100, ['deptleader:3']),
        approve('a3', '财务复核', 840, 300, ['deptleader:3']),
        approve('a4', '总经理审批', 1100, 100, ['role:3']),
        cc('cc1', '出纳付款', 1360, 200, ['deptleader:3'], '抄送：{applicant} 的报销申请（{amount} 元）已通过，请安排付款'),
        n('end', 'end', '结束', 1620, 200),
      ],
      [e('start', 'a1'), e('a1', 'c1'), e('a2', 'a4'), e('a3', 'cc1'), e('a4', 'cc1'), e('cc1', 'end')],
    ),
  },
  {
    id: 'purchase',
    name: '采购申请',
    desc: '部门审批 + 财务与总经理会签，超过 1 万元 CEO 终审',
    workflow: wf(
      [
        n('start', 'start', '开始', 60, 200),
        approve('a1', '部门审批', 320, 200, ['role:4']),
        joint('j1', '会签（财务+总经理）', 580, 200, ['deptleader:3', 'role:3'], 'all'),
        n('c1', 'condition', '采购金额判断', 840, 200, {
          conditions: [{ field: 'amount', operator: '>', value: '10000', target: 'a2' }],
          defaultTarget: 'end',
        }),
        approve('a2', 'CEO 终审', 1100, 100, ['role:2']),
        n('end', 'end', '结束', 1360, 200),
      ],
      [e('start', 'a1'), e('a1', 'j1'), e('j1', 'c1'), e('a2', 'end')],
    ),
  },
  {
    id: 'contract',
    name: '合同审批',
    desc: '部门审批 + 财务与总经理会签，用印登记',
    workflow: wf(
      [
        n('start', 'start', '开始', 60, 200),
        approve('a1', '部门审批', 320, 200, ['leader']),
        joint('j1', '会签（财务+总经理）', 580, 200, ['deptleader:3', 'role:3'], 'all'),
        cc('cc1', '用印登记', 840, 200, ['deptleader:1'], '抄送：合同「{title}」已审批通过，请办理用印登记'),
        n('end', 'end', '结束', 1100, 200),
      ],
      [e('start', 'a1'), e('a1', 'j1'), e('j1', 'cc1'), e('cc1', 'end')],
    ),
  },
  {
    id: 'seal',
    name: '用印申请',
    desc: '部门审批，标题含「合同」走总经理审批，行政用印',
    workflow: wf(
      [
        n('start', 'start', '开始', 60, 200),
        approve('a1', '部门审批', 320, 200, ['leader']),
        n('c1', 'condition', '用印类型判断', 580, 200, {
          expression: "contains(title, '合同')",
          expressionTarget: 'a2',
          defaultTarget: 'cc1',
          conditions: [],
        }),
        approve('a2', '总经理审批', 840, 100, ['role:3']),
        cc('cc1', '行政用印', 1100, 200, ['deptleader:1'], '抄送：{applicant} 申请用印「{title}」，请行政办理'),
        n('end', 'end', '结束', 1360, 200),
      ],
      [e('start', 'a1'), e('a1', 'c1'), e('a2', 'cc1'), e('cc1', 'end')],
    ),
  },
  {
    id: 'onboarding',
    name: '入职审批',
    desc: '部门负责人 → 人事审批 → 开通账号与工位',
    workflow: wf(
      [
        n('start', 'start', '开始', 60, 200),
        approve('a1', '部门负责人审批', 320, 200, ['deptleader:2']),
        approve('a2', '人事审批', 580, 200, ['deptleader:5']),
        cc('cc1', '开通账号与工位', 840, 200, ['role:1'], '抄送：新同事「{title}」入职审批已通过，请开通账号与工位'),
        n('end', 'end', '结束', 1100, 200),
      ],
      [e('start', 'a1'), e('a1', 'a2'), e('a2', 'cc1'), e('cc1', 'end')],
    ),
  },
  {
    id: 'resignation',
    name: '离职审批',
    desc: '直属上级 → 部门负责人 → 人事审批 → 工作交接',
    workflow: wf(
      [
        n('start', 'start', '开始', 60, 200),
        approve('a1', '直属上级审批', 320, 200, ['leader']),
        approve('a2', '部门负责人审批', 580, 200, ['deptleader:2']),
        approve('a3', '人事审批', 840, 200, ['deptleader:5']),
        cc('cc1', '工作交接', 1100, 200, ['role:1'], '抄送：{applicant} 的离职申请已通过，请安排工作交接'),
        n('end', 'end', '结束', 1360, 200),
      ],
      [e('start', 'a1'), e('a1', 'a2'), e('a2', 'a3'), e('a3', 'cc1'), e('cc1', 'end')],
    ),
  },
  {
    id: 'payment',
    name: '付款申请',
    desc: '财务审核，超过 1 万元总经理审批',
    workflow: wf(
      [
        n('start', 'start', '开始', 60, 200),
        approve('a1', '财务审核', 320, 200, ['deptleader:3']),
        n('c1', 'condition', '付款金额判断', 580, 200, {
          conditions: [{ field: 'amount', operator: '>', value: '10000', target: 'a2' }],
          defaultTarget: 'end',
        }),
        approve('a2', '总经理审批', 840, 100, ['role:3']),
        n('end', 'end', '结束', 1100, 200),
      ],
      [e('start', 'a1'), e('a1', 'c1'), e('a2', 'end')],
    ),
  },
  {
    id: 'travel',
    name: '出差申请',
    desc: '直属上级审批，超过 3 天总经理审批',
    workflow: wf(
      [
        n('start', 'start', '开始', 60, 200),
        approve('a1', '直属上级审批', 320, 200, ['leader']),
        n('c1', 'condition', '出差天数判断', 580, 200, {
          conditions: [{ field: 'days', operator: '>', value: '3', target: 'a2' }],
          defaultTarget: 'end',
        }),
        approve('a2', '总经理审批', 840, 100, ['role:3']),
        n('end', 'end', '结束', 1100, 200),
      ],
      [e('start', 'a1'), e('a1', 'c1'), e('a2', 'end')],
    ),
  },
  {
    id: 'overtime',
    name: '加班申请',
    desc: '直属上级审批 → 人事备案',
    workflow: wf(
      [
        n('start', 'start', '开始', 60, 200),
        approve('a1', '直属上级审批', 320, 200, ['leader']),
        cc('cc1', '人事备案', 580, 200, ['deptleader:5'], '抄送：{applicant} 的加班申请（{days} 天）已通过，请人事备案'),
        n('end', 'end', '结束', 840, 200),
      ],
      [e('start', 'a1'), e('a1', 'cc1'), e('cc1', 'end')],
    ),
  },
  {
    id: 'probation',
    name: '试用期转正',
    desc: '直属上级评估 → 等待 24 小时公示 → 人事审批',
    workflow: wf(
      [
        n('start', 'start', '开始', 60, 200),
        approve('a1', '直属上级评估', 320, 200, ['leader']),
        n('t1', 'timer', '公示等待', 580, 200, { delayHours: 24 }),
        approve('a2', '人事审批', 840, 200, ['deptleader:5']),
        n('end', 'end', '结束', 1100, 200),
      ],
      [e('start', 'a1'), e('a1', 't1'), e('t1', 'a2'), e('a2', 'end')],
    ),
  },
  {
    id: 'parallel-purchase',
    name: '并行会签采购',
    desc: '并行分支财务审批 + 合规审批，汇聚后总经理审批',
    workflow: wf(
      [
        n('start', 'start', '开始', 60, 200),
        n('p1', 'parallel', '并行分支', 320, 200),
        approve('a1', '财务审批', 580, 100, ['deptleader:3']),
        approve('a2', '合规审批', 580, 300, ['role:3']),
        n('j1', 'join', '汇聚', 840, 200),
        approve('a3', '总经理审批', 1100, 200, ['role:2']),
        n('end', 'end', '结束', 1360, 200),
      ],
      [e('start', 'p1'), e('p1', 'a1'), e('p1', 'a2'), e('a1', 'j1'), e('a2', 'j1'), e('j1', 'a3'), e('a3', 'end')],
    ),
  },
  {
    id: 'auto-expense',
    name: '小额自动通过',
    desc: '500 元以下自动通过，否则部门审批',
    workflow: wf(
      [
        n('start', 'start', '开始', 60, 200),
        n('auto1', 'auto', '小额自动通过', 320, 200, { autoAction: 'approve', expression: 'amount <= 500' }),
        approve('a1', '部门审批', 580, 200, ['role:4']),
        n('end', 'end', '结束', 840, 200),
      ],
      [e('start', 'auto1'), e('auto1', 'a1'), e('a1', 'end')],
    ),
  },
];
