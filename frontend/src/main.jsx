import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import 'leaflet/dist/leaflet.css';
import './styles/tokens.css';
import './styles/reset.css';
import './styles/global.css';
import './styles/layout.css';
import './styles/auth.css';
import './styles/vehicles.css';
import './styles/tracking.css';
import './styles/trips.css';
import './styles/geofences.css';
import './styles/alerts.css';
import './styles/reports.css';
import { App } from './App.jsx';

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <App />
  </StrictMode>
);
