package com.blinkut.common.events;

public enum Topic {
    INVENTORY_EVENTS(Names.INVENTORY_EVENTS),
    ORDER_EVENTS(Names.ORDER_EVENTS),
    PAYMENT_EVENTS(Names.PAYMENT_EVENTS);

    /** Constants for annotations such as @KafkaListener, which cannot use the enum. */
    public static final class Names {
        public static final String INVENTORY_EVENTS = "inventory.events";
        public static final String ORDER_EVENTS = "order.events";
        public static final String PAYMENT_EVENTS = "payment.events";

        private Names() {}
    }

    private static final String DEAD_LETTER_SUFFIX = ".dlq";

    private final String topicName;

    Topic(String topicName) {
        this.topicName = topicName;
    }

    public String topicName() {
        return topicName;
    }

    public static String deadLetterName(String topicName) {
        return topicName + DEAD_LETTER_SUFFIX;
    }
}
