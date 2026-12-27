import { Component, type ErrorInfo, type ReactNode } from 'react';
import { AlertTriangle, RefreshCw } from 'lucide-react';

interface Props {
  children: ReactNode;
}

interface State {
  error: Error | null;
}

export class ErrorBoundary extends Component<Props, State> {
  state: State = { error: null };

  static getDerivedStateFromError(error: Error): State {
    return { error };
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error('Workspace render error', error, info);
  }

  render() {
    if (!this.state.error) {
      return this.props.children;
    }
    const message = this.state.error.message || '';
    const isChunkError = /Failed to fetch dynamically imported module|Loading chunk|Importing a module script failed/i.test(message);
    return (
      <div className="error-boundary">
        <div className="error-boundary-card">
          <div className="error-boundary-icon">
            <AlertTriangle size={22} />
          </div>
          <div className="error-boundary-title">{isChunkError ? '页面资源已更新' : '页面出现异常'}</div>
          <div className="error-boundary-desc">
            {isChunkError
              ? '系统已发布新版本，请刷新页面加载最新资源。'
              : '已拦截本次渲染错误，刷新页面通常可以恢复；若持续出现请联系管理员。'}
          </div>
          <div className="error-boundary-actions">
            <button className="btn btn-primary" onClick={() => window.location.reload()}>
              <RefreshCw size={14} /> 刷新页面
            </button>
            <a className="btn" href="/workspace">
              返回工作台
            </a>
          </div>
        </div>
      </div>
    );
  }
}
