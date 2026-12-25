import { Link, Navigate, useLocation } from 'react-router-dom';
import { ShieldAlert } from 'lucide-react';
import { useAuth } from '../../context/AuthContext.jsx';

export function ProtectedRoute({ allowedRoles = null, children }) {
  const { isAuthenticated, isLoading, role, sessionError, checkSession } = useAuth();
  const location = useLocation();

  if (isLoading) {
    return (
      <div className="auth-status-page" role="status" aria-live="polite">
        <div className="auth-status-card">
          <h1 className="auth-status-card__title">Verifying session</h1>
          <p className="auth-status-card__text">
            Checking your active session with the Fleet Operations Control Room.
          </p>
        </div>
      </div>
    );
  }

  if (sessionError && !isAuthenticated) {
    return (
      <div className="auth-status-page" role="alert">
        <div className="auth-status-card">
          <h1 className="auth-status-card__title">Connection unavailable</h1>
          <p className="auth-status-card__text">{sessionError}</p>
          <div className="auth-status-card__actions">
            <button type="button" className="btn btn--primary" onClick={checkSession}>
              Retry connection
            </button>
          </div>
        </div>
      </div>
    );
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" replace state={{ from: location }} />;
  }

  if (Array.isArray(allowedRoles) && allowedRoles.length > 0 && !allowedRoles.includes(role)) {
    return (
      <section className="panel" aria-labelledby="forbidden-heading">
        <div className="panel__header">
          <div className="panel__title-group">
            <ShieldAlert size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
            <h2 id="forbidden-heading" className="panel__title">
              Access Restricted
            </h2>
          </div>
          <span className="status-badge status-badge--error">403</span>
        </div>
        <div className="panel__body">
          <div className="empty-region">
            <ShieldAlert size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
            <h3 className="empty-region__title">Insufficient permissions</h3>
            <p className="empty-region__text">
              Your current role (<span className="mono">{role}</span>) does not have access to this
              module. Contact your Fleet Manager if you believe this is an error.
            </p>
            <Link to="/" className="btn btn--secondary" style={{ marginTop: 'var(--space-2)' }}>
              Return to Overview
            </Link>
          </div>
        </div>
      </section>
    );
  }

  return children;
}
