package dev.cardmc.server;

import net.kyori.adventure.text.Component;
import net.minestom.server.Auth;
import net.minestom.server.MinecraftServer;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.GameMode;
import net.minestom.server.entity.Player;
import net.minestom.server.event.player.AsyncPlayerConfigurationEvent;
import net.minestom.server.event.player.PlayerDisconnectEvent;
import net.minestom.server.event.server.ServerListPingEvent;
import net.minestom.server.instance.InstanceContainer;
import net.minestom.server.instance.LightingChunk;
import net.minestom.server.instance.block.Block;
import net.minestom.server.ping.Status;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.HashSet;
import java.util.Set;

/** The server engine for one CardMC process. The caller owns the shutdown hook. */
public final class CardMcServer implements AutoCloseable {
    private static final int BEDROCK_Y = -64;
    private static final int GRASS_Y = -61;
    private static final Pos SPAWN = new Pos(0.5, GRASS_Y + 1, 0.5);

    private final ServerSettings settings;
    private final MinecraftServer engine;
    private final InetSocketAddress address;
    private final InstanceContainer world;
    private final Set<Player> admittedPlayers = new HashSet<>();
    private boolean started;
    private boolean closed;

    private CardMcServer(ServerSettings settings, MinecraftServer engine, InetSocketAddress address) {
        this.settings = settings;
        this.engine = engine;
        this.address = address;
        this.world = MinecraftServer.getInstanceManager().createInstanceContainer();
        world.setChunkSupplier(LightingChunk::new);
        world.setGenerator(unit -> {
            var blocks = unit.modifier();
            blocks.fillHeight(BEDROCK_Y, BEDROCK_Y + 1, Block.BEDROCK);
            blocks.fillHeight(BEDROCK_Y + 1, GRASS_Y, Block.DIRT);
            blocks.fillHeight(GRASS_Y, GRASS_Y + 1, Block.GRASS_BLOCK);
        });

        var events = MinecraftServer.getGlobalEventHandler();
        events.addListener(ServerListPingEvent.class, this::onPing);
        events.addListener(AsyncPlayerConfigurationEvent.class, this::onConfiguration);
        events.addListener(PlayerDisconnectEvent.class, event -> {
            synchronized (admittedPlayers) {
                admittedPlayers.remove(event.getPlayer());
            }
        });
    }

    /** Sets up the engine and world so extensions can register before the server binds. */
    public static CardMcServer initialize(ServerSettings settings) throws UnknownHostException {
        var host = InetAddress.getByName(settings.serverIp());
        if (!settings.onlineMode() && !host.isLoopbackAddress()) {
            throw new IllegalArgumentException("Offline mode requires a loopback server-ip, such as 127.0.0.1");
        }
        System.setProperty("minestom.shutdown-on-signal", "false");
        MinecraftServer engine = MinecraftServer.init(settings.onlineMode() ? new Auth.Online() : new Auth.Offline());
        try {
            MinecraftServer.setBrandName("CardMC");
            return new CardMcServer(settings, engine, new InetSocketAddress(host, settings.serverPort()));
        } catch (RuntimeException | Error e) {
            MinecraftServer.stopCleanly();
            throw e;
        }
    }

    public synchronized void start() {
        if (started || closed) {
            throw new IllegalStateException("CardMC can only be started once");
        }
        engine.start(address);
        started = true;
    }

    public synchronized int port() {
        if (!started || closed) {
            throw new IllegalStateException("CardMC is not listening");
        }
        return MinecraftServer.getServer().getPort();
    }

    @Override
    public synchronized void close() {
        if (!closed) {
            closed = true;
            MinecraftServer.stopCleanly();
        }
    }

    private void onPing(ServerListPingEvent event) {
        event.setStatus(Status.builder(event.getStatus())
                .description(Component.text(settings.motd()))
                .playerInfo(MinecraftServer.getConnectionManager().getOnlinePlayerCount(), settings.maxPlayers())
                .build());
    }

    private void onConfiguration(AsyncPlayerConfigurationEvent event) {
        Player player = event.getPlayer();
        if (event.isFirstConfig()) {
            boolean admitted;
            synchronized (admittedPlayers) {
                if (!player.isOnline()) {
                    return;
                }
                admitted = admittedPlayers.size() < settings.maxPlayers();
                if (admitted) {
                    admittedPlayers.add(player);
                }
            }
            if (!admitted) {
                player.kick(Component.text("CardMC is full."));
                return;
            }
            player.setRespawnPoint(SPAWN);
            player.setGameMode(GameMode.CREATIVE);
        }
        event.setSpawningInstance(world);
    }
}
