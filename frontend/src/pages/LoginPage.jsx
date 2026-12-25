import { useState } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { AlertCircle, Compass, Eye, EyeOff, LoaderCircle } from 'lucide-react';
import { useAuth } from '../context/AuthContext.jsx';
import { ApiError } from '../services/api.js';

export function LoginPage() {
  const { isAuthenticated, isLoading, login, sessionError } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState('');
  const [errorTone, setErrorTone] = useState('error');

  const redirectTarget = location.state?.from?.pathname || '/';

  if (isLoading) {
    return (
      <div className="auth-status-page" role="status" aria-live="polite">
        <div className="auth-status-card">
          <h1 className="auth-status-card__title">Verifying session</h1>
          <p className="auth-status-card__text">
            Checking your active session with the Fleet Operations Control Room.
          </p>
        </div>
      </div>
    );
  }

  if (isAuthenticated) {
    return <Navigate to={redirectTarget} replace />;
  }

  const handleSubmit = async (event) => {
    event.preventDefault();
    setErrorMessage('');

    const trimmedEmail = email.trim();
    if (!trimmedEmail || !password) {
      setErrorTone('error');
      setErrorMessage('Enter both your email address and password.');
      return;
    }

    setIsSubmitting(true);
    try {
      await login(trimmedEmail, password);
      navigate(redirectTarget, { replace: true });
    } catch (error) {
      if (error instanceof ApiError) {
        if (error.status === 401) {
          setErrorTone('error');
          setErrorMessage(error.message || 'Invalid email or password.');
        } else if (error.isNetworkError || error.status >= 500) {
          setErrorTone('warning');
          setErrorMessage(
            error.message || 'Unable to reach the authentication service. Please try again.'
          );
        } else {
          setErrorTone('error');
          setErrorMessage(error.message || 'Sign-in could not be completed. Please try again.');
        }
      } else {
        setErrorTone('warning');
        setErrorMessage('Unable to complete sign-in. Please try again.');
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  const displayedError = errorMessage || sessionError || '';
  const displayedTone = errorMessage ? errorTone : 'warning';

  return (
    <main className="login-page">
      <section className="login-card" aria-labelledby="login-title">
        <header className="login-card__brand">
          <span className="login-card__brand-mark" aria-hidden="true">
            <Compass size={18} strokeWidth={2} />
          </span>
          <div className="login-card__brand-text">
            <span className="login-card__brand-name">Fleet Intelligence</span>
            <span className="login-card__brand-sub">Operations Control Room</span>
          </div>
        </header>

        <div className="login-card__body">
          <div className="login-card__heading">
            <h1 id="login-title" className="login-card__title">
              Sign in
            </h1>
            <p className="login-card__subtitle">
              Authenticate to access the fleet operations workspace.
            </p>
          </div>

          {displayedError && (
            <div
              className={`auth-alert auth-alert--${displayedTone}`}
              role="alert"
              aria-live="assertive"
            >
              <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
              <span>{displayedError}</span>
            </div>
          )}

          <form className="login-form" onSubmit={handleSubmit} noValidate>
            <div className="form-field">
              <label htmlFor="login-email" className="form-field__label">
                Email address
              </label>
              <input
                id="login-email"
                name="email"
                type="email"
                autoComplete="username"
                required
                className="form-field__input"
                value={email}
                onChange={(event) => setEmail(event.target.value)}
                disabled={isSubmitting}
                placeholder="name@company.local"
              />
            </div>

            <div className="form-field">
              <label htmlFor="login-password" className="form-field__label">
                Password
              </label>
              <div className="password-field">
                <input
                  id="login-password"
                  name="password"
                  type={showPassword ? 'text' : 'password'}
                  autoComplete="current-password"
                  required
                  className="form-field__input password-field__input"
                  value={password}
                  onChange={(event) => setPassword(event.target.value)}
                  disabled={isSubmitting}
                  placeholder="Enter password"
                />
                <button
                  type="button"
                  className="password-field__toggle"
                  onClick={() => setShowPassword((prev) => !prev)}
                  aria-label={showPassword ? 'Hide password' : 'Show password'}
                  aria-pressed={showPassword}
                  disabled={isSubmitting}
                >
                  {showPassword ? (
                    <EyeOff size={16} strokeWidth={1.75} aria-hidden="true" />
                  ) : (
                    <Eye size={16} strokeWidth={1.75} aria-hidden="true" />
                  )}
                </button>
              </div>
            </div>

            <button
              type="submit"
              className="btn btn--primary login-form__submit"
              disabled={isSubmitting}
            >
              {isSubmitting && (
                <LoaderCircle size={15} strokeWidth={2} className="login-spinner" aria-hidden="true" />
              )}
              <span>{isSubmitting ? 'Signing in...' : 'Sign in'}</span>
            </button>
          </form>
        </div>

        <footer className="login-card__footer">
          <span className="mono">Session-backed authentication</span>
          <span>Authorized personnel only</span>
        </footer>
      </section>
    </main>
  );
}
