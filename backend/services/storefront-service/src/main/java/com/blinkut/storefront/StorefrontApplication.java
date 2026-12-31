package com.blinkut.storefront;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/** The website's API: products, baskets and orders, bought through inventory and checkout. */
@SpringBootApplication
@EnableConfigurationProperties(StorefrontProperties.class)
public class StorefrontApplication {
    public static void main(String[] args) {
        SpringApplication.run(StorefrontApplication.class, args);
    }
}
