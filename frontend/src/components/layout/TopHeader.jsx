import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { LogOut, Menu } from 'lucide-react';
import { useAuth } from '../../context/AuthContext.jsx';
import { ApiError } from '../../services/api.js';

export function TopHeader({ currentItem, isMenuOpen, onMenuToggle }) {
  const { user, role, logout } = useAuth();
  const navigate = useNavigate();
  const [isLoggingOut, setIsLoggingOut] = useState(false);
  const [logoutError, setLogoutError] = useState('');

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
