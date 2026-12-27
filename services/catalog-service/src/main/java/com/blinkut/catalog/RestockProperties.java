package com.blinkut.catalog;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Sales of the last window give the velocity; a suggestion stocks enough to last for cover. */
@ConfigurationProperties("blinkut.catalog.restock")
public record RestockProperties(
        @DefaultValue("15m") Duration window,
        @DefaultValue("60m") Duration cover) {}
