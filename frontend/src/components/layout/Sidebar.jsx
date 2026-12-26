import { NavLink } from 'react-router-dom';
import { Compass, X } from 'lucide-react';
import { NAVIGATION_SECTIONS, getNavigationItemsForRole } from '../../config/navigation.js';
import { useAuth } from '../../context/AuthContext.jsx';

export function Sidebar({ isOpen, onClose }) {
  const { role } = useAuth();
  const visibleItems = getNavigationItemsForRole(role);

  return (
    <>
      <div
        className={`sidebar-backdrop${isOpen ? ' sidebar-backdrop--visible' : ''}`}
        onClick={onClose}
        aria-hidden="true"
      />
      <aside
        id="primary-sidebar"
        className={`sidebar${isOpen ? ' sidebar--open' : ''}`}
        aria-label="Primary navigation"
      >
        <div className="sidebar__brand">
          <NavLink to="/" className="sidebar__brand-link" onClick={onClose}>
            <span className="sidebar__brand-mark" aria-hidden="true">
              <Compass size={16} strokeWidth={2} />
            </span>
            <span className="sidebar__brand-text">
              <span className="sidebar__brand-name">Fleet Intelligence</span>
              <span className="sidebar__brand-sub">Control Room</span>
            </span>
          </NavLink>
          <button
            type="button"
            className="sidebar__close-btn"
            onClick={onClose}
            aria-label="Close navigation menu"
          >
            <X size={18} strokeWidth={1.75} />
          </button>
        </div>

        <nav className="sidebar__nav">
          {NAVIGATION_SECTIONS.map((section) => {
            const items = visibleItems.filter((item) => item.section === section);
            if (items.length === 0) {
              return null;
            }
            return (
              <div key={section} className="sidebar__group">
                <div className="sidebar__group-label">{section}</div>
                {items.map((item) => {
                  const Icon = item.icon;
                  return (
                    <NavLink
                      key={item.id}
                      to={item.path}
                      end={item.path === '/'}
                      onClick={onClose}
                      className={({ isActive }) =>
                        `sidebar__link${isActive ? ' sidebar__link--active' : ''}`
                      }
                    >
                      <Icon
                        size={17}
                        strokeWidth={1.75}
                        className="sidebar__link-icon"
                        aria-hidden="true"
                      />
                      <span>{item.label}</span>
                    </NavLink>
                  );
                })}
              </div>
            );
          })}
        </nav>

        <div className="sidebar__footer">
          <span className="sidebar__footer-label">Platform Stage</span>
          <span className="sidebar__footer-value mono">Control Room · Operational</span>
        </div>
      </aside>
    </>
  );
}
