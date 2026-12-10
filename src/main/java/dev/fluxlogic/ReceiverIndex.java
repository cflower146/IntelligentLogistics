package dev.fluxlogic;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.server.MinecraftServer;

final class ReceiverIndex {
    private static final Map<MinecraftServer, Map<UUID, Set<EndpointEntity>>> SERVERS = new HashMap<>();

    private ReceiverIndex() {
    }

    static void add(MinecraftServer server, UUID network, EndpointEntity endpoint) {
        SERVERS.computeIfAbsent(server, key -> new HashMap<>())
                .computeIfAbsent(network, key -> new LinkedHashSet<>()).add(endpoint);
    }

    static void remove(MinecraftServer server, UUID network, EndpointEntity endpoint) {
        Map<UUID, Set<EndpointEntity>> networks = SERVERS.get(server);
        if (networks == null) {
            return;
        }
        Set<EndpointEntity> receivers = networks.get(network);
        if (receivers != null && receivers.remove(endpoint) && receivers.isEmpty()) {
            networks.remove(network);
        }
    }

    static List<EndpointEntity> receivers(MinecraftServer server, UUID network) {
        Map<UUID, Set<EndpointEntity>> networks = SERVERS.get(server);
        return networks == null ? List.of() : List.copyOf(networks.getOrDefault(network, Set.of()));
    }

    static void clear(MinecraftServer server) {
        SERVERS.remove(server);
    }
}
