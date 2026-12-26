import { Suspense, lazy } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { LoaderCircle } from 'lucide-react';
import { ProtectedRoute } from './components/auth/ProtectedRoute.jsx';
import { AppLayout } from './components/layout/AppLayout.jsx';
import { NAVIGATION_ITEMS } from './config/navigation.js';
import { AuthProvider } from './context/AuthContext.jsx';
import { AlertsPage } from './pages/AlertsPage.jsx';
import { AssignmentsPage } from './pages/AssignmentsPage.jsx';
import { DriversPage } from './pages/DriversPage.jsx';
import { LoginPage } from './pages/LoginPage.jsx';
import { OverviewPage } from './pages/OverviewPage.jsx';
import { VehiclesPage } from './pages/VehiclesPage.jsx';

const LiveTrackingPage = lazy(() =>
  import('./pages/LiveTrackingPage.jsx').then((m) => ({ default: m.LiveTrackingPage }))
);
const TripsPage = lazy(() =>
  import('./pages/TripsPage.jsx').then((m) => ({ default: m.TripsPage }))
);
const GeofencesPage = lazy(() =>
  import('./pages/GeofencesPage.jsx').then((m) => ({ default: m.GeofencesPage }))
);
const ReportsPage = lazy(() =>
  import('./pages/ReportsPage.jsx').then((m) => ({ default: m.ReportsPage }))
);
const UsersPage = lazy(() =>
  import('./pages/UsersPage.jsx').then((m) => ({ default: m.UsersPage }))
);
const TrackingDevicesPage = lazy(() =>
  import('./pages/TrackingDevicesPage.jsx').then((m) => ({ default: m.TrackingDevicesPage }))
);

const OVERVIEW_ITEM = NAVIGATION_ITEMS.find((item) => item.id === 'overview');
const LIVE_TRACKING_ITEM = NAVIGATION_ITEMS.find((item) => item.id === 'live-tracking');
const VEHICLES_ITEM = NAVIGATION_ITEMS.find((item) => item.id === 'vehicles');
const DRIVERS_ITEM = NAVIGATION_ITEMS.find((item) => item.id === 'drivers');
const ASSIGNMENTS_ITEM = NAVIGATION_ITEMS.find((item) => item.id === 'assignments');
const TRACKING_DEVICES_ITEM = NAVIGATION_ITEMS.find((item) => item.id === 'tracking-devices');
const USERS_ITEM = NAVIGATION_ITEMS.find((item) => item.id === 'users');
const TRIPS_ITEM = NAVIGATION_ITEMS.find((item) => item.id === 'trips');
const GEOFENCES_ITEM = NAVIGATION_ITEMS.find((item) => item.id === 'geofences');
const ALERTS_ITEM = NAVIGATION_ITEMS.find((item) => item.id === 'alerts');
const REPORTS_ITEM = NAVIGATION_ITEMS.find((item) => item.id === 'reports');

function RouteLoadingFallback() {
  return (
    <section className="panel">
      <div className="panel__body">
        <div className="empty-region" role="status" aria-live="polite">
          <LoaderCircle
            size={22}
            strokeWidth={1.75}
            className="empty-region__icon vehicle-spinner"
            aria-hidden="true"
          />
          <h3 className="empty-region__title">Loading module</h3>
          <p className="empty-region__text">Preparing page assets.</p>
        </div>
      </div>
    </section>
  );
}

export function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route
            element={
              <ProtectedRoute>
                <AppLayout />
              </ProtectedRoute>
            }
          >
            <Route
              index
              element={
                <ProtectedRoute allowedRoles={OVERVIEW_ITEM.allowedRoles}>
                  <OverviewPage />
                </ProtectedRoute>
              }
            />
            <Route
              path={LIVE_TRACKING_ITEM.path}
              element={
                <ProtectedRoute allowedRoles={LIVE_TRACKING_ITEM.allowedRoles}>
                  <Suspense fallback={<RouteLoadingFallback />}>
                    <LiveTrackingPage />
                  </Suspense>
                </ProtectedRoute>
              }
            />
            <Route
              path={VEHICLES_ITEM.path}
              element={
                <ProtectedRoute allowedRoles={VEHICLES_ITEM.allowedRoles}>
                  <VehiclesPage />
                </ProtectedRoute>
              }
            />
            <Route
              path={DRIVERS_ITEM.path}
              element={
                <ProtectedRoute allowedRoles={DRIVERS_ITEM.allowedRoles}>
                  <DriversPage />
                </ProtectedRoute>
              }
            />
            <Route
              path={ASSIGNMENTS_ITEM.path}
              element={
                <ProtectedRoute allowedRoles={ASSIGNMENTS_ITEM.allowedRoles}>
                  <AssignmentsPage />
                </ProtectedRoute>
              }
            />
            <Route
              path={TRACKING_DEVICES_ITEM.path}
              element={
                <ProtectedRoute allowedRoles={TRACKING_DEVICES_ITEM.allowedRoles}>
                  <Suspense fallback={<RouteLoadingFallback />}>
                    <TrackingDevicesPage />
                  </Suspense>
                </ProtectedRoute>
              }
            />
            <Route
              path={USERS_ITEM.path}
              element={
                <ProtectedRoute allowedRoles={USERS_ITEM.allowedRoles}>
                  <Suspense fallback={<RouteLoadingFallback />}>
                    <UsersPage />
                  </Suspense>
                </ProtectedRoute>
              }
            />
            <Route
              path={TRIPS_ITEM.path}
              element={
                <ProtectedRoute allowedRoles={TRIPS_ITEM.allowedRoles}>
                  <Suspense fallback={<RouteLoadingFallback />}>
                    <TripsPage />
                  </Suspense>
                </ProtectedRoute>
              }
            />
            <Route
              path={GEOFENCES_ITEM.path}
              element={
                <ProtectedRoute allowedRoles={GEOFENCES_ITEM.allowedRoles}>
                  <Suspense fallback={<RouteLoadingFallback />}>
                    <GeofencesPage />
                  </Suspense>
                </ProtectedRoute>
              }
            />
            <Route
              path={ALERTS_ITEM.path}
              element={
                <ProtectedRoute allowedRoles={ALERTS_ITEM.allowedRoles}>
                  <AlertsPage />
                </ProtectedRoute>
              }
            />
            <Route
              path={REPORTS_ITEM.path}
              element={
                <ProtectedRoute allowedRoles={REPORTS_ITEM.allowedRoles}>
                  <Suspense fallback={<RouteLoadingFallback />}>
                    <ReportsPage />
                  </Suspense>
                </ProtectedRoute>
              }
            />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}

export default App;
