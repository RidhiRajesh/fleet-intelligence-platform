package com.fleetintelligence.driver;

import com.fleetintelligence.auth.DatabaseUserDetailsService;
import com.fleetintelligence.user.User;
import com.fleetintelligence.user.UserRepository;
import com.fleetintelligence.user.UserRole;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

@Service
public class DriverService {

    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_PASSWORD_BYTES = 72;

    private final DriverRepository driverRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public DriverService(
            DriverRepository driverRepository,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.driverRepository = driverRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<DriverResponse> listDrivers() {
        return driverRepository.findAllWithUserOrderByCreatedAtDescIdDesc()
                .stream()
                .map(DriverResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public DriverResponse getMyProfile(Authentication authentication) {
        Long userId = extractUserId(authentication);
        Driver driver = driverRepository.findByUserIdWithUser(userId)
                .orElseThrow(() -> new DriverNotFoundException("Driver profile not found for current user"));
        return DriverResponse.from(driver);
    }

    @Transactional(readOnly = true)
    public DriverResponse getDriver(Long id, Authentication authentication) {
        Driver driver = driverRepository.findByIdWithUser(id)
                .orElseThrow(() -> new DriverNotFoundException("Driver not found with id: " + id));

        if (!isManager(authentication)) {
            Long currentUserId = extractUserId(authentication);
            if (!driver.getUser().getId().equals(currentUserId)) {
                throw new AccessDeniedException("Drivers may only access their own profile");
            }
        }
        return DriverResponse.from(driver);
    }

    @Transactional
    public DriverResponse createDriver(CreateDriverRequest request) {
        String normalizedEmail = User.normalizeEmail(request.email());
        String normalizedLicense = Driver.normalizeLicenseNumber(request.licenseNumber());

        validatePassword(request.password());
        validateExpiryDate(request.licenseExpiryDate());

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new DriverConflictException("An account with email '" + normalizedEmail + "' already exists");
        }
        if (driverRepository.existsByLicenseNumberIgnoreCase(normalizedLicense)) {
            throw new DriverConflictException("A driver with license number '" + normalizedLicense + "' already exists");
        }

        String passwordHash = passwordEncoder.encode(request.password());
        boolean accountEnabled = request.status() == DriverStatus.ACTIVE;

        try {
            User user = userRepository.saveAndFlush(new User(normalizedEmail, passwordHash, UserRole.DRIVER, accountEnabled));
            Driver driver = driverRepository.saveAndFlush(new Driver(
                    user,
                    request.fullName(),
                    request.phoneNumber(),
                    normalizedLicense,
                    request.licenseExpiryDate(),
                    request.status()
            ));
            return DriverResponse.from(driver);
        } catch (DataIntegrityViolationException ex) {
            throw new DriverConflictException("A driver with that email or license number already exists");
        }
    }

    @Transactional
    public DriverResponse updateDriver(Long id, UpdateDriverRequest request) {
        Driver driver = driverRepository.findByIdWithUser(id)
                .orElseThrow(() -> new DriverNotFoundException("Driver not found with id: " + id));

        String normalizedLicense = Driver.normalizeLicenseNumber(request.licenseNumber());
        validateExpiryDate(request.licenseExpiryDate());

        if (driverRepository.existsByLicenseNumberIgnoreCaseAndIdNot(normalizedLicense, id)) {
            throw new DriverConflictException("A driver with license number '" + normalizedLicense + "' already exists");
        }

        driver.updateProfile(
                request.fullName(),
                request.phoneNumber(),
                normalizedLicense,
                request.licenseExpiryDate(),
                request.status()
        );
        driver.getUser().setEnabled(request.status() == DriverStatus.ACTIVE);

        try {
            Driver saved = driverRepository.saveAndFlush(driver);
            return DriverResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new DriverConflictException("A driver with license number '" + normalizedLicense + "' already exists");
        }
    }

    @Transactional
    public DriverResponse updateDriverStatus(Long id, DriverStatusRequest request) {
        Driver driver = driverRepository.findByIdWithUser(id)
                .orElseThrow(() -> new DriverNotFoundException("Driver not found with id: " + id));

        driver.setStatus(request.status());
        driver.getUser().setEnabled(request.status() == DriverStatus.ACTIVE);

        Driver saved = driverRepository.saveAndFlush(driver);
        return DriverResponse.from(saved);
    }

    private void validatePassword(String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank()) {
            throw new DriverValidationException("password", "Initial password is required");
        }
        if (rawPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new DriverValidationException(
                    "password",
                    "Initial password must be at least " + MIN_PASSWORD_LENGTH + " characters long"
            );
        }
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new DriverValidationException(
                    "password",
                    "Initial password must not exceed " + MAX_PASSWORD_BYTES + " UTF-8 bytes"
            );
        }
    }

    private void validateExpiryDate(LocalDate expiryDate) {
        if (expiryDate == null) {
            throw new DriverValidationException("licenseExpiryDate", "License expiry date is required");
        }
        if (expiryDate.isBefore(LocalDate.now())) {
            throw new DriverValidationException("licenseExpiryDate", "License expiry date cannot be in the past");
        }
    }

    private boolean isManager(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_MANAGER"::equals);
    }

    private Long extractUserId(Authentication authentication) {
        if (authentication == null
                || !(authentication.getPrincipal() instanceof DatabaseUserDetailsService.FleetUserPrincipal principal)) {
            throw new AccessDeniedException("Authentication required");
        }
        return principal.getId();
    }
}
