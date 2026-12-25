import { createContext, useContext } from 'react';
import type { MeResponse } from './types';

export interface WorkspaceContextValue {
  me: MeResponse | null;
  loading: boolean;
  refreshMe: () => void;
  theme: 'light' | 'dark';
  toggleTheme: () => void;
}

export const WorkspaceContext = createContext<WorkspaceContextValue>({
  me: null,
  loading: true,
  refreshMe: () => {},
  theme: 'light',
  toggleTheme: () => {},
});

export function useWorkspace() {
  return useContext(WorkspaceContext);
}
