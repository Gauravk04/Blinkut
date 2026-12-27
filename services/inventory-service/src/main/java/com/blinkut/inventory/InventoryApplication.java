package com.blinkut.inventory;

import com.blinkut.inventory.domain.NearbyProperties;
import com.blinkut.inventory.domain.ReservationProperties;
import com.blinkut.inventory.web.AdmissionProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties({ReservationProperties.class, AdmissionProperties.class, NearbyProperties.class})
public class InventoryApplication {
    public static void main(String[] args) {
        SpringApplication.run(InventoryApplication.class, args);
    }
}
