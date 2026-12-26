import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import L from 'leaflet';
import {
  AlertCircle,
  LoaderCircle,
  Pause,
  Play,
  RefreshCw,
  Route,
  X,
} from 'lucide-react';
import { PageHeader } from '../components/layout/PageHeader.jsx';
import { useAuth } from '../context/AuthContext.jsx';
import { ApiError, apiRequest } from '../services/api.js';

const SPEED_OPTIONS = [1, 2, 4];
const BASE_PLAYBACK_INTERVAL_MS = 1000;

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
  return typeof km === 'number' && Number.isFinite(km) ? `${km.toFixed(2)} km` : '—';
}

function formatSpeed(value) {
  return typeof value === 'number' && Number.isFinite(value) ? `${value.toFixed(1)} km/h` : '—';
}

function formatHeading(value) {
  return typeof value === 'number' && Number.isFinite(value) ? `${Math.round(value)}°` : '—';
}

function toIsoBoundary(dateStr, isEnd) {
  if (!dateStr) return null;
  const suffix = isEnd ? 'T23:59:59.999Z' : 'T00:00:00.000Z';
  const parsed = new Date(`${dateStr}${suffix}`);
  if (Number.isNaN(parsed.getTime())) return null;
  return parsed.toISOString();
}

function createEndpointIcon(variant) {
  return L.divIcon({
    className: 'trip-marker-icon',
    html: `<div class="trip-endpoint trip-endpoint--${variant}"></div>`,
    iconSize: [16, 16],
    iconAnchor: [8, 8],
  });
}

function createCursorIcon() {
  return L.divIcon({
    className: 'trip-marker-icon',
    html: '<div class="trip-replay-cursor"></div>',
    iconSize: [20, 20],
    iconAnchor: [10, 10],
  });
}

export function TripsPage() {
  const { role } = useAuth();
  const isDriver = role === 'DRIVER';

  const [trips, setTrips] = useState([]);
  const [vehicles, setVehicles] = useState([]);
  const [vehicleFilter, setVehicleFilter] = useState('');
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');

  const [isLoading, setIsLoading] = useState(true);
  const [pageError, setPageError] = useState('');

  const [selectedTripId, setSelectedTripId] = useState(null);
  const [tripDetail, setTripDetail] = useState(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState('');

  // Playback state
  const [replayIndex, setReplayIndex] = useState(0);
  const [isPlaying, setIsPlaying] = useState(false);
  const [playbackSpeed, setPlaybackSpeed] = useState(1);

  // Refs for Leaflet map and async safety
  const mapContainerRef = useRef(null);
  const mapInstanceRef = useRef(null);
  const tileLayerRef = useRef(null);
  const routeLayerRef = useRef(null);
  const cursorMarkerRef = useRef(null);
  const resizeObserverRef = useRef(null);
  const detailRequestSeqRef = useRef(0);

  const loadVehicles = useCallback(async () => {
    if (isDriver) return;
    try {
      const data = await apiRequest('/api/vehicles');
      setVehicles(Array.isArray(data) ? data : []);
    } catch {
      // Non-fatal: trip list still works without vehicle filter options.
    }
  }, [isDriver]);

  const loadTrips = useCallback(async () => {
    setIsLoading(true);
    setPageError('');

    const params = new URLSearchParams();
    if (!isDriver && vehicleFilter) {
      params.set('vehicleId', vehicleFilter);
    }
    const fromIso = toIsoBoundary(fromDate, false);
    const toIso = toIsoBoundary(toDate, true);
    if (fromIso) params.set('from', fromIso);
    if (toIso) params.set('to', toIso);

    const query = params.toString();
    const url = query ? `/api/trips?${query}` : '/api/trips';

    try {
      const data = await apiRequest(url);
      setTrips(Array.isArray(data) ? data : []);
    } catch (error) {
      setPageError(
        error instanceof ApiError
          ? error.message
          : 'Unable to load trips. Please try again.'
      );
    } finally {
      setIsLoading(false);
    }
  }, [isDriver, vehicleFilter, fromDate, toDate]);

  useEffect(() => {
    loadVehicles();
  }, [loadVehicles]);

  useEffect(() => {
    loadTrips();
  }, [loadTrips]);

  const selectTrip = useCallback(async (tripId) => {
    const requestSeq = ++detailRequestSeqRef.current;
    setSelectedTripId(tripId);
    setDetailLoading(true);
    setDetailError('');
    setIsPlaying(false);
    setReplayIndex(0);

    try {
      const detail = await apiRequest(`/api/trips/${encodeURIComponent(tripId)}`);
      if (requestSeq !== detailRequestSeqRef.current) return;
      setTripDetail(detail);
    } catch (error) {
      if (requestSeq !== detailRequestSeqRef.current) return;
      setTripDetail(null);
      setDetailError(
        error instanceof ApiError
          ? error.message
          : 'Unable to load trip replay details.'
      );
    } finally {
      if (requestSeq === detailRequestSeqRef.current) {
        setDetailLoading(false);
      }
    }
  }, []);

  const clearSelection = () => {
    detailRequestSeqRef.current += 1;
    setSelectedTripId(null);
    setTripDetail(null);
    setDetailError('');
    setIsPlaying(false);
    setReplayIndex(0);
  };

  const points = useMemo(() => tripDetail?.points ?? [], [tripDetail]);
  const currentPoint = points[replayIndex] ?? null;

  // Replay timer
  useEffect(() => {
    if (!isPlaying || points.length < 2) {
      return undefined;
    }

    const intervalMs = Math.max(150, Math.round(BASE_PLAYBACK_INTERVAL_MS / playbackSpeed));
    const timerId = window.setInterval(() => {
      setReplayIndex((prev) => {
        if (prev >= points.length - 1) {
          setIsPlaying(false);
          return prev;
        }
        return prev + 1;
      });
    }, intervalMs);

    return () => {
      window.clearInterval(timerId);
    };
  }, [isPlaying, playbackSpeed, points.length]);

  // Initialize / teardown Leaflet replay map whenever detail panel container mounts
  useEffect(() => {
    const container = mapContainerRef.current;
    if (!selectedTripId || !container) {
      return undefined;
    }

    const map = L.map(container, {
      center: [20, 0],
      zoom: 2,
      zoomControl: true,
    });

    const tileLayer = L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; OpenStreetMap contributors',
    }).addTo(map);

    const routeLayer = L.layerGroup().addTo(map);

    mapInstanceRef.current = map;
    tileLayerRef.current = tileLayer;
    routeLayerRef.current = routeLayer;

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
      if (cursorMarkerRef.current) {
        cursorMarkerRef.current.remove();
        cursorMarkerRef.current = null;
      }
      routeLayer.clearLayers();
      if (tileLayerRef.current) {
        map.removeLayer(tileLayerRef.current);
        tileLayerRef.current = null;
      }
      map.off();
      map.remove();
      mapInstanceRef.current = null;
      routeLayerRef.current = null;
    };
  }, [selectedTripId]);

  // Draw route polyline + start/end markers when tripDetail updates
  useEffect(() => {
    const map = mapInstanceRef.current;
    const routeLayer = routeLayerRef.current;
    if (!map || !routeLayer) {
      return;
    }

    routeLayer.clearLayers();
    if (cursorMarkerRef.current) {
      cursorMarkerRef.current.remove();
      cursorMarkerRef.current = null;
    }

    if (points.length === 0) {
      return;
    }

    const latLngs = points.map((p) => [p.latitude, p.longitude]);
    if (latLngs.length >= 2) {
      L.polyline(latLngs, { color: '#0f766e', weight: 3, opacity: 0.9 }).addTo(routeLayer);
    }

    const start = points[0];
    const end = points[points.length - 1];
    L.marker([start.latitude, start.longitude], { icon: createEndpointIcon('start') })
      .bindTooltip('Start', { direction: 'top' })
      .addTo(routeLayer);

    if (points.length > 1) {
      L.marker([end.latitude, end.longitude], { icon: createEndpointIcon('end') })
        .bindTooltip('End', { direction: 'top' })
        .addTo(routeLayer);
      map.fitBounds(L.latLngBounds(latLngs), { padding: [36, 36], maxZoom: 15 });
    } else {
      map.setView([start.latitude, start.longitude], 14, { animate: false });
    }
  }, [points]);

  // Update moving replay cursor marker
  useEffect(() => {
    const map = mapInstanceRef.current;
    if (!map || !currentPoint) {
      return;
    }

    if (!cursorMarkerRef.current) {
      cursorMarkerRef.current = L.marker([currentPoint.latitude, currentPoint.longitude], {
        icon: createCursorIcon(),
        zIndexOffset: 1000,
      }).addTo(map);
    } else {
      cursorMarkerRef.current.setLatLng([currentPoint.latitude, currentPoint.longitude]);
    }
  }, [currentPoint]);

  const handleTogglePlay = () => {
    if (points.length < 2) return;
    if (!isPlaying && replayIndex >= points.length - 1) {
      setReplayIndex(0);
    }
    setIsPlaying((prev) => !prev);
  };

  return (
    <>
      <PageHeader
        title="Trips"
        description={
          isDriver
            ? 'Your detected trip history and route replay, including ended assignments.'
            : 'Detected trips derived deterministically from GPS history and assignment boundaries.'
        }
        breadcrumbs={[
          { label: 'Control Room', to: '/' },
          { label: 'Logistics' },
          { label: 'Trips' },
        ]}
        actions={
          <button
            type="button"
            className="btn btn--secondary"
            onClick={loadTrips}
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
        }
      />

      {pageError && (
        <div className="auth-alert auth-alert--error vehicle-notice" role="alert">
          <div style={{ display: 'flex', alignItems: 'flex-start', gap: 'var(--space-2)' }}>
            <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
            <span>{pageError}</span>
          </div>
          <button type="button" className="btn btn--secondary" onClick={loadTrips}>
            Retry
          </button>
        </div>
      )}

      <div className={selectedTripId ? 'trips-layout' : undefined}>
        <section className="panel" aria-labelledby="trips-list-heading">
          <div className="trips-filter-bar">
            <h2 id="trips-list-heading" className="sr-only">
              Detected Trips
            </h2>
            <div className="trips-filter-bar__fields">
              {!isDriver && (
                <div className="trips-filter-field">
                  <label htmlFor="trips-vehicle-filter" className="trips-filter-field__label">
                    Vehicle
                  </label>
                  <select
                    id="trips-vehicle-filter"
                    className="vehicle-filter-select"
                    value={vehicleFilter}
                    onChange={(event) => setVehicleFilter(event.target.value)}
                  >
                    <option value="">All vehicles</option>
                    {vehicles.map((vehicle) => (
                      <option key={vehicle.id} value={vehicle.id}>
                        {vehicle.registrationNumber}
                      </option>
                    ))}
                  </select>
                </div>
              )}

              <div className="trips-filter-field">
                <label htmlFor="trips-from-date" className="trips-filter-field__label">
                  From Date
                </label>
                <input
                  id="trips-from-date"
                  type="date"
                  className="vehicle-filter-select"
                  value={fromDate}
                  onChange={(event) => setFromDate(event.target.value)}
                />
              </div>

              <div className="trips-filter-field">
                <label htmlFor="trips-to-date" className="trips-filter-field__label">
                  To Date
                </label>
                <input
                  id="trips-to-date"
                  type="date"
                  className="vehicle-filter-select"
                  value={toDate}
                  onChange={(event) => setToDate(event.target.value)}
                />
              </div>

              {(vehicleFilter || fromDate || toDate) && (
                <button
                  type="button"
                  className="btn btn--secondary"
                  onClick={() => {
                    setVehicleFilter('');
                    setFromDate('');
                    setToDate('');
                  }}
                >
                  Clear
                </button>
              )}
            </div>

            <span className="vehicle-toolbar__count">
              {isLoading ? 'Loading…' : `${trips.length} trip${trips.length === 1 ? '' : 's'}`}
            </span>
          </div>

          {isLoading ? (
            <div className="panel__body">
              <div className="empty-region" role="status" aria-live="polite">
                <LoaderCircle size={22} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
                <h3 className="empty-region__title">Loading trips</h3>
                <p className="empty-region__text">Detecting trips from ingested GPS location history.</p>
              </div>
            </div>
          ) : trips.length === 0 ? (
            <div className="panel__body">
              <div className="empty-region">
                <Route size={24} strokeWidth={1.5} className="empty-region__icon" aria-hidden="true" />
                <h3 className="empty-region__title">No trips found</h3>
                <p className="empty-region__text">
                  Trips appear automatically once GPS location readings are recorded for assigned vehicles.
                </p>
              </div>
            </div>
          ) : (
            <div className="vehicle-table-wrap">
              <table className="vehicle-table">
                <thead>
                  <tr>
                    <th scope="col">Vehicle</th>
                    <th scope="col">Start</th>
                    <th scope="col">End</th>
                    <th scope="col">Duration</th>
                    <th scope="col">Distance</th>
                    <th scope="col">Points</th>
                    <th scope="col">Status</th>
                    <th scope="col" className="vehicle-table__actions-col">Replay</th>
                  </tr>
                </thead>
                <tbody>
                  {trips.map((trip) => {
                    const isSelected = trip.tripId === selectedTripId;
                    return (
                      <tr
                        key={trip.tripId}
                        className={isSelected ? 'trips-row--selected' : undefined}
                      >
                        <td>
                          <div className="vehicle-table__reg">{trip.vehicleRegistrationNumber}</div>
                          <div className="vehicle-table__sub">{trip.driverName}</div>
                        </td>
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
                        <td className="vehicle-table__actions-col">
                          <button
                            type="button"
                            className={`btn ${isSelected ? 'btn--primary' : 'btn--secondary'}`}
                            onClick={() => selectTrip(trip.tripId)}
                          >
                            {isSelected ? 'Viewing' : 'Replay'}
                          </button>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
        </section>

        {selectedTripId && (
          <section className="panel trips-replay-panel" aria-labelledby="trip-replay-heading">
            <div className="panel__header">
              <div className="panel__title-group">
                <Route size={16} strokeWidth={1.75} className="module-table__icon" aria-hidden="true" />
                <h2 id="trip-replay-heading" className="panel__title">
                  {tripDetail?.trip?.vehicleRegistrationNumber ?? 'Trip Replay'}
                </h2>
                {tripDetail?.trip && (
                  <span
                    className={`status-badge ${
                      tripDetail.trip.status === 'IN_PROGRESS'
                        ? 'status-badge--accent'
                        : 'status-badge--neutral'
                    }`}
                  >
                    {tripDetail.trip.status === 'IN_PROGRESS' ? 'In Progress' : 'Completed'}
                  </span>
                )}
              </div>
              <button
                type="button"
                className="icon-btn"
                onClick={clearSelection}
                aria-label="Close trip replay"
              >
                <X size={18} strokeWidth={1.75} aria-hidden="true" />
              </button>
            </div>

            <div className="trips-replay-map-wrap">
              <div
                ref={mapContainerRef}
                className="trips-replay-map-canvas"
                aria-label="Trip route replay map"
              />
              {detailLoading && (
                <div className="tracking-map-overlay" role="status" aria-live="polite">
                  <LoaderCircle size={22} strokeWidth={1.75} className="empty-region__icon vehicle-spinner" aria-hidden="true" />
                  <h3 className="tracking-map-overlay__title">Loading trip replay</h3>
                </div>
              )}
            </div>

            <div className="trips-replay-body">
              {detailError && (
                <div className="auth-alert auth-alert--error" role="alert">
                  <AlertCircle size={16} strokeWidth={1.75} className="auth-alert__icon" aria-hidden="true" />
                  <span>{detailError}</span>
                </div>
              )}

              {tripDetail && (
                <>
                  <div className="trips-replay-controls">
                    <div className="trips-replay-controls__row">
                      <div className="trips-replay-controls__buttons">
                        <button
                          type="button"
                          className="btn btn--primary"
                          onClick={handleTogglePlay}
                          disabled={points.length < 2}
                        >
                          {isPlaying ? (
                            <Pause size={14} strokeWidth={2} aria-hidden="true" />
                          ) : (
                            <Play size={14} strokeWidth={2} aria-hidden="true" />
                          )}
                          {isPlaying ? 'Pause' : 'Play'}
                        </button>
                        <select
                          className="vehicle-filter-select"
                          value={playbackSpeed}
                          onChange={(event) => setPlaybackSpeed(Number(event.target.value))}
                          aria-label="Replay speed"
                        >
                          {SPEED_OPTIONS.map((speed) => (
                            <option key={speed} value={speed}>
                              {speed}×
                            </option>
                          ))}
                        </select>
                      </div>
                      <span className="vehicle-toolbar__count">
                        Point {points.length > 0 ? replayIndex + 1 : 0} / {points.length}
                      </span>
                    </div>

                    <input
                      type="range"
                      className="trips-replay-slider"
                      min={0}
                      max={Math.max(0, points.length - 1)}
                      value={replayIndex}
                      disabled={points.length < 2}
                      onChange={(event) => {
                        setIsPlaying(false);
                        setReplayIndex(Number(event.target.value));
                      }}
                      aria-label="Trip replay timeline"
                    />
                  </div>

                  {currentPoint && (
                    <dl className="trips-replay-metrics">
                      <div className="meta-item">
                        <dt className="meta-item__label">Replay Time</dt>
                        <dd className="meta-item__value">{formatDateTime(currentPoint.recordedAt)}</dd>
                      </div>
                      <div className="meta-item">
                        <dt className="meta-item__label">Speed</dt>
                        <dd className="meta-item__value mono">{formatSpeed(currentPoint.speedKmh)}</dd>
                      </div>
                      <div className="meta-item">
                        <dt className="meta-item__label">Heading</dt>
                        <dd className="meta-item__value mono">{formatHeading(currentPoint.headingDeg)}</dd>
                      </div>
                      <div className="meta-item">
                        <dt className="meta-item__label">Distance</dt>
                        <dd className="meta-item__value mono">{formatDistance(tripDetail.trip.distanceKm)}</dd>
                      </div>
                      <div className="meta-item">
                        <dt className="meta-item__label">Duration</dt>
                        <dd className="meta-item__value mono">{formatDuration(tripDetail.trip.durationSeconds)}</dd>
                      </div>
                      <div className="meta-item">
                        <dt className="meta-item__label">Driver</dt>
                        <dd className="meta-item__value">{tripDetail.trip.driverName}</dd>
                      </div>
                    </dl>
                  )}
                </>
              )}
            </div>
          </section>
        )}
      </div>
    </>
  );
}
