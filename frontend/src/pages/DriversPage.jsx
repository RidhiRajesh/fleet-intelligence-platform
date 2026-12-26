import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  AlertCircle,
  Eye,
  LoaderCircle,
  Pencil,
  Plus,
  Power,
  Search,
  UserCheck,
  Users,
  X,
} from 'lucide-react';
import { PageHeader } from '../components/layout/PageHeader.jsx';
import { useAuth } from '../context/AuthContext.jsx';
import { ApiError, apiRequest } from '../services/api.js';

const DRIVER_STATUSES = ['ACTIVE', 'INACTIVE'];

const STATUS_BADGE_CLASS = {
  ACTIVE: 'status-badge--accent',
  INACTIVE: 'status-badge--neutral',
};

const EMPTY_FORM = {
  fullName: '',
  phoneNumber: '',
  licenseNumber: '',
  licenseExpiryDate: '',
  status: 'ACTIVE',
  email: '',
  password: '',
};

function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return date.toLocaleString();
}

export function DriversPage() {
  const { role } = useAuth();
  const isManager = role === 'MANAGER';
  const isDriver = role === 'DRIVER';

  const [drivers, setDrivers] = useState([]);
  const [myProfile, setMyProfile] = useState(null);
  const [isLoading, setIsLoading] = useState(true);
  const [pageError, setPageError] = useState('');

  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');

  const [formState, setFormState] = useState(null); // { mode: 'create' | 'edit', driverId: number | null }
  const [formValues, setFormValues] = useState(EMPTY_FORM);
  const [fieldErrors, setFieldErrors] = useState({});
  const [formError, setFormError] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);

  const [selectedDriver, setSelectedDriver] = useState(null);
  const [detailLoading, setDetailLoading] = useState(false);

  const [statusTarget, setStatusTarget] = useState(null);
  const [statusError, setStatusError] = useState('');
  const [isUpdatingStatus, setIsUpdatingStatus] = useState(false);

  const loadData = useCallback(async () => {
    setIsLoading(true);
    setPageError('');
    try {
      if (isDriver) {
        const profile = await apiRequest('/api/drivers/me');
        setMyProfile(profile);
      } else {
        const data = await apiRequest('/api/drivers');
        setDrivers(Array.isArray(data) ? data : []);
      }
    } catch (error) {
      setPageError(
        error instanceof ApiError
          ? error.message
          : 'Unable to load driver records. Please try again.'
      );
    } finally {
      setIsLoading(false);
    }
  }, [isDriver]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const filteredDrivers = useMemo(() => {
    const query = searchQuery.trim().toLowerCase();
    return drivers.filter((driver) => {
      if (statusFilter !== 'ALL' && driver.status !== statusFilter) {
        return false;
      }
      if (!query) {
        return true;
      }
      return [
        driver.fullName,
        driver.email,
        driver.phoneNumber,
        driver.licenseNumber,
      ]
        .filter(Boolean)
        .some((value) => value.toLowerCase().includes(query));
    });
  }, [drivers, searchQuery, statusFilter]);

  const openCreateForm = () => {
    setFormValues(EMPTY_FORM);
    setFieldErrors({});
    setFormError('');
    setFormState({ mode: 'create', driverId: null });
  };

  const openEditForm = (driver) => {
    setFormValues({
      fullName: driver.fullName ?? '',
      phoneNumber: driver.phoneNumber ?? '',
      licenseNumber: driver.licenseNumber ?? '',
      licenseExpiryDate: driver.licenseExpiryDate ?? '',
      status: driver.status ?? 'ACTIVE',
      email: driver.email ?? '',
      password: '',
    });
    setFieldErrors({});
    setFormError('');
    setFormState({ mode: 'edit', driverId: driver.id });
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
    if (!formValues.fullName.trim()) {
      nextFieldErrors.fullName = 'Full name is required.';
    }
    if (!formValues.phoneNumber.trim()) {
      nextFieldErrors.phoneNumber = 'Phone number is required.';
    }
    if (!formValues.licenseNumber.trim()) {
      nextFieldErrors.licenseNumber = 'License number is required.';
    }
    if (!formValues.licenseExpiryDate) {
      nextFieldErrors.licenseExpiryDate = 'License expiry date is required.';
    }

    if (formState.mode === 'create') {
      if (!formValues.email.trim()) {
        nextFieldErrors.email = 'Account email is required.';
      }
      if (!formValues.password) {
        nextFieldErrors.password = 'Initial password is required.';
      } else if (formValues.password.length < 8) {
        nextFieldErrors.password = 'Initial password must be at least 8 characters long.';
      }
    }

    if (Object.keys(nextFieldErrors).length > 0) {
      setFieldErrors(nextFieldErrors);
      return;
    }

    setIsSubmitting(true);
    try {
      if (formState.mode === 'create') {
        const created = await apiRequest('/api/drivers', {
          method: 'POST',
          body: {
            fullName: formValues.fullName.trim(),
            phoneNumber: formValues.phoneNumber.trim(),
            licenseNumber: formValues.licenseNumber.trim(),
            licenseExpiryDate: formValues.licenseExpiryDate,
            status: formValues.status,
            email: formValues.email.trim(),
            password: formValues.password,
          },
        });
        setDrivers((prev) => [created, ...prev]);
      } else {
        const updated = await apiRequest(`/api/drivers/${formState.driverId}`, {
          method: 'PUT',
          body: {
            fullName: formValues.fullName.trim(),
            phoneNumber: formValues.phoneNumber.trim(),
            licenseNumber: formValues.licenseNumber.trim(),
            licenseExpiryDate: formValues.licenseExpiryDate,
            status: formValues.status,
          },
        });
        setDrivers((prev) =>
          prev.map((item) => (item.id === updated.id ? updated : item))
        );
        if (selectedDriver?.id === updated.id) {
          setSelectedDriver(updated);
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
          : 'Unable to save driver record. Please try again.'
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  const openDetails = async (driver) => {
    setSelectedDriver(driver);
    setDetailLoading(true);
    try {
      const fresh = await apiRequest(`/api/drivers/${driver.id}`);
      setSelectedDriver(fresh);
    } catch (error) {
      setPageError(
        error instanceof ApiError
          ? error.message
          : 'Unable to refresh driver details.'
      );
    } finally {
      setDetailLoading(false);
    }
  };

  const openStatusConfirm = (driver) => {
    setStatusError('');
    setStatusTarget({
      driver,
      nextStatus: driver.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE',
    });
  };

  const handleConfirmStatusChange = async () => {
    if (!statusTarget) return;
    setStatusError('');
    setIsUpdatingStatus(true);
    try {
      const updated = await apiRequest(`/api/drivers/${statusTarget.driver.id}/status`, {
        method: 'PATCH',
        body: { status: statusTarget.nextStatus },
      });
      setDrivers((prev) =>
        prev.map((item) => (item.id === updated.id ? updated : item))
      );
      if (selectedDriver?.id === updated.id) {
        setSelectedDriver(updated);
      }
      setStatusTarget(null);
    } catch (error) {
      setStatusError(
        error instanceof ApiError
          ? error.message
          : 'Unable to update driver status. Please try again.'
      );
    } finally {
      setIsUpdatingStatus(false);
    }
  };

  if (isDriver) {
    return (
      <>
        <PageHeader
          title="My Driver Profile"
          description="Your personal driver record and linked account status."
          breadcrumbs={[
            { label: 'Control Room', to: '/' },
            { label: 'Fleet Registry' },
            { label: 'Drivers' },
          ]}
          actions={<span className="status-badge status-badge--neutral">Driver Profile</span>}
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

        <section className="panel" aria-labelledby="driver-profile-heading">
          <div className="panel__header">
            <div className="panel__title-group">
              <UserCheck size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
              <h2 id="driver-profile-heading" className="panel__title">
                Profile Details
              </h2>
            </div>
            {myProfile && (
              <span className={`status-badge ${STATUS_BADGE_CLASS[myProfile.status] ?? 'status-badge--neutral'}`}>
                {myProfile.status}
              </span>
            )}
          </div>
          <div className="panel__body">
            {isLoading ? (
              <div className="empty-region" role="status" aria-live="polite">
                <LoaderCircle size={22} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
                <h3 className="empty-region__title">Loading profile</h3>
                <p className="empty-region__text">Fetching your driver profile from the server.</p>
              </div>
            ) : !myProfile ? (
              <div className="empty-region">
                <Users size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
                <h3 className="empty-region__title">No driver profile linked</h3>
                <p className="empty-region__text">
                  Contact your Fleet Manager if your driver profile has not been created yet.
                </p>
              </div>
            ) : (
              <dl className="vehicle-detail-grid">
                <div className="meta-item">
                  <dt className="meta-item__label">Full Name</dt>
                  <dd className="meta-item__value">{myProfile.fullName}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Account Email</dt>
                  <dd className="meta-item__value">{myProfile.email}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Phone Number</dt>
                  <dd className="meta-item__value mono">{myProfile.phoneNumber}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">License Number</dt>
                  <dd className="meta-item__value mono">{myProfile.licenseNumber}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">License Expiry</dt>
                  <dd className="meta-item__value mono">{myProfile.licenseExpiryDate}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Account Status</dt>
                  <dd className="meta-item__value">
                    {myProfile.accountEnabled ? 'Enabled' : 'Disabled'}
                  </dd>
                </div>
              </dl>
            )}
          </div>
        </section>
      </>
    );
  }

  return (
    <>
      <PageHeader
        title="Drivers"
        description="Driver roster, linked DRIVER accounts, and license compliance records."
        breadcrumbs={[
          { label: 'Control Room', to: '/' },
          { label: 'Fleet Registry' },
          { label: 'Drivers' },
        ]}
        actions={
          isManager ? (
            <button type="button" className="btn btn--primary" onClick={openCreateForm}>
              <Plus size={15} strokeWidth={2} aria-hidden="true" />
              Add Driver
            </button>
          ) : (
            <span className="status-badge status-badge--neutral">Manager Only</span>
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

      <section className="panel" aria-labelledby="drivers-list-heading">
        <div className="vehicle-toolbar">
          <div className="vehicle-toolbar__controls">
            <h2 id="drivers-list-heading" className="sr-only">
              Driver Roster List
            </h2>
            <div className="vehicle-search">
              <Search size={15} strokeWidth={1.75} className="vehicle-search__icon" aria-hidden="true" />
              <input
                type="search"
                className="vehicle-search__input"
                placeholder="Search name, email, phone, or license"
                value={searchQuery}
                onChange={(event) => setSearchQuery(event.target.value)}
                aria-label="Search drivers"
              />
            </div>
            <select
              className="vehicle-filter-select"
              value={statusFilter}
              onChange={(event) => setStatusFilter(event.target.value)}
              aria-label="Filter by status"
            >
              <option value="ALL">All statuses</option>
              {DRIVER_STATUSES.map((status) => (
                <option key={status} value={status}>
                  {status}
                </option>
              ))}
            </select>
          </div>
          <span className="vehicle-toolbar__count">
            {isLoading ? 'Loading…' : `${filteredDrivers.length} driver${filteredDrivers.length === 1 ? '' : 's'}`}
          </span>
        </div>

        {isLoading ? (
          <div className="panel__body">
            <div className="empty-region" role="status" aria-live="polite">
              <LoaderCircle size={22} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
              <h3 className="empty-region__title">Loading drivers</h3>
              <p className="empty-region__text">Fetching driver records from the server.</p>
            </div>
          </div>
        ) : filteredDrivers.length === 0 ? (
          <div className="panel__body">
            <div className="empty-region">
              <Users size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
              {drivers.length === 0 ? (
                <>
                  <h3 className="empty-region__title">No drivers registered</h3>
                  <p className="empty-region__text">
                    Add your first driver to create their profile and linked DRIVER account.
                  </p>
                  {isManager && (
                    <button
                      type="button"
                      className="btn btn--primary"
                      onClick={openCreateForm}
                      style={{ marginTop: 'var(--space-2)' }}
                    >
                      <Plus size={15} strokeWidth={2} aria-hidden="true" />
                      Add Driver
                    </button>
                  )}
                </>
              ) : (
                <>
                  <h3 className="empty-region__title">No matching drivers</h3>
                  <p className="empty-region__text">
                    Adjust your search query or status filter to view registered drivers.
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
                  <th scope="col">Driver</th>
                  <th scope="col">Phone</th>
                  <th scope="col">License</th>
                  <th scope="col">Expiry</th>
                  <th scope="col">Status</th>
                  <th scope="col" className="vehicle-table__actions-col">Actions</th>
                </tr>
              </thead>
              <tbody>
                {filteredDrivers.map((driver) => (
                  <tr key={driver.id}>
                    <td>
                      <div>{driver.fullName}</div>
                      <div className="vehicle-table__sub">{driver.email}</div>
                    </td>
                    <td className="mono">{driver.phoneNumber}</td>
                    <td className="vehicle-table__reg">{driver.licenseNumber}</td>
                    <td className="mono">{driver.licenseExpiryDate}</td>
                    <td>
                      <span className={`status-badge ${STATUS_BADGE_CLASS[driver.status] ?? 'status-badge--neutral'}`}>
                        {driver.status}
                      </span>
                    </td>
                    <td className="vehicle-table__actions-col">
                      <div className="vehicle-row-actions">
                        <button
                          type="button"
                          className="icon-btn"
                          onClick={() => openDetails(driver)}
                          aria-label={`View details for ${driver.fullName}`}
                          title="View details"
                        >
                          <Eye size={15} strokeWidth={1.75} aria-hidden="true" />
                        </button>
                        {isManager && (
                          <>
                            <button
                              type="button"
                              className="icon-btn"
                              onClick={() => openEditForm(driver)}
                              aria-label={`Edit ${driver.fullName}`}
                              title="Edit driver"
                            >
                              <Pencil size={15} strokeWidth={1.75} aria-hidden="true" />
                            </button>
                            <button
                              type="button"
                              className={`icon-btn${driver.status === 'ACTIVE' ? ' icon-btn--danger' : ''}`}
                              onClick={() => openStatusConfirm(driver)}
                              aria-label={
                                driver.status === 'ACTIVE'
                                  ? `Deactivate ${driver.fullName}`
                                  : `Activate ${driver.fullName}`
                              }
                              title={driver.status === 'ACTIVE' ? 'Deactivate driver' : 'Activate driver'}
                            >
                              <Power size={15} strokeWidth={1.75} aria-hidden="true" />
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

      {/* Add / Edit Driver Dialog */}
      {formState && (
        <div className="dialog-backdrop" role="presentation" onClick={closeForm}>
          <div
            className="dialog-card"
            role="dialog"
            aria-modal="true"
            aria-labelledby="driver-form-title"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="dialog-card__header">
              <h2 id="driver-form-title" className="dialog-card__title">
                {formState.mode === 'create' ? 'Add Driver' : 'Edit Driver'}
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
                    <label htmlFor="driver-name" className="form-field__label">
                      Full Name *
                    </label>
                    <input
                      id="driver-name"
                      name="fullName"
                      type="text"
                      maxLength={120}
                      className="form-field__input"
                      value={formValues.fullName}
                      onChange={handleFieldChange}
                      disabled={isSubmitting}
                      placeholder="e.g. Asha Nair"
                    />
                    {fieldErrors.fullName && (
                      <span className="form-field__error">{fieldErrors.fullName}</span>
                    )}
                  </div>

                  <div className="form-field">
                    <label htmlFor="driver-phone" className="form-field__label">
                      Phone Number *
                    </label>
                    <input
                      id="driver-phone"
                      name="phoneNumber"
                      type="tel"
                      maxLength={30}
                      className="form-field__input"
                      value={formValues.phoneNumber}
                      onChange={handleFieldChange}
                      disabled={isSubmitting}
                      placeholder="e.g. +91 9876543210"
                    />
                    {fieldErrors.phoneNumber && (
                      <span className="form-field__error">{fieldErrors.phoneNumber}</span>
                    )}
                  </div>

                  <div className="form-field">
                    <label htmlFor="driver-status" className="form-field__label">
                      Status *
                    </label>
                    <select
                      id="driver-status"
                      name="status"
                      className="form-field__input"
                      value={formValues.status}
                      onChange={handleFieldChange}
                      disabled={isSubmitting}
                    >
                      {DRIVER_STATUSES.map((status) => (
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
                    <label htmlFor="driver-license" className="form-field__label">
                      License Number *
                    </label>
                    <input
                      id="driver-license"
                      name="licenseNumber"
                      type="text"
                      maxLength={50}
                      className="form-field__input mono"
                      value={formValues.licenseNumber}
                      onChange={handleFieldChange}
                      disabled={isSubmitting}
                      placeholder="e.g. KA-01 2024001"
                    />
                    {fieldErrors.licenseNumber && (
                      <span className="form-field__error">{fieldErrors.licenseNumber}</span>
                    )}
                  </div>

                  <div className="form-field">
                    <label htmlFor="driver-expiry" className="form-field__label">
                      License Expiry Date *
                    </label>
                    <input
                      id="driver-expiry"
                      name="licenseExpiryDate"
                      type="date"
                      className="form-field__input"
                      value={formValues.licenseExpiryDate}
                      onChange={handleFieldChange}
                      disabled={isSubmitting}
                    />
                    {fieldErrors.licenseExpiryDate && (
                      <span className="form-field__error">{fieldErrors.licenseExpiryDate}</span>
                    )}
                  </div>

                  {formState.mode === 'create' ? (
                    <>
                      <div className="form-field">
                        <label htmlFor="driver-email" className="form-field__label">
                          Account Email *
                        </label>
                        <input
                          id="driver-email"
                          name="email"
                          type="email"
                          maxLength={255}
                          className="form-field__input"
                          value={formValues.email}
                          onChange={handleFieldChange}
                          disabled={isSubmitting}
                          placeholder="driver@company.local"
                        />
                        {fieldErrors.email && (
                          <span className="form-field__error">{fieldErrors.email}</span>
                        )}
                      </div>

                      <div className="form-field">
                        <label htmlFor="driver-password" className="form-field__label">
                          Initial Password *
                        </label>
                        <input
                          id="driver-password"
                          name="password"
                          type="password"
                          autoComplete="new-password"
                          className="form-field__input"
                          value={formValues.password}
                          onChange={handleFieldChange}
                          disabled={isSubmitting}
                          placeholder="Min 8 chars (max 72 bytes)"
                        />
                        {fieldErrors.password && (
                          <span className="form-field__error">{fieldErrors.password}</span>
                        )}
                      </div>
                    </>
                  ) : (
                    <div className="form-field vehicle-form-grid__full">
                      <span className="form-field__label">Linked Account Email</span>
                      <span className="form-field__hint">{formValues.email} (account credentials are not editable here)</span>
                    </div>
                  )}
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
                  {formState.mode === 'create' ? 'Create Driver' : 'Save Changes'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Driver Details Dialog */}
      {selectedDriver && (
        <div className="dialog-backdrop" role="presentation" onClick={() => setSelectedDriver(null)}>
          <div
            className="dialog-card"
            role="dialog"
            aria-modal="true"
            aria-labelledby="driver-detail-title"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="dialog-card__header">
              <div className="panel__title-group">
                <h2 id="driver-detail-title" className="dialog-card__title">
                  {selectedDriver.fullName}
                </h2>
                <span className={`status-badge ${STATUS_BADGE_CLASS[selectedDriver.status] ?? 'status-badge--neutral'}`}>
                  {selectedDriver.status}
                </span>
              </div>
              <button
                type="button"
                className="icon-btn"
                onClick={() => setSelectedDriver(null)}
                aria-label="Close details"
              >
                <X size={18} strokeWidth={1.75} aria-hidden="true" />
              </button>
            </div>

            <div className="dialog-card__body">
              {detailLoading && <div className="vehicle-table__sub">Refreshing record…</div>}
              <dl className="vehicle-detail-grid">
                <div className="meta-item">
                  <dt className="meta-item__label">Account Email</dt>
                  <dd className="meta-item__value">{selectedDriver.email}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Linked Account</dt>
                  <dd className="meta-item__value">
                    {selectedDriver.accountEnabled ? 'Enabled' : 'Disabled'} (ID: {selectedDriver.userId})
                  </dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Phone Number</dt>
                  <dd className="meta-item__value mono">{selectedDriver.phoneNumber}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">License Number</dt>
                  <dd className="meta-item__value mono">{selectedDriver.licenseNumber}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">License Expiry</dt>
                  <dd className="meta-item__value mono">{selectedDriver.licenseExpiryDate}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Driver ID</dt>
                  <dd className="meta-item__value mono">{selectedDriver.id}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Created At</dt>
                  <dd className="meta-item__value">{formatDateTime(selectedDriver.createdAt)}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Updated At</dt>
                  <dd className="meta-item__value">{formatDateTime(selectedDriver.updatedAt)}</dd>
                </div>
              </dl>
            </div>

            <div className="dialog-card__footer">
              {isManager && (
                <button
                  type="button"
                  className="btn btn--secondary"
                  onClick={() => {
                    const target = selectedDriver;
                    setSelectedDriver(null);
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
                onClick={() => setSelectedDriver(null)}
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Activate / Deactivate Confirmation Dialog */}
      {statusTarget && (
        <div
          className="dialog-backdrop"
          role="presentation"
          onClick={() => !isUpdatingStatus && setStatusTarget(null)}
        >
          <div
            className="dialog-card dialog-card--narrow"
            role="alertdialog"
            aria-modal="true"
            aria-labelledby="driver-status-title"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="dialog-card__header">
              <h2 id="driver-status-title" className="dialog-card__title">
                {statusTarget.nextStatus === 'INACTIVE' ? 'Deactivate Driver' : 'Activate Driver'}
              </h2>
              <button
                type="button"
                className="icon-btn"
                onClick={() => setStatusTarget(null)}
                aria-label="Close confirmation"
                disabled={isUpdatingStatus}
              >
                <X size={18} strokeWidth={1.75} aria-hidden="true" />
              </button>
            </div>

            <div className="dialog-card__body">
              {statusError && (
                <div className="auth-alert auth-alert--error" role="alert">
                  <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
                  <span>{statusError}</span>
                </div>
              )}
              <p className="page-header__description">
                {statusTarget.nextStatus === 'INACTIVE' ? (
                  <>
                    Deactivating <strong>{statusTarget.driver.fullName}</strong> will disable their
                    linked account (<span className="mono">{statusTarget.driver.email}</span>) and
                    block sign-in while preserving all historical records.
                  </>
                ) : (
                  <>
                    Activating <strong>{statusTarget.driver.fullName}</strong> will re-enable their
                    linked account (<span className="mono">{statusTarget.driver.email}</span>).
                  </>
                )}
              </p>
            </div>

            <div className="dialog-card__footer">
              <button
                type="button"
                className="btn btn--secondary"
                onClick={() => setStatusTarget(null)}
                disabled={isUpdatingStatus}
              >
                Cancel
              </button>
              <button
                type="button"
                className={`btn ${statusTarget.nextStatus === 'INACTIVE' ? 'btn--danger' : 'btn--primary'}`}
                onClick={handleConfirmStatusChange}
                disabled={isUpdatingStatus}
              >
                {isUpdatingStatus && (
                  <LoaderCircle size={14} strokeWidth={2} className="vehicle-spinner" aria-hidden="true" />
                )}
                {statusTarget.nextStatus === 'INACTIVE' ? 'Deactivate Driver' : 'Activate Driver'}
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
