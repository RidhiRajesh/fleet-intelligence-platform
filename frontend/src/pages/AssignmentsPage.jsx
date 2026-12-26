import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  AlertCircle,
  Link2,
  LoaderCircle,
  Plus,
  Search,
  Unlink,
  X,
} from 'lucide-react';
import { PageHeader } from '../components/layout/PageHeader.jsx';
import { useAuth } from '../context/AuthContext.jsx';
import { ApiError, apiRequest } from '../services/api.js';

const STATUS_BADGE_CLASS = {
  ACTIVE: 'status-badge--accent',
  ENDED: 'status-badge--neutral',
};

function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return date.toLocaleString();
}

export function AssignmentsPage() {
  const { role } = useAuth();
  const isManager = role === 'MANAGER';
  const isDriver = role === 'DRIVER';

  const [assignments, setAssignments] = useState([]);
  const [drivers, setDrivers] = useState([]);
  const [vehicles, setVehicles] = useState([]);
  const [currentDriverAssignment, setCurrentDriverAssignment] = useState(null);

  const [isLoading, setIsLoading] = useState(true);
  const [pageError, setPageError] = useState('');

  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState('ACTIVE');

  const [isAssignOpen, setIsAssignOpen] = useState(false);
  const [selectedDriverId, setSelectedDriverId] = useState('');
  const [selectedVehicleId, setSelectedVehicleId] = useState('');
  const [assignError, setAssignError] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);

  const [endTarget, setEndTarget] = useState(null);
  const [endError, setEndError] = useState('');
  const [isEnding, setIsEnding] = useState(false);

  const loadData = useCallback(async () => {
    setIsLoading(true);
    setPageError('');
    try {
      const assignmentData = await apiRequest('/api/assignments');
      setAssignments(Array.isArray(assignmentData) ? assignmentData : []);

      if (isDriver) {
        const active = await apiRequest('/api/drivers/me/assignment');
        setCurrentDriverAssignment(active || null);
      } else if (isManager) {
        const [driverData, vehicleData] = await Promise.all([
          apiRequest('/api/drivers'),
          apiRequest('/api/vehicles'),
        ]);
        setDrivers(Array.isArray(driverData) ? driverData : []);
        setVehicles(Array.isArray(vehicleData) ? vehicleData : []);
      }
    } catch (error) {
      setPageError(
        error instanceof ApiError
          ? error.message
          : 'Unable to load assignments. Please try again.'
      );
    } finally {
      setIsLoading(false);
    }
  }, [isDriver, isManager]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const activeDriverIds = useMemo(() => {
    return new Set(
      assignments.filter((a) => a.status === 'ACTIVE').map((a) => a.driverId)
    );
  }, [assignments]);

  const activeVehicleIds = useMemo(() => {
    return new Set(
      assignments.filter((a) => a.status === 'ACTIVE').map((a) => a.vehicleId)
    );
  }, [assignments]);

  const availableDrivers = useMemo(
    () => drivers.filter((d) => d.status === 'ACTIVE' && !activeDriverIds.has(d.id)),
    [drivers, activeDriverIds]
  );

  const availableVehicles = useMemo(
    () => vehicles.filter((v) => v.status === 'ACTIVE' && !activeVehicleIds.has(v.id)),
    [vehicles, activeVehicleIds]
  );

  const filteredAssignments = useMemo(() => {
    const query = searchQuery.trim().toLowerCase();
    return assignments.filter((item) => {
      if (statusFilter !== 'ALL' && item.status !== statusFilter) {
        return false;
      }
      if (!query) {
        return true;
      }
      return [
        item.driverName,
        item.driverEmail,
        item.driverLicenseNumber,
        item.vehicleRegistrationNumber,
        item.vehicleMake,
        item.vehicleModel,
      ]
        .filter(Boolean)
        .some((value) => value.toLowerCase().includes(query));
    });
  }, [assignments, searchQuery, statusFilter]);

  const openAssignDialog = () => {
    setSelectedDriverId(availableDrivers[0]?.id ? String(availableDrivers[0].id) : '');
    setSelectedVehicleId(availableVehicles[0]?.id ? String(availableVehicles[0].id) : '');
    setAssignError('');
    setIsAssignOpen(true);
  };

  const handleAssignSubmit = async (event) => {
    event.preventDefault();
    setAssignError('');

    if (!selectedDriverId || !selectedVehicleId) {
      setAssignError('Select both an available driver and an available vehicle.');
      return;
    }

    setIsSubmitting(true);
    try {
      const created = await apiRequest('/api/assignments', {
        method: 'POST',
        body: {
          driverId: Number(selectedDriverId),
          vehicleId: Number(selectedVehicleId),
        },
      });
      setAssignments((prev) => [created, ...prev]);
      setIsAssignOpen(false);
    } catch (error) {
      setAssignError(
        error instanceof ApiError
          ? error.message
          : 'Unable to create assignment. Please try again.'
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleConfirmEnd = async () => {
    if (!endTarget) return;
    setEndError('');
    setIsEnding(true);
    try {
      const ended = await apiRequest(`/api/assignments/${endTarget.id}/end`, {
        method: 'PATCH',
      });
      setAssignments((prev) => prev.map((item) => (item.id === ended.id ? ended : item)));
      setEndTarget(null);
    } catch (error) {
      setEndError(
        error instanceof ApiError
          ? error.message
          : 'Unable to end assignment. Please try again.'
      );
    } finally {
      setIsEnding(false);
    }
  };

  return (
    <>
      <PageHeader
        title="Assignments"
        description={
          isDriver
            ? 'Your current active vehicle assignment and personal assignment history.'
            : 'Manage active vehicle–driver assignments and preserve historical records.'
        }
        breadcrumbs={[
          { label: 'Control Room', to: '/' },
          { label: 'Fleet Registry' },
          { label: 'Assignments' },
        ]}
        actions={
          isManager ? (
            <button type="button" className="btn btn--primary" onClick={openAssignDialog}>
              <Plus size={15} strokeWidth={2} aria-hidden="true" />
              Assign Vehicle
            </button>
          ) : (
            <span className="status-badge status-badge--neutral">
              {isDriver ? 'Driver View' : 'Read Only'}
            </span>
          )
        }
      />

      {pageError && (
        <div className="auth-alert auth-alert--error vehicle-notice" role="alert">
          <div style={{ display: 'flex', alignItems: 'flex-start', gap: 'var(--space-2)' }}>
            <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
            <span>{pageError}</span>
          </div>
          <button type="button" className="btn btn--secondary" onClick={loadData}>
            Retry
          </button>
        </div>
      )}

      {isDriver && !isLoading && (
        <section className="panel" aria-labelledby="driver-current-assignment-heading">
          <div className="panel__header">
            <div className="panel__title-group">
              <Link2 size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
              <h2 id="driver-current-assignment-heading" className="panel__title">
                Current Active Assignment
              </h2>
            </div>
            <span className={`status-badge ${currentDriverAssignment ? 'status-badge--accent' : 'status-badge--neutral'}`}>
              {currentDriverAssignment ? 'ACTIVE' : 'UNASSIGNED'}
            </span>
          </div>
          <div className="panel__body">
            {currentDriverAssignment ? (
              <dl className="vehicle-detail-grid">
                <div className="meta-item">
                  <dt className="meta-item__label">Vehicle Registration</dt>
                  <dd className="meta-item__value mono">{currentDriverAssignment.vehicleRegistrationNumber}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Vehicle</dt>
                  <dd className="meta-item__value">
                    {currentDriverAssignment.vehicleMake} {currentDriverAssignment.vehicleModel} ({currentDriverAssignment.vehicleType})
                  </dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Assigned At</dt>
                  <dd className="meta-item__value">{formatDateTime(currentDriverAssignment.assignedAt)}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Vehicle Status</dt>
                  <dd className="meta-item__value">{currentDriverAssignment.vehicleStatus}</dd>
                </div>
              </dl>
            ) : (
              <p className="page-header__description">
                You do not currently have an active vehicle assignment.
              </p>
            )}
          </div>
        </section>
      )}

      <section className="panel" aria-labelledby="assignments-list-heading">
        <div className="vehicle-toolbar">
          <div className="vehicle-toolbar__controls">
            <h2 id="assignments-list-heading" className="sr-only">
              Assignments List
            </h2>
            <div className="vehicle-search">
              <Search size={15} strokeWidth={1.75} className="vehicle-search__icon" aria-hidden="true" />
              <input
                type="search"
                className="vehicle-search__input"
                placeholder="Search driver, license, or vehicle"
                value={searchQuery}
                onChange={(event) => setSearchQuery(event.target.value)}
                aria-label="Search assignments"
              />
            </div>
            <select
              className="vehicle-filter-select"
              value={statusFilter}
              onChange={(event) => setStatusFilter(event.target.value)}
              aria-label="Filter by assignment status"
            >
              <option value="ACTIVE">Active only</option>
              <option value="ENDED">Ended history</option>
              <option value="ALL">All assignments</option>
            </select>
          </div>
          <span className="vehicle-toolbar__count">
            {isLoading
              ? 'Loading…'
              : `${filteredAssignments.length} assignment${filteredAssignments.length === 1 ? '' : 's'}`}
          </span>
        </div>

        {isLoading ? (
          <div className="panel__body">
            <div className="empty-region" role="status" aria-live="polite">
              <LoaderCircle size={22} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
              <h3 className="empty-region__title">Loading assignments</h3>
              <p className="empty-region__text">Fetching assignment records from the server.</p>
            </div>
          </div>
        ) : filteredAssignments.length === 0 ? (
          <div className="panel__body">
            <div className="empty-region">
              <Link2 size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
              <h3 className="empty-region__title">No assignments found</h3>
              <p className="empty-region__text">
                {assignments.length === 0
                  ? isManager
                    ? 'Assign an active driver to an active vehicle to create your first assignment.'
                    : 'No assignment records are available for your account.'
                  : 'No assignments match your current search or status filter.'}
              </p>
              {isManager && assignments.length === 0 && (
                <button
                  type="button"
                  className="btn btn--primary"
                  onClick={openAssignDialog}
                  style={{ marginTop: 'var(--space-2)' }}
                >
                  <Plus size={15} strokeWidth={2} aria-hidden="true" />
                  Assign Vehicle
                </button>
              )}
            </div>
          </div>
        ) : (
          <div className="vehicle-table-wrap">
            <table className="vehicle-table">
              <thead>
                <tr>
                  <th scope="col">Driver</th>
                  <th scope="col">Vehicle</th>
                  <th scope="col">Assigned At</th>
                  <th scope="col">Ended At</th>
                  <th scope="col">Status</th>
                  {isManager && <th scope="col" className="vehicle-table__actions-col">Actions</th>}
                </tr>
              </thead>
              <tbody>
                {filteredAssignments.map((item) => (
                  <tr key={item.id}>
                    <td>
                      <div>{item.driverName}</div>
                      <div className="vehicle-table__sub">{item.driverEmail}</div>
                    </td>
                    <td>
                      <div className="vehicle-table__reg">{item.vehicleRegistrationNumber}</div>
                      <div className="vehicle-table__sub">
                        {item.vehicleMake} {item.vehicleModel}
                      </div>
                    </td>
                    <td>{formatDateTime(item.assignedAt)}</td>
                    <td>{formatDateTime(item.endedAt)}</td>
                    <td>
                      <span className={`status-badge ${STATUS_BADGE_CLASS[item.status] ?? 'status-badge--neutral'}`}>
                        {item.status}
                      </span>
                    </td>
                    {isManager && (
                      <td className="vehicle-table__actions-col">
                        {item.status === 'ACTIVE' ? (
                          <button
                            type="button"
                            className="icon-btn icon-btn--danger"
                            onClick={() => {
                              setEndError('');
                              setEndTarget(item);
                            }}
                            aria-label={`End assignment for ${item.driverName} and ${item.vehicleRegistrationNumber}`}
                            title="End assignment"
                          >
                            <Unlink size={15} strokeWidth={1.75} aria-hidden="true" />
                          </button>
                        ) : (
                          <span className="vehicle-table__sub">—</span>
                        )}
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {/* Assign Vehicle Dialog */}
      {isAssignOpen && (
        <div className="dialog-backdrop" role="presentation" onClick={() => !isSubmitting && setIsAssignOpen(false)}>
          <div
            className="dialog-card dialog-card--narrow"
            role="dialog"
            aria-modal="true"
            aria-labelledby="assign-dialog-title"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="dialog-card__header">
              <h2 id="assign-dialog-title" className="dialog-card__title">
                Assign Vehicle to Driver
              </h2>
              <button
                type="button"
                className="icon-btn"
                onClick={() => setIsAssignOpen(false)}
                aria-label="Close dialog"
                disabled={isSubmitting}
              >
                <X size={18} strokeWidth={1.75} aria-hidden="true" />
              </button>
            </div>

            <form onSubmit={handleAssignSubmit}>
              <div className="dialog-card__body">
                {assignError && (
                  <div className="auth-alert auth-alert--error" role="alert">
                    <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
                    <span>{assignError}</span>
                  </div>
                )}

                <div className="form-field">
                  <label htmlFor="assign-driver" className="form-field__label">
                    Available Driver *
                  </label>
                  <select
                    id="assign-driver"
                    className="form-field__input"
                    value={selectedDriverId}
                    onChange={(event) => setSelectedDriverId(event.target.value)}
                    disabled={isSubmitting || availableDrivers.length === 0}
                  >
                    {availableDrivers.length === 0 ? (
                      <option value="">No available active drivers</option>
                    ) : (
                      availableDrivers.map((driver) => (
                        <option key={driver.id} value={driver.id}>
                          {driver.fullName} ({driver.licenseNumber})
                        </option>
                      ))
                    )}
                  </select>
                </div>

                <div className="form-field">
                  <label htmlFor="assign-vehicle" className="form-field__label">
                    Available Vehicle *
                  </label>
                  <select
                    id="assign-vehicle"
                    className="form-field__input"
                    value={selectedVehicleId}
                    onChange={(event) => setSelectedVehicleId(event.target.value)}
                    disabled={isSubmitting || availableVehicles.length === 0}
                  >
                    {availableVehicles.length === 0 ? (
                      <option value="">No available active vehicles</option>
                    ) : (
                      availableVehicles.map((vehicle) => (
                        <option key={vehicle.id} value={vehicle.id}>
                          {vehicle.registrationNumber} — {vehicle.make} {vehicle.model}
                        </option>
                      ))
                    )}
                  </select>
                </div>
              </div>

              <div className="dialog-card__footer">
                <button
                  type="button"
                  className="btn btn--secondary"
                  onClick={() => setIsAssignOpen(false)}
                  disabled={isSubmitting}
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="btn btn--primary"
                  disabled={
                    isSubmitting ||
                    availableDrivers.length === 0 ||
                    availableVehicles.length === 0
                  }
                >
                  {isSubmitting && (
                    <LoaderCircle size={14} strokeWidth={2} className="vehicle-spinner" aria-hidden="true" />
                  )}
                  Assign Vehicle
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* End Assignment Confirmation Dialog */}
      {endTarget && (
        <div className="dialog-backdrop" role="presentation" onClick={() => !isEnding && setEndTarget(null)}>
          <div
            className="dialog-card dialog-card--narrow"
            role="alertdialog"
            aria-modal="true"
            aria-labelledby="end-assignment-title"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="dialog-card__header">
              <h2 id="end-assignment-title" className="dialog-card__title">
                End Assignment
              </h2>
              <button
                type="button"
                className="icon-btn"
                onClick={() => setEndTarget(null)}
                aria-label="Close confirmation"
                disabled={isEnding}
              >
                <X size={18} strokeWidth={1.75} aria-hidden="true" />
              </button>
            </div>

            <div className="dialog-card__body">
              {endError && (
                <div className="auth-alert auth-alert--error" role="alert">
                  <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
                  <span>{endError}</span>
                </div>
              )}
              <p className="page-header__description">
                End the active assignment between <strong>{endTarget.driverName}</strong> and{' '}
                <strong className="mono">{endTarget.vehicleRegistrationNumber}</strong>? The record
                will be preserved in assignment history.
              </p>
            </div>

            <div className="dialog-card__footer">
              <button
                type="button"
                className="btn btn--secondary"
                onClick={() => setEndTarget(null)}
                disabled={isEnding}
              >
                Cancel
              </button>
              <button
                type="button"
                className="btn btn--danger"
                onClick={handleConfirmEnd}
                disabled={isEnding}
              >
                {isEnding && (
                  <LoaderCircle size={14} strokeWidth={2} className="vehicle-spinner" aria-hidden="true" />
                )}
                End Assignment
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
