import { lazy, Suspense, useCallback, useEffect, useState } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { api } from './api';
import { WorkspaceContext } from './context';
import type { MeResponse } from './types';
import { Layout } from './components/Layout';
import { ErrorBoundary } from './components/ErrorBoundary';
import { ToastProvider } from './components/Toast';

const Dashboard = lazy(() => import('./pages/Dashboard').then((m) => ({ default: m.Dashboard })));
const Assistant = lazy(() => import('./pages/Assistant').then((m) => ({ default: m.Assistant })));
const Tasks = lazy(() => import('./pages/Tasks').then((m) => ({ default: m.Tasks })));
const Approvals = lazy(() => import('./pages/Approvals').then((m) => ({ default: m.Approvals })));
const Schedule = lazy(() => import('./pages/Schedule').then((m) => ({ default: m.Schedule })));
const Attendance = lazy(() => import('./pages/Attendance').then((m) => ({ default: m.Attendance })));
const MessageCenter = lazy(() => import('./pages/MessageCenter').then((m) => ({ default: m.MessageCenter })));
const Announcements = lazy(() => import('./pages/Announcements').then((m) => ({ default: m.Announcements })));
const WeeklyReport = lazy(() => import('./pages/WeeklyReport').then((m) => ({ default: m.WeeklyReport })));
const Contacts = lazy(() => import('./pages/Contacts').then((m) => ({ default: m.Contacts })));
const Apps = lazy(() => import('./pages/Apps').then((m) => ({ default: m.Apps })));
const Audit = lazy(() => import('./pages/Audit').then((m) => ({ default: m.Audit })));
const Insights = lazy(() => import('./pages/Insights').then((m) => ({ default: m.Insights })));
const Mail = lazy(() => import('./pages/Mail').then((m) => ({ default: m.Mail })));
const Files = lazy(() => import('./pages/Files').then((m) => ({ default: m.Files })));
const Notes = lazy(() => import('./pages/Notes').then((m) => ({ default: m.Notes })));
const Discuss = lazy(() => import('./pages/Discuss').then((m) => ({ default: m.Discuss })));
const Plans = lazy(() => import('./pages/Plans').then((m) => ({ default: m.Plans })));
const Flows = lazy(() => import('./pages/Flows').then((m) => ({ default: m.Flows })));
const Profile = lazy(() => import('./pages/Profile').then((m) => ({ default: m.Profile })));
const Admin = lazy(() => import('./pages/Admin').then((m) => ({ default: m.Admin })));
const Meetings = lazy(() => import('./pages/Meetings').then((m) => ({ default: m.Meetings })));
const Knowledge = lazy(() => import('./pages/Knowledge').then((m) => ({ default: m.Knowledge })));
const DocAssistant = lazy(() => import('./pages/DocAssistant').then((m) => ({ default: m.DocAssistant })));
const ProcessDesigner = lazy(() => import('./pages/ProcessDesigner').then((m) => ({ default: m.ProcessDesigner })));
const Esign = lazy(() => import('./pages/Esign').then((m) => ({ default: m.Esign })));
const ExpenseControl = lazy(() => import('./pages/ExpenseControl').then((m) => ({ default: m.ExpenseControl })));
const Collect = lazy(() => import('./pages/Collect').then((m) => ({ default: m.Collect })));

function PageFallback() {
  return (
    <div className="stack">
      <div className="skeleton" style={{ height: 28, width: '32%' }} />
      <div className="skeleton" style={{ height: 96 }} />
      <div className="skeleton" style={{ height: 160 }} />
    </div>
  );
}

export default function App() {
  const [me, setMe] = useState<MeResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [theme, setTheme] = useState<'light' | 'dark'>(() => {
    const saved = localStorage.getItem('oasys_theme');
    if (saved === 'dark' || saved === 'light') {
      return saved;
    }
    return window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
  });

  const refreshMe = useCallback(() => {
    api
      .me()
      .then((response) => setMe(response))
      .catch(() => {
        // 401 is handled by the api helper (redirect to /logins)
      })
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => {
    refreshMe();
  }, [refreshMe]);

  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    localStorage.setItem('oasys_theme', theme);
  }, [theme]);

  const toggleTheme = () => setTheme((current) => (current === 'dark' ? 'light' : 'dark'));

  return (
    <WorkspaceContext.Provider value={{ me, loading, refreshMe, theme, toggleTheme }}>
      <ToastProvider>
        <BrowserRouter basename="/workspace">
          <ErrorBoundary>
            <Routes>
            <Route element={<Layout />}>
              <Route
                index
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Dashboard />
                  </Suspense>
                }
              />
              <Route
                path="assistant"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Assistant />
                  </Suspense>
                }
              />
              <Route
                path="tasks"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Tasks />
                  </Suspense>
                }
              />
              <Route
                path="approvals"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Approvals />
                  </Suspense>
                }
              />
              <Route
                path="schedule"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Schedule />
                  </Suspense>
                }
              />
              <Route
                path="attendance"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Attendance />
                  </Suspense>
                }
              />
              <Route
                path="messages"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <MessageCenter />
                  </Suspense>
                }
              />
              <Route
                path="todo"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <MessageCenter />
                  </Suspense>
                }
              />
              <Route
                path="done"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <MessageCenter />
                  </Suspense>
                }
              />
              <Route
                path="announcements"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Announcements />
                  </Suspense>
                }
              />
              <Route
                path="weekly-report"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <WeeklyReport />
                  </Suspense>
                }
              />
              <Route path="notices" element={<Navigate to="/messages" replace />} />
              <Route
                path="contacts"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Contacts />
                  </Suspense>
                }
              />
              <Route
                path="insights"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Insights />
                  </Suspense>
                }
              />
              <Route
                path="mail"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Mail />
                  </Suspense>
                }
              />
              <Route
                path="files"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Files />
                  </Suspense>
                }
              />
              <Route
                path="notes"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Notes />
                  </Suspense>
                }
              />
              <Route
                path="discuss"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Discuss />
                  </Suspense>
                }
              />
              <Route
                path="plans"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Plans />
                  </Suspense>
                }
              />
              <Route
                path="flows"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Flows />
                  </Suspense>
                }
              />
              <Route
                path="profile"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Profile />
                  </Suspense>
                }
              />
              <Route
                path="admin"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Admin />
                  </Suspense>
                }
              />
              <Route
                path="apps"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Apps />
                  </Suspense>
                }
              />
              <Route
                path="audit"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Audit />
                  </Suspense>
                }
              />
              <Route
                path="meetings"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Meetings />
                  </Suspense>
                }
              />
              <Route
                path="knowledge"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Knowledge />
                  </Suspense>
                }
              />
              <Route
                path="doc-assistant"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <DocAssistant />
                  </Suspense>
                }
              />
              <Route
                path="process-designer"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <ProcessDesigner />
                  </Suspense>
                }
              />
              <Route
                path="esign"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Esign />
                  </Suspense>
                }
              />
              <Route
                path="expense-control"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <ExpenseControl />
                  </Suspense>
                }
              />
              <Route
                path="collect"
                element={
                  <Suspense fallback={<PageFallback />}>
                    <Collect />
                  </Suspense>
                }
              />
              <Route path="*" element={<Navigate to="/" replace />} />
            </Route>
          </Routes>
          </ErrorBoundary>
        </BrowserRouter>
      </ToastProvider>
    </WorkspaceContext.Provider>
  );
}
