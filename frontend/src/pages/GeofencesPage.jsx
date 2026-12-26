import { useCallback, useEffect, useRef, useState } from 'react';
import L from 'leaflet';
import {
  AlertCircle,
  Hexagon,
  LoaderCircle,
  MapPin,
  Pencil,
  Plus,
  Power,
  RefreshCw,
  X,
} from 'lucide-react';
import { PageHeader } from '../components/layout/PageHeader.jsx';
import { useAuth } from '../context/AuthContext.jsx';
import { ApiError, apiRequest } from '../services/api.js';

const DEFAULT_CENTER = [20, 0];
const DEFAULT_ZOOM = 2;
const EVENT_LIMIT_OPTIONS = [25, 50, 100, 250, 500];

const EMPTY_FORM = {
  name: '',
  description: '',
  centerLatitude: '',
  centerLongitude: '',
  radiusMeters: '500',
};

function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return date.toLocaleString();
}

function formatCoord(value) {
  return typeof value === 'number' && Number.isFinite(value) ? value.toFixed(5) : '—';
}

function formatRadius(value) {
  if (typeof value !== 'number' || !Number.isFinite(value)) return '—';
  if (value >= 1000) {
    return `${(value / 1000).toFixed(2)} km (${Math.round(value)} m)`;
  }
  return `${Math.round(value)} m`;
}

export function GeofencesPage() {
  const { role } = useAuth();
  const isManager = role === 'MANAGER';

  const [geofences, setGeofences] = useState([]);
  const [vehicles, setVehicles] = useState([]);
  const [events, setEvents] = useState([]);

  const [geofencesLoading, setGeofencesLoading] = useState(true);
  const [geofencesError, setGeofencesError] = useState('');
  const [eventsLoading, setEventsLoading] = useState(true);
  const [eventsError, setEventsError] = useState('');

  // Event filters
  const [eventGeofenceFilter, setEventGeofenceFilter] = useState('');
  const [eventVehicleFilter, setEventVehicleFilter] = useState('');
  const [eventTypeFilter, setEventTypeFilter] = useState('');
  const [eventLimit, setEventLimit] = useState(100);

  // Selected geofence for map focus
  const [selectedGeofenceId, setSelectedGeofenceId] = useState(null);

  // Manager create/edit form state
  const [formMode, setFormMode] = useState(null); // null | 'create' | 'edit'
  const [editingId, setEditingId] = useState(null);
  const [form, setForm] = useState(EMPTY_FORM);
  const [formErrors, setFormErrors] = useState({});
  const [formErrorMessage, setFormErrorMessage] = useState('');
  const [isSaving, setIsSaving] = useState(false);
  const [togglingId, setTogglingId] = useState(null);

  // Leaflet map refs
  const mapContainerRef = useRef(null);
  const mapInstanceRef = useRef(null);
  const tileLayerRef = useRef(null);
  const geofenceLayerRef = useRef(null);
  const previewLayerRef = useRef(null);
  const resizeObserverRef = useRef(null);
  const formModeRef = useRef(formMode);
  const isManagerRef = useRef(isManager);
  const hasFittedInitialRef = useRef(false);

  formModeRef.current = formMode;
  isManagerRef.current = isManager;

  const loadGeofences = useCallback(async () => {
    setGeofencesLoading(true);
    setGeofencesError('');
    try {
      const data = await apiRequest('/api/geofences');
      setGeofences(Array.isArray(data) ? data : []);
    } catch (error) {
      setGeofencesError(
        error instanceof ApiError
          ? error.message
          : 'Unable to load geofences. Please try again.'
      );
    } finally {
      setGeofencesLoading(false);
    }
  }, []);

  const loadVehicles = useCallback(async () => {
    try {
      const data = await apiRequest('/api/vehicles');
      setVehicles(Array.isArray(data) ? data : []);
    } catch {
      // Non-fatal: event filtering still works by geofence and type.
    }
  }, []);

  const loadEvents = useCallback(async () => {
    setEventsLoading(true);
    setEventsError('');

    const params = new URLSearchParams();
    if (eventGeofenceFilter) params.set('geofenceId', eventGeofenceFilter);
    if (eventVehicleFilter) params.set('vehicleId', eventVehicleFilter);
    if (eventTypeFilter) params.set('eventType', eventTypeFilter);
    if (eventLimit) params.set('limit', String(eventLimit));

    const query = params.toString();
    const url = query ? `/api/geofence-events?${query}` : '/api/geofence-events';

    try {
      const data = await apiRequest(url);
      setEvents(Array.isArray(data) ? data : []);
    } catch (error) {
      setEventsError(
        error instanceof ApiError
          ? error.message
          : 'Unable to load geofence events. Please try again.'
      );
    } finally {
      setEventsLoading(false);
    }
  }, [eventGeofenceFilter, eventVehicleFilter, eventTypeFilter, eventLimit]);

  useEffect(() => {
    loadGeofences();
    loadVehicles();
  }, [loadGeofences, loadVehicles]);

  useEffect(() => {
    loadEvents();
  }, [loadEvents]);

  // Initialize Leaflet map and cleanup on unmount
  useEffect(() => {
    const container = mapContainerRef.current;
    if (!container) {
      return undefined;
    }

    const map = L.map(container, {
      center: DEFAULT_CENTER,
      zoom: DEFAULT_ZOOM,
      zoomControl: true,
    });

    const tileLayer = L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; OpenStreetMap contributors',
    }).addTo(map);

    const geofenceLayer = L.layerGroup().addTo(map);
    const previewLayer = L.layerGroup().addTo(map);

    const handleMapClick = (event) => {
      if (!isManagerRef.current || !formModeRef.current) {
        return;
      }
      const { lat, lng } = event.latlng;
      setForm((prev) => ({
        ...prev,
        centerLatitude: lat.toFixed(6),
        centerLongitude: lng.toFixed(6),
      }));
      setFormErrors((prev) => {
        const next = { ...prev };
        delete next.centerLatitude;
        delete next.centerLongitude;
        return next;
      });
    };

    map.on('click', handleMapClick);

    mapInstanceRef.current = map;
    tileLayerRef.current = tileLayer;
    geofenceLayerRef.current = geofenceLayer;
    previewLayerRef.current = previewLayer;

    const handleWindowResize = () => map.invalidateSize({ animate: false });
    window.addEventListener('resize', handleWindowResize);

    if (typeof ResizeObserver !== 'undefined') {
      const observer = new ResizeObserver(() => map.invalidateSize({ animate: false }));
      observer.observe(container);
      resizeObserverRef.current = observer;
    }

    const invalidateTimer = window.setTimeout(() => map.invalidateSize({ animate: false }), 100);

    return () => {
      window.clearTimeout(invalidateTimer);
      window.removeEventListener('resize', handleWindowResize);
      if (resizeObserverRef.current) {
        resizeObserverRef.current.disconnect();
        resizeObserverRef.current = null;
      }
      map.off('click', handleMapClick);
      geofenceLayer.clearLayers();
      previewLayer.clearLayers();
      if (tileLayerRef.current) {
        map.removeLayer(tileLayerRef.current);
        tileLayerRef.current = null;
      }
      map.off();
      map.remove();
      mapInstanceRef.current = null;
      geofenceLayerRef.current = null;
      previewLayerRef.current = null;
    };
  }, []);

  // Render persisted geofences on the map
  useEffect(() => {
    const map = mapInstanceRef.current;
    const layer = geofenceLayerRef.current;
    if (!map || !layer) {
      return;
    }

    layer.clearLayers();

    const bounds = [];
    geofences.forEach((geofence) => {
      const isSelected = geofence.id === selectedGeofenceId;
      const isActive = geofence.status === 'ACTIVE';

      const circle = L.circle([geofence.centerLatitude, geofence.centerLongitude], {
        radius: geofence.radiusMeters,
        color: isSelected ? '#0d5c56' : isActive ? '#0f766e' : '#647181',
        weight: isSelected ? 3 : 2,
        opacity: isActive ? 0.9 : 0.65,
        fillColor: isActive ? '#149086' : '#93a7be',
        fillOpacity: isSelected ? 0.24 : isActive ? 0.14 : 0.08,
        dashArray: isActive ? undefined : '6 6',
      });

      const tooltipEl = document.createElement('span');
      tooltipEl.textContent = `${geofence.name} (${Math.round(geofence.radiusMeters)} m)`;
      circle.bindTooltip(tooltipEl, { direction: 'top' });

      circle.on('click', () => {
        if (!formModeRef.current) {
          setSelectedGeofenceId(geofence.id);
        }
      });

      circle.addTo(layer);
      bounds.push(circle.getBounds());
    });

    if (!hasFittedInitialRef.current && bounds.length > 0) {
      const combined = bounds.reduce((acc, b) => acc.extend(b), L.latLngBounds(bounds[0].getSouthWest(), bounds[0].getNorthEast()));
      map.fitBounds(combined, { padding: [36, 36], maxZoom: 15 });
      hasFittedInitialRef.current = true;
    }
  }, [geofences, selectedGeofenceId]);

  // Render live preview circle while Manager is creating or editing
  useEffect(() => {
    const map = mapInstanceRef.current;
    const previewLayer = previewLayerRef.current;
    if (!map || !previewLayer) {
      return;
    }

    previewLayer.clearLayers();
    if (!isManager || !formMode) {
      return;
    }

    const lat = Number(form.centerLatitude);
    const lng = Number(form.centerLongitude);
    const radius = Number(form.radiusMeters);

    if (
      form.centerLatitude === '' ||
      form.centerLongitude === '' ||
      !Number.isFinite(lat) ||
      !Number.isFinite(lng) ||
      lat < -90 ||
      lat > 90 ||
      lng < -180 ||
      lng > 180
    ) {
      return;
    }

    L.circleMarker([lat, lng], {
      radius: 6,
      color: '#0e1c2e',
      weight: 2,
      fillColor: '#2ea89d',
      fillOpacity: 1,
    }).addTo(previewLayer);

    if (Number.isFinite(radius) && radius >= 10 && radius <= 100000) {
      L.circle([lat, lng], {
        radius,
        color: '#0e1c2e',
        weight: 2,
        dashArray: '5 5',
        fillColor: '#2ea89d',
        fillOpacity: 0.2,
      }).addTo(previewLayer);
    }
  }, [isManager, formMode, form.centerLatitude, form.centerLongitude, form.radiusMeters]);

  const focusGeofenceOnMap = (geofence) => {
    setSelectedGeofenceId(geofence.id);
    const map = mapInstanceRef.current;
    if (map) {
      const circleBounds = L.circle([geofence.centerLatitude, geofence.centerLongitude], {
        radius: geofence.radiusMeters,
      }).getBounds();
      map.fitBounds(circleBounds, { padding: [48, 48], maxZoom: 16 });
    }
  };

  const openCreateForm = () => {
    setFormMode('create');
    setEditingId(null);
    setForm(EMPTY_FORM);
    setFormErrors({});
    setFormErrorMessage('');
  };

  const openEditForm = (geofence) => {
    setFormMode('edit');
    setEditingId(geofence.id);
    setForm({
      name: geofence.name,
      description: geofence.description || '',
      centerLatitude: String(geofence.centerLatitude),
      centerLongitude: String(geofence.centerLongitude),
      radiusMeters: String(geofence.radiusMeters),
    });
    setFormErrors({});
    setFormErrorMessage('');
    focusGeofenceOnMap(geofence);
  };

  const closeForm = () => {
    setFormMode(null);
    setEditingId(null);
    setForm(EMPTY_FORM);
    setFormErrors({});
    setFormErrorMessage('');
  };

  const validateForm = () => {
    const errors = {};
    const trimmedName = form.name.trim();
    if (!trimmedName) {
      errors.name = 'Geofence name is required.';
    } else if (trimmedName.length > 120) {
      errors.name = 'Name must be at most 120 characters.';
    }

    if (form.description.trim().length > 500) {
      errors.description = 'Description must be at most 500 characters.';
    }

    const lat = Number(form.centerLatitude);
    if (form.centerLatitude === '' || !Number.isFinite(lat) || lat < -90 || lat > 90) {
      errors.centerLatitude = 'Enter a valid latitude (-90 to 90) or click the map.';
    }

    const lng = Number(form.centerLongitude);
    if (form.centerLongitude === '' || !Number.isFinite(lng) || lng < -180 || lng > 180) {
      errors.centerLongitude = 'Enter a valid longitude (-180 to 180) or click the map.';
    }

    const radius = Number(form.radiusMeters);
    if (form.radiusMeters === '' || !Number.isFinite(radius) || radius < 10 || radius > 100000) {
      errors.radiusMeters = 'Radius must be between 10 and 100,000 metres.';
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

    setIsSaving(true);
    setFormErrors({});
    setFormErrorMessage('');

    const payload = {
      name: form.name.trim(),
      description: form.description.trim() || null,
      centerLatitude: Number(form.centerLatitude),
      centerLongitude: Number(form.centerLongitude),
      radiusMeters: Number(form.radiusMeters),
    };

    try {
      const saved =
        formMode === 'edit' && editingId != null
          ? await apiRequest(`/api/geofences/${editingId}`, { method: 'PUT', body: payload })
          : await apiRequest('/api/geofences', { method: 'POST', body: payload });

      await loadGeofences();
      closeForm();
      if (saved?.id) {
        focusGeofenceOnMap(saved);
      }
    } catch (error) {
      if (error instanceof ApiError) {
        setFormErrorMessage(error.message);
        if (error.body?.fieldErrors && typeof error.body.fieldErrors === 'object') {
          setFormErrors(error.body.fieldErrors);
        }
      } else {
        setFormErrorMessage('Unable to save geofence. Please try again.');
      }
    } finally {
      setIsSaving(false);
    }
  };

  const handleToggleStatus = async (geofence) => {
    const nextStatus = geofence.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    setTogglingId(geofence.id);
    setGeofencesError('');
    try {
      await apiRequest(`/api/geofences/${geofence.id}/status`, {
        method: 'PATCH',
        body: { status: nextStatus },
      });
      await loadGeofences();
    } catch (error) {
      setGeofencesError(
        error instanceof ApiError
          ? error.message
          : 'Unable to update geofence status. Please try again.'
      );
    } finally {
      setTogglingId(null);
    }
  };

  const handleRefreshAll = () => {
    loadGeofences();
    loadEvents();
  };

  return (
    <>
      <PageHeader
        title="Geofences"
        description={
          isManager
            ? 'Define circular operational zones and monitor vehicle ENTER/EXIT events.'
            : 'Read-only view of circular operational zones and vehicle ENTER/EXIT events.'
        }
        breadcrumbs={[
          { label: 'Control Room', to: '/' },
          { label: 'Logistics' },
          { label: 'Geofences' },
        ]}
        actions={
          <div style={{ display: 'flex', gap: 'var(--space-2)' }}>
            <button
              type="button"
              className="btn btn--secondary"
              onClick={handleRefreshAll}
              disabled={geofencesLoading || eventsLoading}
            >
              <RefreshCw
                size={14}
                strokeWidth={1.75}
                className={geofencesLoading || eventsLoading ? 'vehicle-spinner' : undefined}
                aria-hidden="true"
              />
              Refresh
            </button>
            {isManager && (
              <button
                type="button"
                className="btn btn--primary"
                onClick={openCreateForm}
                disabled={formMode === 'create'}
              >
                <Plus size={14} strokeWidth={2} aria-hidden="true" />
                New Geofence
              </button>
            )}
          </div>
        }
      />

      {geofencesError && (
        <div className="auth-alert auth-alert--error vehicle-notice" role="alert">
          <div style={{ display: 'flex', alignItems: 'flex-start', gap: 'var(--space-2)' }}>
            <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
            <span>{geofencesError}</span>
          </div>
          <button type="button" className="btn btn--secondary" onClick={loadGeofences}>
            Retry
          </button>
        </div>
      )}

      <div className="geofences-top-grid">
        {/* Geofences List Panel */}
        <section className="panel" aria-labelledby="geofences-list-heading">
          <div className="panel__header">
            <div className="panel__title-group">
              <Hexagon size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
              <h2 id="geofences-list-heading" className="panel__title">
                Geofence Zones
              </h2>
            </div>
            <span className="vehicle-toolbar__count">
              {geofencesLoading
                ? 'Loading…'
                : `${geofences.length} zone${geofences.length === 1 ? '' : 's'}`}
            </span>
          </div>

          {geofencesLoading ? (
            <div className="panel__body">
              <div className="empty-region" role="status" aria-live="polite">
                <LoaderCircle size={22} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
                <h3 className="empty-region__title">Loading geofences</h3>
                <p className="empty-region__text">Fetching circular operational boundaries.</p>
              </div>
            </div>
          ) : geofences.length === 0 ? (
            <div className="panel__body">
              <div className="empty-region">
                <Hexagon size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
                <h3 className="empty-region__title">No geofences defined</h3>
                <p className="empty-region__text">
                  {isManager
                    ? 'Click "New Geofence" to define a circular zone on the map.'
                    : 'No operational geofences have been configured yet.'}
                </p>
              </div>
            </div>
          ) : (
            <div className="vehicle-table-wrap">
              <table className="vehicle-table">
                <thead>
                  <tr>
                    <th scope="col">Name</th>
                    <th scope="col">Centre</th>
                    <th scope="col">Radius</th>
                    <th scope="col">Status</th>
                    <th scope="col" className="vehicle-table__actions-col">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {geofences.map((geofence) => {
                    const isSelected = geofence.id === selectedGeofenceId;
                    const isActive = geofence.status === 'ACTIVE';
                    return (
                      <tr
                        key={geofence.id}
                        className={isSelected ? 'geofences-row--selected' : undefined}
                      >
                        <td>
                          <div className="vehicle-table__reg">{geofence.name}</div>
                          {geofence.description && (
                            <div className="vehicle-table__sub">{geofence.description}</div>
                          )}
                        </td>
                        <td className="mono">
                          {formatCoord(geofence.centerLatitude)}, {formatCoord(geofence.centerLongitude)}
                        </td>
                        <td className="mono">{formatRadius(geofence.radiusMeters)}</td>
                        <td>
                          <span
                            className={`status-badge ${
                              isActive ? 'status-badge--accent' : 'status-badge--neutral'
                            }`}
                          >
                            {isActive ? 'Active' : 'Inactive'}
                          </span>
                        </td>
                        <td className="vehicle-table__actions-col">
                          <div className="geofences-actions-cell">
                            <button
                              type="button"
                              className="btn btn--secondary"
                              onClick={() => focusGeofenceOnMap(geofence)}
                              title="Focus on map"
                            >
                              <MapPin size={13} strokeWidth={1.75} aria-hidden="true" />
                              View
                            </button>
                            {isManager && (
                              <>
                                <button
                                  type="button"
                                  className="btn btn--secondary"
                                  onClick={() => openEditForm(geofence)}
                                  title="Edit geofence"
                                >
                                  <Pencil size={13} strokeWidth={1.75} aria-hidden="true" />
                                  Edit
                                </button>
                                <button
                                  type="button"
                                  className="btn btn--secondary"
                                  onClick={() => handleToggleStatus(geofence)}
                                  disabled={togglingId === geofence.id}
                                  title={isActive ? 'Deactivate geofence' : 'Activate geofence'}
                                >
                                  <Power size={13} strokeWidth={1.75} aria-hidden="true" />
                                  {isActive ? 'Deactivate' : 'Activate'}
                                </button>
                              </>
                            )}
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

        {/* Map & Manager Create/Edit Panel */}
        <section className="panel geofences-map-panel" aria-labelledby="geofences-map-heading">
          <div className="panel__header">
            <div className="panel__title-group">
              <MapPin size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
              <h2 id="geofences-map-heading" className="panel__title">
                Zone Map
              </h2>
            </div>
            {isManager && formMode && (
              <span className="status-badge status-badge--accent">
                {formMode === 'edit' ? 'Editing Circle' : 'Placing New Circle'}
              </span>
            )}
          </div>

          <div className="geofences-map-wrap">
            <div
              ref={mapContainerRef}
              className={`geofences-map-canvas${
                isManager && formMode ? ' geofences-map-canvas--picking' : ''
              }`}
              aria-label="Geofences map"
            />
          </div>

          <div className="geofences-map-hint">
            <span>
              {isManager && formMode
                ? 'Click anywhere on the map to set the circle centre. Adjust radius below to preview.'
                : 'Select a geofence row or click a circle to inspect it.'}
            </span>
          </div>

          {isManager && formMode && (
            <form className="geofences-form" onSubmit={handleSubmit} noValidate>
              <div className="geofences-form__header">
                <h3 className="geofences-form__title">
                  {formMode === 'edit' ? 'Edit Geofence' : 'Create Circle Geofence'}
                </h3>
                <button
                  type="button"
                  className="icon-btn"
                  onClick={closeForm}
                  aria-label="Cancel geofence form"
                >
                  <X size={16} strokeWidth={1.75} aria-hidden="true" />
                </button>
              </div>

              {formErrorMessage && (
                <div className="auth-alert auth-alert--error" role="alert">
                  <AlertCircle size={15} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
                  <span>{formErrorMessage}</span>
                </div>
              )}

              <div className="geofences-form__field">
                <label htmlFor="geofence-name" className="geofences-form__label">
                  Name *
                </label>
                <input
                  id="geofence-name"
                  type="text"
                  className="geofences-form__input"
                  value={form.name}
                  maxLength={120}
                  onChange={(e) => setForm((prev) => ({ ...prev, name: e.target.value }))}
                  placeholder="e.g. Central Depot"
                />
                {formErrors.name && <span className="geofences-form__error">{formErrors.name}</span>}
              </div>

              <div className="geofences-form__field">
                <label htmlFor="geofence-description" className="geofences-form__label">
                  Description
                </label>
                <input
                  id="geofence-description"
                  type="text"
                  className="geofences-form__input"
                  value={form.description}
                  maxLength={500}
                  onChange={(e) => setForm((prev) => ({ ...prev, description: e.target.value }))}
                  placeholder="Optional operational note"
                />
                {formErrors.description && (
                  <span className="geofences-form__error">{formErrors.description}</span>
                )}
              </div>

              <div className="geofences-form__grid">
                <div className="geofences-form__field">
                  <label htmlFor="geofence-lat" className="geofences-form__label">
                    Centre Lat *
                  </label>
                  <input
                    id="geofence-lat"
                    type="number"
                    step="any"
                    className="geofences-form__input mono"
                    value={form.centerLatitude}
                    onChange={(e) =>
                      setForm((prev) => ({ ...prev, centerLatitude: e.target.value }))
                    }
                    placeholder="12.97160"
                  />
                  {formErrors.centerLatitude && (
                    <span className="geofences-form__error">{formErrors.centerLatitude}</span>
                  )}
                </div>

                <div className="geofences-form__field">
                  <label htmlFor="geofence-lng" className="geofences-form__label">
                    Centre Lng *
                  </label>
                  <input
                    id="geofence-lng"
                    type="number"
                    step="any"
                    className="geofences-form__input mono"
                    value={form.centerLongitude}
                    onChange={(e) =>
                      setForm((prev) => ({ ...prev, centerLongitude: e.target.value }))
                    }
                    placeholder="77.59460"
                  />
                  {formErrors.centerLongitude && (
                    <span className="geofences-form__error">{formErrors.centerLongitude}</span>
                  )}
                </div>

                <div className="geofences-form__field">
                  <label htmlFor="geofence-radius" className="geofences-form__label">
                    Radius (m) *
                  </label>
                  <input
                    id="geofence-radius"
                    type="number"
                    min="10"
                    max="100000"
                    step="1"
                    className="geofences-form__input mono"
                    value={form.radiusMeters}
                    onChange={(e) =>
                      setForm((prev) => ({ ...prev, radiusMeters: e.target.value }))
                    }
                  />
                  {formErrors.radiusMeters && (
                    <span className="geofences-form__error">{formErrors.radiusMeters}</span>
                  )}
                </div>
              </div>

              {formMode === 'edit' && (
                <p style={{ fontSize: 'var(--text-xs)', color: 'var(--color-text-muted)' }}>
                  Changing the centre or radius resets vehicle containment baselines; the next GPS
                  reading establishes a fresh baseline without emitting an event.
                </p>
              )}

              <div className="geofences-form__actions">
                <button type="button" className="btn btn--secondary" onClick={closeForm}>
                  Cancel
                </button>
                <button type="submit" className="btn btn--primary" disabled={isSaving}>
                  {isSaving
                    ? 'Saving…'
                    : formMode === 'edit'
                      ? 'Save Changes'
                      : 'Create Geofence'}
                </button>
              </div>
            </form>
          )}
        </section>
      </div>

      {/* Historical ENTER / EXIT Events Panel */}
      <section className="panel" aria-labelledby="geofence-events-heading">
        <div className="panel__header">
          <div className="panel__title-group">
            <h2 id="geofence-events-heading" className="panel__title">
              ENTER / EXIT Event History
            </h2>
          </div>
          <span className="vehicle-toolbar__count">
            {eventsLoading
              ? 'Loading…'
              : `${events.length} event${events.length === 1 ? '' : 's'}`}
          </span>
        </div>

        <div className="trips-filter-bar">
          <div className="trips-filter-bar__fields">
            <div className="trips-filter-field">
              <label htmlFor="event-geofence-filter" className="trips-filter-field__label">
                Geofence
              </label>
              <select
                id="event-geofence-filter"
                className="vehicle-filter-select"
                value={eventGeofenceFilter}
                onChange={(e) => setEventGeofenceFilter(e.target.value)}
              >
                <option value="">All geofences</option>
                {geofences.map((g) => (
                  <option key={g.id} value={g.id}>
                    {g.name}
                  </option>
                ))}
              </select>
            </div>

            <div className="trips-filter-field">
              <label htmlFor="event-vehicle-filter" className="trips-filter-field__label">
                Vehicle
              </label>
              <select
                id="event-vehicle-filter"
                className="vehicle-filter-select"
                value={eventVehicleFilter}
                onChange={(e) => setEventVehicleFilter(e.target.value)}
              >
                <option value="">All vehicles</option>
                {vehicles.map((v) => (
                  <option key={v.id} value={v.id}>
                    {v.registrationNumber}
                  </option>
                ))}
              </select>
            </div>

            <div className="trips-filter-field">
              <label htmlFor="event-type-filter" className="trips-filter-field__label">
                Event Type
              </label>
              <select
                id="event-type-filter"
                className="vehicle-filter-select"
                value={eventTypeFilter}
                onChange={(e) => setEventTypeFilter(e.target.value)}
              >
                <option value="">All types</option>
                <option value="ENTER">ENTER</option>
                <option value="EXIT">EXIT</option>
              </select>
            </div>

            <div className="trips-filter-field">
              <label htmlFor="event-limit-filter" className="trips-filter-field__label">
                Limit
              </label>
              <select
                id="event-limit-filter"
                className="vehicle-filter-select"
                value={eventLimit}
                onChange={(e) => setEventLimit(Number(e.target.value))}
              >
                {EVENT_LIMIT_OPTIONS.map((limitOption) => (
                  <option key={limitOption} value={limitOption}>
                    {limitOption}
                  </option>
                ))}
              </select>
            </div>

            {(eventGeofenceFilter || eventVehicleFilter || eventTypeFilter || eventLimit !== 100) && (
              <button
                type="button"
                className="btn btn--secondary"
                onClick={() => {
                  setEventGeofenceFilter('');
                  setEventVehicleFilter('');
                  setEventTypeFilter('');
                  setEventLimit(100);
                }}
              >
                Clear
              </button>
            )}
          </div>
        </div>

        {eventsError && (
          <div className="panel__body">
            <div className="auth-alert auth-alert--error vehicle-notice" role="alert">
              <div style={{ display: 'flex', alignItems: 'flex-start', gap: 'var(--space-2)' }}>
                <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
                <span>{eventsError}</span>
              </div>
              <button type="button" className="btn btn--secondary" onClick={loadEvents}>
                Retry
              </button>
            </div>
          </div>
        )}

        {eventsLoading ? (
          <div className="panel__body">
            <div className="empty-region" role="status" aria-live="polite">
              <LoaderCircle size={22} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
              <h3 className="empty-region__title">Loading geofence events</h3>
              <p className="empty-region__text">Fetching recorded zone transition history.</p>
            </div>
          </div>
        ) : events.length === 0 ? (
          <div className="panel__body">
            <div className="empty-region">
              <Hexagon size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
              <h3 className="empty-region__title">No geofence events found</h3>
              <p className="empty-region__text">
                ENTER and EXIT events appear when vehicles cross an active geofence boundary after
                an initial baseline GPS reading.
              </p>
            </div>
          </div>
        ) : (
          <div className="vehicle-table-wrap">
            <table className="vehicle-table">
              <thead>
                <tr>
                  <th scope="col">Vehicle</th>
                  <th scope="col">Geofence</th>
                  <th scope="col">Event</th>
                  <th scope="col">Coordinates</th>
                  <th scope="col">Recorded At</th>
                </tr>
              </thead>
              <tbody>
                {events.map((eventItem) => (
                  <tr key={eventItem.id}>
                    <td className="vehicle-table__reg">{eventItem.vehicleRegistrationNumber}</td>
                    <td>{eventItem.geofenceName}</td>
                    <td>
                      <span
                        className={`status-badge ${
                          eventItem.eventType === 'ENTER'
                            ? 'geofence-event-badge--enter'
                            : 'geofence-event-badge--exit'
                        }`}
                      >
                        {eventItem.eventType}
                      </span>
                    </td>
                    <td className="mono">
                      {formatCoord(eventItem.latitude)}, {formatCoord(eventItem.longitude)}
                    </td>
                    <td>{formatDateTime(eventItem.recordedAt)}</td>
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
