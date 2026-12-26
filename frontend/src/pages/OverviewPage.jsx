import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertCircle,
  ArrowRight,
  Layers,
  LoaderCircle,
  RefreshCw,
} from 'lucide-react';
import { PageHeader } from '../components/layout/PageHeader.jsx';
import { getNavigationItemsForRole } from '../config/navigation.js';
import { useAuth } from '../context/AuthContext.jsx';
import { ApiError, apiRequest } from '../services/api.js';

function formatDistance(km) {
  return typeof km === 'number' && Number.isFinite(km) ? `${km.toFixed(2)} km` : '0.00 km';
}

export function OverviewPage() {
  const { role } = useAuth();
  const isDriver = role === 'DRIVER';
  const moduleItems = getNavigationItemsForRole(role).filter((item) => item.id !== 'overview');

  const [summary, setSummary] = useState(null);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState('');

  const loadSummary = useCallback(async () => {
    setIsLoading(true);
    setErrorMessage('');
    try {
      const data = await apiRequest('/api/dashboard/summary');
      setSummary(data);
    } catch (error) {
      setErrorMessage(
        error instanceof ApiError
          ? error.message
          : 'Unable to load dashboard summary. Please try again.'
      );
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    loadSummary();
  }, [loadSummary]);

  return (
    <>
      <PageHeader
        title="Overview"
        description={
          isDriver
            ? 'Live operational summary scoped to your active and historical vehicle assignments.'
            : 'Real-time fleet health, active operations, telemetry activity, and unread alerts.'
        }
        breadcrumbs={[
          { label: 'Control Room', to: '/' },
          { label: 'Operations' },
          { label: 'Overview' },
        ]}
        actions={
          <button
            type="button"
            className="btn btn--secondary"
            onClick={loadSummary}
            disabled={isLoading}
          >
            <RefreshCw
              size={14}
              strokeWidth={1.75}
              className={isLoading ? 'vehicle-spinner' : undefined}
              aria-hidden="true"
            />
            Refresh
          </button>
        }
      />

      {errorMessage && (
        <div className="auth-alert auth-alert--error vehicle-notice" role="alert">
          <div style={{ display: 'flex', alignItems: 'flex-start', gap: 'var(--space-2)' }}>
            <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
            <span>{errorMessage}</span>
          </div>
          <button type="button" className="btn btn--secondary" onClick={loadSummary}>
            Retry
          </button>
        </div>
      )}

      {isLoading ? (
        <section className="panel" style={{ marginBottom: 'var(--space-5)' }}>
          <div className="panel__body">
            <div className="empty-region" role="status" aria-live="polite">
              <LoaderCircle size={22} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
              <h3 className="empty-region__title">Loading dashboard summary</h3>
              <p className="empty-region__text">Gathering live operational counts from the backend.</p>
            </div>
          </div>
        </section>
      ) : summary && !isDriver ? (
        <>
          <div className="kpi-grid" aria-label="Fleet overview metrics">
            <div className="kpi-card">
              <span className="kpi-card__label">Total Vehicles</span>
              <span className="kpi-card__value">{summary.totalVehicles}</span>
              <span className="kpi-card__meta">
                {summary.activeVehicles} active · {summary.maintenanceVehicles} maintenance ·{' '}
                {summary.inactiveVehicles} inactive
              </span>
            </div>
            <div className="kpi-card">
              <span className="kpi-card__label">Active Drivers</span>
              <span className="kpi-card__value">{summary.activeDrivers}</span>
              <span className="kpi-card__meta">{summary.totalDrivers} total driver profiles</span>
            </div>
            <div className="kpi-card">
              <span className="kpi-card__label">Active Assignments</span>
              <span className="kpi-card__value kpi-card__value--accent">
                {summary.activeAssignments}
              </span>
              <span className="kpi-card__meta">Currently paired vehicle–driver units</span>
            </div>
            <div className="kpi-card">
              <span className="kpi-card__label">Unread Alerts</span>
              <span
                className={`kpi-card__value${
                  summary.unreadAlerts > 0 ? ' kpi-card__value--warning' : ''
                }`}
              >
                {summary.unreadAlerts}
              </span>
              <span className="kpi-card__meta">
                <Link to="/alerts" className="module-table__action">
                  Open Alerts
                  <ArrowRight size={12} strokeWidth={1.75} aria-hidden="true" />
                </Link>
              </span>
            </div>
          </div>

          <div className="kpi-grid" aria-label="Operational activity metrics">
            <div className="kpi-card">
              <span className="kpi-card__label">Active Trips</span>
              <span className="kpi-card__value kpi-card__value--accent">{summary.activeTrips}</span>
              <span className="kpi-card__meta">Latest GPS reading within 10 min</span>
            </div>
            <div className="kpi-card">
              <span className="kpi-card__label">Live GPS Vehicles</span>
              <span className="kpi-card__value">{summary.recentGpsVehicles}</span>
              <span className="kpi-card__meta">Reporting within last 10 minutes</span>
            </div>
            <div className="kpi-card">
              <span className="kpi-card__label">GPS Readings (24h)</span>
              <span className="kpi-card__value">{summary.totalLocationsLast24h}</span>
              <span className="kpi-card__meta">Ingested in the last 24 hours</span>
            </div>
            <div className="kpi-card">
              <span className="kpi-card__label">Geofence Events (24h)</span>
              <span className="kpi-card__value">{summary.recentGeofenceEvents24h}</span>
              <span className="kpi-card__meta">ENTER &amp; EXIT transitions (24h)</span>
            </div>
          </div>
        </>
      ) : summary && isDriver ? (
        <div className="kpi-grid" aria-label="Driver overview metrics">
          <div className="kpi-card">
            <span className="kpi-card__label">Assigned Vehicle</span>
            <span className="kpi-card__value">
              {summary.assignedVehicle ? summary.assignedVehicle.registrationNumber : 'None'}
            </span>
            <span className="kpi-card__meta">
              {summary.assignedVehicle
                ? `Status: ${summary.assignedVehicle.status}`
                : 'No active vehicle assignment'}
            </span>
          </div>
          <div className="kpi-card">
            <span className="kpi-card__label">Active Trips</span>
            <span className="kpi-card__value kpi-card__value--accent">{summary.activeTrips}</span>
            <span className="kpi-card__meta">{summary.completedTrips} completed trips</span>
          </div>
          <div className="kpi-card">
            <span className="kpi-card__label">Total Distance</span>
            <span className="kpi-card__value">{formatDistance(summary.totalDistanceKm)}</span>
            <span className="kpi-card__meta">Across your active &amp; ended assignments</span>
          </div>
          <div className="kpi-card">
            <span className="kpi-card__label">Unread Alerts</span>
            <span
              className={`kpi-card__value${
                summary.unreadAlerts > 0 ? ' kpi-card__value--warning' : ''
              }`}
            >
              {summary.unreadAlerts}
            </span>
            <span className="kpi-card__meta">
              <Link to="/alerts" className="module-table__action">
                Open Alerts
                <ArrowRight size={12} strokeWidth={1.75} aria-hidden="true" />
              </Link>
            </span>
          </div>
        </div>
      ) : null}

      <section className="panel" aria-labelledby="modules-heading">
        <div className="panel__header">
          <div className="panel__title-group">
            <Layers size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
            <h2 id="modules-heading" className="panel__title">
              Operations Modules
            </h2>
          </div>
          <span className="mono" style={{ fontSize: 'var(--text-xs)', color: 'var(--color-text-muted)' }}>
            {moduleItems.length} Modules
          </span>
        </div>
        <div className="module-table-wrap">
          <table className="module-table">
            <thead>
              <tr>
                <th scope="col">Module</th>
                <th scope="col">Section</th>
                <th scope="col" className="module-table__col-desc">Scope</th>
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
