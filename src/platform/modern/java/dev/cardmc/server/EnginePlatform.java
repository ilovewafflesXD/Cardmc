package dev.cardmc.server;

import dev.cardmc.BuildTarget;
import net.kyori.adventure.text.Component;
import net.minestom.server.Auth;
import net.minestom.server.MinecraftServer;
import net.minestom.server.event.server.ServerListPingEvent;
import net.minestom.server.ping.Status;

final class EnginePlatform {
    private EnginePlatform() {}

    static MinecraftServer initialize(boolean onlineMode) {
        return MinecraftServer.init(onlineMode ? new Auth.Online() : new Auth.Offline());
    }

    static void setStatus(ServerListPingEvent event, Component description, int online, int maximum) {
        var target = BuildTarget.current();
        event.setStatus(Status.builder(event.getStatus())
                .versionInfo(new Status.VersionInfo(target.version(), target.protocol()))
                .description(description)
                .playerInfo(online, maximum)
                .build());
    }
}
