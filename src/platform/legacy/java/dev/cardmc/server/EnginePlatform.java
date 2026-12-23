package dev.cardmc.server;

import dev.cardmc.BuildTarget;
import net.kyori.adventure.text.Component;
import net.minestom.server.MinecraftServer;
import net.minestom.server.event.server.ServerListPingEvent;
import net.minestom.server.extras.MojangAuth;

final class EnginePlatform {
    private EnginePlatform() {}

    static MinecraftServer initialize(boolean onlineMode) {
        MinecraftServer engine = MinecraftServer.init();
        if (onlineMode) {
            MojangAuth.init();
        }
        return engine;
    }

    static void setStatus(ServerListPingEvent event, Component description, int online, int maximum) {
        var target = BuildTarget.current();
        var status = event.getResponseData();
        status.setVersion(target.version());
        status.setProtocol(target.protocol());
        status.setDescription(description);
        status.setOnline(online);
        status.setMaxPlayer(maximum);
    }
}
