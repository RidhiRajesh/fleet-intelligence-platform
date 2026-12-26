package com.fleetintelligence.user;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Service
public class UserService {

    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> listUsers() {
        return userRepository.findAllByOrderByCreatedAtDescIdDesc()
                .stream()
                .map(UserResponse::from)
                .toList();
    }

    @Transactional
    public UserResponse createUser(CreateUserRequest request) {
        if (request.role() != UserRole.MANAGER && request.role() != UserRole.VIEWER) {
            throw new UserValidationException(
                    "role",
                    "Only MANAGER and VIEWER accounts can be created here. Use Drivers management for DRIVER accounts."
            );
        }

        String normalizedEmail = User.normalizeEmail(request.email());
        validatePassword(request.password());

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new UserConflictException("An account with email '" + normalizedEmail + "' already exists");
        }

        String passwordHash = passwordEncoder.encode(request.password());

        try {
            User saved = userRepository.saveAndFlush(new User(normalizedEmail, passwordHash, request.role(), true));
            return UserResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new UserConflictException("An account with email '" + normalizedEmail + "' already exists");
        }
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new UserValidationException(
                    "password",
                    "Password must be at least " + MIN_PASSWORD_LENGTH + " characters"
            );
        }
        int utf8Bytes = password.getBytes(StandardCharsets.UTF_8).length;
        if (utf8Bytes > MAX_PASSWORD_BYTES) {
            throw new UserValidationException(
                    "password",
                    "Password must not exceed " + MAX_PASSWORD_BYTES + " UTF-8 bytes"
            );
        }
    }
}
