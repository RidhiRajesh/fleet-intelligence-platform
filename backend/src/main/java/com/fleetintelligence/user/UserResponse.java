package com.fleetintelligence.user;

import java.time.Instant;

/**
 * Safe API projection for user accounts. Never exposes passwordHash.
 */
public record UserResponse(
        Long id,
        String email,
        UserRole role,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt
) {
    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getRole(),
                user.isEnabled(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }
}
