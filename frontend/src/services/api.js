const CSRF_COOKIE_NAME = 'XSRF-TOKEN';
const CSRF_HEADER_NAME = 'X-XSRF-TOKEN';
const STATE_CHANGING_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);

export class ApiError extends Error {
  constructor(message, { status = 0, isNetworkError = false, body = null } = {}) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.isNetworkError = isNetworkError;
    this.body = body;
  }
}

export function getCookie(name) {
  if (typeof document === 'undefined' || !document.cookie) {
    return null;
  }
  const prefix = `${encodeURIComponent(name)}=`;
  const parts = document.cookie.split(';');
  for (const part of parts) {
    const trimmed = part.trim();
    if (trimmed.startsWith(prefix)) {
      return decodeURIComponent(trimmed.slice(prefix.length));
    }
  }
  return null;
}

async function parseJsonSafely(response) {
  const contentType = response.headers.get('content-type') || '';
  if (!contentType.includes('application/json')) {
    return null;
  }
  try {
    return await response.json();
  } catch {
    return null;
  }
}

export async function apiRequest(path, { method = 'GET', body = undefined } = {}) {
  const upperMethod = method.toUpperCase();
  const headers = {};

  if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }

  if (STATE_CHANGING_METHODS.has(upperMethod)) {
    const csrfToken = getCookie(CSRF_COOKIE_NAME);
    if (csrfToken) {
      headers[CSRF_HEADER_NAME] = csrfToken;
    }
  }

  let response;
  try {
    response = await fetch(path, {
      method: upperMethod,
      credentials: 'include',
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
  } catch {
    throw new ApiError('Unable to reach the server. Please check your connection and try again.', {
      status: 0,
      isNetworkError: true,
    });
  }

  if (response.status === 204) {
    return null;
  }

  const data = await parseJsonSafely(response);

  if (!response.ok) {
    const fallbackMessage =
      response.status === 401
        ? 'Authentication required.'
        : response.status === 403
          ? 'You do not have permission to perform this action.'
          : 'An unexpected server error occurred. Please try again.';
    const message = data?.error || fallbackMessage;
    throw new ApiError(message, {
      status: response.status,
      body: data,
    });
  }

  return data;
}

export function fetchCsrfToken() {
  return apiRequest('/api/auth/csrf', { method: 'GET' });
}

export async function loginRequest(email, password) {
  if (!getCookie(CSRF_COOKIE_NAME)) {
    await fetchCsrfToken();
  }
  const user = await apiRequest('/api/auth/login', {
    method: 'POST',
    body: { email, password },
  });
  // Refresh CSRF token immediately because login invalidates the pre-login token.
  await fetchCsrfToken();
  return user;
}

export function fetchCurrentUser() {
  return apiRequest('/api/auth/me', { method: 'GET' });
}

export async function logoutRequest() {
  if (!getCookie(CSRF_COOKIE_NAME)) {
    await fetchCsrfToken();
  }
  return apiRequest('/api/auth/logout', { method: 'POST' });
}
