package com.fleetintelligence;

import com.fleetintelligence.bootstrap.ManagerBootstrapProperties;
import com.fleetintelligence.bootstrap.ManagerBootstrapRunner;
import com.fleetintelligence.user.User;
import com.fleetintelligence.user.UserRepository;
import com.fleetintelligence.user.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "app.bootstrap.manager.email=manager@fleetapp.local",
        "app.bootstrap.manager.password=TestBootstrapPass123!"
})
class FleetIntelligenceApplicationTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void contextLoadsAndBootstrapsInitialManagerWithHashedPassword() {
        User manager = userRepository.findByEmailIgnoreCase("manager@fleetapp.local").orElseThrow();

        assertThat(manager.getRole()).isEqualTo(UserRole.MANAGER);
        assertThat(manager.isEnabled()).isTrue();
        assertThat(manager.getPasswordHash()).isNotEqualTo("TestBootstrapPass123!");
        assertThat(passwordEncoder.matches("TestBootstrapPass123!", manager.getPasswordHash())).isTrue();
        assertThat(manager.getCreatedAt()).isNotNull();
        assertThat(manager.getUpdatedAt()).isNotNull();
    }

    @Test
    void rerunningBootstrapDoesNotDuplicateOrResetExistingPassword() {
        String originalHash = userRepository.findByEmailIgnoreCase("manager@fleetapp.local")
                .orElseThrow()
                .getPasswordHash();

        ManagerBootstrapRunner secondRun = new ManagerBootstrapRunner(
                userRepository,
                passwordEncoder,
                new ManagerBootstrapProperties("manager@fleetapp.local", "DifferentPassword999!"),
                transactionTemplate
        );
        secondRun.run(null);

        assertThat(userRepository.count()).isEqualTo(1L);
        String hashAfterRestart = userRepository.findByEmailIgnoreCase("manager@fleetapp.local")
                .orElseThrow()
                .getPasswordHash();
        assertThat(hashAfterRestart).isEqualTo(originalHash);
    }
}
