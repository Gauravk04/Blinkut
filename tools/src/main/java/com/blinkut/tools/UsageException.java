package com.blinkut.tools;

/** The command line was wrong; the user is shown how to write it. */
public class UsageException extends IllegalArgumentException {
    UsageException() {
        super(Command.usage());
    }
}
