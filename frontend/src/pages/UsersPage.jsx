import { useCallback, useEffect, useState } from 'react';
import {
  AlertCircle,
  CheckCircle2,
  Eye,
  EyeOff,
  LoaderCircle,
  Plus,
  RefreshCw,
  ShieldCheck,
  X,
} from 'lucide-react';
import { PageHeader } from '../components/layout/PageHeader.jsx';
import { ApiError, apiRequest } from '../services/api.js';

const EMPTY_FORM = {
  email: '',
  password: '',
  role: 'VIEWER',
};

function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return date.toLocaleString();
}

function getUtf8ByteLength(value) {
  return new TextEncoder().encode(value).length;
}

export function UsersPage() {
  const [users, setUsers] = useState([]);
  const [isLoading, setIsLoading] = useState(true);
  const [pageError, setPageError] = useState('');
  const [successMessage, setSuccessMessage] = useState('');

  // Create User modal state
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [form, setForm] = useState(EMPTY_FORM);
  const [showPassword, setShowPassword] = useState(false);
  const [formErrors, setFormErrors] = useState({});
  const [formErrorMessage, setFormErrorMessage] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);

  const loadUsers = useCallback(async () => {
    setIsLoading(true);
    setPageError('');
    try {
      const data = await apiRequest('/api/users');
      setUsers(Array.isArray(data) ? data : []);
    } catch (error) {
      setPageError(
        error instanceof ApiError
          ? error.message
          : 'Unable to load user accounts. Please try again.'
      );
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    loadUsers();
  }, [loadUsers]);

  const openCreateModal = () => {
    setForm(EMPTY_FORM);
    setShowPassword(false);
    setFormErrors({});
    setFormErrorMessage('');
    setSuccessMessage('');
    setIsModalOpen(true);
  };

  const closeCreateModal = () => {
    if (isSubmitting) return;
    setIsModalOpen(false);
    setForm(EMPTY_FORM);
    setShowPassword(false);
    setFormErrors({});
    setFormErrorMessage('');
  };

  const validateForm = () => {
    const errors = {};
    const trimmedEmail = form.email.trim();
    if (!trimmedEmail) {
      errors.email = 'Email is required.';
    } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
      errors.email = 'Enter a valid email address.';
    } else if (trimmedEmail.length > 255) {
      errors.email = 'Email must be at most 255 characters.';
    }

    if (!form.password) {
      errors.password = 'Initial password is required.';
    } else if (form.password.length < 8) {
      errors.password = 'Password must be at least 8 characters.';
    } else if (getUtf8ByteLength(form.password) > 72) {
      errors.password = 'Password must not exceed 72 UTF-8 bytes.';
    }

    if (form.role !== 'MANAGER' && form.role !== 'VIEWER') {
      errors.role = 'Role must be MANAGER or VIEWER.';
    }

    return errors;
  };

  const handleSubmit = async (event) => {
    event.preventDefault();
    const errors = validateForm();
    if (Object.keys(errors).length > 0) {
      setFormErrors(errors);
      setFormErrorMessage('Please fix the highlighted fields.');
      return;
    }

    setIsSubmitting(true);
    setFormErrors({});
    setFormErrorMessage('');

    try {
      const created = await apiRequest('/api/users', {
        method: 'POST',
        body: {
          email: form.email.trim(),
          password: form.password,
          role: form.role,
        },
      });
      await loadUsers();
      setIsModalOpen(false);
      setForm(EMPTY_FORM);
      setShowPassword(false);
      setSuccessMessage(
        `Created ${created.role} account for ${created.email}.`
      );
    } catch (error) {
      if (error instanceof ApiError) {
        setFormErrorMessage(error.message);
        if (error.body?.fieldErrors && typeof error.body.fieldErrors === 'object') {
          setFormErrors(error.body.fieldErrors);
        }
      } else {
        setFormErrorMessage('Unable to create user account. Please try again.');
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <>
      <PageHeader
        title="Users"
        description="Provision MANAGER and VIEWER accounts. DRIVER accounts are managed exclusively under Drivers."
        breadcrumbs={[
          { label: 'Control Room', to: '/' },
          { label: 'Fleet Registry' },
          { label: 'Users' },
        ]}
        actions={
          <div style={{ display: 'flex', gap: 'var(--space-2)' }}>
            <button
              type="button"
              className="btn btn--secondary"
              onClick={loadUsers}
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
              Create User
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
          <button type="button" className="btn btn--secondary" onClick={loadUsers}>
            Retry
          </button>
        </div>
      )}

      <section className="panel" aria-labelledby="users-list-heading">
        <div className="panel__header">
          <div className="panel__title-group">
            <ShieldCheck size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
            <h2 id="users-list-heading" className="panel__title">
              User Accounts
            </h2>
          </div>
          <span className="vehicle-toolbar__count">
            {isLoading ? 'Loading…' : `${users.length} account${users.length === 1 ? '' : 's'}`}
          </span>
        </div>

        {isLoading ? (
          <div className="panel__body">
            <div className="empty-region" role="status" aria-live="polite">
              <LoaderCircle size={22} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
              <h3 className="empty-region__title">Loading user accounts</h3>
              <p className="empty-region__text">Fetching provisioned accounts from the directory.</p>
            </div>
          </div>
        ) : users.length === 0 ? (
          <div className="panel__body">
            <div className="empty-region">
              <ShieldCheck size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
              <h3 className="empty-region__title">No user accounts found</h3>
              <p className="empty-region__text">
                Click &ldquo;Create User&rdquo; to provision a MANAGER or VIEWER account.
              </p>
            </div>
          </div>
        ) : (
          <div className="vehicle-table-wrap">
            <table className="vehicle-table">
              <thead>
                <tr>
                  <th scope="col">Email</th>
                  <th scope="col">Role</th>
                  <th scope="col">Status</th>
                  <th scope="col">Created At</th>
                </tr>
              </thead>
              <tbody>
                {users.map((account) => (
                  <tr key={account.id}>
                    <td className="vehicle-table__reg">{account.email}</td>
                    <td>
                      <span
                        className={`status-badge ${
                          account.role === 'MANAGER'
                            ? 'status-badge--accent'
                            : 'status-badge--neutral'
                        }`}
                      >
                        {account.role}
                      </span>
                    </td>
                    <td>
                      <span
                        className={`status-badge ${
                          account.enabled ? 'status-badge--accent' : 'status-badge--warning'
                        }`}
                      >
                        {account.enabled ? 'Enabled' : 'Disabled'}
                      </span>
                    </td>
                    <td>{formatDateTime(account.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {isModalOpen && (
        <div
          className="modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-labelledby="create-user-modal-title"
          onClick={(e) => {
            if (e.target === e.currentTarget) closeCreateModal();
          }}
        >
          <div className="modal-panel">
            <div className="modal-panel__header">
              <h2 id="create-user-modal-title" className="modal-panel__title">
                Create User Account
              </h2>
              <button
                type="button"
                className="icon-btn"
                onClick={closeCreateModal}
                aria-label="Close modal"
                disabled={isSubmitting}
              >
                <X size={18} strokeWidth={1.75} aria-hidden="true" />
              </button>
            </div>

            <form className="modal-panel__body" onSubmit={handleSubmit} noValidate>
              {formErrorMessage && (
                <div className="auth-alert auth-alert--error" role="alert">
                  <AlertCircle size={15} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
                  <span>{formErrorMessage}</span>
                </div>
              )}

              <div className="form-field">
                <label htmlFor="new-user-email" className="form-field__label">
                  Email *
                </label>
                <input
                  id="new-user-email"
                  type="email"
                  className="form-field__input"
                  value={form.email}
                  maxLength={255}
                  placeholder="user@company.local"
                  onChange={(e) => setForm((prev) => ({ ...prev, email: e.target.value }))}
                  autoComplete="off"
                />
                {formErrors.email && <span className="form-field__error">{formErrors.email}</span>}
              </div>

              <div className="form-field">
                <label htmlFor="new-user-password" className="form-field__label">
                  Initial Password *
                </label>
                <div className="password-field">
                  <input
                    id="new-user-password"
                    type={showPassword ? 'text' : 'password'}
                    className="form-field__input password-field__input"
                    value={form.password}
                    placeholder="Min 8 chars (max 72 bytes)"
                    onChange={(e) => setForm((prev) => ({ ...prev, password: e.target.value }))}
                    autoComplete="new-password"
                  />
                  <button
                    type="button"
                    className="password-field__toggle"
                    onClick={() => setShowPassword((prev) => !prev)}
                    aria-label={showPassword ? 'Hide password' : 'Show password'}
                  >
                    {showPassword ? (
                      <EyeOff size={16} strokeWidth={1.75} aria-hidden="true" />
                    ) : (
                      <Eye size={16} strokeWidth={1.75} aria-hidden="true" />
                    )}
                  </button>
                </div>
                {formErrors.password && (
                  <span className="form-field__error">{formErrors.password}</span>
                )}
              </div>

              <div className="form-field">
                <label htmlFor="new-user-role" className="form-field__label">
                  Role *
                </label>
                <select
                  id="new-user-role"
                  className="form-field__input"
                  value={form.role}
                  onChange={(e) => setForm((prev) => ({ ...prev, role: e.target.value }))}
                >
                  <option value="VIEWER">VIEWER</option>
                  <option value="MANAGER">MANAGER</option>
                </select>
                {formErrors.role && <span className="form-field__error">{formErrors.role}</span>}
              </div>

              <div className="modal-panel__footer">
                <button
                  type="button"
                  className="btn btn--secondary"
                  onClick={closeCreateModal}
                  disabled={isSubmitting}
                >
                  Cancel
                </button>
                <button type="submit" className="btn btn--primary" disabled={isSubmitting}>
                  {isSubmitting ? 'Creating…' : 'Create User'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </>
  );
}
