package dev.cardmc;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Properties;

/** Minecraft version embedded when the JAR is built. */
public record BuildTarget(String version, int protocol) {
    private static final BuildTarget CURRENT = read();

    public static BuildTarget current() {
        return CURRENT;
    }

    public void verifyProtocol(int engineProtocol) {
        if (engineProtocol != protocol) {
            throw new IllegalStateException("Minecraft " + version + " requires protocol " + protocol
                    + " but the bundled engine uses " + engineProtocol);
        }
    }

    private static BuildTarget read() {
        try (var stream = BuildTarget.class.getResourceAsStream("/cardmc-target.properties")) {
            if (stream == null) {
                throw new IllegalStateException("Missing CardMC build target metadata");
            }
            var properties = new Properties();
            properties.load(stream);
            return new BuildTarget(properties.getProperty("version"), Integer.parseInt(properties.getProperty("protocol")));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read CardMC build target metadata", e);
        }
    }
}
