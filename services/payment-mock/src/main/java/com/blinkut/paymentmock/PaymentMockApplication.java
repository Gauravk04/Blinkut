package com.blinkut.paymentmock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(MockProperties.class)
public class PaymentMockApplication {
    public static void main(String[] args) {
        SpringApplication.run(PaymentMockApplication.class, args);
    }
}
