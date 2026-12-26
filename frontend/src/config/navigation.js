import {
  Cpu,
  LayoutDashboard,
  Link2,
  Radar,
  Truck,
  Users,
  Route,
  Hexagon,
  Bell,
  FileBarChart2,
  ShieldCheck,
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
    description: 'Live operational control room summary and role-scoped metrics.',
  },
  {
    id: 'live-tracking',
    label: 'Live Tracking',
    path: '/live-tracking',
    icon: Radar,
    section: 'Operations',
    allowedRoles: ['MANAGER', 'DRIVER', 'VIEWER'],
    description: 'Real-time spatial monitoring and recent vehicle movement trails.',
  },
  {
    id: 'vehicles',
    label: 'Vehicles',
    path: '/vehicles',
    icon: Truck,
    section: 'Fleet Registry',
    allowedRoles: ['MANAGER', 'DRIVER', 'VIEWER'],
    description: 'Fleet asset directory, specifications, operational status, and role-scoped access.',
  },
  {
    id: 'drivers',
    label: 'Drivers',
    path: '/drivers',
    icon: Users,
    section: 'Fleet Registry',
    allowedRoles: ['MANAGER', 'DRIVER'],
    description: 'Driver roster, linked accounts, and license compliance records.',
  },
  {
    id: 'assignments',
    label: 'Assignments',
    path: '/assignments',
    icon: Link2,
    section: 'Fleet Registry',
    allowedRoles: ['MANAGER', 'DRIVER', 'VIEWER'],
    description: 'Active vehicle–driver assignments and historical assignment records.',
  },
  {
    id: 'tracking-devices',
    label: 'Tracking Devices',
    path: '/tracking-devices',
    icon: Cpu,
    section: 'Fleet Registry',
    allowedRoles: ['MANAGER'],
    description: 'Register GPS device identifiers, attach them to vehicles, and manage status.',
  },
  {
    id: 'users',
    label: 'Users',
    path: '/users',
    icon: ShieldCheck,
    section: 'Fleet Registry',
    allowedRoles: ['MANAGER'],
    description: 'Provision MANAGER and VIEWER user accounts.',
  },
  {
    id: 'trips',
    label: 'Trips',
    path: '/trips',
    icon: Route,
    section: 'Logistics',
    allowedRoles: ['MANAGER', 'DRIVER', 'VIEWER'],
    description: 'Detected trip history, distance summaries, and interactive route replay.',
  },
  {
    id: 'geofences',
    label: 'Geofences',
    path: '/geofences',
    icon: Hexagon,
    section: 'Logistics',
    allowedRoles: ['MANAGER', 'VIEWER'],
    description: 'Circular operational boundary definitions and ENTER/EXIT event history.',
  },
  {
    id: 'alerts',
    label: 'Alerts',
    path: '/alerts',
    icon: Bell,
    section: 'Monitoring',
    allowedRoles: ['MANAGER', 'DRIVER', 'VIEWER'],
    description: 'Geofence ENTER/EXIT notifications with per-user read tracking.',
  },
  {
    id: 'reports',
    label: 'Reports',
    path: '/reports',
    icon: FileBarChart2,
    section: 'Monitoring',
    allowedRoles: ['MANAGER', 'VIEWER'],
    description: 'Trip summaries, vehicle utilisation, geofence transition reports, and CSV exports.',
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
