package com.blinkut.paymentmock;

import static org.assertj.core.api.Assertions.assertThat;

import com.blinkut.common.web.ServiceClients;
import com.blinkut.contracts.payment.PaymentState;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

class PaymentsTest {
    private final Payments payments = new Payments(
            new MockProperties("http://localhost:1", "whsec_test", Duration.ZERO, Duration.ZERO, 0, 0, 1, 1),
            JsonMapper.builder().build(), new ServiceClients(RestClient.builder()));

    @Test
    void refundOfAnUnknownOrderVoidsALaterCharge() {
        UUID order = UUID.randomUUID();
        assertThat(payments.state(order)).isEqualTo(PaymentState.UNKNOWN);

        payments.refund(order);
        payments.refund(order);

        assertThat(payments.charge(order, 100)).isEqualTo(PaymentState.REFUNDED);
        payments.stop();
    }
}
