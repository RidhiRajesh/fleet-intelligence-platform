package com.fleetintelligence.bootstrap;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.bootstrap.manager")
public record ManagerBootstrapProperties(String email, String password) {
}
