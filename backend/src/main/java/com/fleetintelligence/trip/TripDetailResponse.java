package com.fleetintelligence.trip;

import java.util.List;

public record TripDetailResponse(
        TripResponse trip,
        List<TripPointResponse> points
) {
}
