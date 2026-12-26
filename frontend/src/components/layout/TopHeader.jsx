import { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Bell, LogOut, Menu } from 'lucide-react';
import { useAuth } from '../../context/AuthContext.jsx';
import { ApiError, apiRequest } from '../../services/api.js';

const UNREAD_POLL_INTERVAL_MS = 15000;
const ALERTS_UPDATED_EVENT = 'fleet:alerts-updated';

export function TopHeader({ currentItem, isMenuOpen, onMenuToggle }) {
  const { user, role, logout } = useAuth();
  const navigate = useNavigate();
  const [isLoggingOut, setIsLoggingOut] = useState(false);
  const [logoutError, setLogoutError] = useState('');
  const [unreadAlerts, setUnreadAlerts] = useState(0);

  const loadUnreadCount = useCallback(async () => {
    if (!user) return;
    try {
      const data = await apiRequest('/api/alerts/unread-count');
      if (typeof data?.unreadCount === 'number') {
        setUnreadAlerts(data.unreadCount);
      }
    } catch {
      // Non-fatal: keep last known badge count on transient errors.
    }
  }, [user]);

  useEffect(() => {
    if (!user) {
      setUnreadAlerts(0);
      return undefined;
    }

    loadUnreadCount();

    const intervalId = window.setInterval(loadUnreadCount, UNREAD_POLL_INTERVAL_MS);
    const handleAlertsUpdated = (event) => {
      if (typeof event?.detail?.unreadCount === 'number') {
        setUnreadAlerts(event.detail.unreadCount);
      } else {
        loadUnreadCount();
      }
    };
    window.addEventListener(ALERTS_UPDATED_EVENT, handleAlertsUpdated);

    return () => {
      window.clearInterval(intervalId);
      window.removeEventListener(ALERTS_UPDATED_EVENT, handleAlertsUpdated);
    };
  }, [user, loadUnreadCount]);

  const handleLogout = async () => {
    setLogoutError('');
    setIsLoggingOut(true);
    try {
      await logout();
      navigate('/login', { replace: true });
    } catch (error) {
      setLogoutError(
        error instanceof ApiError
          ? error.message
          : 'Sign out failed. Please try again.'
      );
    } finally {
      setIsLoggingOut(false);
    }
  };

  return (
    <header className="top-header">
      <div className="top-header__left">
        <button
          type="button"
          className="top-header__menu-btn"
          onClick={onMenuToggle}
          aria-expanded={isMenuOpen}
          aria-controls="primary-sidebar"
          aria-label="Toggle navigation menu"
        >
          <Menu size={18} strokeWidth={1.75} />
        </button>
        <div className="top-header__context">
          <span className="top-header__context-strong">Operations Control Room</span>
          <span className="top-header__context-divider" aria-hidden="true">/</span>
          <span className="top-header__context-section">{currentItem?.section ?? 'Workspace'}</span>
        </div>
      </div>

      <div className="top-header__right">
        {logoutError && (
          <span className="top-header__error" role="alert">
            {logoutError}
          </span>
        )}
        {user && (
          <Link
            to="/alerts"
            className="top-header__alerts-btn"
            aria-label={unreadAlerts > 0 ? `Alerts (${unreadAlerts} unread)` : 'Alerts'}
            title={unreadAlerts > 0 ? `${unreadAlerts} unread alert${unreadAlerts === 1 ? '' : 's'}` : 'Alerts'}
          >
            <Bell size={16} strokeWidth={1.75} aria-hidden="true" />
            {unreadAlerts > 0 && (
              <span className="top-header__alerts-badge" aria-hidden="true">
                {unreadAlerts > 99 ? '99+' : unreadAlerts}
              </span>
            )}
          </Link>
        )}
        {user && (
          <div className="top-header__user">
            <span className="top-header__user-email" title={user.email}>
              {user.email}
            </span>
            <span className="status-badge status-badge--accent">{role}</span>
          </div>
        )}
        <button
          type="button"
          className="btn btn--secondary top-header__logout-btn"
          onClick={handleLogout}
          disabled={isLoggingOut}
          aria-label="Sign out"
        >
          <LogOut size={14} strokeWidth={1.75} aria-hidden="true" />
          <span className="top-header__logout-label">
            {isLoggingOut ? 'Signing out...' : 'Sign out'}
          </span>
        </button>
      </div>
    </header>
  );
}
