package com.blinkut.tools;

import java.util.Locale;

/** The tools this module offers, named on the command line in lower case with dashes. */
public enum Command {
    E2E(""),
    CHAOS(""),
    SHOP_STOCK("[units of each product]"),
    REPLAY(""),
    ASK("<question> [time, e.g. 2026-01-31T20:03:00+05:30]"),
    DEAD_LETTERS("list|replay ORDER_EVENTS|INVENTORY_EVENTS [limit]");

    private final String arguments;

    Command(String arguments) {
        this.arguments = arguments;
    }

    /** Reads a word such as "dead-letters" as a constant of the given enum. */
    static <E extends Enum<E>> E parse(Class<E> type, String word) {
        try {
            return Enum.valueOf(type, word.toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException e) {
            throw new UsageException();
        }
    }

    static String usage() {
        var usage = new StringBuilder("usage:");
        for (Command command : values()) {
            usage.append("\n  ").append(command.name().toLowerCase(Locale.ROOT).replace('_', '-'))
                    .append(' ').append(command.arguments);
        }
        return usage.toString();
    }
}
