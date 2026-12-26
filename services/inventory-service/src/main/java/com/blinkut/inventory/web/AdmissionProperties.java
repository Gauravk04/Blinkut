package com.blinkut.inventory.web;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Limits on who reaches the database during a rush. */
@ConfigurationProperties("blinkut.admission")
public record AdmissionProperties(
        @DefaultValue("200") int admissionsPerSecond,
        @DefaultValue("60s") Duration ticketTtl,
        @DefaultValue("1s") Duration soldOutTtl) {}
