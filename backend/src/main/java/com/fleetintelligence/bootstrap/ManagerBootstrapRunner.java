package com.fleetintelligence.bootstrap;

import com.fleetintelligence.user.User;
import com.fleetintelligence.user.UserRepository;
import com.fleetintelligence.user.UserRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Ensures an initial Fleet Manager account exists after Flyway migrations complete.
 * Never logs plaintext passwords, never resets existing passwords, and safely handles
 * concurrent first-time startup races using database uniqueness constraints.
 */
@Component
public class ManagerBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ManagerBootstrapRunner.class);
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_PASSWORD_BYTES = 72;
    private static final Pattern SIMPLE_EMAIL_PATTERN =
            Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final ManagerBootstrapProperties properties;
    private final TransactionTemplate transactionTemplate;

    public ManagerBootstrapRunner(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            ManagerBootstrapProperties properties,
            TransactionTemplate transactionTemplate
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        String normalizedEmail = User.normalizeEmail(properties.email());

        if (normalizedEmail == null || normalizedEmail.isEmpty()) {
            if (userRepository.existsByRole(UserRole.MANAGER)) {
                log.info("Fleet Manager account already exists; skipping initial bootstrap.");
                return;
            }
            throw new IllegalStateException(
                    "INITIAL_MANAGER_EMAIL must be configured for first-time Fleet Manager bootstrap."
            );
        }

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            log.info("Initial Fleet Manager account already exists ({}); skipping bootstrap without modifying credentials.",
                    normalizedEmail);
            return;
        }

        validateEmail(normalizedEmail);
        String rawPassword = validatePassword(properties.password());
        String passwordHash = passwordEncoder.encode(rawPassword);

        try {
            transactionTemplate.executeWithoutResult(status -> {
                User manager = new User(normalizedEmail, passwordHash, UserRole.MANAGER, true);
                userRepository.saveAndFlush(manager);
            });
            log.info("Created initial Fleet Manager account ({}).", normalizedEmail);
        } catch (DataIntegrityViolationException ex) {
            if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
                log.info("Initial Fleet Manager account ({}) was already created concurrently; continuing startup.",
                        normalizedEmail);
                return;
            }
            throw ex;
        }
    }

    private void validateEmail(String normalizedEmail) {
        if (!SIMPLE_EMAIL_PATTERN.matcher(normalizedEmail).matches()) {
            throw new IllegalStateException(
                    "INITIAL_MANAGER_EMAIL must be a valid email address."
            );
        }
    }

    private String validatePassword(String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank()) {
            throw new IllegalStateException(
                    "INITIAL_MANAGER_PASSWORD must be configured for first-time Fleet Manager bootstrap."
            );
        }
        if (rawPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException(
                    "INITIAL_MANAGER_PASSWORD must be at least " + MIN_PASSWORD_LENGTH + " characters long."
            );
        }
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new IllegalStateException(
                    "INITIAL_MANAGER_PASSWORD must not exceed " + MAX_PASSWORD_BYTES + " UTF-8 bytes."
            );
        }
        return rawPassword;
    }
}
