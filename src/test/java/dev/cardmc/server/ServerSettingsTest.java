package dev.cardmc.server;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerSettingsTest {
    @TempDir
    Path directory;

    @Test
    void missingFileGetsAuthenticatedLoopbackDefaults() throws IOException {
        Path file = directory.resolve("server.properties");
        assertEquals(new ServerSettings("127.0.0.1", 25565, true, "CardMC", 20), ServerSettings.load(file));
        assertTrue(Files.isRegularFile(file));
    }

    @Test
    void keepsExistingSettingsWithUtf8MotdAndEphemeralPort() throws IOException {
        String existing = "server-port=0\nmotd=Bienvenue à CardMC!\nmax-players=3\n";
        Path file = Files.writeString(directory.resolve("server.properties"), existing);

        assertEquals(new ServerSettings("127.0.0.1", 0, true, "Bienvenue à CardMC!", 3), ServerSettings.load(file));
        assertEquals(existing, Files.readString(file));
    }

    @ParameterizedTest
    @ValueSource(strings = {"online-mode=flase", "server-port=-1", "server-port=other", "max-players=0", "server-ip="})
    void invalidSettingsReportTheAffectedProperty(String setting) throws IOException {
        Path file = Files.writeString(directory.resolve("server.properties"), setting);
        IOException error = assertThrows(IOException.class, () -> ServerSettings.load(file));
        assertTrue(error.getMessage().contains(setting.substring(0, setting.indexOf('='))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.0.0.0", "::"})
    void rejectsOfflineModeOnWildcardAddresses(String host) {
        var settings = new ServerSettings(host, 25565, false, "CardMC", 20);
        var error = assertThrows(IllegalArgumentException.class, () -> CardMcServer.initialize(settings));
        assertTrue(error.getMessage().contains("loopback"));
    }
}
