import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  AlertCircle,
  Eye,
  LoaderCircle,
  Pencil,
  Plus,
  Search,
  Trash2,
  Truck,
  X,
} from 'lucide-react';
import { PageHeader } from '../components/layout/PageHeader.jsx';
import { useAuth } from '../context/AuthContext.jsx';
import { ApiError, apiRequest } from '../services/api.js';

const VEHICLE_STATUSES = ['ACTIVE', 'MAINTENANCE', 'INACTIVE'];

const STATUS_BADGE_CLASS = {
  ACTIVE: 'status-badge--accent',
  MAINTENANCE: 'status-badge--warning',
  INACTIVE: 'status-badge--neutral',
};

const EMPTY_FORM = {
  registrationNumber: '',
  make: '',
  model: '',
  manufacturingYear: '',
  vehicleType: '',
  capacity: '',
  status: 'ACTIVE',
};

function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return date.toLocaleString();
}

export function VehiclesPage() {
  const { role } = useAuth();
  const isManager = role === 'MANAGER';
  const isDriver = role === 'DRIVER';

  const [vehicles, setVehicles] = useState([]);
  const [isLoading, setIsLoading] = useState(true);
  const [pageError, setPageError] = useState('');

  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');

  const [formState, setFormState] = useState(null); // { mode: 'create' | 'edit', vehicleId: number | null }
  const [formValues, setFormValues] = useState(EMPTY_FORM);
  const [fieldErrors, setFieldErrors] = useState({});
  const [formError, setFormError] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);

  const [selectedVehicle, setSelectedVehicle] = useState(null);
  const [detailLoading, setDetailLoading] = useState(false);

  const [deleteTarget, setDeleteTarget] = useState(null);
  const [deleteError, setDeleteError] = useState('');
  const [isDeleting, setIsDeleting] = useState(false);

  const loadVehicles = useCallback(async () => {
    setIsLoading(true);
    setPageError('');
    try {
      const data = await apiRequest('/api/vehicles');
      setVehicles(Array.isArray(data) ? data : []);
    } catch (error) {
      setPageError(
        error instanceof ApiError
          ? error.message
          : 'Unable to load vehicles. Please try again.'
      );
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    loadVehicles();
  }, [loadVehicles]);

  const filteredVehicles = useMemo(() => {
    const query = searchQuery.trim().toLowerCase();
    return vehicles.filter((vehicle) => {
      if (statusFilter !== 'ALL' && vehicle.status !== statusFilter) {
        return false;
      }
      if (!query) {
        return true;
      }
      return [
        vehicle.registrationNumber,
        vehicle.make,
        vehicle.model,
        vehicle.vehicleType,
      ]
        .filter(Boolean)
        .some((value) => value.toLowerCase().includes(query));
    });
  }, [vehicles, searchQuery, statusFilter]);

  const openCreateForm = () => {
    setFormValues(EMPTY_FORM);
    setFieldErrors({});
    setFormError('');
    setFormState({ mode: 'create', vehicleId: null });
  };

  const openEditForm = (vehicle) => {
    setFormValues({
      registrationNumber: vehicle.registrationNumber ?? '',
      make: vehicle.make ?? '',
      model: vehicle.model ?? '',
      manufacturingYear: vehicle.manufacturingYear ?? '',
      vehicleType: vehicle.vehicleType ?? '',
      capacity: vehicle.capacity ?? '',
      status: vehicle.status ?? 'ACTIVE',
    });
    setFieldErrors({});
    setFormError('');
    setFormState({ mode: 'edit', vehicleId: vehicle.id });
  };

  const closeForm = () => {
    if (isSubmitting) return;
    setFormState(null);
    setFieldErrors({});
    setFormError('');
  };

  const handleFieldChange = (event) => {
    const { name, value } = event.target;
    setFormValues((prev) => ({ ...prev, [name]: value }));
    if (fieldErrors[name]) {
      setFieldErrors((prev) => ({ ...prev, [name]: '' }));
    }
  };

  const handleFormSubmit = async (event) => {
    event.preventDefault();
    setFormError('');
    setFieldErrors({});

    const nextFieldErrors = {};
    if (!formValues.registrationNumber.trim()) {
      nextFieldErrors.registrationNumber = 'Registration number is required.';
    }
    if (!formValues.make.trim()) {
      nextFieldErrors.make = 'Make is required.';
    }
    if (!formValues.model.trim()) {
      nextFieldErrors.model = 'Model is required.';
    }
    if (!formValues.vehicleType.trim()) {
      nextFieldErrors.vehicleType = 'Vehicle type is required.';
    }

    let parsedYear = null;
    if (String(formValues.manufacturingYear).trim() !== '') {
      const numeric = Number(formValues.manufacturingYear);
      if (!Number.isInteger(numeric) || numeric < 1900 || numeric > 2100) {
        nextFieldErrors.manufacturingYear = 'Enter a valid year between 1900 and 2100.';
      } else {
        parsedYear = numeric;
      }
    }

    if (Object.keys(nextFieldErrors).length > 0) {
      setFieldErrors(nextFieldErrors);
      return;
    }

    const payload = {
      registrationNumber: formValues.registrationNumber.trim(),
      make: formValues.make.trim(),
      model: formValues.model.trim(),
      manufacturingYear: parsedYear,
      vehicleType: formValues.vehicleType.trim(),
      capacity: formValues.capacity.trim() || null,
      status: formValues.status,
    };

    setIsSubmitting(true);
    try {
      if (formState.mode === 'create') {
        const created = await apiRequest('/api/vehicles', {
          method: 'POST',
          body: payload,
        });
        setVehicles((prev) => [created, ...prev]);
      } else {
        const updated = await apiRequest(`/api/vehicles/${formState.vehicleId}`, {
          method: 'PUT',
          body: payload,
        });
        setVehicles((prev) =>
          prev.map((item) => (item.id === updated.id ? updated : item))
        );
        if (selectedVehicle?.id === updated.id) {
          setSelectedVehicle(updated);
        }
      }
      setFormState(null);
      setFieldErrors({});
    } catch (error) {
      if (error instanceof ApiError && error.body?.fieldErrors) {
        setFieldErrors(error.body.fieldErrors);
      }
      setFormError(
        error instanceof ApiError
          ? error.message
          : 'Unable to save vehicle. Please try again.'
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  const openDetails = async (vehicle) => {
    setSelectedVehicle(vehicle);
    setDetailLoading(true);
    try {
      const fresh = await apiRequest(`/api/vehicles/${vehicle.id}`);
      setSelectedVehicle(fresh);
    } catch (error) {
      setPageError(
        error instanceof ApiError
          ? error.message
          : 'Unable to refresh vehicle details.'
      );
    } finally {
      setDetailLoading(false);
    }
  };

  const openDeleteConfirm = (vehicle) => {
    setDeleteError('');
    setDeleteTarget(vehicle);
  };

  const handleConfirmDelete = async () => {
    if (!deleteTarget) return;
    setDeleteError('');
    setIsDeleting(true);
    try {
      await apiRequest(`/api/vehicles/${deleteTarget.id}`, { method: 'DELETE' });
      setVehicles((prev) => prev.filter((item) => item.id !== deleteTarget.id));
      if (selectedVehicle?.id === deleteTarget.id) {
        setSelectedVehicle(null);
      }
      setDeleteTarget(null);
    } catch (error) {
      setDeleteError(
        error instanceof ApiError
          ? error.message
          : 'Unable to delete vehicle. Please try again.'
      );
    } finally {
      setIsDeleting(false);
    }
  };

  return (
    <>
      <PageHeader
        title="Vehicles"
        description={
          isDriver
            ? 'Assigned vehicle view for driver accounts.'
            : 'Fleet asset registry for managing vehicle records and operational status.'
        }
        breadcrumbs={[
          { label: 'Control Room', to: '/' },
          { label: 'Fleet Registry' },
          { label: 'Vehicles' },
        ]}
        actions={
          isManager ? (
            <button type="button" className="btn btn--primary" onClick={openCreateForm}>
              <Plus size={15} strokeWidth={2} aria-hidden="true" />
              Add Vehicle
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
          <button type="button" className="btn btn--secondary" onClick={loadVehicles}>
            Retry
          </button>
        </div>
      )}

      <section className="panel" aria-labelledby="vehicles-list-heading">
        <div className="vehicle-toolbar">
          <div className="vehicle-toolbar__controls">
            <h2 id="vehicles-list-heading" className="sr-only">
              Vehicle Registry List
            </h2>
            {!isDriver && (
              <>
                <div className="vehicle-search">
                  <Search size={15} strokeWidth={1.75} className="vehicle-search__icon" aria-hidden="true" />
                  <input
                    type="search"
                    className="vehicle-search__input"
                    placeholder="Search registration, make, model, or type"
                    value={searchQuery}
                    onChange={(event) => setSearchQuery(event.target.value)}
                    aria-label="Search vehicles"
                  />
                </div>
                <select
                  className="vehicle-filter-select"
                  value={statusFilter}
                  onChange={(event) => setStatusFilter(event.target.value)}
                  aria-label="Filter by status"
                >
                  <option value="ALL">All statuses</option>
                  {VEHICLE_STATUSES.map((status) => (
                    <option key={status} value={status}>
                      {status}
                    </option>
                  ))}
                </select>
              </>
            )}
          </div>
          <span className="vehicle-toolbar__count">
            {isLoading ? 'Loading…' : `${filteredVehicles.length} vehicle${filteredVehicles.length === 1 ? '' : 's'}`}
          </span>
        </div>

        {isLoading ? (
          <div className="panel__body">
            <div className="empty-region" role="status" aria-live="polite">
              <LoaderCircle size={22} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
              <h3 className="empty-region__title">Loading vehicles</h3>
              <p className="empty-region__text">Fetching vehicle records from the server.</p>
            </div>
          </div>
        ) : filteredVehicles.length === 0 ? (
          <div className="panel__body">
            <div className="empty-region">
              <Truck size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
              {isDriver ? (
                <>
                  <h3 className="empty-region__title">No vehicle assigned</h3>
                  <p className="empty-region__text">
                    Driver accounts can only view their currently assigned vehicle. Vehicle
                    assignments are not yet configured.
                  </p>
                </>
              ) : vehicles.length === 0 ? (
                <>
                  <h3 className="empty-region__title">No vehicles registered</h3>
                  <p className="empty-region__text">
                    {isManager
                      ? 'Add your first vehicle to begin building the fleet registry.'
                      : 'There are currently no vehicles in the fleet registry.'}
                  </p>
                  {isManager && (
                    <button
                      type="button"
                      className="btn btn--primary"
                      onClick={openCreateForm}
                      style={{ marginTop: 'var(--space-2)' }}
                    >
                      <Plus size={15} strokeWidth={2} aria-hidden="true" />
                      Add Vehicle
                    </button>
                  )}
                </>
              ) : (
                <>
                  <h3 className="empty-region__title">No matching vehicles</h3>
                  <p className="empty-region__text">
                    Adjust your search query or status filter to view registered vehicles.
                  </p>
                  <button
                    type="button"
                    className="btn btn--secondary"
                    onClick={() => {
                      setSearchQuery('');
                      setStatusFilter('ALL');
                    }}
                    style={{ marginTop: 'var(--space-2)' }}
                  >
                    Clear filters
                  </button>
                </>
              )}
            </div>
          </div>
        ) : (
          <div className="vehicle-table-wrap">
            <table className="vehicle-table">
              <thead>
                <tr>
                  <th scope="col">Registration</th>
                  <th scope="col">Make / Model</th>
                  <th scope="col">Type</th>
                  <th scope="col">Status</th>
                  <th scope="col" className="vehicle-table__actions-col">Actions</th>
                </tr>
              </thead>
              <tbody>
                {filteredVehicles.map((vehicle) => (
                  <tr key={vehicle.id}>
                    <td>
                      <div className="vehicle-table__reg">{vehicle.registrationNumber}</div>
                      {vehicle.manufacturingYear && (
                        <div className="vehicle-table__sub">{vehicle.manufacturingYear}</div>
                      )}
                    </td>
                    <td>
                      <div>
                        {vehicle.make} {vehicle.model}
                      </div>
                      {vehicle.capacity && (
                        <div className="vehicle-table__sub">Capacity: {vehicle.capacity}</div>
                      )}
                    </td>
                    <td>{vehicle.vehicleType}</td>
                    <td>
                      <span className={`status-badge ${STATUS_BADGE_CLASS[vehicle.status] ?? 'status-badge--neutral'}`}>
                        {vehicle.status}
                      </span>
                    </td>
                    <td className="vehicle-table__actions-col">
                      <div className="vehicle-row-actions">
                        <button
                          type="button"
                          className="icon-btn"
                          onClick={() => openDetails(vehicle)}
                          aria-label={`View details for ${vehicle.registrationNumber}`}
                          title="View details"
                        >
                          <Eye size={15} strokeWidth={1.75} aria-hidden="true" />
                        </button>
                        {isManager && (
                          <>
                            <button
                              type="button"
                              className="icon-btn"
                              onClick={() => openEditForm(vehicle)}
                              aria-label={`Edit ${vehicle.registrationNumber}`}
                              title="Edit vehicle"
                            >
                              <Pencil size={15} strokeWidth={1.75} aria-hidden="true" />
                            </button>
                            <button
                              type="button"
                              className="icon-btn icon-btn--danger"
                              onClick={() => openDeleteConfirm(vehicle)}
                              aria-label={`Delete ${vehicle.registrationNumber}`}
                              title="Delete vehicle"
                            >
                              <Trash2 size={15} strokeWidth={1.75} aria-hidden="true" />
                            </button>
                          </>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {/* Add / Edit Vehicle Dialog */}
      {formState && (
        <div className="dialog-backdrop" role="presentation" onClick={closeForm}>
          <div
            className="dialog-card"
            role="dialog"
            aria-modal="true"
            aria-labelledby="vehicle-form-title"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="dialog-card__header">
              <h2 id="vehicle-form-title" className="dialog-card__title">
                {formState.mode === 'create' ? 'Add Vehicle' : 'Edit Vehicle'}
              </h2>
              <button
                type="button"
                className="icon-btn"
                onClick={closeForm}
                aria-label="Close form"
                disabled={isSubmitting}
              >
                <X size={18} strokeWidth={1.75} aria-hidden="true" />
              </button>
            </div>

            <form onSubmit={handleFormSubmit} noValidate>
              <div className="dialog-card__body">
                {formError && (
                  <div className="auth-alert auth-alert--error" role="alert">
                    <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
                    <span>{formError}</span>
                  </div>
                )}

                <div className="vehicle-form-grid">
                  <div className="form-field vehicle-form-grid__full">
                    <label htmlFor="vehicle-reg" className="form-field__label">
                      Registration Number *
                    </label>
                    <input
                      id="vehicle-reg"
                      name="registrationNumber"
                      type="text"
                      maxLength={50}
                      className="form-field__input mono"
                      value={formValues.registrationNumber}
                      onChange={handleFieldChange}
                      disabled={isSubmitting}
                      placeholder="e.g. KA-01 AB 1234"
                    />
                    <span className="form-field__hint">Normalized automatically to uppercase.</span>
                    {fieldErrors.registrationNumber && (
                      <span className="form-field__error">{fieldErrors.registrationNumber}</span>
                    )}
                  </div>

                  <div className="form-field">
                    <label htmlFor="vehicle-make" className="form-field__label">
                      Make *
                    </label>
                    <input
                      id="vehicle-make"
                      name="make"
                      type="text"
                      maxLength={100}
                      className="form-field__input"
                      value={formValues.make}
                      onChange={handleFieldChange}
                      disabled={isSubmitting}
                      placeholder="e.g. Tata"
                    />
                    {fieldErrors.make && (
                      <span className="form-field__error">{fieldErrors.make}</span>
                    )}
                  </div>

                  <div className="form-field">
                    <label htmlFor="vehicle-model" className="form-field__label">
                      Model *
                    </label>
                    <input
                      id="vehicle-model"
                      name="model"
                      type="text"
                      maxLength={100}
                      className="form-field__input"
                      value={formValues.model}
                      onChange={handleFieldChange}
                      disabled={isSubmitting}
                      placeholder="e.g. Prima"
                    />
                    {fieldErrors.model && (
                      <span className="form-field__error">{fieldErrors.model}</span>
                    )}
                  </div>

                  <div className="form-field">
                    <label htmlFor="vehicle-type" className="form-field__label">
                      Vehicle Type *
                    </label>
                    <input
                      id="vehicle-type"
                      name="vehicleType"
                      type="text"
                      maxLength={60}
                      className="form-field__input"
                      value={formValues.vehicleType}
                      onChange={handleFieldChange}
                      disabled={isSubmitting}
                      placeholder="e.g. Heavy Truck"
                    />
                    {fieldErrors.vehicleType && (
                      <span className="form-field__error">{fieldErrors.vehicleType}</span>
                    )}
                  </div>

                  <div className="form-field">
                    <label htmlFor="vehicle-status" className="form-field__label">
                      Status *
                    </label>
                    <select
                      id="vehicle-status"
                      name="status"
                      className="form-field__input"
                      value={formValues.status}
                      onChange={handleFieldChange}
                      disabled={isSubmitting}
                    >
                      {VEHICLE_STATUSES.map((status) => (
                        <option key={status} value={status}>
                          {status}
                        </option>
                      ))}
                    </select>
                    {fieldErrors.status && (
                      <span className="form-field__error">{fieldErrors.status}</span>
                    )}
                  </div>

                  <div className="form-field">
                    <label htmlFor="vehicle-year" className="form-field__label">
                      Manufacturing Year
                    </label>
                    <input
                      id="vehicle-year"
                      name="manufacturingYear"
                      type="number"
                      min={1900}
                      max={2100}
                      className="form-field__input"
                      value={formValues.manufacturingYear}
                      onChange={handleFieldChange}
                      disabled={isSubmitting}
                      placeholder="Optional"
                    />
                    {fieldErrors.manufacturingYear && (
                      <span className="form-field__error">{fieldErrors.manufacturingYear}</span>
                    )}
                  </div>

                  <div className="form-field">
                    <label htmlFor="vehicle-capacity" className="form-field__label">
                      Capacity
                    </label>
                    <input
                      id="vehicle-capacity"
                      name="capacity"
                      type="text"
                      maxLength={60}
                      className="form-field__input"
                      value={formValues.capacity}
                      onChange={handleFieldChange}
                      disabled={isSubmitting}
                      placeholder="e.g. 16 tons (optional)"
                    />
                    {fieldErrors.capacity && (
                      <span className="form-field__error">{fieldErrors.capacity}</span>
                    )}
                  </div>
                </div>
              </div>

              <div className="dialog-card__footer">
                <button
                  type="button"
                  className="btn btn--secondary"
                  onClick={closeForm}
                  disabled={isSubmitting}
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="btn btn--primary"
                  disabled={isSubmitting}
                >
                  {isSubmitting && (
                    <LoaderCircle size={14} strokeWidth={2} className="vehicle-spinner" aria-hidden="true" />
                  )}
                  {formState.mode === 'create' ? 'Create Vehicle' : 'Save Changes'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Vehicle Details Dialog */}
      {selectedVehicle && (
        <div className="dialog-backdrop" role="presentation" onClick={() => setSelectedVehicle(null)}>
          <div
            className="dialog-card"
            role="dialog"
            aria-modal="true"
            aria-labelledby="vehicle-detail-title"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="dialog-card__header">
              <div className="panel__title-group">
                <h2 id="vehicle-detail-title" className="dialog-card__title mono">
                  {selectedVehicle.registrationNumber}
                </h2>
                <span className={`status-badge ${STATUS_BADGE_CLASS[selectedVehicle.status] ?? 'status-badge--neutral'}`}>
                  {selectedVehicle.status}
                </span>
              </div>
              <button
                type="button"
                className="icon-btn"
                onClick={() => setSelectedVehicle(null)}
                aria-label="Close details"
              >
                <X size={18} strokeWidth={1.75} aria-hidden="true" />
              </button>
            </div>

            <div className="dialog-card__body">
              {detailLoading && (
                <div className="vehicle-table__sub">Refreshing record…</div>
              )}
              <dl className="vehicle-detail-grid">
                <div className="meta-item">
                  <dt className="meta-item__label">Make</dt>
                  <dd className="meta-item__value">{selectedVehicle.make}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Model</dt>
                  <dd className="meta-item__value">{selectedVehicle.model}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Vehicle Type</dt>
                  <dd className="meta-item__value">{selectedVehicle.vehicleType}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Manufacturing Year</dt>
                  <dd className="meta-item__value">{selectedVehicle.manufacturingYear ?? '—'}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Capacity</dt>
                  <dd className="meta-item__value">{selectedVehicle.capacity ?? '—'}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Record ID</dt>
                  <dd className="meta-item__value mono">{selectedVehicle.id}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Created At</dt>
                  <dd className="meta-item__value">{formatDateTime(selectedVehicle.createdAt)}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Updated At</dt>
                  <dd className="meta-item__value">{formatDateTime(selectedVehicle.updatedAt)}</dd>
                </div>
              </dl>
            </div>

            <div className="dialog-card__footer">
              {isManager && (
                <button
                  type="button"
                  className="btn btn--secondary"
                  onClick={() => {
                    const target = selectedVehicle;
                    setSelectedVehicle(null);
                    openEditForm(target);
                  }}
                >
                  <Pencil size={14} strokeWidth={1.75} aria-hidden="true" />
                  Edit
                </button>
              )}
              <button
                type="button"
                className="btn btn--primary"
                onClick={() => setSelectedVehicle(null)}
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Delete Confirmation Dialog */}
      {deleteTarget && (
        <div
          className="dialog-backdrop"
          role="presentation"
          onClick={() => !isDeleting && setDeleteTarget(null)}
        >
          <div
            className="dialog-card dialog-card--narrow"
            role="alertdialog"
            aria-modal="true"
            aria-labelledby="vehicle-delete-title"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="dialog-card__header">
              <h2 id="vehicle-delete-title" className="dialog-card__title">
                Delete Vehicle
              </h2>
              <button
                type="button"
                className="icon-btn"
                onClick={() => setDeleteTarget(null)}
                aria-label="Close delete confirmation"
                disabled={isDeleting}
              >
                <X size={18} strokeWidth={1.75} aria-hidden="true" />
              </button>
            </div>

            <div className="dialog-card__body">
              {deleteError && (
                <div className="auth-alert auth-alert--error" role="alert">
                  <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
                  <span>{deleteError}</span>
                </div>
              )}
              <p className="page-header__description">
                Are you sure you want to delete{' '}
                <strong className="mono">{deleteTarget.registrationNumber}</strong> (
                {deleteTarget.make} {deleteTarget.model})? If this vehicle is referenced by
                operational records, deletion will be blocked.
              </p>
            </div>

            <div className="dialog-card__footer">
              <button
                type="button"
                className="btn btn--secondary"
                onClick={() => setDeleteTarget(null)}
                disabled={isDeleting}
              >
                Cancel
              </button>
              <button
                type="button"
                className="btn btn--danger"
                onClick={handleConfirmDelete}
                disabled={isDeleting}
              >
                {isDeleting && (
                  <LoaderCircle size={14} strokeWidth={2} className="vehicle-spinner" aria-hidden="true" />
                )}
                Delete Vehicle
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
