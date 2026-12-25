import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { ProtectedRoute } from './components/auth/ProtectedRoute.jsx';
import { AppLayout } from './components/layout/AppLayout.jsx';
import { NAVIGATION_ITEMS } from './config/navigation.js';
import { AuthProvider } from './context/AuthContext.jsx';
import { LoginPage } from './pages/LoginPage.jsx';
import { ModulePlaceholderPage } from './pages/ModulePlaceholderPage.jsx';
import { OverviewPage } from './pages/OverviewPage.jsx';

const PLACEHOLDER_ITEMS = NAVIGATION_ITEMS.filter((item) => item.id !== 'overview');
const OVERVIEW_ITEM = NAVIGATION_ITEMS.find((item) => item.id === 'overview');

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
            {PLACEHOLDER_ITEMS.map((item) => (
              <Route
                key={item.id}
                path={item.path}
                element={
                  <ProtectedRoute allowedRoles={item.allowedRoles}>
                    <ModulePlaceholderPage item={item} />
                  </ProtectedRoute>
                }
              />
            ))}
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}

export default App;
