export interface UserProfile {
  id: number;
  name: string;
  username: string;
  dept: string;
  position: string;
  role: string;
  leader: string;
  email: string;
  phone: string;
  holidayBalance: number | null;
}

export interface Counts {
  pendingTasks: number;
  overdueTasks: number;
  pendingApprovals: number;
  unreadNotices: number;
  unreadMessages?: number;
  pendingTodo?: number;
  todaySchedules: number;
}

export interface MeResponse {
  success: boolean;
  user: UserProfile;
  counts: Counts;
  aiConfigured: boolean;
}

export interface ToolResponse<T = any> {
  success: boolean;
  summary?: string;
  data?: T;
  error?: string;
}

export interface Reminder {
  type: string;
  level: 'danger' | 'warning' | 'info';
  title: string;
  description: string;
  route: string;
}

export interface Task {
  taskId: number;
  title: string;
  status: string;
  type: string;
  publisher: string;
  assignees: string;
  startTime: string;
  endTime: string;
  overdue: boolean;
  description: string;
}

export interface TaskData {
  total: number;
  counts: Record<string, number>;
  tasks: Task[];
}

export interface Schedule {
  scheduleId: number;
  title: string;
  startTime: string;
  endTime: string;
  description: string;
  type: string;
  status: string;
  remind: boolean;
  owner: string;
}

export interface ScheduleData {
  range: string;
  count: number;
  schedules: Schedule[];
}

export interface Approval {
  processId: number;
  type: string;
  title: string;
  applicant: string;
  applyTime: string;
  urgency?: string;
  reason?: string;
  startTime?: string;
  endTime?: string;
  days?: number;
  status?: string;
  approver?: string;
  delegatedFrom?: string;
}

export interface ApprovalDelegation {
  id: number;
  userId: number;
  name: string;
  username: string;
  startTime: string;
  endTime: string;
  typeName: string;
  enabled: boolean;
  active: boolean;
  createdAt: string;
}

export interface ApprovalAnalytics {
  success: boolean;
  totals: { total: number; pending: number; processing: number; approved: number; rejected: number; withdrawn: number };
  avgApprovalHours: number;
  overduePending: number;
  byType: { type: string; total: number; pending: number; approved: number; rejected: number; avgHours: number }[];
  byApprover: { name: string; handled: number; approved: number; rejected: number; avgHours: number }[];
  pendingByApprover: { name: string; pending: number; overdue: number }[];
  trend: { day: string; count: number }[];
  bottlenecks: { id: number; title: string; type: string; applicant: string; applyTime: string; approver: string; hours: number }[];
  message?: string;
}

export interface AiWriteResult {
  success: boolean;
  scene?: string;
  sceneLabel?: string;
  text?: string;
  generatedBy?: string;
  message?: string;
}

export interface Notice {
  noticeId: number;
  title: string;
  content: string;
  time: string;
  read: boolean;
  top: boolean;
}

export interface NoticeData {
  total: number;
  unread: number;
  notices: Notice[];
}

export interface MessageItem {
  id: number;
  title: string;
  content: string;
  time: string;
  read: boolean;
  top: boolean;
  type: string;
  typeLabel: string;
  sender: string;
  starred: boolean;
  archived: boolean;
  deleted: boolean;
  route: string;
}

export interface MessageCenterCounts {
  all: number;
  unread: number;
  approval: number;
  cc: number;
  task: number;
  meeting: number;
  attendance: number;
  notice: number;
  system: number;
  starred: number;
  archived: number;
  trash: number;
}

export interface MessageListResponse {
  success: boolean;
  items: MessageItem[];
  total: number;
  page: number;
  size: number;
  hasMore: boolean;
  counts: MessageCenterCounts;
}

export interface TodoItem {
  id: string;
  category: string;
  categoryLabel: string;
  title: string;
  subtitle: string;
  time: string;
  dueTime?: string;
  overdue?: boolean;
  urgent?: boolean;
  route: string;
  applicant?: string;
  type?: string;
  urgency?: string;
  waitedHours?: number;
  workflowNode?: string;
  slaLevel?: number;
  delegatedFrom?: string;
  reason?: string;
  processId?: number;
  taskId?: number;
  status?: string;
  publisher?: string;
  assignees?: string;
  description?: string;
  startTime?: string;
  endTime?: string;
  room?: string;
  organizer?: string;
  fixId?: number;
  fixDate?: string;
  fixTime?: string;
  fixType?: string;
  dept?: string;
}

export interface TodoCounts {
  all: number;
  approval: number;
  task: number;
  schedule: number;
  meeting: number;
  attendance: number;
  overdue: number;
  urgent: number;
  actionable: number;
}

export interface TodoResponse {
  success: boolean;
  items: TodoItem[];
  total: number;
  page: number;
  size: number;
  hasMore: boolean;
  counts: TodoCounts;
}

export interface DoneItem {
  id: string;
  category: string;
  categoryLabel: string;
  title: string;
  subtitle: string;
  status: string;
  statusTone: string;
  time: string;
  advice?: string;
  reason?: string;
  route: string;
  processId?: number;
  taskId?: number;
  type?: string;
  applicant?: string;
  publisher?: string;
  endTime?: string;
}

export interface DoneCounts {
  all: number;
  approved: number;
  mine: number;
  task: number;
}

export interface DoneResponse {
  success: boolean;
  items: DoneItem[];
  total: number;
  page: number;
  size: number;
  hasMore: boolean;
  counts: DoneCounts;
}

export interface MessageCenterSummary {
  success: boolean;
  messages: MessageCenterCounts;
  todo: TodoCounts;
  done: DoneCounts;
  unreadMessages: number;
  pendingTodo: number;
}

export interface Contact {
  name: string;
  username: string;
  dept: string;
  position: string;
  phone: string;
  email: string;
}

export interface AttendanceRecord {
  date: string;
  time: string;
  type: string;
  status: string;
  remark: string;
}

export interface AttendanceData {
  range: string;
  summary: Record<string, number>;
  records: AttendanceRecord[];
}

export interface CopilotAnalysis {
  summary: string;
  riskLevel: string;
  risks: string[];
  policyBasis: string[];
  recommendation: string;
  adviceDraft: string;
}

export interface CopilotResult {
  success: boolean;
  processId: number;
  analysis?: CopilotAnalysis;
  signals?: string[];
  policies?: { title: string; category: string; snippet: string }[];
  generatedBy?: string;
  message?: string;
}

export interface Conversation {
  id: number;
  title: string;
  pinned?: boolean;
  updatedAt: string;
}

export interface ChartItem {
  label: string;
  value: number;
}

export interface ChartData {
  title: string;
  unit: string;
  items: ChartItem[];
}

export interface InsightsOverview {
  success: boolean;
  kpis: Record<string, number>;
  charts: Record<string, ChartData>;
  recentProcesses: { processId: number; title: string; type: string; status: string; applicant: string; applyTime: string }[];
}

export interface InsightAnswer {
  success: boolean;
  question: string;
  intent: string;
  title: string;
  summary: string;
  generatedBy: string;
  chart: ChartData;
  kpis: Record<string, number>;
}

export interface SmartFormResult {
  success: boolean;
  type: 'expense' | 'leave' | 'task' | 'schedule';
  fields: Record<string, any>;
  missing: string[];
  generatedBy: string;
  rawText: string;
}

export interface ProviderStatus {
  id: string;
  name: string;
  configured: boolean;
  enabled: boolean;
  models: string[];
  rpm: number;
  dailyTokenBudget: number;
  todayTokens: number;
  todayCost: number;
  costPer1kInput: number;
  costPer1kOutput: number;
  status: string;
}

export interface AiUsage {
  success: boolean;
  configured: boolean;
  candidates: string[];
  providers?: ProviderStatus[];
  calls: number;
  successCalls: number;
  successRate: number;
  totalTokens: number;
  totalCost?: number;
  avgDurationMs: number;
  models: { model: string; provider?: string | null; calls: number; success: number; tokens: number; cost?: number }[];
  recent: {
    id: number;
    provider?: string | null;
    model: string;
    tokens: number;
    cost?: number;
    durationMs: number;
    success: boolean;
    error?: string;
    createdAt: string;
  }[];
}

export interface AuditRow {
  id: number;
  toolName: string;
  arguments?: string;
  summary?: string;
  success: boolean;
  durationMs?: number;
  createdAt: string;
  userName?: string;
  roleId?: number | null;
  roleName?: string;
}

export interface PushSettings {
  inbox: boolean;
  mail: boolean;
  webhook: boolean;
  briefing: boolean;
  reminder: boolean;
}

export interface PushLog {
  id: number;
  type: string;
  channel: string;
  title: string;
  status: string;
  error?: string;
  createdAt: string;
}

export interface PushResult {
  success: boolean;
  type: string;
  skipped?: boolean;
  message?: string;
  title?: string;
  content?: string;
  results: { channel: string; status: string; message?: string }[];
}

export interface ToolPermissionRole {
  id: number;
  name: string;
  members: number;
}

export interface ToolPermissionTool {
  name: string;
  label: string;
  description: string;
  requiresConfirmation: boolean;
}

export interface ToolPermissionData {
  success: boolean;
  message?: string;
  roles: ToolPermissionRole[];
  tools: ToolPermissionTool[];
  matrix: Record<string, Record<string, boolean>>;
}

export interface Subscription {
  id: number;
  type: string;
  keyword: string;
  createdAt: string;
}

export interface MailItem {
  id: number;
  title: string;
  preview: string;
  sender: string;
  receiver: string;
  time: string;
  read: boolean;
  star: boolean;
  folder: string;
}

export interface MailDetail {
  id: number;
  title: string;
  content: string;
  sender: string;
  receiver: string;
  time: string;
  mine: boolean;
}

export interface MailCounts {
  inbox: number;
  unread: number;
  sent: number;
  draft: number;
  trash: number;
  star: number;
}

export interface FileFolder {
  id: number;
  name: string;
}

export interface FileItem {
  id: number;
  name: string;
  size: number;
  type: string;
  suffix: string;
  time: string;
  share: boolean;
}

export interface FileSearchResult {
  id: number;
  name: string;
  size: number | null;
  type?: string;
  suffix?: string;
  time: string;
  pathId?: number;
  folder?: string;
}

export interface FileSearchResponse {
  success: boolean;
  keyword: string;
  items: FileSearchResult[];
  total: number;
  message?: string;
}

export interface FilePreview {
  success: boolean;
  id?: number;
  name?: string;
  size?: number;
  suffix?: string;
  kind?: 'text' | 'image' | 'unsupported';
  content?: string;
  url?: string;
  truncated?: boolean;
  message?: string;
}

export interface FilesResponse {
  success: boolean;
  current: { id: number; name: string; parentId: number | null };
  breadcrumb: { id: number; name: string }[];
  folders: FileFolder[];
  files: FileItem[];
  search?: FileSearchResponse;
}

export interface Catalog {
  id: number;
  name: string;
}

export interface NoteItem {
  id: number;
  title: string;
  preview: string;
  catalogId: number | null;
  catalogName: string | null;
  statusId: number | null;
  statusName: string | null;
  time: string;
  collected: boolean;
}

export interface NoteDetail {
  id: number;
  title: string;
  content: string;
  catalogId: number | null;
  catalogName: string | null;
  statusId: number | null;
  statusName: string | null;
  time: string;
  collected: boolean;
}

export interface Discussion {
  id: number;
  title: string;
  preview: string;
  author: string;
  authorId: number | null;
  time: string;
  visits: number;
  replies: number;
  mine: boolean;
}

export interface ReplyItem {
  id: number;
  content: string;
  author: string;
  time: string;
  mine: boolean;
}

export interface DiscussionDetail {
  id: number;
  title: string;
  content: string;
  author: string;
  authorId: number | null;
  time: string;
  visits: number;
  mine: boolean;
}

export interface PlanItem {
  id: number;
  title: string;
  content: string;
  summary: string;
  label: string;
  startTime: string;
  endTime: string;
  createTime: string;
  statusId: number | null;
  statusName: string | null;
  owner: string;
}

export interface FlowItem {
  id: number;
  title: string;
  type: string;
  statusId: number | null;
  statusName: string | null;
  applicant: string;
  applyTime: string;
  reason: string;
  days: number | null;
  startTime: string;
  endTime: string;
}

export interface FlowDetail extends FlowItem {
  approver: string;
  amount?: number;
  invoices?: number;
}

export interface ReviewItem {
  id: number;
  advice: string;
  time: string;
  statusId: number | null;
  statusName: string | null;
  reviewer: string;
}

export interface ProfileData {
  id: number;
  username: string;
  name: string;
  email: string;
  phone: string;
  address: string;
  sex: string;
  education: string;
  school: string;
  sign: string;
  hireTime: string;
  holiday: number | null;
  dept: string;
  position: string;
  role: string;
  roleId: number | null;
  leader: string;
}

export interface LoginRecord {
  id: number;
  browser: string;
  ip: string;
  time: string;
}

export interface AdminUser {
  id: number;
  username: string;
  name: string;
  email: string;
  phone: string;
  locked: boolean;
  deptId: number | null;
  dept: string;
  positionId: number | null;
  position: string;
  roleId: number | null;
  role: string;
  leaderId: number | null;
  leader: string;
}

export interface AdminDept {
  id: number;
  name: string;
  tel: string;
  fax: string;
  addr: string;
  email: string;
  manager: string;
  members: number;
}

export interface AdminPosition {
  id: number;
  name: string;
  level: number | null;
  description: string;
  deptId: number | null;
  dept: string;
  members: number;
}

export interface AdminRole {
  id: number;
  name: string;
  value: string;
  members: number;
}

export interface AdminMenu {
  id: number;
  name: string;
  url: string;
  icon: string;
  parentId: number | null;
  grade: number | null;
  visible: boolean;
  sort: number | null;
}

export interface AdminStatus {
  id: number;
  name: string;
  model: string;
  color: string;
  sort: number | null;
}

export interface AdminType {
  id: number;
  name: string;
  model: string;
  color: string;
  sort: number | null;
}

export interface AdminLogs {
  logins: { id: number; name: string; username: string; browser: string; ip: string; time: string }[];
  logs: { id: number; name: string; title: string; url: string; ip: string; time: string }[];
}

export interface AddressContact {
  id: number;
  name: string;
  phone: string;
  email: string;
  company: string;
  companyNumber: string;
  address: string;
  sex: string;
  remark: string;
  catalog: string;
  handle: boolean;
  shared: boolean;
}

export interface ChatMessage {
  id: number;
  role: 'user' | 'assistant';
  content: string;
  createdAt: string;
  feedback?: number;
}

export interface AiMetrics {
  success: boolean;
  scope?: string;
  message?: string;
  toolCalls: number;
  toolSuccess: number;
  toolSuccessRate: number;
  topTools: { name: string; calls: number; success: number }[];
  copilotTotal: number;
  copilotDecided: number;
  copilotAdopted: number;
  copilotAdoptionRate: number;
  taskTotal: number;
  taskCompleted: number;
  taskClosureRate: number;
  feedbackUp: number;
  feedbackDown: number;
  satisfactionRate: number;
  conversations: number;
  messages: number;
}

export interface BatchDecisionResult {
  success: boolean;
  message?: string;
  total?: number;
  successCount?: number;
  failedCount?: number;
  results?: { processId: number; success: boolean; summary?: string; error?: string }[];
}

export interface BriefingData {
  date: string;
  user: { name: string; dept: string; position: string };
  schedules: { title: string; startTime: string; endTime: string; description: string }[];
  tasks: { openCount: number; overdueCount: number; items: { taskId: number; title: string; status: string; endTime: string; overdue: boolean }[] };
  pendingApprovals: { count: number; items: { processId: number; type: string; title: string; applicant: string; applyTime: string; reason?: string }[] };
  notices: { total: number; unread: number; latest: { title: string; time: string; read: boolean }[] };
  attendance: { todayRecords: { time: string; status: string; remark: string }[] };
  myPendingProcesses: { count: number; items: any[] };
}

export interface BriefingResponse {
  summary: string;
  data: BriefingData;
  generatedBy: string;
  cached?: boolean;
}

export interface SearchItem {
  id: number | null;
  title: string;
  subtitle: string;
}

export interface SearchGroup {
  type: string;
  label: string;
  route: string;
  items: SearchItem[];
}

export interface SearchResult {
  success: boolean;
  query: string;
  groups: SearchGroup[];
  message?: string;
}

export interface MeetingRoom {
  id: number;
  name: string;
  location: string;
  capacity: number | null;
  equipment: string;
  enabled: boolean;
}

export interface Meeting {
  id: number;
  title: string;
  roomId: number | null;
  roomName: string;
  roomLocation: string;
  organizerId: number;
  organizer: string;
  startTime: string;
  endTime: string;
  attendees: string;
  agenda: string;
  status: string;
  hasMinutes: boolean;
  minutes: string;
  createdAt: string;
}

export interface MeetingMinutesResult {
  success: boolean;
  minutes?: string;
  generatedBy?: string;
  message?: string;
  task?: { success: boolean; summary?: string; error?: string } | null;
}

export interface KnowledgeDoc {
  id: number;
  title: string;
  category: string;
  source: string;
  roleId: number | null;
  roleName: string;
  updatedAt: string;
  preview?: string;
  content?: string;
}

export interface KnowledgeHit {
  id: string;
  title: string;
  category: string;
  source: string;
  snippet: string;
  score: number;
}

export interface SensitiveHit {
  word: string;
  category: string;
  count: number;
  contexts: string[];
}

export interface SensitiveCheckResult {
  success: boolean;
  total: number;
  hits: SensitiveHit[];
  message?: string;
}

export interface ContractRisk {
  clause: string;
  level: string;
  issue: string;
  suggestion: string;
}

export interface ContractReviewResult {
  success: boolean;
  generatedBy?: string;
  summary?: string;
  elements?: Record<string, string>;
  risks?: ContractRisk[];
  recommendation?: string;
  message?: string;
}

export interface ProcessTemplateField {
  key: string;
  label: string;
  type: string;
  required: boolean;
  options?: string;
}

export interface WorkflowCondition {
  field: string;
  operator: string;
  value: string;
  target: string;
}

export interface WorkflowSlaLevel {
  afterHours: number;
  action: string;
  user?: string;
}

export interface WorkflowNode {
  id: string;
  type:
    | 'start'
    | 'approve'
    | 'joint'
    | 'condition'
    | 'message'
    | 'cc'
    | 'parallel'
    | 'join'
    | 'subprocess'
    | 'signal'
    | 'auto'
    | 'timer'
    | 'end';
  name: string;
  x: number;
  y: number;
  approvers?: string[];
  mode?: string;
  conditions?: WorkflowCondition[];
  defaultTarget?: string;
  expression?: string;
  expressionTarget?: string;
  recipients?: string[];
  content?: string;
  timeoutHours?: number;
  timeoutAction?: string;
  timeoutUser?: string;
  slaLevels?: WorkflowSlaLevel[];
  boundarySignal?: string;
  boundaryTarget?: string;
  templateId?: number | null;
  templateName?: string;
  signalName?: string;
  autoAction?: string;
  delayHours?: number;
}

export interface WorkflowEdge {
  id: string;
  source: string;
  target: string;
}

export interface WorkflowDef {
  nodes: WorkflowNode[];
  edges: WorkflowEdge[];
}

export interface WorkflowTaskInfo {
  id: number;
  nodeId: string;
  nodeName: string;
  nodeType: string;
  assigneeId: number;
  assignee: string;
  status: string;
  advice: string;
  createdAt: string;
  actedAt: string;
}

export interface WorkflowNodeState {
  id: string;
  type: string;
  name: string;
  x: number;
  y: number;
  status: string;
  tasks: WorkflowTaskInfo[];
}

export interface WorkflowLogItem {
  id: number;
  nodeId: string | null;
  nodeName: string | null;
  action: string;
  detail: string;
  operator: string;
  createdAt: string;
}

export interface WorkflowInstanceDetail {
  success: boolean;
  message?: string;
  instance?: {
    id: number;
    templateId: number;
    templateVersion?: number | null;
    status: string;
    currentNodeIds: string;
    createdAt: string;
    finishedAt: string;
  };
  nodes?: WorkflowNodeState[];
  edges?: WorkflowEdge[];
  logs?: WorkflowLogItem[];
  children?: number;
}

export interface WorkflowVersion {
  id: number;
  version: number;
  status: string;
  grayPercent: number;
  creator: string;
  createdAt: string;
  publishedAt: string;
  nodeCount: number;
  edgeCount: number;
}

export interface WorkflowSimulationStep {
  nodeId: string;
  nodeName: string;
  type: string;
  action: string;
  detail: string;
}

export interface WorkflowSimulationResult {
  success: boolean;
  message?: string;
  approved?: boolean;
  rejected?: boolean;
  steps?: WorkflowSimulationStep[];
  approvers?: string[];
}

export interface WorkflowReplayResult {
  success: boolean;
  message?: string;
  instance?: WorkflowInstanceDetail['instance'];
  workflow?: WorkflowDef | null;
  steps?: WorkflowLogItem[];
  nodes?: WorkflowNodeState[];
}

export interface WorkflowFormField {
  key: string;
  label: string;
  type: string;
  options: string;
  required: boolean;
  value: string;
  permission: 'editable' | 'readonly' | 'hidden' | 'required' | string;
}

export interface WorkflowFormData {
  success: boolean;
  message?: string;
  processId?: number;
  scope?: string;
  nodeId?: string | null;
  nodeName?: string;
  instanceId?: number | null;
  fields?: WorkflowFormField[];
  values?: Record<string, any>;
}

export interface WorkflowMonitorInstance {
  instanceId: number;
  processId: number;
  templateId: number;
  templateVersion?: number | null;
  templateName: string;
  title: string;
  type: string;
  applicant: string;
  status: string;
  currentNodes: string;
  pendingTasks: number;
  overdueTasks: number;
  createdAt: string;
  finishedAt: string;
  durationMinutes: number;
}

export interface WorkflowMonitorStats {
  total: number;
  running: number;
  approved: number;
  rejected: number;
  cancelled: number;
  pendingTasks: number;
  overdueTasks: number;
  avgDurationMinutes: number;
  byTemplate: { templateId: number; templateName: string; total: number; running: number; avgMinutes: number }[];
  bottlenecks: { nodeName: string; pending: number; overdue: number }[];
}

export interface WorkflowMonitorResult {
  success: boolean;
  instances: WorkflowMonitorInstance[];
  stats: WorkflowMonitorStats;
}

export interface WorkflowImpact {
  addedNodes: { id: string; name: string; type: string }[];
  removedNodes: { id: string; name: string; type: string }[];
  changedNodes: { id: string; name: string; changes: string[] }[];
  addedEdges: string[];
  removedEdges: string[];
  changed: boolean;
  runningInstances?: number;
}

export interface WorkflowMiningResult {
  success: boolean;
  windowDays: number;
  totalInstances: number;
  variants: { path: string; count: number; avgMinutes: number; approved: number }[];
  nodeStats: { nodeName: string; visits: number; avgWaitMinutes: number; maxWaitMinutes: number; rejects: number }[];
  deviations: { instanceId: number; processId: number; title: string; status: string; actions: string[] }[];
  deviationCount: number;
  throughput: { day: string; finished: number }[];
}

export interface ProcessTemplate {
  id: number;
  name: string;
  category: string;
  description: string;
  formFields: ProcessTemplateField[];
  approvers: string[];
  workflow?: WorkflowDef | null;
  fieldPermissions?: Record<string, Record<string, string>> | null;
  publishedVersion?: number | null;
  enabled: boolean;
  creator: string;
  updatedAt: string;
}

export interface ApiToken {
  id: number;
  name: string;
  prefix: string;
  scopes: string;
  expiresAt: string;
  lastUsedAt: string;
  revokedAt: string;
  createdAt: string;
  active: boolean;
  status: string;
}

export interface OperationLogItem {
  id: number;
  userId: number | null;
  userName: string;
  module: string;
  action: string;
  target: string;
  detail: string;
  ip: string;
  createdAt: string;
}

export interface AnnouncementItem {
  id: number;
  noticeId: number;
  title: string;
  content: string;
  publisherId: number;
  publisher: string;
  targetType: string;
  targetDesc: string;
  priority: string;
  priorityLabel: string;
  top: boolean;
  noticeTime: string;
  createdAt: string;
  read: boolean;
  recipient: boolean;
  canManage: boolean;
  targetCount?: number;
  readCount?: number;
  readRate?: number;
}

export interface AnnouncementListResponse {
  success: boolean;
  items: AnnouncementItem[];
  total: number;
  canPublish: boolean;
}

export interface AnnouncementPerson {
  userId: number;
  name: string;
  dept: string;
  read: boolean;
}

export interface AnnouncementDetail {
  success: boolean;
  message?: string;
  announcement?: AnnouncementItem;
  readers: AnnouncementPerson[];
  unreaders: AnnouncementPerson[];
  readCount: number;
  targetCount: number;
  readRate: number;
}

export interface AnnouncementTargets {
  success: boolean;
  message?: string;
  depts: { id: number; name: string; userCount: number }[];
  users: { id: number; name: string; dept: string; position: string }[];
}

export interface MemoryItem {
  id: number;
  content: string;
  source: string;
  sourceLabel: string;
  createdAt: string;
  updatedAt: string;
}

export interface MemoryListResponse {
  success: boolean;
  memories: MemoryItem[];
  total: number;
  limit: number;
  message?: string;
}

export interface SystemJob {
  name: string;
  schedule: string;
  target: string;
  description: string;
  lastRunAt: string;
  ok: boolean;
  detail: string;
  durationMs: number;
  ran: boolean;
}

export interface SystemLogEntry {
  time: string;
  level: string;
  logger: string;
  message: string;
}

export interface SystemAlertItem {
  key: string;
  level: string;
  title: string;
  message: string;
}

export interface SystemAlertEvent {
  time: string;
  key: string;
  level: string;
  title: string;
  message: string;
  webhookConfigured: boolean;
  delivered: boolean;
  error: string;
}

export interface SystemAlertSummary {
  enabled: boolean;
  webhookConfigured: boolean;
  webhookUrl: string;
  heapThreshold: number;
  cooldownMinutes: number;
  totalAlerts: number;
  active: SystemAlertItem[];
  recent: SystemAlertEvent[];
}

export interface SystemStatus {
  success: boolean;
  message?: string;
  generatedAt: string;
  app: {
    uptimeSeconds: number;
    uptimeText: string;
    startedAt: string;
    version: string;
    javaVersion: string;
    os: string;
    processors: number;
    threadCount: number;
    heapUsedMb: number;
    heapMaxMb: number;
    heapUsedPercent: number;
  };
  db: {
    ok: boolean;
    latencyMs: number;
    error: string;
    counts: Record<string, number>;
  };
  realtime: {
    sseUsers: number;
    sseConnections: number;
  };
  ai: {
    totalCalls: number;
    todayCalls: number;
    todayTokens: number;
    todaySuccess: number;
    todaySuccessRate: number;
    todayCost: number;
    lastCallAt: string;
  };
  jobs: SystemJob[];
  logs: SystemLogEntry[];
  alerts: SystemAlertSummary;
}

export interface OperationLogResponse {
  success: boolean;
  items: OperationLogItem[];
  total: number;
  page: number;
  size: number;
  modules: string[];
  message?: string;
}

export interface WorkflowDraft {
  success: boolean;
  generatedBy?: string;
  name?: string;
  category?: string;
  description?: string;
  formFields?: ProcessTemplateField[];
  approvers?: string[];
  workflow?: WorkflowDef | null;
  summary?: string;
  message?: string;
}

export interface MailAssistTodo {
  title: string;
  dueDate?: string;
}

export interface MailAssistResult {
  success: boolean;
  mailId?: number;
  summary?: string;
  todos?: MailAssistTodo[];
  reply?: string;
  generatedBy?: string;
  message?: string;
}

export interface ApprovalRule {
  id: number;
  name: string;
  typeName: string;
  conditionField: string;
  operator: string;
  conditionValue: string;
  action: string;
  advice: string;
  enabled: boolean;
  createdAt: string;
}

export interface EvidenceRecord {
  id: number;
  bizType: string;
  bizId: number;
  title: string;
  contentHash: string;
  prevHash: string;
  chainHash: string;
  createdAt: string;
}

export interface EvidenceChainStatus {
  success: boolean;
  valid: boolean;
  total: number;
  brokenAt: number | null;
  checkedAt: string;
}

export interface EsignSeal {
  id: number;
  name: string;
  type: string;
  ownerId: number | null;
  ownerName: string;
  color: string;
  enabled: boolean;
  createdAt: string;
}

export interface EsignRecord {
  id: number;
  title: string;
  docType: string;
  bizId: number | null;
  content?: string;
  contentHash: string;
  sealId: number | null;
  sealName: string;
  signerId: number;
  signerName: string;
  signature: string;
  verifyCode: string;
  status: string;
  createdAt: string;
}

export interface EsignVerifyResult {
  success: boolean;
  valid: boolean;
  message: string;
  record?: EsignRecord;
}

export interface ExpensePolicy {
  id: number;
  name: string;
  category: string;
  limitAmount: number;
  period: string;
  enabled: boolean;
  createdAt: string;
}

export interface InvoiceRecord {
  id: number;
  invoiceNo: string;
  invoiceCode: string;
  amount: number;
  invoiceDate: string;
  seller: string;
  buyer: string;
  category: string;
  userId: number | null;
  userName: string;
  processId: number | null;
  source: string;
  createdAt: string;
}

export interface ExpenseViolation {
  level: string;
  rule: string;
  message: string;
}

export interface ExpenseCheckResult {
  success: boolean;
  level: string;
  passed: boolean;
  violations: ExpenseViolation[];
}

export interface ExpenseStats {
  success: boolean;
  month: string;
  monthSpend: number;
  invoiceMonth: number;
  invoiceCount: number;
  budgetLimit: number;
  budgetUsage: number;
  riskCount: number;
  duplicateCount: number;
  byCategory: { name: string; total: number; count: number }[];
  byDept: { name: string; total: number; count: number }[];
  recentInvoices: InvoiceRecord[];
}

export interface CollectSource {
  id: number;
  name: string;
  url: string;
  category: string;
  enabled: boolean;
  lastFetchAt: string;
  lastStatus: string;
  itemCount: number;
  createdAt: string;
}

export interface PromptVersion {
  id: number;
  key: string;
  name: string;
  version: number;
  content: string;
  weight: number;
  enabled: boolean;
  uses: number;
  successes: number;
  successRate: number;
  createdAt: string;
  updatedAt: string;
}

export interface PromptGroup {
  key: string;
  label: string;
  description: string;
  versions: PromptVersion[];
}

export interface CollectItem {
  id: number;
  sourceId: number;
  sourceName: string;
  category: string;
  title: string;
  link: string;
  summary: string;
  publishedAt: string;
  pushed: boolean;
  createdAt: string;
}

export interface WeeklyReportStats {
  completedTasks: number;
  pendingTasks: number;
  overdueTasks: number;
  publishedTasks: number;
  approvalsHandled: number;
  approvalsApproved: number;
  approvalsRejected: number;
  processesSubmitted: number;
  meetings: number;
  schedules: number;
}

export interface WeeklyReportTask {
  taskId: number;
  title: string;
  status?: string;
  completedAt?: string;
  deadline?: string;
  publisher?: string;
  overdue?: boolean;
}

export interface WeeklyReportApproval {
  processId: number;
  title: string;
  type: string;
  applicant: string;
  result: string;
  advice: string;
  time: string;
}

export interface WeeklyReportProcess {
  processId: number;
  title: string;
  type: string;
  status: string;
  time: string;
}

export interface WeeklyReportMeeting {
  id: number;
  title: string;
  startTime: string;
  endTime: string;
  room: string;
  organizer: string;
}

export interface WeeklyReportSchedule {
  id: number;
  title: string;
  startTime: string;
  endTime: string;
  description: string;
}

export interface WeeklyReportSections {
  completed: WeeklyReportTask[];
  pending: WeeklyReportTask[];
  approvals: WeeklyReportApproval[];
  submitted: WeeklyReportProcess[];
  meetings: WeeklyReportMeeting[];
  schedules: WeeklyReportSchedule[];
}

export interface WeeklyReportRecord {
  id: number | null;
  weekStart: string;
  weekEnd: string;
  weekLabel?: string;
  title: string;
  summary: string;
  content?: string;
  generatedBy: string;
  createdAt: string;
  stats?: WeeklyReportStats;
}

export interface WeeklyReportPreview {
  success: boolean;
  message?: string;
  weekStart: string;
  weekEnd: string;
  weekLabel: string;
  current?: boolean;
  stats: WeeklyReportStats;
  sections: WeeklyReportSections;
  report?: WeeklyReportRecord | null;
}

export interface WeeklyReportListResponse {
  success: boolean;
  items: WeeklyReportRecord[];
  total: number;
}

export interface TaskSubtask {
  id: number;
  title: string;
  done: boolean;
  sortOrder?: number;
  creator?: string;
  createdAt?: string;
  doneAt?: string;
}

export interface TaskComment {
  id: number;
  userId: number;
  author: string;
  content: string;
  createdAt: string;
}

export interface TaskLogEntry {
  id: number;
  time: string;
  action: string;
  username: string;
}

export interface TaskDetail {
  success: boolean;
  message?: string;
  task?: {
    taskId: number;
    title: string;
    status: string;
    type: string;
    publisher: string;
    assignees: string;
    description: string;
    startTime: string;
    endTime: string;
    publishTime: string;
  };
  subtasks: TaskSubtask[];
  comments: TaskComment[];
  logs: TaskLogEntry[];
  progress: { total: number; done: number };
  isAdmin?: boolean;
}

export interface SubtaskResponse {
  success: boolean;
  message?: string;
  subtasks?: TaskSubtask[];
  progress?: { total: number; done: number };
  generatedBy?: string;
}

export interface CommentResponse {
  success: boolean;
  message?: string;
  comments?: TaskComment[];
}

export interface ScheduleMonthItem {
  id: number;
  title: string;
  startTime: string;
  endTime: string;
  description: string;
  priority: string;
  owner: string;
  ownerId: number;
  shared: boolean;
  editable: boolean;
  remind: boolean;
}

export interface ScheduleMonthResponse {
  success: boolean;
  message?: string;
  month: string;
  monthLabel: string;
  firstDay: string;
  lastDay: string;
  today: string;
  schedules: ScheduleMonthItem[];
}

export interface AttendanceFixItem {
  id: number;
  userId: number;
  applicant: string;
  dept: string;
  fixDate: string;
  fixTime: string;
  fixType: string;
  reason: string;
  status: string;
  statusLabel: string;
  approverName: string;
  approveComment: string;
  approvedAt: string;
  createdAt: string;
}

export interface AttendanceFixResponse {
  success: boolean;
  message?: string;
  items?: AttendanceFixItem[];
  pendingCount?: number;
  canApprove?: boolean;
  pendingApprovals?: AttendanceFixItem[];
  processedApprovals?: AttendanceFixItem[];
  item?: AttendanceFixItem;
}


export interface ProcessComment {
  id: number;
  userId: number;
  author: string;
  content: string;
  createdAt: string;
}

export interface ProcessCommentResponse {
  success: boolean;
  message?: string;
  comments?: ProcessComment[];
  total?: number;
  canManage?: boolean;
}
