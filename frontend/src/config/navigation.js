import {
  LayoutDashboard,
  Radar,
  Truck,
  Users,
  Route,
  Hexagon,
  Bell,
  FileBarChart2,
} from 'lucide-react';

/**
 * Single source of truth for SRS-defined navigation items, route metadata,
 * and UI-level role visibility. Backend authorization remains authoritative.
 */
export const NAVIGATION_ITEMS = [
  {
    id: 'overview',
    label: 'Overview',
    path: '/',
    icon: LayoutDashboard,
    section: 'Operations',
    allowedRoles: ['MANAGER', 'DRIVER', 'VIEWER'],
    description: 'Central workspace shell and module entry point for fleet operations.',
  },
  {
    id: 'live-tracking',
    label: 'Live Tracking',
    path: '/live-tracking',
    icon: Radar,
    section: 'Operations',
    allowedRoles: ['MANAGER', 'VIEWER'],
    description: 'Real-time spatial monitoring and fleet telemetry module placeholder.',
  },
  {
    id: 'vehicles',
    label: 'Vehicles',
    path: '/vehicles',
    icon: Truck,
    section: 'Fleet Registry',
    allowedRoles: ['MANAGER', 'DRIVER', 'VIEWER'],
    description: 'Fleet asset directory, specifications, and operational status module placeholder.',
  },
  {
    id: 'drivers',
    label: 'Drivers',
    path: '/drivers',
    icon: Users,
    section: 'Fleet Registry',
    allowedRoles: ['MANAGER', 'VIEWER'],
    description: 'Driver roster, assignment records, and compliance module placeholder.',
  },
  {
    id: 'trips',
    label: 'Trips',
    path: '/trips',
    icon: Route,
    section: 'Logistics',
    allowedRoles: ['MANAGER', 'DRIVER', 'VIEWER'],
    description: 'Trip lifecycle, route execution, and dispatch history module placeholder.',
  },
  {
    id: 'geofences',
    label: 'Geofences',
    path: '/geofences',
    icon: Hexagon,
    section: 'Logistics',
    allowedRoles: ['MANAGER', 'VIEWER'],
    description: 'Operational boundary definitions and zone rule module placeholder.',
  },
  {
    id: 'alerts',
    label: 'Alerts',
    path: '/alerts',
    icon: Bell,
    section: 'Monitoring',
    allowedRoles: ['MANAGER', 'DRIVER', 'VIEWER'],
    description: 'Operational exception notifications and alert triage module placeholder.',
  },
  {
    id: 'reports',
    label: 'Reports',
    path: '/reports',
    icon: FileBarChart2,
    section: 'Monitoring',
    allowedRoles: ['MANAGER', 'VIEWER'],
    description: 'Scheduled and on-demand operational reporting module placeholder.',
  },
];

export const NAVIGATION_SECTIONS = [
  'Operations',
  'Fleet Registry',
  'Logistics',
  'Monitoring',
];

export function canRoleAccessItem(item, role) {
  if (!role || !Array.isArray(item?.allowedRoles)) {
    return false;
  }
  return item.allowedRoles.includes(role);
}

export function getNavigationItemsForRole(role) {
  return NAVIGATION_ITEMS.filter((item) => canRoleAccessItem(item, role));
}
