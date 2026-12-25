package com.fleetintelligence.auth;

import com.fleetintelligence.user.UserRole;

public record AuthUserResponse(Long id, String email, UserRole role) {

    public static AuthUserResponse fromPrincipal(DatabaseUserDetailsService.FleetUserPrincipal principal) {
        return new AuthUserResponse(principal.getId(), principal.getEmail(), principal.getRole());
    }
}
