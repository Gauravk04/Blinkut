package com.blinkut.tools;

import java.nio.file.Path;

/** The one entry point of the developer and operator tools. Run it from the repository root. */
public final class ToolsApplication {
    private static final Path LOCAL_CONFIG = Path.of("config", "application-local.yml");
    private static final int DEFAULT_SHOP_STOCK = 100;

    private ToolsApplication() {}

    public static void main(String[] args) {
        try {
            run(args);
        } catch (UsageException | AssertionError e) {
            // A wrong command line or a failed check: the message says it all.
            System.err.println(e.getMessage());
            System.exit(1);
        }
    }

    private static void run(String[] args) {
        var command = Command.parse(Command.class, argument(args, 0));
        try (var api = new ApiClient()) {
            switch (command) {
                case E2E -> new E2eCheck(new Shop(api)).run();
                case CHAOS -> new ChaosCheck(new Shop(api), new Compose(), api).run();
                case SHOP_STOCK -> new Shop(api)
                        .stockWebsite(args.length > 1 ? Integer.parseInt(args[1]) : DEFAULT_SHOP_STOCK);
                case REPLAY -> operator(api).replayCatalog();
                case ASK -> operator(api).ask(argument(args, 1), args.length > 2 ? args[2] : null);
                case DEAD_LETTERS -> operator(api)
                        .deadLetters(argument(args, 1), argument(args, 2), args.length > 3 ? args[3] : null);
            }
        }
    }

    private static String argument(String[] args, int index) {
        if (index >= args.length) {
            throw new UsageException();
        }
        return args[index];
    }

    private static OperatorCommands operator(ApiClient api) {
        return new OperatorCommands(api, ServiceTokens.load(System.getenv(), LOCAL_CONFIG), System.getenv());
    }
}
