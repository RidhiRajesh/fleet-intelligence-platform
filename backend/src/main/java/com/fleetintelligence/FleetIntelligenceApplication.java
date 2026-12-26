package com.fleetintelligence;

import com.fleetintelligence.bootstrap.ManagerBootstrapProperties;
import com.fleetintelligence.simulator.GpsSimulatorProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties({ManagerBootstrapProperties.class, GpsSimulatorProperties.class})
public class FleetIntelligenceApplication {

    public static void main(String[] args) {
        SpringApplication.run(FleetIntelligenceApplication.class, args);
    }
}
