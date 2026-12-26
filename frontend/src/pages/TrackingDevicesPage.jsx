import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  AlertCircle,
  CheckCircle2,
  Cpu,
  Link2,
  LoaderCircle,
  Plus,
  Power,
  RefreshCw,
  Search,
  Unlink2,
  X,
} from 'lucide-react';
import { PageHeader } from '../components/layout/PageHeader.jsx';
import { ApiError, apiRequest } from '../services/api.js';

const EMPTY_CREATE_FORM = {
  deviceIdentifier: '',
  vehicleId: '',
  status: 'ACTIVE',
};

function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return date.toLocaleString();
}

export function TrackingDevicesPage() {
  const [devices, setDevices] = useState([]);
  const [vehicles, setVehicles] = useState([]);
  const [isLoading, setIsLoading] = useState(true);
  const [pageError, setPageError] = useState('');
  const [successMessage, setSuccessMessage] = useState('');

  // Search & filter
  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState('');

  // Register device modal
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [createForm, setCreateForm] = useState(EMPTY_CREATE_FORM);
  const [createErrors, setCreateErrors] = useState({});
  const [createErrorMessage, setCreateErrorMessage] = useState('');
  const [isCreating, setIsCreating] = useState(false);

  // Attach / reassign vehicle modal
  const [attachTarget, setAttachTarget] = useState(null);
  const [attachVehicleId, setAttachVehicleId] = useState('');
  const [attachErrorMessage, setAttachErrorMessage] = useState('');
  const [isAttaching, setIsAttaching] = useState(false);

  // Per-row action state
  const [busyId, setBusyId] = useState(null);

  const loadData = useCallback(async () => {
    setIsLoading(true);
    setPageError('');
    try {
      const [devicesData, vehiclesData] = await Promise.all([
        apiRequest('/api/tracking-devices'),
        apiRequest('/api/vehicles'),
      ]);
      setDevices(Array.isArray(devicesData) ? devicesData : []);
      setVehicles(Array.isArray(vehiclesData) ? vehiclesData : []);
    } catch (error) {
      setPageError(
        error instanceof ApiError
          ? error.message
          : 'Unable to load tracking devices. Please try again.'
      );
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    loadData();
  }, [loadData]);

  // Map vehicleId -> deviceIdentifier for clear "already attached" labeling
  const attachedByVehicleId = useMemo(() => {
    const map = new Map();
    devices.forEach((device) => {
      if (device.vehicleId != null) {
        map.set(device.vehicleId, device);
      }
    });
    return map;
  }, [devices]);

  const filteredDevices = useMemo(() => {
    const query = searchQuery.trim().toLowerCase();
    return devices.filter((device) => {
      if (statusFilter && device.status !== statusFilter) {
        return false;
      }
      if (!query) {
        return true;
      }
      const idMatch = (device.deviceIdentifier || '').toLowerCase().includes(query);
      const vehMatch = (device.vehicleRegistrationNumber || '').toLowerCase().includes(query);
      return idMatch || vehMatch;
    });
  }, [devices, searchQuery, statusFilter]);

  const openCreateModal = () => {
    setCreateForm(EMPTY_CREATE_FORM);
    setCreateErrors({});
    setCreateErrorMessage('');
    setSuccessMessage('');
    setIsCreateOpen(true);
  };

  const closeCreateModal = () => {
    if (isCreating) return;
    setIsCreateOpen(false);
    setCreateForm(EMPTY_CREATE_FORM);
    setCreateErrors({});
    setCreateErrorMessage('');
  };

  const handleCreateSubmit = async (event) => {
    event.preventDefault();
    const errors = {};
    const trimmedIdentifier = createForm.deviceIdentifier.trim();
    if (!trimmedIdentifier) {
      errors.deviceIdentifier = 'Device identifier is required.';
    } else if (trimmedIdentifier.length > 100) {
      errors.deviceIdentifier = 'Device identifier must not exceed 100 characters.';
    }
    if (createForm.status !== 'ACTIVE' && createForm.status !== 'INACTIVE') {
      errors.status = 'Status must be ACTIVE or INACTIVE.';
    }
    if (Object.keys(errors).length > 0) {
      setCreateErrors(errors);
      setCreateErrorMessage('Please fix the highlighted fields.');
      return;
    }

    setIsCreating(true);
    setCreateErrors({});
    setCreateErrorMessage('');

    const payload = {
      deviceIdentifier: trimmedIdentifier,
      vehicleId: createForm.vehicleId ? Number(createForm.vehicleId) : null,
      status: createForm.status,
    };

    try {
      const created = await apiRequest('/api/tracking-devices', {
        method: 'POST',
        body: payload,
      });
      await loadData();
      setIsCreateOpen(false);
      setCreateForm(EMPTY_CREATE_FORM);
      setSuccessMessage(`Registered tracking device ${created.deviceIdentifier}.`);
    } catch (error) {
      if (error instanceof ApiError) {
        setCreateErrorMessage(error.message);
        if (error.body?.fieldErrors && typeof error.body.fieldErrors === 'object') {
          setCreateErrors(error.body.fieldErrors);
        }
      } else {
        setCreateErrorMessage('Unable to register tracking device. Please try again.');
      }
    } finally {
      setIsCreating(false);
    }
  };

  const openAttachModal = (device) => {
    setAttachTarget(device);
    setAttachVehicleId(device.vehicleId != null ? String(device.vehicleId) : '');
    setAttachErrorMessage('');
    setSuccessMessage('');
  };

  const closeAttachModal = () => {
    if (isAttaching) return;
    setAttachTarget(null);
    setAttachVehicleId('');
    setAttachErrorMessage('');
  };

  const handleAttachSubmit = async (event) => {
    event.preventDefault();
    if (!attachTarget) return;

    setIsAttaching(true);
    setAttachErrorMessage('');

    const payload = {
      vehicleId: attachVehicleId ? Number(attachVehicleId) : null,
    };

    try {
      const updated = await apiRequest(`/api/tracking-devices/${attachTarget.id}/vehicle`, {
        method: 'PATCH',
        body: payload,
      });
      await loadData();
      setAttachTarget(null);
      setAttachVehicleId('');
      setSuccessMessage(
        updated.vehicleRegistrationNumber
          ? `Attached ${updated.deviceIdentifier} to ${updated.vehicleRegistrationNumber}.`
          : `Detached ${updated.deviceIdentifier} from its vehicle.`
      );
    } catch (error) {
      setAttachErrorMessage(
        error instanceof ApiError
          ? error.message
          : 'Unable to update vehicle attachment. Please try again.'
      );
    } finally {
      setIsAttaching(false);
    }
  };

  const handleDetach = async (device) => {
    if (busyId != null) return;
    setBusyId(device.id);
    setPageError('');
    setSuccessMessage('');

    try {
      const updated = await apiRequest(`/api/tracking-devices/${device.id}/vehicle`, {
        method: 'PATCH',
        body: { vehicleId: null },
      });
      await loadData();
      setSuccessMessage(`Detached ${updated.deviceIdentifier} from its vehicle.`);
    } catch (error) {
      setPageError(
        error instanceof ApiError
          ? error.message
          : 'Unable to detach tracking device. Please try again.'
      );
    } finally {
      setBusyId(null);
    }
  };

  const handleToggleStatus = async (device) => {
    if (busyId != null) return;
    const nextStatus = device.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    setBusyId(device.id);
    setPageError('');
    setSuccessMessage('');

    try {
      const updated = await apiRequest(`/api/tracking-devices/${device.id}/status`, {
        method: 'PATCH',
        body: { status: nextStatus },
      });
      await loadData();
      setSuccessMessage(`Marked ${updated.deviceIdentifier} as ${updated.status}.`);
    } catch (error) {
      setPageError(
        error instanceof ApiError
          ? error.message
          : 'Unable to update tracking device status. Please try again.'
      );
    } finally {
      setBusyId(null);
    }
  };

  return (
    <>
      <PageHeader
        title="Tracking Devices"
        description="Register GPS tracking device identifiers, link them to vehicles, and manage active status. The built-in GPS simulator operates independently of these records."
        breadcrumbs={[
          { label: 'Control Room', to: '/' },
          { label: 'Fleet Registry' },
          { label: 'Tracking Devices' },
        ]}
        actions={
          <div style={{ display: 'flex', gap: 'var(--space-2)' }}>
            <button
              type="button"
              className="btn btn--secondary"
              onClick={loadData}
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
              onClick={openCreateModal}
            >
              <Plus size={14} strokeWidth={2} aria-hidden="true" />
              Register Device
            </button>
          </div>
        }
      />

      {successMessage && (
        <div
          className="auth-alert vehicle-notice"
          role="status"
          style={{
            backgroundColor: 'var(--color-teal-50)',
            borderColor: 'var(--color-teal-100)',
            color: 'var(--color-teal-700)',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 'var(--space-2)' }}>
            <CheckCircle2 size={16} strokeWidth={1.75} aria-hidden="true" />
            <span>{successMessage}</span>
          </div>
          <button
            type="button"
            className="icon-btn"
            onClick={() => setSuccessMessage('')}
            aria-label="Dismiss notification"
          >
            <X size={16} strokeWidth={1.75} aria-hidden="true" />
          </button>
        </div>
      )}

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

      <section className="panel" aria-labelledby="devices-list-heading">
        <div className="vehicle-toolbar">
          <h2 id="devices-list-heading" className="sr-only">
            Registered Tracking Devices
          </h2>
          <div className="vehicle-toolbar__filters">
            <div className="vehicle-search">
              <Search size={15} strokeWidth={1.75} className="vehicle-search__icon" aria-hidden="true" />
              <input
                type="search"
                className="vehicle-search__input"
                placeholder="Search identifier or vehicle"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                aria-label="Search tracking devices"
              />
            </div>
            <select
              className="vehicle-filter-select"
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
              aria-label="Filter by status"
            >
              <option value="">All statuses</option>
              <option value="ACTIVE">Active</option>
              <option value="INACTIVE">Inactive</option>
            </select>
          </div>
          <span className="vehicle-toolbar__count">
            {isLoading
              ? 'Loading…'
              : `${filteredDevices.length} device${filteredDevices.length === 1 ? '' : 's'}`}
          </span>
        </div>

        {isLoading ? (
          <div className="panel__body">
            <div className="empty-region" role="status" aria-live="polite">
              <LoaderCircle size={22} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
              <h3 className="empty-region__title">Loading tracking devices</h3>
              <p className="empty-region__text">Fetching registered GPS hardware identifiers.</p>
            </div>
          </div>
        ) : filteredDevices.length === 0 ? (
          <div className="panel__body">
            <div className="empty-region">
              <Cpu size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
              <h3 className="empty-region__title">No tracking devices found</h3>
              <p className="empty-region__text">
                {devices.length === 0
                  ? 'Click "Register Device" to add a tracking device identifier.'
                  : 'No devices match your current search or status filter.'}
              </p>
            </div>
          </div>
        ) : (
          <div className="vehicle-table-wrap">
            <table className="vehicle-table">
              <thead>
                <tr>
                  <th scope="col">Device Identifier</th>
                  <th scope="col">Attached Vehicle</th>
                  <th scope="col">Status</th>
                  <th scope="col">Registered</th>
                  <th scope="col" className="vehicle-table__actions-col">Actions</th>
                </tr>
              </thead>
              <tbody>
                {filteredDevices.map((device) => {
                  const isActive = device.status === 'ACTIVE';
                  const isBusy = busyId === device.id;
                  return (
                    <tr key={device.id}>
                      <td className="vehicle-table__reg mono">{device.deviceIdentifier}</td>
                      <td>
                        {device.vehicleRegistrationNumber ? (
                          <span className="vehicle-table__reg">{device.vehicleRegistrationNumber}</span>
                        ) : (
                          <span className="vehicle-table__sub">Unattached</span>
                        )}
                      </td>
                      <td>
                        <span
                          className={`status-badge ${
                            isActive ? 'status-badge--accent' : 'status-badge--neutral'
                          }`}
                        >
                          {isActive ? 'Active' : 'Inactive'}
                        </span>
                      </td>
                      <td>{formatDateTime(device.createdAt)}</td>
                      <td className="vehicle-table__actions-col">
                        <div className="geofences-actions-cell">
                          <button
                            type="button"
                            className="btn btn--secondary"
                            onClick={() => openAttachModal(device)}
                            disabled={isBusy}
                          >
                            <Link2 size={13} strokeWidth={1.75} aria-hidden="true" />
                            {device.vehicleId != null ? 'Reassign' : 'Attach'}
                          </button>
                          {device.vehicleId != null && (
                            <button
                              type="button"
                              className="btn btn--secondary"
                              onClick={() => handleDetach(device)}
                              disabled={isBusy}
                            >
                              <Unlink2 size={13} strokeWidth={1.75} aria-hidden="true" />
                              Detach
                            </button>
                          )}
                          <button
                            type="button"
                            className="btn btn--secondary"
                            onClick={() => handleToggleStatus(device)}
                            disabled={isBusy}
                          >
                            <Power size={13} strokeWidth={1.75} aria-hidden="true" />
                            {isActive ? 'Deactivate' : 'Activate'}
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {/* Register Device Modal */}
      {isCreateOpen && (
        <div
          className="modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-labelledby="create-device-modal-title"
          onClick={(e) => {
            if (e.target === e.currentTarget) closeCreateModal();
          }}
        >
          <div className="modal-panel">
            <div className="modal-panel__header">
              <h2 id="create-device-modal-title" className="modal-panel__title">
                Register Tracking Device
              </h2>
              <button
                type="button"
                className="icon-btn"
                onClick={closeCreateModal}
                aria-label="Close modal"
                disabled={isCreating}
              >
                <X size={18} strokeWidth={1.75} aria-hidden="true" />
              </button>
            </div>

            <form className="modal-panel__body" onSubmit={handleCreateSubmit} noValidate>
              {createErrorMessage && (
                <div className="auth-alert auth-alert--error" role="alert">
                  <AlertCircle size={15} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
                  <span>{createErrorMessage}</span>
                </div>
              )}

              <div className="form-field">
                <label htmlFor="device-identifier" className="form-field__label">
                  Device Identifier *
                </label>
                <input
                  id="device-identifier"
                  type="text"
                  className="form-field__input mono"
                  value={createForm.deviceIdentifier}
                  maxLength={100}
                  placeholder="e.g. GPS-UNIT-001"
                  onChange={(e) =>
                    setCreateForm((prev) => ({ ...prev, deviceIdentifier: e.target.value }))
                  }
                />
                {createErrors.deviceIdentifier && (
                  <span className="form-field__error">{createErrors.deviceIdentifier}</span>
                )}
              </div>

              <div className="form-field">
                <label htmlFor="device-vehicle" className="form-field__label">
                  Attach to Vehicle (Optional)
                </label>
                <select
                  id="device-vehicle"
                  className="form-field__input"
                  value={createForm.vehicleId}
                  onChange={(e) =>
                    setCreateForm((prev) => ({ ...prev, vehicleId: e.target.value }))
                  }
                >
                  <option value="">Unattached</option>
                  {vehicles.map((vehicle) => {
                    const existingDevice = attachedByVehicleId.get(vehicle.id);
                    return (
                      <option
                        key={vehicle.id}
                        value={vehicle.id}
                        disabled={Boolean(existingDevice)}
                      >
                        {vehicle.registrationNumber}
                        {existingDevice
                          ? ` — Already attached (${existingDevice.deviceIdentifier})`
                          : ` — ${vehicle.status}`}
                      </option>
                    );
                  })}
                </select>
              </div>

              <div className="form-field">
                <label htmlFor="device-status" className="form-field__label">
                  Status *
                </label>
                <select
                  id="device-status"
                  className="form-field__input"
                  value={createForm.status}
                  onChange={(e) =>
                    setCreateForm((prev) => ({ ...prev, status: e.target.value }))
                  }
                >
                  <option value="ACTIVE">ACTIVE</option>
                  <option value="INACTIVE">INACTIVE</option>
                </select>
                {createErrors.status && (
                  <span className="form-field__error">{createErrors.status}</span>
                )}
              </div>

              <div className="modal-panel__footer">
                <button
                  type="button"
                  className="btn btn--secondary"
                  onClick={closeCreateModal}
                  disabled={isCreating}
                >
                  Cancel
                </button>
                <button type="submit" className="btn btn--primary" disabled={isCreating}>
                  {isCreating ? 'Registering…' : 'Register Device'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Attach / Reassign Vehicle Modal */}
      {attachTarget && (
        <div
          className="modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-labelledby="attach-device-modal-title"
          onClick={(e) => {
            if (e.target === e.currentTarget) closeAttachModal();
          }}
        >
          <div className="modal-panel">
            <div className="modal-panel__header">
              <h2 id="attach-device-modal-title" className="modal-panel__title">
                Attach Vehicle — {attachTarget.deviceIdentifier}
              </h2>
              <button
                type="button"
                className="icon-btn"
                onClick={closeAttachModal}
                aria-label="Close modal"
                disabled={isAttaching}
              >
                <X size={18} strokeWidth={1.75} aria-hidden="true" />
              </button>
            </div>

            <form className="modal-panel__body" onSubmit={handleAttachSubmit}>
              {attachErrorMessage && (
                <div className="auth-alert auth-alert--error" role="alert">
                  <AlertCircle size={15} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
                  <span>{attachErrorMessage}</span>
                </div>
              )}

              <div className="form-field">
                <label htmlFor="attach-vehicle-select" className="form-field__label">
                  Vehicle
                </label>
                <select
                  id="attach-vehicle-select"
                  className="form-field__input"
                  value={attachVehicleId}
                  onChange={(e) => setAttachVehicleId(e.target.value)}
                >
                  <option value="">Unattached (detach)</option>
                  {vehicles.map((vehicle) => {
                    const existingDevice = attachedByVehicleId.get(vehicle.id);
                    const attachedToOther =
                      existingDevice && existingDevice.id !== attachTarget.id;
                    return (
                      <option
                        key={vehicle.id}
                        value={vehicle.id}
                        disabled={Boolean(attachedToOther)}
                      >
                        {vehicle.registrationNumber}
                        {attachedToOther
                          ? ` — Already attached (${existingDevice.deviceIdentifier})`
                          : existingDevice
                            ? ' — Current'
                            : ` — ${vehicle.status}`}
                      </option>
                    );
                  })}
                </select>
              </div>

              <div className="modal-panel__footer">
                <button
                  type="button"
                  className="btn btn--secondary"
                  onClick={closeAttachModal}
                  disabled={isAttaching}
                >
                  Cancel
                </button>
                <button type="submit" className="btn btn--primary" disabled={isAttaching}>
                  {isAttaching ? 'Saving…' : 'Save Attachment'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </>
  );
}
