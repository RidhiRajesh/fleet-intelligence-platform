package com.fleetintelligence.bootstrap;

import com.fleetintelligence.user.User;
import com.fleetintelligence.user.UserRepository;
import com.fleetintelligence.user.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ManagerBootstrapRunnerTest {

    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        passwordEncoder = new BCryptPasswordEncoder();
        transactionTemplate = mock(TransactionTemplate.class);

        doAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Consumer<Object> action = invocation.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
    }

    @Test
    void createsInitialManagerWithBcryptPasswordWhenMissing() {
        String rawPassword = "StrongBootstrapPassword123!";
        ManagerBootstrapProperties props =
                new ManagerBootstrapProperties("Manager@FleetApp.Local", rawPassword);
        when(userRepository.existsByEmailIgnoreCase("manager@fleetapp.local")).thenReturn(false);

        ManagerBootstrapRunner runner =
                new ManagerBootstrapRunner(userRepository, passwordEncoder, props, transactionTemplate);
        runner.run(null);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());

        User saved = captor.getValue();
        assertThat(saved.getEmail()).isEqualTo("manager@fleetapp.local");
        assertThat(saved.getRole()).isEqualTo(UserRole.MANAGER);
        assertThat(saved.isEnabled()).isTrue();
        assertThat(saved.getPasswordHash()).isNotEqualTo(rawPassword);
        assertThat(passwordEncoder.matches(rawPassword, saved.getPasswordHash())).isTrue();
    }

    @Test
    void skipsCreationAndDoesNotResetPasswordWhenAccountAlreadyExists() {
        ManagerBootstrapProperties props =
                new ManagerBootstrapProperties("manager@fleetapp.local", "AnotherPassword123!");
        when(userRepository.existsByEmailIgnoreCase("manager@fleetapp.local")).thenReturn(true);

        ManagerBootstrapRunner runner =
                new ManagerBootstrapRunner(userRepository, passwordEncoder, props, transactionTemplate);
        runner.run(null);

        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void skipsBootstrapWhenEmailMissingAndManagerAlreadyExists() {
        ManagerBootstrapProperties props = new ManagerBootstrapProperties("", "");
        when(userRepository.existsByRole(UserRole.MANAGER)).thenReturn(true);

        ManagerBootstrapRunner runner =
                new ManagerBootstrapRunner(userRepository, passwordEncoder, props, transactionTemplate);
        runner.run(null);

        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void failsStartupWhenEmailMissingOnFirstTimeBootstrap() {
        ManagerBootstrapProperties props = new ManagerBootstrapProperties("", "StrongPassword123!");
        when(userRepository.existsByRole(UserRole.MANAGER)).thenReturn(false);

        ManagerBootstrapRunner runner =
                new ManagerBootstrapRunner(userRepository, passwordEncoder, props, transactionTemplate);

        assertThatThrownBy(() -> runner.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("INITIAL_MANAGER_EMAIL");
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void failsStartupWhenPasswordMissingOnFirstTimeBootstrap() {
        ManagerBootstrapProperties props =
                new ManagerBootstrapProperties("manager@fleetapp.local", "   ");
        when(userRepository.existsByEmailIgnoreCase("manager@fleetapp.local")).thenReturn(false);

        ManagerBootstrapRunner runner =
                new ManagerBootstrapRunner(userRepository, passwordEncoder, props, transactionTemplate);

        assertThatThrownBy(() -> runner.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("INITIAL_MANAGER_PASSWORD");
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void failsStartupWhenPasswordTooShortOnFirstTimeBootstrap() {
        ManagerBootstrapProperties props =
                new ManagerBootstrapProperties("manager@fleetapp.local", "short");
        when(userRepository.existsByEmailIgnoreCase("manager@fleetapp.local")).thenReturn(false);

        ManagerBootstrapRunner runner =
                new ManagerBootstrapRunner(userRepository, passwordEncoder, props, transactionTemplate);

        assertThatThrownBy(() -> runner.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 8 characters");
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void failsStartupWhenEmailFormatInvalid() {
        ManagerBootstrapProperties props =
                new ManagerBootstrapProperties("not-an-email", "StrongPassword123!");
        when(userRepository.existsByEmailIgnoreCase("not-an-email")).thenReturn(false);

        ManagerBootstrapRunner runner =
                new ManagerBootstrapRunner(userRepository, passwordEncoder, props, transactionTemplate);

        assertThatThrownBy(() -> runner.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("valid email");
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void handlesConcurrentDuplicateCreationRaceSafely() {
        ManagerBootstrapProperties props =
                new ManagerBootstrapProperties("manager@fleetapp.local", "StrongPassword123!");
        when(userRepository.existsByEmailIgnoreCase("manager@fleetapp.local"))
                .thenReturn(false)
                .thenReturn(true);
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        ManagerBootstrapRunner runner =
                new ManagerBootstrapRunner(userRepository, passwordEncoder, props, transactionTemplate);

        runner.run(null);
        verify(userRepository).saveAndFlush(any(User.class));
    }

    @Test
    void failsStartupWhenPasswordExceeds72AsciiBytes() {
        String tooLong = "a".repeat(73);
        ManagerBootstrapProperties props =
                new ManagerBootstrapProperties("manager@fleetapp.local", tooLong);
        when(userRepository.existsByEmailIgnoreCase("manager@fleetapp.local")).thenReturn(false);

        ManagerBootstrapRunner runner =
                new ManagerBootstrapRunner(userRepository, passwordEncoder, props, transactionTemplate);

        assertThatThrownBy(() -> runner.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("72 UTF-8 bytes");
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void failsStartupWhenMultiBytePasswordExceeds72Utf8Bytes() {
        // '€' is 3 bytes in UTF-8: 25 chars = 75 bytes (> 72), even though length < 72
        String multiByteTooLong = "€".repeat(25);
        ManagerBootstrapProperties props =
                new ManagerBootstrapProperties("manager@fleetapp.local", multiByteTooLong);
        when(userRepository.existsByEmailIgnoreCase("manager@fleetapp.local")).thenReturn(false);

        ManagerBootstrapRunner runner =
                new ManagerBootstrapRunner(userRepository, passwordEncoder, props, transactionTemplate);

        assertThatThrownBy(() -> runner.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("72 UTF-8 bytes");
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void acceptsPasswordAtExact72Utf8ByteBoundary() {
        String exactBoundary = "a".repeat(72);
        ManagerBootstrapProperties props =
                new ManagerBootstrapProperties("manager@fleetapp.local", exactBoundary);
        when(userRepository.existsByEmailIgnoreCase("manager@fleetapp.local")).thenReturn(false);

        ManagerBootstrapRunner runner =
                new ManagerBootstrapRunner(userRepository, passwordEncoder, props, transactionTemplate);

        runner.run(null);
        verify(userRepository).saveAndFlush(any(User.class));
    }
}
