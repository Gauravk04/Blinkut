package com.blinkut.tools;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Runs {@code docker compose} commands against the local stack. */
public class Compose {
    private static final List<String> COMMAND = List.of("docker", "compose", "--profile", "app");

    /** Returns the command's standard output; fails, with its error output, when it does not succeed. */
    String run(List<String> arguments) {
        var command = new ArrayList<>(COMMAND);
        command.addAll(arguments);
        try {
            var errors = Files.createTempFile("compose", ".err");
            try {
                var process = new ProcessBuilder(command).redirectError(errors.toFile()).start();
                var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                int exit = process.waitFor();
                if (exit != 0) {
                    throw new IllegalStateException(
                            String.join(" ", command) + " exited with " + exit + ": " + Files.readString(errors));
                }
                return output;
            } finally {
                Files.delete(errors);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("could not run docker compose", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", e);
        }
    }
}
