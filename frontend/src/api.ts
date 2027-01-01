import type {
  AddressContact,
  AdminDept,
  AdminLogs,
  AdminMenu,
  AdminPosition,
  AdminRole,
  AdminStatus,
  AdminType,
  AdminUser,
  AiMetrics,
  AiUsage,
  AiWriteResult,
  ApprovalAnalytics,
  ApprovalDelegation,
  ApprovalRule,
  ContractReviewResult,
  CollectItem,
  CollectSource,
  PromptGroup,
  EsignRecord,
  EsignSeal,
  EsignVerifyResult,
  EvidenceChainStatus,
  EvidenceRecord,
  ExpenseCheckResult,
  ExpensePolicy,
  ExpenseStats,
  InvoiceRecord,
  ProcessTemplate,
  WorkflowDef,
  WorkflowDraft,
  MailAssistResult,
  AnnouncementDetail,
  AnnouncementListResponse,
  AnnouncementTargets,
  ApiToken,
  MemoryListResponse,
  OperationLogResponse,
  SystemStatus,
  AttendanceFixResponse,
  ProcessCommentResponse,
  ScheduleMonthResponse,
  CommentResponse,
  SubtaskResponse,
  TaskDetail,
  WeeklyReportListResponse,
  WeeklyReportPreview,
  WeeklyReportRecord,
  WorkflowFormData,
  WorkflowImpact,
  WorkflowInstanceDetail,
  WorkflowMiningResult,
  WorkflowMonitorResult,
  WorkflowReplayResult,
  WorkflowSimulationResult,
  WorkflowVersion,
  KnowledgeDoc,
  KnowledgeHit,
  Meeting,
  MeetingMinutesResult,
  MeetingRoom,
  SensitiveCheckResult,
  AttendanceData,
  AuditRow,
  BatchDecisionResult,
  BriefingResponse,
  Catalog,
  ChatMessage,
  Contact,
  Conversation,
  CopilotResult,
  Discussion,
  DiscussionDetail,
  FileItem,
  FilePreview,
  FilesResponse,
  FlowDetail,
  FlowItem,
  InsightAnswer,
  InsightsOverview,
  LoginRecord,
  MailCounts,
  MailDetail,
  MailItem,
  MeResponse,
  MessageCenterSummary,
  MessageItem,
  MessageListResponse,
  DoneResponse,
  TodoResponse,
  NoteDetail,
  NoteItem,
  NoticeData,
  PlanItem,
  ProfileData,
  PushLog,
  PushResult,
  PushSettings,
  Reminder,
  ReplyItem,
  ReviewItem,
  ScheduleData,
  SearchResult,
  SmartFormResult,
  Subscription,
  TaskData,
  ToolPermissionData,
  ToolResponse,
} from './types';

function getCookie(name: string): string {
  const prefix = `${name}=`;
  for (const part of document.cookie.split(';')) {
    const trimmed = part.trim();
    if (trimmed.startsWith(prefix)) {
      return decodeURIComponent(trimmed.slice(prefix.length));
    }
  }
  return '';
}

async function csrfToken(): Promise<string> {
  let token = getCookie('XSRF-TOKEN');
  if (!token) {
    try {
      await fetch('/api/health', { credentials: 'same-origin' });
    } catch {
      // ignore, the request below will surface the CSRF error if needed
    }
    token = getCookie('XSRF-TOKEN');
  }
  return token;
}

async function csrfHeaders(): Promise<Record<string, string>> {
  const token = await csrfToken();
  return token ? { 'X-CSRF-Token': token } : {};
}

const SAFE_METHODS = new Set(['GET', 'HEAD', 'OPTIONS', 'TRACE']);

async function withCsrf(options?: RequestInit): Promise<RequestInit> {
  const method = (options?.method || 'GET').toUpperCase();
  if (SAFE_METHODS.has(method)) {
    return options || {};
  }
  return {
    ...options,
    headers: {
      ...(options?.headers || {}),
      ...(await csrfHeaders()),
    },
  };
}

async function request<T>(url: string, options?: RequestInit): Promise<T> {
  const prepared = await withCsrf(options);
  const response = await fetch(url, {
    credentials: 'same-origin',
    ...prepared,
    headers: {
      'Content-Type': 'application/json',
      ...(prepared.headers || {}),
    },
  });
  if (response.status === 401) {
    window.location.href = '/logins';
    throw new Error('请先登录');
  }
  const text = await response.text();
  let data: any;
  try {
    data = text ? JSON.parse(text) : {};
  } catch {
    throw new Error('响应格式错误');
  }
  if (!response.ok) {
    throw new Error(data.message || `请求失败 (${response.status})`);
  }
  return data as T;
}

export const api = {
  me: () => request<MeResponse>('/api/workspace/me'),
  calendarSubscription: () =>
    request<{ success: boolean; url: string; expiresAt: string; scopes: string; message: string }>(
      '/api/workspace/calendar/subscription',
      { method: 'POST', body: JSON.stringify({}) },
    ),
  announcements: (keyword?: string) =>
    request<AnnouncementListResponse>(`/api/workspace/announcements${keyword ? `?keyword=${encodeURIComponent(keyword)}` : ''}`),
  announcementTargets: () => request<AnnouncementTargets>('/api/workspace/announcements/targets'),
  publishAnnouncement: (body: {
    title: string;
    content: string;
    priority: string;
    targetType: string;
    targetIds: number[];
    top: boolean;
  }) =>
    request<{ success: boolean; message: string; id?: number; noticeId?: number; recipients?: number }>(
      '/api/workspace/announcements',
      { method: 'POST', body: JSON.stringify(body) },
    ),
  announcementDetail: (id: number) => request<AnnouncementDetail>(`/api/workspace/announcements/${id}`),
  deleteAnnouncement: (id: number) =>
    request<{ success: boolean; message: string }>(`/api/workspace/announcements/${id}`, { method: 'DELETE' }),
  weeklyReportPreview: (weekStart?: string) =>
    request<WeeklyReportPreview>(
      `/api/workspace/weekly-reports/preview${weekStart ? `?weekStart=${encodeURIComponent(weekStart)}` : ''}`,
    ),
  weeklyReports: (limit = 20) => request<WeeklyReportListResponse>(`/api/workspace/weekly-reports?limit=${limit}`),
  generateWeeklyReport: (weekStart?: string) =>
    request<WeeklyReportPreview>('/api/workspace/weekly-reports', {
      method: 'POST',
      body: JSON.stringify({ weekStart: weekStart || '' }),
    }),
  weeklyReportDetail: (id: number) => request<WeeklyReportRecord>(`/api/workspace/weekly-reports/${id}`),
  deleteWeeklyReport: (id: number) =>
    request<{ success: boolean; message: string }>(`/api/workspace/weekly-reports/${id}`, { method: 'DELETE' }),
  memories: () => request<MemoryListResponse>('/api/workspace/memories'),
  addMemory: (content: string) =>
    request<{ success: boolean; message: string; id?: number }>('/api/workspace/memories', {
      method: 'POST',
      body: JSON.stringify({ content }),
    }),
  deleteMemory: (id: number) =>
    request<{ success: boolean; message: string }>(`/api/workspace/memories/${id}`, { method: 'DELETE' }),
  clearMemories: () =>
    request<{ success: boolean; message: string; removed?: number }>('/api/workspace/memories', { method: 'DELETE' }),
  systemStatus: () => request<SystemStatus>('/api/workspace/admin/system-status'),
  testMonitorAlert: () =>
    request<{ success: boolean; delivered?: boolean; webhookConfigured?: boolean; message?: string }>(
      '/api/workspace/admin/monitor/test-alert',
      { method: 'POST', body: JSON.stringify({}) },
    ),
  checkMonitorAlerts: () =>
    request<{ success: boolean; activeCount?: number; dispatched?: number; message?: string }>(
      '/api/workspace/admin/monitor/check-alerts',
      { method: 'POST', body: JSON.stringify({}) },
    ),
  overview: () => request<{ success: boolean; data: any; reminders: Reminder[] }>('/api/workspace/overview'),
  reminders: () => request<{ success: boolean; count: number; reminders: Reminder[] }>('/api/workspace/reminders'),
  tasks: (status?: string, limit?: number) => {
    const params = new URLSearchParams();
    if (status) params.set('status', status);
    if (limit) params.set('limit', String(limit));
    const qs = params.toString();
    return request<ToolResponse<TaskData>>(`/api/workspace/tasks${qs ? `?${qs}` : ''}`);
  },
  changeTaskStatus: (id: number, status: string) =>
    request<{ success: boolean; message?: string; status?: string; statusId?: number }>(
      `/api/workspace/tasks/${id}/status`,
      { method: 'POST', body: JSON.stringify({ status }) },
    ),
  taskDetail: (id: number) => request<TaskDetail>(`/api/workspace/tasks/${id}/detail`),
  addSubtask: (id: number, title: string) =>
    request<SubtaskResponse>(`/api/workspace/tasks/${id}/subtasks`, {
      method: 'POST',
      body: JSON.stringify({ title }),
    }),
  toggleSubtask: (id: number, subtaskId: number, done: boolean) =>
    request<SubtaskResponse>(`/api/workspace/tasks/${id}/subtasks/${subtaskId}/toggle`, {
      method: 'POST',
      body: JSON.stringify({ done }),
    }),
  deleteSubtask: (id: number, subtaskId: number) =>
    request<SubtaskResponse>(`/api/workspace/tasks/${id}/subtasks/${subtaskId}`, { method: 'DELETE' }),
  breakdownSubtasks: (id: number) =>
    request<SubtaskResponse>(`/api/workspace/tasks/${id}/subtasks/ai`, { method: 'POST', body: JSON.stringify({}) }),
  addTaskComment: (id: number, content: string) =>
    request<CommentResponse>(`/api/workspace/tasks/${id}/comments`, {
      method: 'POST',
      body: JSON.stringify({ content }),
    }),
  deleteTaskComment: (id: number, commentId: number) =>
    request<CommentResponse>(`/api/workspace/tasks/${id}/comments/${commentId}`, { method: 'DELETE' }),
  createTask: (body: any) => request<ToolResponse>('/api/workspace/tasks', { method: 'POST', body: JSON.stringify(body) }),
  approvals: (scope = 'pending', status?: string) =>
    request<ToolResponse<any>>(
      `/api/workspace/approvals?scope=${scope}${status ? `&status=${encodeURIComponent(status)}` : ''}`,
    ),
  copilot: (processId: number) => request<CopilotResult>(`/api/workspace/approvals/${processId}/copilot`),
  decide: (processId: number, decision: string, advice: string) =>
    request<ToolResponse>(`/api/workspace/approvals/${processId}/decision`, {
      method: 'POST',
      body: JSON.stringify({ decision, advice }),
    }),
  batchDecide: (processIds: number[], decision: string, advice: string) =>
    request<BatchDecisionResult>('/api/workspace/approvals/batch-decision', {
      method: 'POST',
      body: JSON.stringify({ processIds, decision, advice }),
    }),
  withdrawApproval: (processId: number) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/approvals/${processId}/withdraw`, { method: 'POST' }),
  transferApproval: (processId: number, body: { toUserName?: string; toUserId?: number; advice?: string }) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/approvals/${processId}/transfer`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  addApprover: (processId: number, body: { userName?: string; userId?: number; advice?: string }) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/approvals/${processId}/add-approver`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  urgeApproval: (processId: number) =>
    request<{ success: boolean; message?: string; urged?: number }>(`/api/workspace/approvals/${processId}/urge`, {
      method: 'POST',
    }),
  delegations: () =>
    request<{ success: boolean; delegations: ApprovalDelegation[]; toMe: ApprovalDelegation[] }>(
      '/api/workspace/approval-delegations',
    ),
  createDelegation: (body: { delegateUserName?: string; delegateUserId?: number; startTime: string; endTime: string; typeName?: string }) =>
    request<{ success: boolean; message?: string }>('/api/workspace/approval-delegations', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  deleteDelegation: (id: number) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/approval-delegations/${id}`, { method: 'DELETE' }),
  approvalAnalytics: () => request<ApprovalAnalytics>('/api/workspace/approval-analytics'),
  aiWrite: (body: { scene: string; prompt: string; tone?: string; context?: string }) =>
    request<AiWriteResult>('/api/workspace/ai/write', { method: 'POST', body: JSON.stringify(body) }),
  meetingRooms: () => request<{ success: boolean; rooms: MeetingRoom[] }>('/api/workspace/meetings/rooms'),
  createMeetingRoom: (body: { name: string; location?: string; capacity?: number | string; equipment?: string }) =>
    request<{ success: boolean; message?: string }>('/api/workspace/meetings/rooms', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  meetings: (scope = 'upcoming') =>
    request<{ success: boolean; meetings: Meeting[] }>(`/api/workspace/meetings?scope=${scope}`),
  createMeeting: (body: { title: string; roomId?: number | null; startTime: string; endTime: string; attendees?: string; agenda?: string }) =>
    request<{ success: boolean; meetingId?: number; message?: string }>('/api/workspace/meetings', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  cancelMeeting: (id: number) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/meetings/${id}/cancel`, { method: 'POST' }),
  deleteMeeting: (id: number) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/meetings/${id}`, { method: 'DELETE' }),
  meetingMinutes: (id: number, body: { notes: string; createTasks?: boolean }) =>
    request<MeetingMinutesResult>(`/api/workspace/meetings/${id}/minutes`, { method: 'POST', body: JSON.stringify(body) }),
  knowledge: (keyword?: string) =>
    request<{ success: boolean; docs: KnowledgeDoc[] }>(`/api/workspace/knowledge/docs${keyword ? `?keyword=${encodeURIComponent(keyword)}` : ''}`),
  knowledgeDetail: (id: number) => request<{ success: boolean; doc?: KnowledgeDoc; message?: string }>(`/api/workspace/knowledge/${id}`),
  createKnowledge: (body: { title: string; category?: string; source?: string; content: string; roleId?: number | null }) =>
    request<{ success: boolean; id?: number; message?: string }>('/api/workspace/knowledge', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateKnowledge: (id: number, body: { title: string; category?: string; source?: string; content: string; roleId?: number | null }) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/knowledge/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  deleteKnowledge: (id: number) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/knowledge/${id}`, { method: 'DELETE' }),
  knowledgeSearch: (query: string) =>
    request<{ success: boolean; query?: string; hits: KnowledgeHit[]; message?: string }>('/api/workspace/knowledge/search', {
      method: 'POST',
      body: JSON.stringify({ query }),
    }),
  knowledgeRoles: () => request<{ success: boolean; roles: { id: number; name: string }[] }>('/api/workspace/knowledge/roles'),
  sensitiveWords: () => request<{ success: boolean; words: { id: number; word: string; category: string }[] }>('/api/workspace/ai/sensitive-words'),
  addSensitiveWord: (body: { word: string; category?: string }) =>
    request<{ success: boolean; message?: string }>('/api/workspace/ai/sensitive-words', { method: 'POST', body: JSON.stringify(body) }),
  deleteSensitiveWord: (id: number) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/ai/sensitive-words/${id}`, { method: 'DELETE' }),
  sensitiveCheck: (text: string) =>
    request<SensitiveCheckResult>('/api/workspace/ai/sensitive-check', { method: 'POST', body: JSON.stringify({ text }) }),
  contractReview: (text: string) =>
    request<ContractReviewResult>('/api/workspace/ai/contract-review', { method: 'POST', body: JSON.stringify({ text }) }),
  processTemplates: () => request<{ success: boolean; templates: ProcessTemplate[] }>('/api/workspace/process-templates'),
  generateWorkflow: (text: string) =>
    request<WorkflowDraft>('/api/workspace/process-templates/ai-generate', {
      method: 'POST',
      body: JSON.stringify({ text }),
    }),
  createProcessTemplate: (body: {
    name: string;
    category?: string;
    description?: string;
    formFields: any[];
    approvers: string[];
    workflow?: WorkflowDef | null;
  }) =>
    request<{ success: boolean; id?: number; message?: string }>('/api/workspace/process-templates', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateProcessTemplate: (
    id: number,
    body: { name: string; category?: string; description?: string; formFields: any[]; approvers: string[]; workflow?: WorkflowDef | null },
  ) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/process-templates/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  processWorkflow: (processId: number) => request<WorkflowInstanceDetail>(`/api/workspace/processes/${processId}/workflow`),
  processComments: (processId: number) =>
    request<ProcessCommentResponse>(`/api/workspace/processes/${processId}/comments`),
  addProcessComment: (processId: number, content: string) =>
    request<ProcessCommentResponse>(`/api/workspace/processes/${processId}/comments`, {
      method: 'POST',
      body: JSON.stringify({ content }),
    }),
  deleteProcessComment: (processId: number, commentId: number) =>
    request<ProcessCommentResponse>(`/api/workspace/processes/${processId}/comments/${commentId}`, { method: 'DELETE' }),
  processForm: (processId: number) => request<WorkflowFormData>(`/api/workspace/processes/${processId}/form`),
  saveProcessForm: (processId: number, values: Record<string, any>) =>
    request<{ success: boolean; message?: string; values?: Record<string, any> }>(`/api/workspace/processes/${processId}/form`, {
      method: 'POST',
      body: JSON.stringify({ values }),
    }),
  replayProcess: (processId: number) => request<WorkflowReplayResult>(`/api/workspace/processes/${processId}/replay`),
  templateVersions: (id: number) => request<{ success: boolean; versions: WorkflowVersion[] }>(`/api/workspace/process-templates/${id}/versions`),
  publishTemplateVersion: (id: number, grayPercent: number) =>
    request<{ success: boolean; version?: number; grayPercent?: number; message?: string }>(
      `/api/workspace/process-templates/${id}/versions/publish`,
      { method: 'POST', body: JSON.stringify({ grayPercent }) },
    ),
  rollbackTemplateVersion: (id: number, version: number) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/process-templates/${id}/versions/${version}/rollback`, {
      method: 'POST',
      body: JSON.stringify({}),
    }),
  simulateTemplate: (id: number, body: { values?: Record<string, any>; decisions?: Record<string, string> }) =>
    request<WorkflowSimulationResult>(`/api/workspace/process-templates/${id}/simulate`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  workflowMonitor: (params: { status?: string; templateId?: number; keyword?: string; limit?: number } = {}) => {
    const query = new URLSearchParams();
    if (params.status) query.set('status', params.status);
    if (params.templateId) query.set('templateId', String(params.templateId));
    if (params.keyword) query.set('keyword', params.keyword);
    if (params.limit) query.set('limit', String(params.limit));
    const suffix = query.toString();
    return request<WorkflowMonitorResult>(`/api/workspace/workflow/monitor${suffix ? `?${suffix}` : ''}`);
  },
  urgeWorkflowOverdue: () =>
    request<{ success: boolean; urged: number; message?: string }>('/api/workspace/workflow/urge', {
      method: 'POST',
      body: JSON.stringify({}),
    }),
  runWorkflowTimeouts: () =>
    request<{ success: boolean; processed: number; message?: string; details?: any[] }>('/api/workspace/workflow/timeouts/run', {
      method: 'POST',
      body: JSON.stringify({}),
    }),
  signalProcess: (processId: number, name: string) =>
    request<{ success: boolean; handled?: number; message?: string; details?: string[] }>(`/api/workspace/processes/${processId}/signal`, {
      method: 'POST',
      body: JSON.stringify({ name }),
    }),
  templateImpact: (id: number, workflow: WorkflowDef) =>
    request<{ success: boolean; impact?: WorkflowImpact; message?: string }>(`/api/workspace/process-templates/${id}/impact`, {
      method: 'POST',
      body: JSON.stringify({ workflow }),
    }),
  migrateTemplateInstances: (id: number) =>
    request<{ success: boolean; migrated?: number; skipped?: number; message?: string }>(`/api/workspace/process-templates/${id}/migrate`, {
      method: 'POST',
      body: JSON.stringify({}),
    }),
  workflowMining: (params: { templateId?: number; days?: number } = {}) => {
    const query = new URLSearchParams();
    if (params.templateId) query.set('templateId', String(params.templateId));
    if (params.days) query.set('days', String(params.days));
    const suffix = query.toString();
    return request<WorkflowMiningResult>(`/api/workspace/workflow/mining${suffix ? `?${suffix}` : ''}`);
  },
  batchTerminateWorkflow: (processIds: number[]) =>
    request<{ success: boolean; terminated?: number; skipped?: number[]; message?: string }>('/api/workspace/workflow/instances/batch-terminate', {
      method: 'POST',
      body: JSON.stringify({ processIds }),
    }),
  batchTransferWorkflow: (processIds: number[], target: string, advice?: string) =>
    request<{ success: boolean; transferred?: number; skipped?: number[]; target?: string; message?: string }>(
      '/api/workspace/workflow/instances/batch-transfer',
      { method: 'POST', body: JSON.stringify({ processIds, target, advice }) },
    ),
  deleteProcessTemplate: (id: number) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/process-templates/${id}`, { method: 'DELETE' }),
  submitProcessTemplate: (id: number, body: { title?: string; values: Record<string, any> }) =>
    request<{
      success: boolean;
      processId?: number;
      autoApproved?: boolean;
      autoRule?: string;
      workflow?: boolean;
      workflowFinished?: boolean;
      workflowApproved?: boolean;
      nextNode?: string;
      message?: string;
    }>(
      `/api/workspace/process-templates/${id}/submit`,
      { method: 'POST', body: JSON.stringify(body) },
    ),
  approvalRules: () => request<{ success: boolean; rules: ApprovalRule[] }>('/api/workspace/approval-rules'),
  createApprovalRule: (body: { name: string; typeName?: string; conditionField: string; operator: string; conditionValue: string; advice?: string }) =>
    request<{ success: boolean; message?: string }>('/api/workspace/approval-rules', { method: 'POST', body: JSON.stringify(body) }),
  deleteApprovalRule: (id: number) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/approval-rules/${id}`, { method: 'DELETE' }),
  runApprovalRules: () =>
    request<{ success: boolean; checked: number; approved: number; message?: string; details: any[] }>('/api/workspace/approval-rules/run', {
      method: 'POST',
    }),
  evidence: (limit = 20) =>
    request<{ success: boolean; records: EvidenceRecord[]; chain: EvidenceChainStatus }>(`/api/workspace/evidence?limit=${limit}`),
  verifyEvidence: () => request<EvidenceChainStatus>('/api/workspace/evidence/verify', { method: 'POST' }),
  esignSeals: () => request<{ success: boolean; seals: EsignSeal[] }>('/api/workspace/esign/seals'),
  createSeal: (body: { name: string; type?: string; color?: string; personal?: boolean }) =>
    request<{ success: boolean; message?: string; seals?: EsignSeal[] }>('/api/workspace/esign/seals', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  deleteSeal: (id: number) =>
    request<{ success: boolean; message?: string; seals?: EsignSeal[] }>(`/api/workspace/esign/seals/${id}`, { method: 'DELETE' }),
  esignSign: (body: { title: string; docType?: string; bizId?: number | null; content: string; sealId: number }) =>
    request<{ success: boolean; message?: string; record?: EsignRecord }>('/api/workspace/esign/sign', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  esignRecords: (keyword?: string) =>
    request<{ success: boolean; records: EsignRecord[] }>(
      `/api/workspace/esign/records${keyword ? `?keyword=${encodeURIComponent(keyword)}` : ''}`,
    ),
  esignRecord: (id: number) => request<{ success: boolean; record: EsignRecord | null }>(`/api/workspace/esign/records/${id}`),
  esignVerify: (body: { recordId?: number; verifyCode?: string }) =>
    request<EsignVerifyResult>('/api/workspace/esign/verify', { method: 'POST', body: JSON.stringify(body) }),
  expenseOcr: (text: string) =>
    request<{
      success: boolean;
      invoiceNo: string;
      invoiceCode: string;
      amount: number;
      invoiceDate: string;
      seller: string;
      buyer: string;
      category: string;
      source: string;
    }>('/api/workspace/expense/ocr', { method: 'POST', body: JSON.stringify({ text }) }),
  expensePolicies: () => request<{ success: boolean; policies: ExpensePolicy[] }>('/api/workspace/expense/policies'),
  saveExpensePolicy: (body: { name: string; category?: string; limitAmount: number; period?: string }) =>
    request<{ success: boolean; message?: string; policies?: ExpensePolicy[] }>('/api/workspace/expense/policies', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  deleteExpensePolicy: (id: number) =>
    request<{ success: boolean; policies?: ExpensePolicy[] }>(`/api/workspace/expense/policies/${id}`, { method: 'DELETE' }),
  expenseInvoices: (keyword?: string) =>
    request<{ success: boolean; invoices: InvoiceRecord[] }>(
      `/api/workspace/expense/invoices${keyword ? `?keyword=${encodeURIComponent(keyword)}` : ''}`,
    ),
  recordInvoices: (body: { invoices: any[]; processId?: number | null; source?: string }) =>
    request<{ success: boolean; saved: number; ids: number[] }>('/api/workspace/expense/invoices', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  expenseCheck: (body: { amount: number; category?: string; invoiceNos?: string[]; processId?: number | null }) =>
    request<ExpenseCheckResult>('/api/workspace/expense/check', { method: 'POST', body: JSON.stringify(body) }),
  expenseStats: () => request<ExpenseStats>('/api/workspace/expense/stats'),
  collectSources: () => request<{ success: boolean; sources: CollectSource[] }>('/api/workspace/collect/sources'),
  createCollectSource: (body: { name: string; url: string; category?: string }) =>
    request<{ success: boolean; message?: string; sources?: CollectSource[] }>('/api/workspace/collect/sources', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  deleteCollectSource: (id: number) =>
    request<{ success: boolean; sources?: CollectSource[] }>(`/api/workspace/collect/sources/${id}`, { method: 'DELETE' }),
  collectFetch: (sourceId?: number) =>
    request<{
      success: boolean;
      message?: string;
      fetched?: number;
      inserted?: number;
      status?: string;
      details?: any[];
      sources?: CollectSource[];
    }>('/api/workspace/collect/fetch', { method: 'POST', body: JSON.stringify(sourceId ? { sourceId } : {}) }),
  collectItems: (keyword?: string, sourceId?: number) => {
    const params = new URLSearchParams();
    if (keyword) params.set('keyword', keyword);
    if (sourceId) params.set('sourceId', String(sourceId));
    const qs = params.toString();
    return request<{ success: boolean; items: CollectItem[] }>(`/api/workspace/collect/items${qs ? `?${qs}` : ''}`);
  },
  collectPush: (id: number) =>
    request<{ success: boolean; message?: string; pushed?: number }>(`/api/workspace/collect/items/${id}/push`, { method: 'POST' }),
  prompts: () => request<{ success: boolean; prompts: PromptGroup[] }>('/api/workspace/prompts'),
  createPrompt: (body: { key: string; name?: string; content: string; weight?: number; enabled?: boolean }) =>
    request<{ success: boolean; message?: string; prompts?: PromptGroup[] }>('/api/workspace/prompts', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updatePrompt: (id: number, body: { name?: string; content?: string; weight?: number; enabled?: boolean }) =>
    request<{ success: boolean; message?: string; prompts?: PromptGroup[] }>(`/api/workspace/prompts/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  deletePrompt: (id: number) =>
    request<{ success: boolean; message?: string; prompts?: PromptGroup[] }>(`/api/workspace/prompts/${id}`, { method: 'DELETE' }),
  generateApprovalRule: (text: string) =>
    request<{
      success: boolean;
      message?: string;
      generatedBy?: string;
      rule?: { name: string; typeName: string; conditionField: string; operator: string; conditionValue: string; advice: string };
    }>('/api/workspace/approval-rules/ai-generate', { method: 'POST', body: JSON.stringify({ text }) }),
  aiMetrics: () => request<AiMetrics>('/api/workspace/ai-metrics'),
  schedule: (start?: string, end?: string) =>
    request<ToolResponse<ScheduleData>>(
      `/api/workspace/schedule${start ? `?start_date=${encodeURIComponent(start)}&end_date=${encodeURIComponent(end || start)}` : ''}`,
    ),
  createSchedule: (body: any) =>
    request<ToolResponse>('/api/workspace/schedule', { method: 'POST', body: JSON.stringify(body) }),
  attendanceFixes: () => request<AttendanceFixResponse>('/api/workspace/attendance-fixes'),
  submitAttendanceFix: (body: { fixDate: string; fixTime: string; fixType: string; reason: string }) =>
    request<AttendanceFixResponse>('/api/workspace/attendance-fixes', { method: 'POST', body: JSON.stringify(body) }),
  approveAttendanceFix: (id: number, approve: boolean, comment: string) =>
    request<AttendanceFixResponse>(`/api/workspace/attendance-fixes/${id}/approve`, {
      method: 'POST',
      body: JSON.stringify({ approve, comment }),
    }),
  cancelAttendanceFix: (id: number) =>
    request<AttendanceFixResponse>(`/api/workspace/attendance-fixes/${id}`, { method: 'DELETE' }),
  scheduleMonth: (month?: string) =>
    request<ScheduleMonthResponse>(`/api/workspace/schedules/month${month ? `?month=${encodeURIComponent(month)}` : ''}`),
  updateSchedule: (
    id: number,
    body: { title: string; startTime: string; endTime: string; description: string; priority: string; remind: boolean },
  ) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/schedules/${id}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  deleteSchedule: (id: number) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/schedules/${id}`, { method: 'DELETE' }),
  attendance: (start?: string, end?: string) =>
    request<ToolResponse<AttendanceData>>(
      `/api/workspace/attendance${start ? `?start_date=${encodeURIComponent(start)}&end_date=${encodeURIComponent(end || start)}` : ''}`,
    ),
  notices: (keyword?: string) =>
    request<ToolResponse<NoticeData>>(`/api/workspace/notices${keyword ? `?keyword=${encodeURIComponent(keyword)}` : ''}`),
  contacts: (keyword?: string) =>
    request<ToolResponse<Contact[]>>(`/api/workspace/contacts?keyword=${encodeURIComponent(keyword || '')}`),
  leave: (body: any) => request<ToolResponse>('/api/workspace/leave', { method: 'POST', body: JSON.stringify(body) }),
  expense: (body: any) => request<ToolResponse>('/api/workspace/expense', { method: 'POST', body: JSON.stringify(body) }),
  audit: (roleId?: number | null, scope?: string) => {
    const query = new URLSearchParams();
    if (roleId) query.set('roleId', String(roleId));
    if (scope) query.set('scope', scope);
    const suffix = query.toString();
    return request<{ success: boolean; audits: AuditRow[]; canFilter: boolean; roles: { id: number; name: string }[] }>(
      `/api/workspace/audit${suffix ? `?${suffix}` : ''}`,
    );
  },
  pushSettings: () =>
    request<{ success: boolean; settings: PushSettings; webhookConfigured: boolean; webhookType: string }>(
      '/api/workspace/push/settings',
    ),
  savePushSettings: (settings: Partial<PushSettings>) =>
    request<{ success: boolean; settings: PushSettings; message?: string }>('/api/workspace/push/settings', {
      method: 'PUT',
      body: JSON.stringify(settings),
    }),
  runPush: (type: 'briefing' | 'reminder', channels?: string[]) =>
    request<PushResult>('/api/workspace/push/run', {
      method: 'POST',
      body: JSON.stringify({ type, channels }),
    }),
  pushLogs: () => request<{ success: boolean; logs: PushLog[] }>('/api/workspace/push/logs'),
  insightsOverview: () => request<InsightsOverview>('/api/workspace/insights/overview'),
  insightsAsk: (question: string) =>
    request<InsightAnswer>('/api/workspace/insights/ask', { method: 'POST', body: JSON.stringify({ question }) }),
  smartForm: (text: string, type: string) =>
    request<SmartFormResult>('/api/workspace/smart-form', { method: 'POST', body: JSON.stringify({ text, type }) }),
  aiUsage: () => request<AiUsage>('/api/workspace/ai-usage'),
  subscriptions: () => request<{ success: boolean; subscriptions: Subscription[] }>('/api/workspace/subscriptions'),
  createSubscription: (type: string, keyword: string) =>
    request<{ success: boolean; message?: string; subscription?: Subscription }>('/api/workspace/subscriptions', {
      method: 'POST',
      body: JSON.stringify({ type, keyword }),
    }),
  deleteSubscription: (id: number) =>
    request<{ success: boolean }>(`/api/workspace/subscriptions/${id}`, { method: 'DELETE' }),
  mail: (folder: string, q?: string) =>
    request<{ success: boolean; folder: string; mails: MailItem[]; counts: MailCounts }>(
      `/api/workspace/mail?folder=${encodeURIComponent(folder)}${q ? `&q=${encodeURIComponent(q)}` : ''}`,
    ),
  mailDetail: (id: number) => request<{ success: boolean; mail?: MailDetail; message?: string }>(`/api/workspace/mail/${id}`),
  mailAssist: (id: number) =>
    request<MailAssistResult>(`/api/workspace/mail/${id}/ai-assist`, { method: 'POST', body: JSON.stringify({}) }),
  sendMail: (body: { id?: number; title: string; content: string; receiver: string; draft?: boolean }) =>
    request<{ success: boolean; id?: number; message?: string }>('/api/workspace/mail/send', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  starMail: (id: number, star: boolean) =>
    request<{ success: boolean }>(`/api/workspace/mail/${id}/star`, { method: 'POST', body: JSON.stringify({ star }) }),
  deleteMail: (id: number, folder: string) =>
    request<{ success: boolean }>(`/api/workspace/mail/${id}?folder=${encodeURIComponent(folder)}`, { method: 'DELETE' }),
  mailUsers: () => request<{ success: boolean; users: { id: number; username: string; name: string }[] }>('/api/workspace/mail/users'),
  apiTokens: () => request<{ success: boolean; tokens: ApiToken[] }>('/api/workspace/api-tokens'),
  createApiToken: (body: { name: string; scopes: string; expiresInDays?: number }) =>
    request<{ success: boolean; token?: string; name?: string; scopes?: string; expiresAt?: string; message?: string }>(
      '/api/workspace/api-tokens',
      { method: 'POST', body: JSON.stringify(body) },
    ),
  revokeApiToken: (id: number) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/api-tokens/${id}`, { method: 'DELETE' }),
  operationLogs: (params: { module?: string; keyword?: string; page?: number; size?: number } = {}) => {
    const query = new URLSearchParams();
    if (params.module) query.set('module', params.module);
    if (params.keyword) query.set('keyword', params.keyword);
    if (params.page) query.set('page', String(params.page));
    if (params.size) query.set('size', String(params.size));
    const suffix = query.toString();
    return request<OperationLogResponse>(`/api/workspace/admin/operation-logs${suffix ? `?${suffix}` : ''}`);
  },
  files: (pathId?: number, q?: string) => {
    const query = new URLSearchParams();
    if (pathId) query.set('pathId', String(pathId));
    if (q && q.trim()) query.set('q', q.trim());
    const suffix = query.toString();
    return request<FilesResponse>(`/api/workspace/files${suffix ? `?${suffix}` : ''}`);
  },
  renameFile: (id: number, name: string) =>
    request<{ success: boolean; name?: string; message?: string }>(`/api/workspace/files/${id}/rename`, {
      method: 'PUT',
      body: JSON.stringify({ name }),
    }),
  renameFolder: (id: number, name: string) =>
    request<{ success: boolean; name?: string; message?: string }>(`/api/workspace/files/folders/${id}/rename`, {
      method: 'PUT',
      body: JSON.stringify({ name }),
    }),
  previewFile: (id: number) => request<FilePreview>(`/api/workspace/files/${id}/preview`),
  createFolder: (parentId: number, name: string) =>
    request<{ success: boolean; id?: number; message?: string }>('/api/workspace/files/folder', {
      method: 'POST',
      body: JSON.stringify({ parentId, name }),
    }),
  uploadFile: async (pathId: number, file: File) => {
    const form = new FormData();
    form.append('file', file);
    form.append('pathId', String(pathId));
    const response = await fetch('/api/workspace/files/upload', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { ...(await csrfHeaders()) },
      body: form,
    });
    if (response.status === 401) {
      window.location.href = '/logins';
      throw new Error('请先登录');
    }
    return (await response.json()) as { success: boolean; id?: number; message?: string };
  },
  deleteFile: (id: number) => request<{ success: boolean }>(`/api/workspace/files/${id}`, { method: 'DELETE' }),
  notes: (catalogId?: number, q?: string) =>
    request<{ success: boolean; catalogs: Catalog[]; notes: NoteItem[] }>(
      `/api/workspace/notes?${catalogId ? `catalogId=${catalogId}&` : ''}${q ? `q=${encodeURIComponent(q)}` : ''}`,
    ),
  noteDetail: (id: number) => request<{ success: boolean; note?: NoteDetail; message?: string }>(`/api/workspace/notes/${id}`),
  createNote: (body: { title: string; content: string; catalogId?: number | null; statusId?: number | null }) =>
    request<{ success: boolean; id?: number; message?: string }>('/api/workspace/notes', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateNote: (id: number, body: { title: string; content: string; catalogId?: number | null; statusId?: number | null }) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/notes/${id}`, { method: 'PUT', body: JSON.stringify(body) }),
  deleteNote: (id: number) => request<{ success: boolean }>(`/api/workspace/notes/${id}`, { method: 'DELETE' }),
  createCatalog: (name: string) =>
    request<{ success: boolean; id?: number; message?: string }>('/api/workspace/notes/catalog', {
      method: 'POST',
      body: JSON.stringify({ name }),
    }),
  discuss: (q?: string) =>
    request<{ success: boolean; discussions: Discussion[] }>(`/api/workspace/discuss${q ? `?q=${encodeURIComponent(q)}` : ''}`),
  discussDetail: (id: number) =>
    request<{ success: boolean; discussion?: DiscussionDetail; replies?: ReplyItem[]; message?: string }>(`/api/workspace/discuss/${id}`),
  createDiscuss: (body: { title: string; content: string }) =>
    request<{ success: boolean; id?: number; message?: string }>('/api/workspace/discuss', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  replyDiscuss: (id: number, content: string) =>
    request<{ success: boolean; id?: number; message?: string }>(`/api/workspace/discuss/${id}/reply`, {
      method: 'POST',
      body: JSON.stringify({ content }),
    }),
  deleteDiscuss: (id: number) => request<{ success: boolean }>(`/api/workspace/discuss/${id}`, { method: 'DELETE' }),
  plans: (statusId?: number) =>
    request<{ success: boolean; plans: PlanItem[] }>(`/api/workspace/plans${statusId ? `?statusId=${statusId}` : ''}`),
  createPlan: (body: { title: string; content: string; startTime: string; endTime: string; label?: string }) =>
    request<{ success: boolean; id?: number; message?: string }>('/api/workspace/plans', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updatePlan: (id: number, body: { title: string; content: string; summary?: string; label?: string; startTime?: string; endTime?: string }) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/plans/${id}`, { method: 'PUT', body: JSON.stringify(body) }),
  planStatus: (id: number, statusId: number) =>
    request<{ success: boolean }>(`/api/workspace/plans/${id}/status`, { method: 'POST', body: JSON.stringify({ statusId }) }),
  deletePlan: (id: number) => request<{ success: boolean }>(`/api/workspace/plans/${id}`, { method: 'DELETE' }),
  flows: (params?: { type?: string; statusId?: number; scope?: string }) => {
    const query = new URLSearchParams();
    if (params?.type) query.set('type', params.type);
    if (params?.statusId) query.set('statusId', String(params.statusId));
    if (params?.scope) query.set('scope', params.scope);
    const suffix = query.toString();
    return request<{ success: boolean; flows: FlowItem[]; counts: Record<string, number>; types: { name: string }[] }>(
      `/api/workspace/flows${suffix ? `?${suffix}` : ''}`,
    );
  },
  flowDetail: (id: number) =>
    request<{ success: boolean; flow?: FlowDetail; reviews?: ReviewItem[]; message?: string }>(`/api/workspace/flows/${id}`),
  profile: () => request<{ success: boolean; user: ProfileData; logins: LoginRecord[] }>('/api/workspace/profile'),
  updateProfile: (body: { name: string; email: string; phone: string; address: string; sex: string; sign: string }) =>
    request<{ success: boolean; message?: string }>('/api/workspace/profile', { method: 'PUT', body: JSON.stringify(body) }),
  changePassword: (oldPassword: string, newPassword: string) =>
    request<{ success: boolean; message?: string }>('/api/workspace/profile/password', {
      method: 'POST',
      body: JSON.stringify({ oldPassword, newPassword }),
    }),
  adminUsers: (q?: string) =>
    request<{
      success: boolean;
      message?: string;
      users: AdminUser[];
      depts: { id: number; name: string }[];
      positions: { id: number; name: string }[];
      roles: { id: number; name: string }[];
    }>(`/api/workspace/admin/users${q ? `?q=${encodeURIComponent(q)}` : ''}`),
  createUser: (body: any) => request<{ success: boolean; message?: string }>('/api/workspace/admin/users', { method: 'POST', body: JSON.stringify(body) }),
  updateUser: (id: number, body: any) => request<{ success: boolean; message?: string }>(`/api/workspace/admin/users/${id}`, { method: 'PUT', body: JSON.stringify(body) }),
  lockUser: (id: number, locked: boolean) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/admin/users/${id}/lock`, { method: 'POST', body: JSON.stringify({ locked }) }),
  deleteUser: (id: number) => request<{ success: boolean; message?: string }>(`/api/workspace/admin/users/${id}`, { method: 'DELETE' }),
  adminDepts: () => request<{ success: boolean; message?: string; depts: AdminDept[] }>('/api/workspace/admin/depts'),
  createDept: (body: any) => request<{ success: boolean; message?: string }>('/api/workspace/admin/depts', { method: 'POST', body: JSON.stringify(body) }),
  updateDept: (id: number, body: any) => request<{ success: boolean; message?: string }>(`/api/workspace/admin/depts/${id}`, { method: 'PUT', body: JSON.stringify(body) }),
  deleteDept: (id: number) => request<{ success: boolean; message?: string }>(`/api/workspace/admin/depts/${id}`, { method: 'DELETE' }),
  adminPositions: () =>
    request<{ success: boolean; message?: string; positions: AdminPosition[]; depts: { id: number; name: string }[] }>('/api/workspace/admin/positions'),
  createPosition: (body: any) => request<{ success: boolean; message?: string }>('/api/workspace/admin/positions', { method: 'POST', body: JSON.stringify(body) }),
  updatePosition: (id: number, body: any) => request<{ success: boolean; message?: string }>(`/api/workspace/admin/positions/${id}`, { method: 'PUT', body: JSON.stringify(body) }),
  deletePosition: (id: number) => request<{ success: boolean; message?: string }>(`/api/workspace/admin/positions/${id}`, { method: 'DELETE' }),
  adminRoles: () => request<{ success: boolean; message?: string; roles: AdminRole[] }>('/api/workspace/admin/roles'),
  createRole: (body: any) => request<{ success: boolean; message?: string }>('/api/workspace/admin/roles', { method: 'POST', body: JSON.stringify(body) }),
  updateRole: (id: number, body: any) => request<{ success: boolean; message?: string }>(`/api/workspace/admin/roles/${id}`, { method: 'PUT', body: JSON.stringify(body) }),
  deleteRole: (id: number) => request<{ success: boolean; message?: string }>(`/api/workspace/admin/roles/${id}`, { method: 'DELETE' }),
  adminMenus: () => request<{ success: boolean; message?: string; menus: AdminMenu[] }>('/api/workspace/admin/menus'),
  adminStatuses: () => request<{ success: boolean; message?: string; statuses: AdminStatus[] }>('/api/workspace/admin/statuses'),
  adminTypes: () => request<{ success: boolean; message?: string; types: AdminType[] }>('/api/workspace/admin/types'),
  adminLogs: () => request<{ success: boolean; message?: string } & AdminLogs>('/api/workspace/admin/logs'),
  adminToolPermissions: () => request<ToolPermissionData>('/api/workspace/admin/tool-permissions'),
  saveToolPermissions: (roleId: number, tools: string[]) =>
    request<{ success: boolean; message?: string; matrix?: Record<string, Record<string, boolean>> }>(
      `/api/workspace/admin/tool-permissions/${roleId}`,
      { method: 'PUT', body: JSON.stringify({ tools }) },
    ),
  resetToolPermissions: (roleId: number) =>
    request<{ success: boolean; message?: string; matrix?: Record<string, Record<string, boolean>> }>(
      `/api/workspace/admin/tool-permissions/${roleId}`,
      { method: 'DELETE' },
    ),
  address: (q?: string) =>
    request<{ success: boolean; contacts: AddressContact[] }>(`/api/workspace/address${q ? `?q=${encodeURIComponent(q)}` : ''}`),
  createAddress: (body: any) => request<{ success: boolean; message?: string }>('/api/workspace/address', { method: 'POST', body: JSON.stringify(body) }),
  deleteAddress: (id: number) => request<{ success: boolean }>(`/api/workspace/address/${id}`, { method: 'DELETE' }),
  briefing: (refresh?: boolean) => request<BriefingResponse>(`/ai/briefing${refresh ? '?refresh=true' : ''}`),
  search: (q: string) => request<SearchResult>(`/api/workspace/search?q=${encodeURIComponent(q)}`),
  readNotice: (id: number) => request<{ success: boolean }>(`/api/workspace/notices/${id}/read`, { method: 'POST' }),
  readAllNotices: () =>
    request<{ success: boolean; updated?: number; message?: string }>('/api/workspace/notices/read-all', { method: 'POST' }),
  messageCenterSummary: () => request<MessageCenterSummary>('/api/workspace/message-center/summary'),
  messageCenterMessages: (
    params: { folder?: string; type?: string; read?: string; keyword?: string; from?: string; to?: string; page?: number; size?: number } = {},
  ) => {
    const query = new URLSearchParams();
    if (params.folder) query.set('folder', params.folder);
    if (params.type) query.set('type', params.type);
    if (params.read) query.set('read', params.read);
    if (params.keyword) query.set('keyword', params.keyword);
    if (params.from) query.set('from', params.from);
    if (params.to) query.set('to', params.to);
    if (params.page) query.set('page', String(params.page));
    if (params.size) query.set('size', String(params.size));
    const suffix = query.toString();
    return request<MessageListResponse>(`/api/workspace/message-center/messages${suffix ? `?${suffix}` : ''}`);
  },
  messageCenterMessage: (id: number) =>
    request<{ success: boolean; message?: MessageItem }>(`/api/workspace/message-center/messages/${id}`),
  messageCenterRead: (ids: number[]) =>
    request<{ success: boolean; updated: number; message?: string }>('/api/workspace/message-center/messages/read', {
      method: 'POST',
      body: JSON.stringify({ ids }),
    }),
  messageCenterReadAll: (type?: string) =>
    request<{ success: boolean; updated: number; message?: string }>('/api/workspace/message-center/messages/read-all', {
      method: 'POST',
      body: JSON.stringify({ type: type || '' }),
    }),
  messageCenterBatch: (ids: number[], action: string) =>
    request<{ success: boolean; updated: number; message?: string }>('/api/workspace/message-center/messages/batch', {
      method: 'POST',
      body: JSON.stringify({ ids, action }),
    }),
  messageCenterFlag: (id: number, action: 'star' | 'unstar' | 'archive' | 'unarchive' | 'delete' | 'restore') =>
    request<{ success: boolean; message?: string }>(`/api/workspace/message-center/messages/${id}/${action}`, {
      method: 'POST',
      body: JSON.stringify({}),
    }),
  messageCenterTodo: (
    params: { type?: string; keyword?: string; overdue?: boolean; sort?: string; page?: number; size?: number } = {},
  ) => {
    const query = new URLSearchParams();
    if (params.type) query.set('type', params.type);
    if (params.keyword) query.set('keyword', params.keyword);
    if (params.overdue) query.set('overdue', 'true');
    if (params.sort) query.set('sort', params.sort);
    if (params.page) query.set('page', String(params.page));
    if (params.size) query.set('size', String(params.size));
    const suffix = query.toString();
    return request<TodoResponse>(`/api/workspace/message-center/todo${suffix ? `?${suffix}` : ''}`);
  },
  messageCenterDone: (
    params: { type?: string; status?: string; keyword?: string; from?: string; to?: string; page?: number; size?: number } = {},
  ) => {
    const query = new URLSearchParams();
    if (params.type) query.set('type', params.type);
    if (params.status) query.set('status', params.status);
    if (params.keyword) query.set('keyword', params.keyword);
    if (params.from) query.set('from', params.from);
    if (params.to) query.set('to', params.to);
    if (params.page) query.set('page', String(params.page));
    if (params.size) query.set('size', String(params.size));
    const suffix = query.toString();
    return request<DoneResponse>(`/api/workspace/message-center/done${suffix ? `?${suffix}` : ''}`);
  },
  acceptTask: (id: number) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/tasks/${id}/accept`, { method: 'POST', body: JSON.stringify({}) }),
  completeTask: (id: number) =>
    request<{ success: boolean; message?: string }>(`/api/workspace/tasks/${id}/complete`, { method: 'POST', body: JSON.stringify({}) }),
  conversations: (q?: string) =>
    request<{ success: boolean; conversations: Conversation[] }>(
      `/ai/conversations${q ? `?q=${encodeURIComponent(q)}` : ''}`,
    ),
  conversationMessages: (id: number) =>
    request<{ success: boolean; messages: ChatMessage[] }>(`/ai/conversations/${id}/messages`),
  deleteConversation: (id: number) =>
    request<{ success: boolean }>(`/ai/conversations/${id}`, { method: 'DELETE' }),
  updateConversation: (id: number, body: { title?: string; pinned?: boolean }) =>
    request<{ success: boolean; message?: string }>(`/ai/conversations/${id}`, {
      method: 'PATCH',
      body: JSON.stringify(body),
    }),
  confirm: (actionId: number, confirmed: boolean) =>
    request<any>('/ai/confirm', { method: 'POST', body: JSON.stringify({ actionId, confirmed }) }),
  messageFeedback: (messageId: number, rating: number, comment?: string) =>
    request<{ success: boolean; message?: string }>(`/ai/messages/${messageId}/feedback`, {
      method: 'POST',
      body: JSON.stringify({ rating, comment }),
    }),
};

export interface StreamHandlers {
  onEvent: (event: string, payload: any) => void;
  signal?: AbortSignal;
}

export async function streamChat(
  message: string,
  conversationId: number | null,
  handlers: StreamHandlers,
): Promise<void> {
  const response = await fetch('/ai/chat/stream', {
    method: 'POST',
    credentials: 'same-origin',
    headers: { 'Content-Type': 'application/json', ...(await csrfHeaders()) },
    body: JSON.stringify({ message, conversationId: conversationId ? String(conversationId) : null }),
    signal: handlers.signal,
  });
  if (response.status === 401) {
    window.location.href = '/logins';
    throw new Error('请先登录');
  }
  if (!response.ok || !response.body) {
    throw new Error(`请求失败 (${response.status})`);
  }
  const reader = response.body.getReader();
  const decoder = new TextDecoder('utf-8');
  let buffer = '';

  const processBuffer = () => {
    let index: number;
    while ((index = buffer.indexOf('\n\n')) !== -1) {
      const raw = buffer.slice(0, index);
      buffer = buffer.slice(index + 2);
      let event = 'message';
      const dataLines: string[] = [];
      raw.split('\n').forEach((line) => {
        if (line.startsWith('event:')) {
          event = line.slice(6).trim();
        } else if (line.startsWith('data:')) {
          dataLines.push(line.slice(5).trim());
        }
      });
      if (dataLines.length) {
        let payload: any;
        try {
          payload = JSON.parse(dataLines.join('\n'));
        } catch {
          payload = { raw: dataLines.join('\n') };
        }
        handlers.onEvent(event, payload);
      }
    }
  };

  while (true) {
    const { done, value } = await reader.read();
    if (done) {
      processBuffer();
      break;
    }
    buffer += decoder.decode(value, { stream: true });
    buffer = buffer.replace(/\r\n/g, '\n');
    processBuffer();
  }
}
