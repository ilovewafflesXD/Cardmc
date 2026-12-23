package dev.cardmc;

import dev.cardmc.compat.CompatibilityInventory;
import dev.cardmc.extensions.PluginManager;
import dev.cardmc.server.CardMcServer;
import dev.cardmc.server.ServerSettings;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CardMc {
    private static final Logger LOGGER = LoggerFactory.getLogger(CardMc.class);

    private CardMc() {}

    public static void main(String[] args) {
        int status = run(args, System.out, System.err);
        if (status != 0) {
            System.exit(status);
        }
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        Path directory = Path.of(".");
        boolean checkCompatibility = false;
        boolean directorySpecified = false;

        try {
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "-h", "--help" -> {
                        printHelp(out);
                        return 0;
                    }
                    case "--check-compatibility" -> checkCompatibility = true;
                    case "--directory" -> {
                        if (directorySpecified || i + 1 == args.length || args[i + 1].startsWith("--")
                                || args[i + 1].isBlank()) {
                            return usageError(err, "--directory requires one path");
                        }
                        directory = Path.of(args[++i]);
                        directorySpecified = true;
                    }
                    default -> {
                        return usageError(err, "Unknown option: " + args[i]);
                    }
                }
            }
        } catch (InvalidPathException e) {
            return usageError(err, e.getMessage());
        }

        Path plugins = directory.resolve("plugins");
        Path mods = directory.resolve("mods");
        try {
            List<CompatibilityInventory.Entry> entries = CompatibilityInventory.scan(plugins, mods);
            if (checkCompatibility) {
                if (entries.isEmpty()) {
                    out.println("No JARs found in plugins/ or mods/.");
                }
                for (CompatibilityInventory.Entry entry : entries) {
                    out.printf("%s: %s: %s%n", entry.status(), printablePath(entry.path()), entry.message());
                }
                return 0;
            }

            for (CompatibilityInventory.Entry entry : entries) {
                if (entry.status() != CompatibilityInventory.Status.NATIVE_CANDIDATE) {
                    LOGGER.warn("{}: {}", printablePath(entry.path()), entry.message());
                }
            }
            start(directory, plugins);
            return 0;
        } catch (IOException | RuntimeException e) {
            LOGGER.error("CardMC could not complete the operation: {}", e.getMessage(), e);
            return 1;
        }
    }

    private static void start(Path directory, Path plugins) throws IOException {
        Files.createDirectories(directory);
        ServerSettings settings = ServerSettings.load(directory.resolve("server.properties"));
        CardMcServer server = CardMcServer.initialize(settings);
        PluginManager pluginManager = new PluginManager(plugins);
        Thread shutdown = new Thread(() -> stop(server, pluginManager), "cardmc-shutdown");
        boolean hookAdded = false;
        boolean startupComplete = false;
        try {
            Runtime.getRuntime().addShutdownHook(shutdown);
            hookAdded = true;
            pluginManager.enableAll();
            server.start();
            LOGGER.info("CardMC is listening on {}:{}", settings.serverIp(), server.port());
            startupComplete = true;
        } finally {
            if (!startupComplete) {
                if (hookAdded) {
                    try {
                        Runtime.getRuntime().removeShutdownHook(shutdown);
                    } catch (IllegalStateException ignored) {
                        // The hook is already shutting down the server.
                    }
                }
                stop(server, pluginManager);
            }
        }
    }

    private static void stop(CardMcServer server, PluginManager plugins) {
        try {
            plugins.close();
        } finally {
            server.close();
        }
    }

    private static String printablePath(Path path) {
        return path.toString().replaceAll("\\p{Cntrl}", "?");
    }

    private static int usageError(PrintStream err, String message) {
        err.println(message);
        printHelp(err);
        return 2;
    }

    private static void printHelp(PrintStream out) {
        out.println("Usage: java -jar cardmc.jar [--directory <path>] [--check-compatibility]");
        out.printf("Starts a Minecraft Java Edition %s server using files in the current directory by default.%n",
                BuildTarget.current().version());
        out.println("--check-compatibility  Inspect extension JAR descriptors without starting the server or loading code.");
    }
}
