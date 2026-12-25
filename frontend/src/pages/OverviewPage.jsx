import { Link } from 'react-router-dom';
import {
  Activity,
  ArrowRight,
  Info,
  Layers,
  Radar,
} from 'lucide-react';
import { PageHeader } from '../components/layout/PageHeader.jsx';
import { getNavigationItemsForRole } from '../config/navigation.js';
import { useAuth } from '../context/AuthContext.jsx';

export function OverviewPage() {
  const { role } = useAuth();
  const moduleItems = getNavigationItemsForRole(role).filter((item) => item.id !== 'overview');

  return (
    <>
      <PageHeader
        title="Overview"
        description="Operational control room workspace shell. Data integrations, telemetry streams, and business modules are not connected in Phase 1."
        breadcrumbs={[
          { label: 'Control Room', to: '/' },
          { label: 'Operations' },
          { label: 'Overview' },
        ]}
        actions={
          <span className="status-badge status-badge--accent">Shell Initialised</span>
        }
      />

      <section className="notice-strip" aria-label="Foundation status">
        <Info size={18} strokeWidth={1.75} className="notice-strip__icon" aria-hidden="true" />
        <div className="notice-strip__content">
          <h2 className="notice-strip__title">Phase 1 — Frontend Foundation Active</h2>
          <p className="notice-strip__text">
            This view establishes the visual hierarchy and layout structure only. No simulated fleet
            metrics, live vehicle positions, backend APIs, or authentication flows are included.
          </p>
        </div>
      </section>

      <div className="overview-grid">
        <section className="panel" aria-labelledby="monitoring-heading">
          <div className="panel__header">
            <div className="panel__title-group">
              <Radar size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
              <h2 id="monitoring-heading" className="panel__title">
                Operational Workspace
              </h2>
            </div>
            <span className="status-badge status-badge--neutral">Not Connected</span>
          </div>
          <div className="panel__body">
            <div className="empty-region">
              <Radar size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
              <h3 className="empty-region__title">Awaiting telemetry and fleet data</h3>
              <p className="empty-region__text">
                Summary indicators and live spatial monitoring surfaces will appear here once the
                corresponding backend services and modules are approved and implemented.
              </p>
            </div>
          </div>
        </section>

        <section className="panel" aria-labelledby="activity-heading">
          <div className="panel__header">
            <div className="panel__title-group">
              <Activity size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
              <h2 id="activity-heading" className="panel__title">
                Alerts &amp; Event Feed
              </h2>
            </div>
            <span className="status-badge status-badge--neutral">Idle</span>
          </div>
          <div className="panel__body">
            <div className="empty-region">
              <Activity size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
              <h3 className="empty-region__title">No events recorded</h3>
              <p className="empty-region__text">
                Operational warnings, geofence transitions, and system notifications will be listed
                here when event ingestion is enabled.
              </p>
            </div>
          </div>
        </section>
      </div>

      <section className="panel" aria-labelledby="modules-heading">
        <div className="panel__header">
          <div className="panel__title-group">
            <Layers size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
            <h2 id="modules-heading" className="panel__title">
              SRS Module Navigation Index
            </h2>
          </div>
          <span className="mono" style={{ fontSize: 'var(--text-xs)', color: 'var(--color-text-muted)' }}>
            {moduleItems.length} Placeholder Routes
          </span>
        </div>
        <div className="module-table-wrap">
          <table className="module-table">
            <thead>
              <tr>
                <th scope="col">Module</th>
                <th scope="col">Section</th>
                <th scope="col" className="module-table__col-desc">Scope</th>
                <th scope="col">Status</th>
                <th scope="col" style={{ textAlign: 'right' }}>Route</th>
              </tr>
            </thead>
            <tbody>
              {moduleItems.map((item) => {
                const Icon = item.icon;
                return (
                  <tr key={item.id}>
                    <td>
                      <div className="module-table__name">
                        <Icon
                          size={16}
                          strokeWidth={1.75}
                          className="module-table__icon"
                          aria-hidden="true"
                        />
                        <span>{item.label}</span>
                      </div>
                    </td>
                    <td>{item.section}</td>
                    <td className="module-table__desc module-table__col-desc">{item.description}</td>
                    <td>
                      <span className="status-badge status-badge--neutral">Placeholder</span>
                    </td>
                    <td style={{ textAlign: 'right' }}>
                      <Link to={item.path} className="module-table__action">
                        Open
                        <ArrowRight size={13} strokeWidth={1.75} aria-hidden="true" />
                      </Link>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </section>
    </>
  );
}
