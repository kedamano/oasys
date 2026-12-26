import { CheckCircle2, Clock, FileText, Send, User, XCircle } from 'lucide-react';
import type { FlowDetail, ReviewItem } from '../types';

const STATUS_BADGE: Record<number, string> = {
  23: 'badge-yellow',
  24: 'badge-blue',
  25: 'badge-green',
  26: 'badge-red',
};

interface TimelineStep {
  key: string;
  title: string;
  meta: string;
  description?: string;
  state: 'done' | 'active' | 'rejected' | 'pending';
  icon: 'send' | 'user' | 'check' | 'x' | 'clock';
}

export function FlowTimeline({ flow, reviews }: { flow: FlowDetail; reviews: ReviewItem[] }) {
  const steps: TimelineStep[] = [];
  steps.push({
    key: 'submit',
    title: '提交申请',
    meta: `${flow.applicant || '申请人'} · ${flow.applyTime || '—'}`,
    description: flow.reason || undefined,
    state: 'done',
    icon: 'send',
  });
  reviews.forEach((review, index) => {
    const state: TimelineStep['state'] =
      review.statusId === 25 ? 'done' : review.statusId === 26 ? 'rejected' : 'active';
    steps.push({
      key: `review-${review.id ?? index}`,
      title: `${review.reviewer || '审批人'} · ${review.statusName || '待处理'}`,
      meta: review.time || '—',
      description: review.advice || undefined,
      state,
      icon: review.statusId === 25 ? 'check' : review.statusId === 26 ? 'x' : 'clock',
    });
  });
  if (flow.statusId === 23 || flow.statusId === 24) {
    steps.push({
      key: 'pending',
      title: flow.statusId === 23 ? '等待审批' : '审批处理中',
      meta: flow.approver ? `当前审批人：${flow.approver}` : '等待审批人处理',
      state: 'pending',
      icon: 'clock',
    });
  } else {
    steps.push({
      key: 'final',
      title: flow.statusId === 25 ? '审批通过' : '审批未通过',
      meta: flow.approver ? `审批人：${flow.approver}` : '流程已结束',
      state: flow.statusId === 25 ? 'done' : 'rejected',
      icon: flow.statusId === 25 ? 'check' : 'x',
    });
  }

  const iconFor = (icon: TimelineStep['icon']) => {
    switch (icon) {
      case 'send':
        return <Send size={13} />;
      case 'user':
        return <User size={13} />;
      case 'check':
        return <CheckCircle2 size={13} />;
      case 'x':
        return <XCircle size={13} />;
      default:
        return <Clock size={13} />;
    }
  };

  return (
    <div className="flow-timeline">
      {steps.map((step, index) => (
        <div className={`flow-step ${step.state}`} key={step.key}>
          <div className="flow-step-rail">
            <span className="flow-step-dot">{iconFor(step.icon)}</span>
            {index < steps.length - 1 && <span className="flow-step-line" />}
          </div>
          <div className="flow-step-body">
            <div className="flow-step-title">
              {step.title}
              {step.key === 'final' && (
                <span className={`badge ${STATUS_BADGE[flow.statusId || 23] || 'badge-gray'}`}>{flow.statusName}</span>
              )}
            </div>
            <div className="flow-step-meta">{step.meta}</div>
            {step.description && <div className="flow-step-desc">{step.description}</div>}
          </div>
        </div>
      ))}
      {reviews.length === 0 && (
        <div className="muted" style={{ fontSize: 12, marginTop: 4 }}>
          <FileText size={12} style={{ verticalAlign: -2, marginRight: 4 }} />
          暂无审批记录，流程提交后会在这里展示完整审批链路
        </div>
      )}
    </div>
  );
}
