import { useCallback, useEffect, useState } from 'react';
import {
  AlertCircle,
  Download,
  FileBarChart2,
  LoaderCircle,
  RefreshCw,
} from 'lucide-react';
import { PageHeader } from '../components/layout/PageHeader.jsx';
import { useAuth } from '../context/AuthContext.jsx';
import { ApiError, apiRequest, downloadCsvFile } from '../services/api.js';

const REPORT_TABS = [
  { id: 'trips', label: 'Trips Report', filename: 'trip-report.csv' },
  { id: 'utilization', label: 'Vehicle Utilisation', filename: 'vehicle-utilization-report.csv' },
  { id: 'geofences', label: 'Geofence Events', filename: 'geofence-report.csv' },
];

function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return date.toLocaleString();
}

function formatDuration(seconds) {
  if (typeof seconds !== 'number' || !Number.isFinite(seconds) || seconds < 0) return '—';
  if (seconds < 60) return `${seconds}s`;
  const mins = Math.floor(seconds / 60);
  const secs = seconds % 60;
  if (mins < 60) return `${mins}m ${secs}s`;
  const hrs = Math.floor(mins / 60);
  const remMins = mins % 60;
  return `${hrs}h ${remMins}m`;
}

function formatDistance(km) {
  return typeof km === 'number' && Number.isFinite(km) ? `${km.toFixed(2)} km` : '0.00 km';
}

export function ReportsPage() {
  const { role } = useAuth();
  const isManager = role === 'MANAGER';

  const [activeTab, setActiveTab] = useState('trips');

  // Reference options for filters
  const [vehicles, setVehicles] = useState([]);
  const [drivers, setDrivers] = useState([]);
  const [geofences, setGeofences] = useState([]);

  // Draft & applied filter state
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');
  const [vehicleId, setVehicleId] = useState('');
  const [driverId, setDriverId] = useState('');
  const [geofenceId, setGeofenceId] = useState('');

  const [appliedFilters, setAppliedFilters] = useState({
    from: '',
    to: '',
    vehicleId: '',
    driverId: '',
    geofenceId: '',
  });

  const [reportData, setReportData] = useState(null);
  const [isLoading, setIsLoading] = useState(true);
  const [isExporting, setIsExporting] = useState(false);
  const [errorMessage, setErrorMessage] = useState('');

  // Load filter dropdown options (non-fatal if a secondary list fails)
  useEffect(() => {
    let active = true;
    apiRequest('/api/vehicles')
      .then((data) => active && setVehicles(Array.isArray(data) ? data : []))
      .catch(() => {});
    apiRequest('/api/geofences')
      .then((data) => active && setGeofences(Array.isArray(data) ? data : []))
      .catch(() => {});
    if (isManager) {
      apiRequest('/api/drivers')
        .then((data) => active && setDrivers(Array.isArray(data) ? data : []))
        .catch(() => {});
    }
    return () => {
      active = false;
    };
  }, [isManager]);

  const buildQueryString = useCallback((tab, filters) => {
    const params = new URLSearchParams();
    if (filters.from) params.set('from', filters.from);
    if (filters.to) params.set('to', filters.to);
    if ((tab === 'trips' || tab === 'utilization') && filters.vehicleId) {
      params.set('vehicleId', filters.vehicleId);
    }
    if (tab === 'trips' && filters.driverId) {
      params.set('driverId', filters.driverId);
    }
    if (tab === 'geofences' && filters.geofenceId) {
      params.set('geofenceId', filters.geofenceId);
    }
    const qs = params.toString();
    return qs ? `?${qs}` : '';
  }, []);

  const loadReport = useCallback(
    async (tab = activeTab, filters = appliedFilters) => {
      setIsLoading(true);
      setErrorMessage('');

      const query = buildQueryString(tab, filters);
      const url = `/api/reports/${tab}${query}`;

      try {
        const data = await apiRequest(url);
        setReportData(data);
      } catch (error) {
        setReportData(null);
        setErrorMessage(
          error instanceof ApiError
            ? error.message
            : 'Unable to load report data. Please try again.'
        );
      } finally {
        setIsLoading(false);
      }
    },
    [activeTab, appliedFilters, buildQueryString]
  );

  useEffect(() => {
    loadReport(activeTab, appliedFilters);
  }, [activeTab, appliedFilters, loadReport]);

  const handleApplyFilters = (event) => {
    event.preventDefault();
    setAppliedFilters({
      from: fromDate,
      to: toDate,
      vehicleId,
      driverId,
      geofenceId,
    });
  };

  const handleClearFilters = () => {
    setFromDate('');
    setToDate('');
    setVehicleId('');
    setDriverId('');
    setGeofenceId('');
    setAppliedFilters({ from: '', to: '', vehicleId: '', driverId: '', geofenceId: '' });
  };

  const handleTabChange = (tabId) => {
    if (tabId === activeTab) return;
    setReportData(null);
    setErrorMessage('');
    setActiveTab(tabId);
  };

  const handleExportCsv = async () => {
    if (isExporting) return;
    const tabMeta = REPORT_TABS.find((t) => t.id === activeTab);
    const query = buildQueryString(activeTab, appliedFilters);
    const exportUrl = `/api/reports/${activeTab}/export${query}`;

    setIsExporting(true);
    setErrorMessage('');
    try {
      await downloadCsvFile(exportUrl, tabMeta?.filename || 'report.csv');
    } catch (error) {
      setErrorMessage(
        error instanceof ApiError
          ? error.message
          : 'Unable to export CSV. Please try again.'
      );
    } finally {
      setIsExporting(false);
    }
  };

  const rows = Array.isArray(reportData?.rows) ? reportData.rows : [];
  const hasFilters = Boolean(fromDate || toDate || vehicleId || driverId || geofenceId);

  return (
    <>
      <PageHeader
        title="Reports"
        description="Operational trip summaries, vehicle utilisation metrics, geofence transition reports, and CSV exports."
        breadcrumbs={[
          { label: 'Control Room', to: '/' },
          { label: 'Monitoring' },
          { label: 'Reports' },
        ]}
        actions={
          <div style={{ display: 'flex', gap: 'var(--space-2)', flexWrap: 'wrap' }}>
            <button
              type="button"
              className="btn btn--secondary"
              onClick={() => loadReport(activeTab, appliedFilters)}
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
            <button
              type="button"
              className="btn btn--primary"
              onClick={handleExportCsv}
              disabled={isExporting || isLoading}
            >
              <Download size={14} strokeWidth={1.75} aria-hidden="true" />
              {isExporting ? 'Exporting…' : 'Export CSV'}
            </button>
          </div>
        }
      />

      {errorMessage && (
        <div className="auth-alert auth-alert--error vehicle-notice" role="alert">
          <div style={{ display: 'flex', alignItems: 'flex-start', gap: 'var(--space-2)' }}>
            <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
            <span>{errorMessage}</span>
          </div>
          <button
            type="button"
            className="btn btn--secondary"
            onClick={() => loadReport(activeTab, appliedFilters)}
          >
            Retry
          </button>
        </div>
      )}

      <section className="panel" aria-labelledby="reports-heading">
        <div className="panel__header">
          <div className="panel__title-group">
            <FileBarChart2 size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
            <h2 id="reports-heading" className="panel__title">
              Operational Reports
            </h2>
          </div>
          <span className="vehicle-toolbar__count">
            {isLoading ? 'Loading…' : `${rows.length} row${rows.length === 1 ? '' : 's'}`}
          </span>
        </div>

        <div className="reports-tabs" role="tablist" aria-label="Report types">
          {REPORT_TABS.map((tab) => (
            <button
              key={tab.id}
              type="button"
              role="tab"
              aria-selected={activeTab === tab.id}
              className={`reports-tab${activeTab === tab.id ? ' reports-tab--active' : ''}`}
              onClick={() => handleTabChange(tab.id)}
            >
              {tab.label}
            </button>
          ))}
        </div>

        <form className="trips-filter-bar" onSubmit={handleApplyFilters}>
          <div className="trips-filter-bar__fields">
            <div className="trips-filter-field">
              <label htmlFor="report-from-date" className="trips-filter-field__label">
                From Date
              </label>
              <input
                id="report-from-date"
                type="date"
                className="vehicle-filter-select"
                value={fromDate}
                onChange={(e) => setFromDate(e.target.value)}
              />
            </div>

            <div className="trips-filter-field">
              <label htmlFor="report-to-date" className="trips-filter-field__label">
                To Date
              </label>
              <input
                id="report-to-date"
                type="date"
                className="vehicle-filter-select"
                value={toDate}
                onChange={(e) => setToDate(e.target.value)}
              />
            </div>

            {(activeTab === 'trips' || activeTab === 'utilization') && (
              <div className="trips-filter-field">
                <label htmlFor="report-vehicle-filter" className="trips-filter-field__label">
                  Vehicle
                </label>
                <select
                  id="report-vehicle-filter"
                  className="vehicle-filter-select"
                  value={vehicleId}
                  onChange={(e) => setVehicleId(e.target.value)}
                >
                  <option value="">All vehicles</option>
                  {vehicles.map((v) => (
                    <option key={v.id} value={v.id}>
                      {v.registrationNumber}
                    </option>
                  ))}
                </select>
              </div>
            )}

            {activeTab === 'trips' && isManager && (
              <div className="trips-filter-field">
                <label htmlFor="report-driver-filter" className="trips-filter-field__label">
                  Driver
                </label>
                <select
                  id="report-driver-filter"
                  className="vehicle-filter-select"
                  value={driverId}
                  onChange={(e) => setDriverId(e.target.value)}
                >
                  <option value="">All drivers</option>
                  {drivers.map((d) => (
                    <option key={d.id} value={d.id}>
                      {d.fullName}
                    </option>
                  ))}
                </select>
              </div>
            )}

            {activeTab === 'geofences' && (
              <div className="trips-filter-field">
                <label htmlFor="report-geofence-filter" className="trips-filter-field__label">
                  Geofence
                </label>
                <select
                  id="report-geofence-filter"
                  className="vehicle-filter-select"
                  value={geofenceId}
                  onChange={(e) => setGeofenceId(e.target.value)}
                >
                  <option value="">All geofences</option>
                  {geofences.map((g) => (
                    <option key={g.id} value={g.id}>
                      {g.name}
                    </option>
                  ))}
                </select>
              </div>
            )}

            <button type="submit" className="btn btn--primary" disabled={isLoading}>
              Apply
            </button>
            {hasFilters && (
              <button type="button" className="btn btn--secondary" onClick={handleClearFilters}>
                Clear
              </button>
            )}
          </div>
        </form>

        {/* Summary Metrics Strip */}
        {!isLoading && reportData && activeTab === 'trips' && reportData.summary && (
          <div className="reports-summary-strip">
            <div className="meta-item">
              <dt className="meta-item__label">Total Trips</dt>
              <dd className="meta-item__value mono">{reportData.summary.tripCount}</dd>
            </div>
            <div className="meta-item">
              <dt className="meta-item__label">Total Distance</dt>
              <dd className="meta-item__value mono">
                {formatDistance(reportData.summary.totalDistanceKm)}
              </dd>
            </div>
            <div className="meta-item">
              <dt className="meta-item__label">Total Duration</dt>
              <dd className="meta-item__value mono">
                {formatDuration(reportData.summary.totalDurationSeconds)}
              </dd>
            </div>
            <div className="meta-item">
              <dt className="meta-item__label">In Progress</dt>
              <dd className="meta-item__value mono">{reportData.summary.inProgressCount}</dd>
            </div>
            <div className="meta-item">
              <dt className="meta-item__label">Completed</dt>
              <dd className="meta-item__value mono">{reportData.summary.completedCount}</dd>
            </div>
          </div>
        )}

        {!isLoading && reportData && activeTab === 'geofences' && (
          <div className="reports-summary-strip">
            <div className="meta-item">
              <dt className="meta-item__label">Total ENTER Events</dt>
              <dd className="meta-item__value mono">{reportData.totalEnter}</dd>
            </div>
            <div className="meta-item">
              <dt className="meta-item__label">Total EXIT Events</dt>
              <dd className="meta-item__value mono">{reportData.totalExit}</dd>
            </div>
            <div className="meta-item">
              <dt className="meta-item__label">Total Transitions</dt>
              <dd className="meta-item__value mono">
                {(reportData.totalEnter ?? 0) + (reportData.totalExit ?? 0)}
              </dd>
            </div>
          </div>
        )}

        {/* Table Body */}
        {isLoading ? (
          <div className="panel__body">
            <div className="empty-region" role="status" aria-live="polite">
              <LoaderCircle size={22} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
              <h3 className="empty-region__title">Generating report</h3>
              <p className="empty-region__text">Aggregating persisted fleet records.</p>
            </div>
          </div>
        ) : rows.length === 0 ? (
          <div className="panel__body">
            <div className="empty-region">
              <FileBarChart2 size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
              <h3 className="empty-region__title">No report rows found</h3>
              <p className="empty-region__text">
                Try adjusting the date range or clearing filters to view available records.
              </p>
            </div>
          </div>
        ) : activeTab === 'trips' ? (
          <div className="vehicle-table-wrap">
            <table className="vehicle-table">
              <thead>
                <tr>
                  <th scope="col">Vehicle</th>
                  <th scope="col">Driver</th>
                  <th scope="col">Start Time</th>
                  <th scope="col">End Time</th>
                  <th scope="col">Duration</th>
                  <th scope="col">Distance</th>
                  <th scope="col">Points</th>
                  <th scope="col">Status</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((trip) => (
                  <tr key={trip.tripId}>
                    <td className="vehicle-table__reg">{trip.vehicleRegistrationNumber}</td>
                    <td>{trip.driverName}</td>
                    <td>{formatDateTime(trip.startTime)}</td>
                    <td>{formatDateTime(trip.endTime)}</td>
                    <td className="mono">{formatDuration(trip.durationSeconds)}</td>
                    <td className="mono">{formatDistance(trip.distanceKm)}</td>
                    <td className="mono">{trip.pointCount}</td>
                    <td>
                      <span
                        className={`status-badge ${
                          trip.status === 'IN_PROGRESS'
                            ? 'status-badge--accent'
                            : 'status-badge--neutral'
                        }`}
                      >
                        {trip.status === 'IN_PROGRESS' ? 'In Progress' : 'Completed'}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : activeTab === 'utilization' ? (
          <div className="vehicle-table-wrap">
            <table className="vehicle-table">
              <thead>
                <tr>
                  <th scope="col">Vehicle</th>
                  <th scope="col">Status</th>
                  <th scope="col">Trips</th>
                  <th scope="col">Total Distance</th>
                  <th scope="col">Total Duration</th>
                  <th scope="col">GPS Points</th>
                  <th scope="col">Last GPS Recorded</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={row.vehicleId}>
                    <td className="vehicle-table__reg">{row.registrationNumber}</td>
                    <td>
                      <span
                        className={`status-badge ${
                          row.status === 'ACTIVE'
                            ? 'status-badge--accent'
                            : row.status === 'MAINTENANCE'
                              ? 'status-badge--warning'
                              : 'status-badge--neutral'
                        }`}
                      >
                        {row.status}
                      </span>
                    </td>
                    <td className="mono">{row.tripCount}</td>
                    <td className="mono">{formatDistance(row.totalDistanceKm)}</td>
                    <td className="mono">{formatDuration(row.totalDurationSeconds)}</td>
                    <td className="mono">{row.gpsPointCount}</td>
                    <td>{formatDateTime(row.lastRecordedAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <div className="vehicle-table-wrap">
            <table className="vehicle-table">
              <thead>
                <tr>
                  <th scope="col">Geofence</th>
                  <th scope="col">Status</th>
                  <th scope="col">ENTER Count</th>
                  <th scope="col">EXIT Count</th>
                  <th scope="col">Total Events</th>
                  <th scope="col">Last Event At</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={row.geofenceId}>
                    <td className="vehicle-table__reg">{row.geofenceName}</td>
                    <td>
                      <span
                        className={`status-badge ${
                          row.status === 'ACTIVE' ? 'status-badge--accent' : 'status-badge--neutral'
                        }`}
                      >
                        {row.status}
                      </span>
                    </td>
                    <td className="mono">{row.enterCount}</td>
                    <td className="mono">{row.exitCount}</td>
                    <td className="mono">{row.totalEvents}</td>
                    <td>{formatDateTime(row.lastEventAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </>
  );
}
