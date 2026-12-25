import { useCallback, useEffect, useState } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { api } from './api';
import { WorkspaceContext } from './context';
import type { MeResponse } from './types';
import { Layout } from './components/Layout';
import { ToastProvider } from './components/Toast';
import { Dashboard } from './pages/Dashboard';
import { Assistant } from './pages/Assistant';
import { Tasks } from './pages/Tasks';
import { Approvals } from './pages/Approvals';
import { Schedule } from './pages/Schedule';
import { Attendance } from './pages/Attendance';
import { Notices } from './pages/Notices';
import { Contacts } from './pages/Contacts';
import { Apps } from './pages/Apps';
import { Audit } from './pages/Audit';
import { Insights } from './pages/Insights';
import { Mail } from './pages/Mail';
import { Files } from './pages/Files';
import { Notes } from './pages/Notes';
import { Discuss } from './pages/Discuss';
import { Plans } from './pages/Plans';
import { Flows } from './pages/Flows';
import { Profile } from './pages/Profile';
import { Admin } from './pages/Admin';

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
          <Routes>
            <Route element={<Layout />}>
              <Route index element={<Dashboard />} />
              <Route path="assistant" element={<Assistant />} />
              <Route path="tasks" element={<Tasks />} />
              <Route path="approvals" element={<Approvals />} />
              <Route path="schedule" element={<Schedule />} />
              <Route path="attendance" element={<Attendance />} />
              <Route path="notices" element={<Notices />} />
              <Route path="contacts" element={<Contacts />} />
              <Route path="insights" element={<Insights />} />
              <Route path="mail" element={<Mail />} />
              <Route path="files" element={<Files />} />
              <Route path="notes" element={<Notes />} />
              <Route path="discuss" element={<Discuss />} />
              <Route path="plans" element={<Plans />} />
              <Route path="flows" element={<Flows />} />
              <Route path="profile" element={<Profile />} />
              <Route path="admin" element={<Admin />} />
              <Route path="apps" element={<Apps />} />
              <Route path="audit" element={<Audit />} />
              <Route path="*" element={<Navigate to="/" replace />} />
            </Route>
          </Routes>
        </BrowserRouter>
      </ToastProvider>
    </WorkspaceContext.Provider>
  );
}
