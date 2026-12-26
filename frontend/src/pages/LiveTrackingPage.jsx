import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import L from 'leaflet';
import {
  AlertCircle,
  LoaderCircle,
  Navigation,
  Play,
  Radar,
  RefreshCw,
  Square,
  X,
} from 'lucide-react';
import { PageHeader } from '../components/layout/PageHeader.jsx';
import { useAuth } from '../context/AuthContext.jsx';
import { ApiError, apiRequest } from '../services/api.js';

const POLL_INTERVAL_MS = 5000;
const STALE_THRESHOLD_MS = 2 * 60 * 1000;
const TRAIL_LIMIT = 50;
const DEFAULT_CENTER = [20, 0];
const DEFAULT_ZOOM = 2;
const FOCUS_ZOOM = 14;

function isLocationStale(recordedAt) {
  if (!recordedAt) return true;
  const time = new Date(recordedAt).getTime();
  if (Number.isNaN(time)) return true;
  return Date.now() - time > STALE_THRESHOLD_MS;
}

function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return date.toLocaleString();
}

function formatSpeed(value) {
  return typeof value === 'number' && Number.isFinite(value) ? `${value.toFixed(1)} km/h` : '—';
}

function formatHeading(value) {
  return typeof value === 'number' && Number.isFinite(value) ? `${Math.round(value)}°` : '—';
}

function formatAccuracy(value) {
  return typeof value === 'number' && Number.isFinite(value) ? `±${value.toFixed(1)} m` : '—';
}

function formatCoordinate(value) {
  return typeof value === 'number' && Number.isFinite(value) ? value.toFixed(5) : '—';
}

function createVehicleMarkerIcon({ isSelected, isStale }) {
  const classes = ['tracking-marker'];
  if (isStale) classes.push('tracking-marker--stale');
  if (isSelected) classes.push('tracking-marker--selected');

  return L.divIcon({
    className: 'tracking-marker-icon',
    html: `<div class="${classes.join(' ')}"><span class="tracking-marker__dot"></span></div>`,
    iconSize: [24, 24],
    iconAnchor: [12, 12],
    popupAnchor: [0, -14],
  });
}

function buildPopupElement(location, stale) {
  const container = document.createElement('div');
  container.className = 'tracking-popup';

  const header = document.createElement('div');
  header.className = 'tracking-popup__header';

  const reg = document.createElement('span');
  reg.className = 'tracking-popup__reg';
  reg.textContent = location.vehicleRegistrationNumber ?? `Vehicle #${location.vehicleId}`;
  header.appendChild(reg);

  const badge = document.createElement('span');
  badge.className = `status-badge ${stale ? 'status-badge--warning' : 'status-badge--accent'}`;
  badge.textContent = stale ? 'Stale' : 'Live';
  header.appendChild(badge);
  container.appendChild(header);

  const rows = [
    ['Speed', formatSpeed(location.speedKmh)],
    ['Heading', formatHeading(location.headingDeg)],
    ['Accuracy', formatAccuracy(location.accuracyMeters)],
    ['Source', location.source ?? '—'],
    ['Recorded', formatDateTime(location.recordedAt)],
  ];

  for (const [label, value] of rows) {
    const row = document.createElement('div');
    row.className = 'tracking-popup__row';

    const labelEl = document.createElement('span');
    labelEl.className = 'tracking-popup__label';
    labelEl.textContent = label;

    const valueEl = document.createElement('span');
    valueEl.className = 'tracking-popup__value';
    valueEl.textContent = value;

    row.appendChild(labelEl);
    row.appendChild(valueEl);
    container.appendChild(row);
  }

  return container;
}

export function LiveTrackingPage() {
  const { role } = useAuth();
  const isManager = role === 'MANAGER';
  const isDriver = role === 'DRIVER';

  const [locations, setLocations] = useState([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [lastUpdatedAt, setLastUpdatedAt] = useState(null);

  const [selectedVehicleId, setSelectedVehicleId] = useState(null);
  const [trail, setTrail] = useState([]);
  const [trailLoading, setTrailLoading] = useState(false);
  const [trailError, setTrailError] = useState('');

  // Simulator state (MANAGER only)
  const [simulatorStatus, setSimulatorStatus] = useState(null);
  const [simulatorLoading, setSimulatorLoading] = useState(false);
  const [simulatorError, setSimulatorError] = useState('');
  const [simulatorDisabledMsg, setSimulatorDisabledMsg] = useState('');

  // Leaflet and concurrency refs
  const mapContainerRef = useRef(null);
  const mapInstanceRef = useRef(null);
  const tileLayerRef = useRef(null);
  const markersLayerRef = useRef(null);
  const trailLayerRef = useRef(null);
  const markersByVehicleRef = useRef(new Map());
  const hasFittedBoundsRef = useRef(false);
  const resizeObserverRef = useRef(null);

  const mountedRef = useRef(true);
  const latestInFlightRef = useRef(false);
  const trailRequestSeqRef = useRef(0);
  const selectedVehicleIdRef = useRef(null);

  useEffect(() => {
    selectedVehicleIdRef.current = selectedVehicleId;
  }, [selectedVehicleId]);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const selectedLocation = useMemo(
    () => locations.find((item) => item.vehicleId === selectedVehicleId) ?? null,
    [locations, selectedVehicleId]
  );

  const fetchTrail = useCallback(async (vehicleId) => {
    if (!vehicleId) {
      setTrail([]);
      setTrailError('');
      setTrailLoading(false);
      return;
    }

    const requestSeq = ++trailRequestSeqRef.current;
    setTrailLoading(true);
    setTrailError('');

    try {
      const history = await apiRequest(`/api/vehicles/${vehicleId}/locations?limit=${TRAIL_LIMIT}`);
      if (!mountedRef.current || requestSeq !== trailRequestSeqRef.current) {
        return;
      }
      setTrail(Array.isArray(history) ? history : []);
    } catch (error) {
      if (!mountedRef.current || requestSeq !== trailRequestSeqRef.current) {
        return;
      }
      setTrail([]);
      setTrailError(
        error instanceof ApiError
          ? error.message
          : 'Unable to load location history for this vehicle.'
      );
    } finally {
      if (mountedRef.current && requestSeq === trailRequestSeqRef.current) {
        setTrailLoading(false);
      }
    }
  }, []);

  const fetchLatestLocations = useCallback(async ({ isInitial = false, isManual = false } = {}) => {
    if (latestInFlightRef.current) {
      return;
    }
    latestInFlightRef.current = true;

    if (isInitial) {
      setIsLoading(true);
    } else if (isManual) {
      setIsRefreshing(true);
    }

    try {
      const data = await apiRequest('/api/locations/latest');
      if (!mountedRef.current) {
        return;
      }
      const nextLocations = Array.isArray(data) ? data : [];
      setLocations(nextLocations);
      setLoadError('');
      setLastUpdatedAt(new Date());

      const activeSelectedId = selectedVehicleIdRef.current;
      if (activeSelectedId != null) {
        const stillPresent = nextLocations.some((item) => item.vehicleId === activeSelectedId);
        if (!stillPresent) {
          setSelectedVehicleId(null);
          setTrail([]);
          setTrailError('');
        } else {
          fetchTrail(activeSelectedId);
        }
      }
    } catch (error) {
      if (!mountedRef.current) {
        return;
      }
      setLoadError(
        error instanceof ApiError
          ? error.message
          : 'Unable to load latest vehicle locations. Please try again.'
      );
    } finally {
      latestInFlightRef.current = false;
      if (mountedRef.current) {
        if (isInitial) {
          setIsLoading(false);
        }
        if (isManual) {
          setIsRefreshing(false);
        }
      }
    }
  }, [fetchTrail]);

  const fetchSimulatorStatus = useCallback(async () => {
    if (!isManager) {
      return;
    }
    setSimulatorLoading(true);
    setSimulatorError('');
    try {
      const status = await apiRequest('/api/simulator/status');
      if (!mountedRef.current) {
        return;
      }
      setSimulatorStatus(status);
      if (status && status.enabled === false) {
        setSimulatorDisabledMsg(
          'GPS simulator is disabled on the backend. Set GPS_SIMULATOR_ENABLED=true to enable it.'
        );
      } else {
        setSimulatorDisabledMsg('');
      }
    } catch (error) {
      if (!mountedRef.current) {
        return;
      }
      if (error instanceof ApiError && error.status === 409) {
        setSimulatorDisabledMsg(error.message);
      } else {
        setSimulatorError(
          error instanceof ApiError
            ? error.message
            : 'Unable to read simulator status.'
        );
      }
    } finally {
      if (mountedRef.current) {
        setSimulatorLoading(false);
      }
    }
  }, [isManager]);

  const handleSimulatorAction = async (action) => {
    if (!isManager || simulatorLoading) {
      return;
    }
    setSimulatorLoading(true);
    setSimulatorError('');
    try {
      const status = await apiRequest(`/api/simulator/${action}`, { method: 'POST' });
      if (!mountedRef.current) {
        return;
      }
      setSimulatorStatus(status);
      setSimulatorDisabledMsg('');
      if (action === 'start') {
        fetchLatestLocations({ isManual: true });
      }
    } catch (error) {
      if (!mountedRef.current) {
        return;
      }
      if (error instanceof ApiError && error.status === 409) {
        setSimulatorDisabledMsg(
          error.message || 'GPS simulator is disabled on the backend.'
        );
      } else {
        setSimulatorError(
          error instanceof ApiError
            ? error.message
            : `Unable to ${action} the simulator.`
        );
      }
    } finally {
      if (mountedRef.current) {
        setSimulatorLoading(false);
      }
    }
  };

  const handleSelectVehicle = useCallback(
    (vehicleId) => {
      setSelectedVehicleId(vehicleId);
      const target = locations.find((item) => item.vehicleId === vehicleId);
      const map = mapInstanceRef.current;
      if (target && map) {
        const currentZoom = map.getZoom();
        map.setView([target.latitude, target.longitude], Math.max(currentZoom, FOCUS_ZOOM), {
          animate: true,
        });
        const marker = markersByVehicleRef.current.get(vehicleId);
        if (marker) {
          marker.openPopup();
        }
      }
      fetchTrail(vehicleId);
    },
    [locations, fetchTrail]
  );

  const handleClearSelection = useCallback(() => {
    setSelectedVehicleId(null);
    setTrail([]);
    setTrailError('');
    trailRequestSeqRef.current += 1;
    const map = mapInstanceRef.current;
    if (map) {
      map.closePopup();
    }
  }, []);

  // Initialize Leaflet map and ResizeObserver once
  useEffect(() => {
    const container = mapContainerRef.current;
    if (!container || mapInstanceRef.current) {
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

    const trailLayer = L.layerGroup().addTo(map);
    const markersLayer = L.layerGroup().addTo(map);

    mapInstanceRef.current = map;
    tileLayerRef.current = tileLayer;
    trailLayerRef.current = trailLayer;
    markersLayerRef.current = markersLayer;

    const handleWindowResize = () => {
      map.invalidateSize({ animate: false });
    };
    window.addEventListener('resize', handleWindowResize);

    if (typeof ResizeObserver !== 'undefined') {
      const observer = new ResizeObserver(() => {
        map.invalidateSize({ animate: false });
      });
      observer.observe(container);
      resizeObserverRef.current = observer;
    }

    const invalidateTimer = window.setTimeout(() => {
      map.invalidateSize({ animate: false });
    }, 100);

    const markersByVehicle = markersByVehicleRef.current;

    return () => {
      window.clearTimeout(invalidateTimer);
      window.removeEventListener('resize', handleWindowResize);

      if (resizeObserverRef.current) {
        resizeObserverRef.current.disconnect();
        resizeObserverRef.current = null;
      }

      markersByVehicle.forEach((marker) => {
        marker.off();
      });
      markersByVehicle.clear();

      markersLayer.clearLayers();
      trailLayer.clearLayers();
      if (tileLayerRef.current) {
        map.removeLayer(tileLayerRef.current);
        tileLayerRef.current = null;
      }

      map.off();
      map.remove();
      mapInstanceRef.current = null;
      markersLayerRef.current = null;
      trailLayerRef.current = null;
      hasFittedBoundsRef.current = false;
    };
  }, []);

  // Initial load + 5-second polling
  useEffect(() => {
    fetchLatestLocations({ isInitial: true });
    if (isManager) {
      fetchSimulatorStatus();
    }

    const intervalId = window.setInterval(() => {
      fetchLatestLocations();
    }, POLL_INTERVAL_MS);

    return () => {
      window.clearInterval(intervalId);
    };
  }, [fetchLatestLocations, fetchSimulatorStatus, isManager]);

  // Synchronize Leaflet markers with latest locations and selection
  useEffect(() => {
    const map = mapInstanceRef.current;
    const markersLayer = markersLayerRef.current;
    if (!map || !markersLayer) {
      return;
    }

    const markersByVehicle = markersByVehicleRef.current;
    const seenVehicleIds = new Set();

    for (const location of locations) {
      const vehicleId = location.vehicleId;
      seenVehicleIds.add(vehicleId);

      const stale = isLocationStale(location.recordedAt);
      const isSelected = vehicleId === selectedVehicleId;
      const icon = createVehicleMarkerIcon({ isSelected, isStale: stale });
      const popupEl = buildPopupElement(location, stale);

      const existingMarker = markersByVehicle.get(vehicleId);
      if (existingMarker) {
        existingMarker.setLatLng([location.latitude, location.longitude]);
        existingMarker.setIcon(icon);
        existingMarker.setZIndexOffset(isSelected ? 1000 : 0);
        existingMarker.setPopupContent(popupEl);
      } else {
        const marker = L.marker([location.latitude, location.longitude], {
          icon,
          zIndexOffset: isSelected ? 1000 : 0,
        });
        marker.bindPopup(popupEl);
        marker.on('click', () => {
          setSelectedVehicleId(vehicleId);
          fetchTrail(vehicleId);
        });
        marker.addTo(markersLayer);
        markersByVehicle.set(vehicleId, marker);
      }
    }

    for (const [vehicleId, marker] of markersByVehicle.entries()) {
      if (!seenVehicleIds.has(vehicleId)) {
        marker.off();
        markersLayer.removeLayer(marker);
        markersByVehicle.delete(vehicleId);
      }
    }

    if (!hasFittedBoundsRef.current && locations.length > 0) {
      if (locations.length === 1) {
        map.setView([locations[0].latitude, locations[0].longitude], FOCUS_ZOOM, {
          animate: false,
        });
      } else {
        const bounds = L.latLngBounds(
          locations.map((loc) => [loc.latitude, loc.longitude])
        );
        map.fitBounds(bounds, { padding: [48, 48], maxZoom: FOCUS_ZOOM });
      }
      hasFittedBoundsRef.current = true;
    }
  }, [locations, selectedVehicleId, fetchTrail]);

  // Render chronological polyline trail for selected vehicle
  useEffect(() => {
    const trailLayer = trailLayerRef.current;
    if (!trailLayer) {
      return;
    }

    trailLayer.clearLayers();

    if (!selectedVehicleId || trail.length === 0) {
      return;
    }

    // Backend returns newest-first; reverse so the polyline follows chronological order.
    const chronological = [...trail].reverse();
    const latLngs = chronological.map((point) => [point.latitude, point.longitude]);

    if (latLngs.length >= 2) {
      L.polyline(latLngs, {
        color: '#0f766e',
        weight: 3,
        opacity: 0.85,
      }).addTo(trailLayer);
    }

    for (let index = 0; index < chronological.length - 1; index += 1) {
      const point = chronological[index];
      L.circleMarker([point.latitude, point.longitude], {
        radius: 3,
        color: '#0f766e',
        weight: 1,
        fillColor: '#ffffff',
        fillOpacity: 0.9,
      }).addTo(trailLayer);
    }
  }, [selectedVehicleId, trail]);

  const staleCount = useMemo(
    () => locations.filter((loc) => isLocationStale(loc.recordedAt)).length,
    [locations]
  );

  return (
    <>
      <PageHeader
        title="Live Tracking"
        description={
          isDriver
            ? 'Live position and recent movement trail for your assigned vehicle.'
            : 'Real-time spatial monitoring and recent movement trails from ingested vehicle telemetry.'
        }
        breadcrumbs={[
          { label: 'Control Room', to: '/' },
          { label: 'Operations' },
          { label: 'Live Tracking' },
        ]}
        actions={
          <div className="tracking-header-actions">
            {staleCount > 0 && (
              <span className="status-badge status-badge--warning">
                {staleCount} Stale
              </span>
            )}
            <button
              type="button"
              className="btn btn--secondary"
              onClick={() => fetchLatestLocations({ isManual: true })}
              disabled={isRefreshing || isLoading}
            >
              <RefreshCw
                size={14}
                strokeWidth={1.75}
                className={isRefreshing ? 'vehicle-spinner' : undefined}
                aria-hidden="true"
              />
              Refresh
            </button>
          </div>
        }
      />

      {isManager && (
        <section
          className={`simulator-bar${
            simulatorStatus?.running
              ? ' simulator-bar--running'
              : simulatorStatus && !simulatorStatus.enabled
                ? ' simulator-bar--disabled'
                : ''
          }`}
          aria-label="GPS Simulator controls"
        >
          <div className="simulator-bar__info">
            <span className="simulator-bar__title">GPS Simulator</span>
            {simulatorStatus ? (
              <>
                <span
                  className={`status-badge ${
                    !simulatorStatus.enabled
                      ? 'status-badge--warning'
                      : simulatorStatus.running
                        ? 'status-badge--accent'
                        : 'status-badge--neutral'
                  }`}
                >
                  {!simulatorStatus.enabled
                    ? 'Disabled'
                    : simulatorStatus.running
                      ? 'Running'
                      : 'Stopped'}
                </span>
                <span className="simulator-bar__meta">
                  interval {simulatorStatus.intervalMs}ms · ticks {simulatorStatus.ticksCompleted} ·
                  tracked {simulatorStatus.trackedVehicleCount}
                </span>
              </>
            ) : (
              <span className="status-badge status-badge--neutral">
                {simulatorLoading ? 'Checking…' : 'Unavailable'}
              </span>
            )}
          </div>

          <div className="simulator-bar__controls">
            <button
              type="button"
              className="btn btn--primary"
              onClick={() => handleSimulatorAction('start')}
              disabled={
                simulatorLoading ||
                simulatorStatus?.running ||
                simulatorStatus?.enabled === false
              }
            >
              {simulatorLoading && !simulatorStatus?.running ? (
                <LoaderCircle size={14} strokeWidth={2} className="vehicle-spinner" aria-hidden="true" />
              ) : (
                <Play size={14} strokeWidth={2} aria-hidden="true" />
              )}
              Start
            </button>
            <button
              type="button"
              className="btn btn--secondary"
              onClick={() => handleSimulatorAction('stop')}
              disabled={simulatorLoading || !simulatorStatus?.running}
            >
              <Square size={14} strokeWidth={2} aria-hidden="true" />
              Stop
            </button>
            <button
              type="button"
              className="btn btn--secondary"
              onClick={fetchSimulatorStatus}
              disabled={simulatorLoading}
              aria-label="Refresh simulator status"
            >
              <RefreshCw size={14} strokeWidth={1.75} aria-hidden="true" />
            </button>
          </div>

          {simulatorDisabledMsg && (
            <div className="simulator-bar__notice" role="status">
              {simulatorDisabledMsg}
            </div>
          )}
          {simulatorError && (
            <div className="simulator-bar__error" role="alert">
              {simulatorError}
            </div>
          )}
        </section>
      )}

      {loadError && (
        <div className="auth-alert auth-alert--error vehicle-notice" role="alert">
          <div style={{ display: 'flex', alignItems: 'flex-start', gap: 'var(--space-2)' }}>
            <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
            <span>{loadError}</span>
          </div>
          <button
            type="button"
            className="btn btn--secondary"
            onClick={() => fetchLatestLocations({ isManual: true })}
          >
            Retry
          </button>
        </div>
      )}

      <div className="tracking-layout">
        {/* Synchronized Vehicle List */}
        <section className="panel tracking-list-panel" aria-labelledby="tracked-vehicles-heading">
          <div className="panel__header">
            <div className="panel__title-group">
              <Radar size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
              <h2 id="tracked-vehicles-heading" className="panel__title">
                Tracked Vehicles
              </h2>
            </div>
            <span className="vehicle-toolbar__count">
              {isLoading ? 'Loading…' : `${locations.length} active`}
            </span>
          </div>

          <div className="tracking-list-panel__body">
            {isLoading ? (
              <div className="tracking-empty-inline" role="status" aria-live="polite">
                <LoaderCircle size={20} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
                <h3 className="empty-region__title">Loading locations</h3>
                <p className="empty-region__text">Fetching latest telemetry from the server.</p>
              </div>
            ) : locations.length === 0 ? (
              <div className="tracking-empty-inline">
                <Navigation size={22} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
                <h3 className="empty-region__title">No vehicle locations</h3>
                <p className="empty-region__text">
                  {isDriver
                    ? 'No telemetry has been recorded for an active vehicle assigned to you.'
                    : 'No GPS readings have been ingested yet. Assign active vehicles and ingest telemetry or start the simulator.'}
                </p>
              </div>
            ) : (
              <ul className="tracking-vehicle-list" aria-label="Tracked vehicle list">
                {locations.map((loc) => {
                  const stale = isLocationStale(loc.recordedAt);
                  const isSelected = loc.vehicleId === selectedVehicleId;
                  return (
                    <li key={loc.vehicleId}>
                      <button
                        type="button"
                        className={`tracking-vehicle-item${
                          isSelected ? ' tracking-vehicle-item--selected' : ''
                        }`}
                        onClick={() => handleSelectVehicle(loc.vehicleId)}
                        aria-pressed={isSelected}
                      >
                        <div className="tracking-vehicle-item__top">
                          <span className="tracking-vehicle-item__reg">
                            {loc.vehicleRegistrationNumber}
                          </span>
                          <div className="tracking-vehicle-item__badges">
                            <span
                              className={`status-badge ${
                                stale ? 'status-badge--warning' : 'status-badge--accent'
                              }`}
                            >
                              {stale ? 'Stale' : 'Live'}
                            </span>
                          </div>
                        </div>

                        <div className="tracking-vehicle-item__metrics">
                          <div className="tracking-vehicle-item__metric">
                            <span className="tracking-vehicle-item__metric-label">Speed</span>
                            <span className="tracking-vehicle-item__metric-value">
                              {formatSpeed(loc.speedKmh)}
                            </span>
                          </div>
                          <div className="tracking-vehicle-item__metric">
                            <span className="tracking-vehicle-item__metric-label">Heading</span>
                            <span className="tracking-vehicle-item__metric-value">
                              {formatHeading(loc.headingDeg)}
                            </span>
                          </div>
                          <div className="tracking-vehicle-item__metric">
                            <span className="tracking-vehicle-item__metric-label">Accuracy</span>
                            <span className="tracking-vehicle-item__metric-value">
                              {formatAccuracy(loc.accuracyMeters)}
                            </span>
                          </div>
                        </div>

                        <div className="tracking-vehicle-item__footer">
                          <span className="mono">{loc.source}</span>
                          <span>{formatDateTime(loc.recordedAt)}</span>
                        </div>
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}
          </div>
        </section>

        {/* Leaflet Map & Selected Vehicle Telemetry */}
        <section className="panel tracking-map-panel" aria-labelledby="tracking-map-heading">
          <div className="panel__header">
            <div className="panel__title-group">
              <Navigation size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
              <h2 id="tracking-map-heading" className="panel__title">
                Fleet Map
              </h2>
            </div>
            <div className="tracking-map-panel__meta">
              <span>Polling: {POLL_INTERVAL_MS / 1000}s</span>
              {lastUpdatedAt && <span>Updated: {lastUpdatedAt.toLocaleTimeString()}</span>}
            </div>
          </div>

          <div className="tracking-map-wrap">
            <div
              ref={mapContainerRef}
              className="tracking-map-canvas"
              aria-label="Live vehicle tracking map"
            />
            {isLoading && (
              <div className="tracking-map-overlay" role="status" aria-live="polite">
                <LoaderCircle size={24} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
                <h3 className="tracking-map-overlay__title">Loading latest positions</h3>
                <p className="tracking-map-overlay__text">
                  Waiting for the initial location snapshot from the backend.
                </p>
              </div>
            )}
            {!isLoading && locations.length === 0 && !loadError && (
              <div className="tracking-map-overlay">
                <Radar size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
                <h3 className="tracking-map-overlay__title">No active GPS telemetry</h3>
                <p className="tracking-map-overlay__text">
                  Vehicle markers will appear automatically as location updates are ingested.
                </p>
              </div>
            )}
          </div>

          {selectedLocation && (
            <div className="tracking-detail-bar" aria-live="polite">
              <div className="tracking-detail-bar__header">
                <div className="tracking-detail-bar__title-group">
                  <span className="tracking-detail-bar__title">
                    {selectedLocation.vehicleRegistrationNumber}
                  </span>
                  <span
                    className={`status-badge ${
                      isLocationStale(selectedLocation.recordedAt)
                        ? 'status-badge--warning'
                        : 'status-badge--accent'
                    }`}
                  >
                    {isLocationStale(selectedLocation.recordedAt) ? 'Stale Location' : 'Live'}
                  </span>
                  <span className="status-badge status-badge--neutral">
                    {selectedLocation.source}
                  </span>
                </div>
                <button
                  type="button"
                  className="icon-btn"
                  onClick={handleClearSelection}
                  aria-label="Clear selected vehicle"
                  title="Clear selection"
                >
                  <X size={16} strokeWidth={1.75} aria-hidden="true" />
                </button>
              </div>

              <dl className="tracking-detail-grid">
                <div className="meta-item">
                  <dt className="meta-item__label">Speed</dt>
                  <dd className="meta-item__value mono">{formatSpeed(selectedLocation.speedKmh)}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Heading</dt>
                  <dd className="meta-item__value mono">{formatHeading(selectedLocation.headingDeg)}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">GPS Accuracy</dt>
                  <dd className="meta-item__value mono">{formatAccuracy(selectedLocation.accuracyMeters)}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Coordinates</dt>
                  <dd className="meta-item__value mono">
                    {formatCoordinate(selectedLocation.latitude)}, {formatCoordinate(selectedLocation.longitude)}
                  </dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Source</dt>
                  <dd className="meta-item__value mono">{selectedLocation.source}</dd>
                </div>
                <div className="meta-item">
                  <dt className="meta-item__label">Recorded Time</dt>
                  <dd className="meta-item__value">{formatDateTime(selectedLocation.recordedAt)}</dd>
                </div>
              </dl>

              {trailLoading ? (
                <span className="tracking-detail-bar__trail-note">Loading recent trail…</span>
              ) : trailError ? (
                <span className="tracking-detail-bar__trail-error" role="alert">
                  {trailError}
                </span>
              ) : (
                <span className="tracking-detail-bar__trail-note">
                  Showing {trail.length} recent point{trail.length === 1 ? '' : 's'} (limit {TRAIL_LIMIT}).
                </span>
              )}
            </div>
          )}
        </section>
      </div>
    </>
  );
}
