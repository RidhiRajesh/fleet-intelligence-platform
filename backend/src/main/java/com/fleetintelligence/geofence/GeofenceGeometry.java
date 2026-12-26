package com.fleetintelligence.geofence;

/**
 * Haversine distance and circular geofence containment helper.
 */
public final class GeofenceGeometry {

    public static final double EARTH_RADIUS_METERS = 6_371_000.0;
    public static final double MIN_RADIUS_METERS = 10.0;
    public static final double MAX_RADIUS_METERS = 100_000.0;

    private GeofenceGeometry() {
    }

    public static double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        double phi1 = Math.toRadians(lat1);
        double phi2 = Math.toRadians(lat2);
        double deltaPhi = Math.toRadians(lat2 - lat1);
        double deltaLambda = Math.toRadians(lon2 - lon1);

        double sinHalfPhi = Math.sin(deltaPhi / 2.0);
        double sinHalfLambda = Math.sin(deltaLambda / 2.0);
        double a = sinHalfPhi * sinHalfPhi
                + Math.cos(phi1) * Math.cos(phi2) * sinHalfLambda * sinHalfLambda;
        double clampedA = Math.min(1.0, Math.max(0.0, a));
        double c = 2.0 * Math.atan2(Math.sqrt(clampedA), Math.sqrt(1.0 - clampedA));
        return EARTH_RADIUS_METERS * c;
    }

    public static boolean containsPoint(
            double centerLat,
            double centerLng,
            double radiusMeters,
            double pointLat,
            double pointLng
    ) {
        return haversineMeters(centerLat, centerLng, pointLat, pointLng) <= radiusMeters;
    }
}
