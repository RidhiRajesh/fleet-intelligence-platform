package com.fleetintelligence.auth;

import com.fleetintelligence.user.User;
import com.fleetintelligence.user.UserRepository;
import com.fleetintelligence.user.UserRole;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;

@Service
public class DatabaseUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    public DatabaseUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        String normalizedEmail = User.normalizeEmail(username);
        if (normalizedEmail == null || normalizedEmail.isEmpty()) {
            throw new UsernameNotFoundException("Invalid email or password");
        }

        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new UsernameNotFoundException("Invalid email or password"));

        return new FleetUserPrincipal(
                user.getId(),
                user.getEmail(),
                user.getPasswordHash(),
                user.getRole(),
                user.isEnabled()
        );
    }

    /**
     * Serializable UserDetails principal stored in the JDBC-backed Spring Session.
     * Implements CredentialsContainer so passwordHash is cleared after authentication
     * and is never persisted inside session attributes.
     */
    public static final class FleetUserPrincipal implements UserDetails, CredentialsContainer, Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        private final Long id;
        private final String email;
        private String passwordHash;
        private final UserRole role;
        private final boolean enabled;

        public FleetUserPrincipal(Long id, String email, String passwordHash, UserRole role, boolean enabled) {
            this.id = id;
            this.email = email;
            this.passwordHash = passwordHash;
            this.role = role;
            this.enabled = enabled;
        }

        public Long getId() {
            return id;
        }

        public String getEmail() {
            return email;
        }

        public UserRole getRole() {
            return role;
        }

        @Override
        public Collection<? extends GrantedAuthority> getAuthorities() {
            return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
        }

        @Override
        public String getPassword() {
            return passwordHash;
        }

        @Override
        public String getUsername() {
            return email;
        }

        @Override
        public boolean isEnabled() {
            return enabled;
        }

        @Override
        public boolean isAccountNonExpired() {
            return true;
        }

        @Override
        public boolean isAccountNonLocked() {
            return true;
        }

        @Override
        public boolean isCredentialsNonExpired() {
            return true;
        }

        @Override
        public void eraseCredentials() {
            this.passwordHash = null;
        }

        @Override
        public String toString() {
            return "FleetUserPrincipal{id=" + id + ", email='" + email + "', role=" + role + ", enabled=" + enabled + '}';
        }
    }
}
