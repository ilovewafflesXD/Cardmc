package dev.cardmc.server;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Properties;

import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.WRITE;

public record ServerSettings(String serverIp, int serverPort, boolean onlineMode, String motd, int maxPlayers) {
    private static final String DEFAULT_IP = "127.0.0.1";
    private static final int DEFAULT_PORT = 25565;
    private static final boolean DEFAULT_ONLINE_MODE = true;
    private static final String DEFAULT_MOTD = "CardMC";
    private static final int DEFAULT_MAX_PLAYERS = 20;

    public ServerSettings {
        serverIp = Objects.requireNonNull(serverIp, "server-ip").trim();
        if (serverIp.isEmpty()) {
            throw new IllegalArgumentException("server-ip must be a host name or IP address");
        }
        if (serverPort < 0 || serverPort > 65535) {
            throw new IllegalArgumentException("server-port must be between 0 and 65535");
        }
        Objects.requireNonNull(motd, "motd");
        if (maxPlayers < 1) {
            throw new IllegalArgumentException("max-players must be at least 1");
        }
    }

    public static ServerSettings load(Path file) throws IOException {
        if (Files.notExists(file)) {
            try {
                Files.writeString(file, """
                        # CardMC server settings
                        # Change server-ip to accept connections from other machines.
                        server-ip=%s
                        # Use 0 to let the operating system choose a free port.
                        server-port=%d
                        # Keep authentication on. Offline mode is only available on loopback.
                        online-mode=%s
                        motd=%s
                        max-players=%d
                        """.formatted(DEFAULT_IP, DEFAULT_PORT, DEFAULT_ONLINE_MODE, DEFAULT_MOTD, DEFAULT_MAX_PLAYERS),
                        WRITE, CREATE_NEW);
            } catch (FileAlreadyExistsException ignored) {
                // Another process created the file. Read it without overwriting it.
            }
        }

        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file)) {
            properties.load(reader);
            return new ServerSettings(
                    properties.getProperty("server-ip", DEFAULT_IP),
                    integer(properties, "server-port", DEFAULT_PORT),
                    onlineMode(properties),
                    properties.getProperty("motd", DEFAULT_MOTD),
                    integer(properties, "max-players", DEFAULT_MAX_PLAYERS));
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid settings in " + file + ": " + e.getMessage(), e);
        }
    }

    private static int integer(Properties properties, String name, int fallback) {
        try {
            return Integer.parseInt(properties.getProperty(name, Integer.toString(fallback)).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " must be an integer", e);
        }
    }

    private static boolean onlineMode(Properties properties) {
        String value = properties.getProperty("online-mode", Boolean.toString(DEFAULT_ONLINE_MODE)).trim();
        if (value.equalsIgnoreCase("true")) {
            return true;
        }
        if (value.equalsIgnoreCase("false")) {
            return false;
        }
        throw new IllegalArgumentException("online-mode must be true or false");
    }
}
