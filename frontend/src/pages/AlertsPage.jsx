import { useCallback, useEffect, useRef, useState } from 'react';
import {
  AlertCircle,
  Bell,
  Check,
  CheckCheck,
  LoaderCircle,
  RefreshCw,
} from 'lucide-react';
import { PageHeader } from '../components/layout/PageHeader.jsx';
import { useAuth } from '../context/AuthContext.jsx';
import { ApiError, apiRequest } from '../services/api.js';

const POLL_INTERVAL_MS = 15000;
const ALERT_LIMIT_OPTIONS = [25, 50, 100, 250, 500];

export const ALERTS_UPDATED_EVENT = 'fleet:alerts-updated';

function emitAlertsUpdated(unreadCount) {
  if (typeof window !== 'undefined') {
    window.dispatchEvent(new CustomEvent(ALERTS_UPDATED_EVENT, { detail: { unreadCount } }));
  }
}

function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return date.toLocaleString();
}

function formatAlertType(type) {
  if (type === 'GEOFENCE_ENTER') return 'Geofence Enter';
  if (type === 'GEOFENCE_EXIT') return 'Geofence Exit';
  return type || '—';
}

export function AlertsPage() {
  const { role } = useAuth();
  const isDriver = role === 'DRIVER';

  const [alerts, setAlerts] = useState([]);
  const [vehicles, setVehicles] = useState([]);
  const [unreadCount, setUnreadCount] = useState(0);

  // Filters
  const [alertTypeFilter, setAlertTypeFilter] = useState('');
  const [severityFilter, setSeverityFilter] = useState('');
  const [vehicleFilter, setVehicleFilter] = useState('');
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [limit, setLimit] = useState(100);

  const [isLoading, setIsLoading] = useState(true);
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [pageError, setPageError] = useState('');
  const [actionError, setActionError] = useState('');
  const [markingId, setMarkingId] = useState(null);
  const [isMarkingAll, setIsMarkingAll] = useState(false);

  // Concurrency / stale-request guards
  const listRequestSeqRef = useRef(0);
  const inFlightRef = useRef(false);

  const loadVehicles = useCallback(async () => {
    if (isDriver) return;
    try {
      const data = await apiRequest('/api/vehicles');
      setVehicles(Array.isArray(data) ? data : []);
    } catch {
      // Non-fatal: alerts list still works without vehicle filter options.
    }
  }, [isDriver]);

  const fetchUnreadCount = useCallback(async () => {
    try {
      const data = await apiRequest('/api/alerts/unread-count');
      const count = typeof data?.unreadCount === 'number' ? data.unreadCount : 0;
      setUnreadCount(count);
      emitAlertsUpdated(count);
    } catch {
      // Keep previous count if transient unread-count poll fails.
    }
  }, []);

  const loadAlerts = useCallback(
    async ({ silent = false } = {}) => {
      if (silent && inFlightRef.current) {
        return;
      }

      const seq = ++listRequestSeqRef.current;
      inFlightRef.current = true;

      if (silent) {
        setIsRefreshing(true);
      } else {
        setIsLoading(true);
      }
      setPageError('');

      const params = new URLSearchParams();
      if (alertTypeFilter) params.set('alertType', alertTypeFilter);
      if (severityFilter) params.set('severity', severityFilter);
      if (!isDriver && vehicleFilter) params.set('vehicleId', vehicleFilter);
      if (unreadOnly) params.set('unreadOnly', 'true');
      if (limit) params.set('limit', String(limit));

      const query = params.toString();
      const url = query ? `/api/alerts?${query}` : '/api/alerts';

      try {
        const data = await apiRequest(url);
        if (seq !== listRequestSeqRef.current) return;
        setAlerts(Array.isArray(data) ? data : []);
      } catch (error) {
        if (seq !== listRequestSeqRef.current) return;
        setPageError(
          error instanceof ApiError
            ? error.message
            : 'Unable to load alerts. Please try again.'
        );
      } finally {
        if (seq === listRequestSeqRef.current) {
          inFlightRef.current = false;
          setIsLoading(false);
          setIsRefreshing(false);
        }
      }
    },
    [alertTypeFilter, severityFilter, isDriver, vehicleFilter, unreadOnly, limit]
  );

  useEffect(() => {
    loadVehicles();
  }, [loadVehicles]);

  useEffect(() => {
    loadAlerts({ silent: false });
    fetchUnreadCount();
  }, [loadAlerts, fetchUnreadCount]);

  // 15-second background polling with non-overlapping guard and cleanup on unmount
  useEffect(() => {
    const timerId = window.setInterval(() => {
      loadAlerts({ silent: true });
      fetchUnreadCount();
    }, POLL_INTERVAL_MS);

    return () => {
      window.clearInterval(timerId);
    };
  }, [loadAlerts, fetchUnreadCount]);

  const handleMarkRead = async (alertId) => {
    if (markingId != null || isMarkingAll) return;
    setMarkingId(alertId);
    setActionError('');

    try {
      await apiRequest(`/api/alerts/${alertId}/read`, { method: 'PATCH' });
      setAlerts((prev) => {
        const updated = prev.map((item) => (item.id === alertId ? { ...item, read: true } : item));
        return unreadOnly ? updated.filter((item) => !item.read) : updated;
      });
      await fetchUnreadCount();
    } catch (error) {
      setActionError(
        error instanceof ApiError
          ? error.message
          : 'Unable to mark alert as read. Please try again.'
      );
    } finally {
      setMarkingId(null);
    }
  };

  const handleMarkAllRead = async () => {
    if (isMarkingAll || markingId != null || unreadCount === 0) return;
    setIsMarkingAll(true);
    setActionError('');

    try {
      const result = await apiRequest('/api/alerts/mark-all-read', { method: 'POST' });
      const nextCount = typeof result?.unreadCount === 'number' ? result.unreadCount : 0;
      setUnreadCount(nextCount);
      emitAlertsUpdated(nextCount);
      setAlerts((prev) => {
        const updated = prev.map((item) => ({ ...item, read: true }));
        return unreadOnly ? [] : updated;
      });
    } catch (error) {
      setActionError(
        error instanceof ApiError
          ? error.message
          : 'Unable to mark all alerts as read. Please try again.'
      );
    } finally {
      setIsMarkingAll(false);
    }
  };

  const handleManualRefresh = () => {
    loadAlerts({ silent: false });
    fetchUnreadCount();
  };

  const hasActiveFilters =
    Boolean(alertTypeFilter) ||
    Boolean(severityFilter) ||
    Boolean(!isDriver && vehicleFilter) ||
    unreadOnly ||
    limit !== 100;

  return (
    <>
      <PageHeader
        title="Alerts"
        description={
          isDriver
            ? 'Geofence notifications for your active and historical vehicle assignments.'
            : 'Fleet-wide geofence ENTER and EXIT notifications with per-user read tracking.'
        }
        breadcrumbs={[
          { label: 'Control Room', to: '/' },
          { label: 'Monitoring' },
          { label: 'Alerts' },
        ]}
        actions={
          <div style={{ display: 'flex', gap: 'var(--space-2)', flexWrap: 'wrap' }}>
            <button
              type="button"
              className="btn btn--secondary"
              onClick={handleManualRefresh}
              disabled={isLoading || isRefreshing}
            >
              <RefreshCw
                size={14}
                strokeWidth={1.75}
                className={isLoading || isRefreshing ? 'vehicle-spinner' : undefined}
                aria-hidden="true"
              />
              Refresh
            </button>
            <button
              type="button"
              className="btn btn--primary"
              onClick={handleMarkAllRead}
              disabled={isMarkingAll || markingId != null || unreadCount === 0}
            >
              <CheckCheck size={14} strokeWidth={1.75} aria-hidden="true" />
              {isMarkingAll ? 'Marking…' : 'Mark All Read'}
            </button>
          </div>
        }
      />

      {(pageError || actionError) && (
        <div className="auth-alert auth-alert--error vehicle-notice" role="alert">
          <div style={{ display: 'flex', alignItems: 'flex-start', gap: 'var(--space-2)' }}>
            <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
            <span>{pageError || actionError}</span>
          </div>
          {pageError && (
            <button type="button" className="btn btn--secondary" onClick={handleManualRefresh}>
              Retry
            </button>
          )}
        </div>
      )}

      <section className="panel" aria-labelledby="alerts-list-heading">
        <div className="panel__header">
          <div className="panel__title-group">
            <Bell size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
            <h2 id="alerts-list-heading" className="panel__title">
              Notifications
            </h2>
            <span
              className={`status-badge ${
                unreadCount > 0 ? 'alerts-severity--warning' : 'status-badge--neutral'
              }`}
            >
              {unreadCount} unread
            </span>
          </div>
          <span className="vehicle-toolbar__count">
            {isLoading
              ? 'Loading…'
              : `${alerts.length} alert${alerts.length === 1 ? '' : 's'}`}
          </span>
        </div>

        <div className="trips-filter-bar">
          <div className="trips-filter-bar__fields">
            <div className="trips-filter-field">
              <label htmlFor="alert-type-filter" className="trips-filter-field__label">
                Alert Type
              </label>
              <select
                id="alert-type-filter"
                className="vehicle-filter-select"
                value={alertTypeFilter}
                onChange={(e) => setAlertTypeFilter(e.target.value)}
              >
                <option value="">All types</option>
                <option value="GEOFENCE_ENTER">Geofence Enter</option>
                <option value="GEOFENCE_EXIT">Geofence Exit</option>
              </select>
            </div>

            <div className="trips-filter-field">
              <label htmlFor="alert-severity-filter" className="trips-filter-field__label">
                Severity
              </label>
              <select
                id="alert-severity-filter"
                className="vehicle-filter-select"
                value={severityFilter}
                onChange={(e) => setSeverityFilter(e.target.value)}
              >
                <option value="">All severities</option>
                <option value="INFO">INFO</option>
                <option value="WARNING">WARNING</option>
              </select>
            </div>

            {!isDriver && (
              <div className="trips-filter-field">
                <label htmlFor="alert-vehicle-filter" className="trips-filter-field__label">
                  Vehicle
                </label>
                <select
                  id="alert-vehicle-filter"
                  className="vehicle-filter-select"
                  value={vehicleFilter}
                  onChange={(e) => setVehicleFilter(e.target.value)}
                >
                  <option value="">All vehicles</option>
                  {vehicles.map((vehicle) => (
                    <option key={vehicle.id} value={vehicle.id}>
                      {vehicle.registrationNumber}
                    </option>
                  ))}
                </select>
              </div>
            )}

            <div className="trips-filter-field">
              <label htmlFor="alert-limit-filter" className="trips-filter-field__label">
                Limit
              </label>
              <select
                id="alert-limit-filter"
                className="vehicle-filter-select"
                value={limit}
                onChange={(e) => setLimit(Number(e.target.value))}
              >
                {ALERT_LIMIT_OPTIONS.map((option) => (
                  <option key={option} value={option}>
                    {option}
                  </option>
                ))}
              </select>
            </div>

            <label className="alerts-checkbox-label">
              <input
                type="checkbox"
                checked={unreadOnly}
                onChange={(e) => setUnreadOnly(e.target.checked)}
              />
              Unread only
            </label>

            {hasActiveFilters && (
              <button
                type="button"
                className="btn btn--secondary"
                onClick={() => {
                  setAlertTypeFilter('');
                  setSeverityFilter('');
                  setVehicleFilter('');
                  setUnreadOnly(false);
                  setLimit(100);
                }}
              >
                Clear
              </button>
            )}
          </div>
        </div>

        {isLoading ? (
          <div className="panel__body">
            <div className="empty-region" role="status" aria-live="polite">
              <LoaderCircle size={22} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
              <h3 className="empty-region__title">Loading alerts</h3>
              <p className="empty-region__text">Fetching geofence notifications and read status.</p>
            </div>
          </div>
        ) : alerts.length === 0 ? (
          <div className="panel__body">
            <div className="empty-region">
              <Bell size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
              <h3 className="empty-region__title">No alerts found</h3>
              <p className="empty-region__text">
                {unreadOnly
                  ? 'You have no unread alerts matching the current filters.'
                  : 'Geofence ENTER and EXIT alerts will appear here when vehicles cross active zones.'}
              </p>
            </div>
          </div>
        ) : (
          <div className="vehicle-table-wrap">
            <table className="vehicle-table">
              <thead>
                <tr>
                  <th scope="col">Status</th>
                  <th scope="col">Type</th>
                  <th scope="col">Severity</th>
                  <th scope="col">Message</th>
                  <th scope="col">Vehicle</th>
                  <th scope="col">Recorded At</th>
                  <th scope="col" className="vehicle-table__actions-col">Action</th>
                </tr>
              </thead>
              <tbody>
                {alerts.map((alert) => {
                  const isUnread = !alert.read;
                  return (
                    <tr
                      key={alert.id}
                      className={isUnread ? 'alerts-row--unread' : undefined}
                    >
                      <td>
                        <span
                          className={`alerts-status-cell${
                            isUnread ? ' alerts-status-cell--unread' : ''
                          }`}
                        >
                          {isUnread && <span className="alerts-unread-dot" aria-hidden="true" />}
                          {isUnread ? 'Unread' : 'Read'}
                        </span>
                      </td>
                      <td>{formatAlertType(alert.alertType)}</td>
                      <td>
                        <span
                          className={`status-badge ${
                            alert.severity === 'WARNING'
                              ? 'alerts-severity--warning'
                              : 'alerts-severity--info'
                          }`}
                        >
                          {alert.severity}
                        </span>
                      </td>
                      <td className="alerts-message-cell">{alert.message}</td>
                      <td className="vehicle-table__reg">{alert.vehicleRegistrationNumber}</td>
                      <td>{formatDateTime(alert.recordedAt)}</td>
                      <td className="vehicle-table__actions-col">
                        {isUnread ? (
                          <button
                            type="button"
                            className="btn btn--secondary"
                            onClick={() => handleMarkRead(alert.id)}
                            disabled={markingId === alert.id || isMarkingAll}
                          >
                            <Check size={13} strokeWidth={1.75} aria-hidden="true" />
                            {markingId === alert.id ? 'Marking…' : 'Mark Read'}
                          </button>
                        ) : (
                          <span className="vehicle-table__sub">—</span>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </>
  );
}
