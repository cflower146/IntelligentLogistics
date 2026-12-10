package dev.fluxlogic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.MinecraftServer;

final class ReceiverIndex {
    private static final Map<MinecraftServer, Map<UUID, List<EndpointEntity>>> SERVERS = new HashMap<>();

    private ReceiverIndex() {
    }

    static void add(MinecraftServer server, UUID network, EndpointEntity endpoint) {
        Map<UUID, List<EndpointEntity>> networks = SERVERS.computeIfAbsent(server, key -> new HashMap<>());
        List<EndpointEntity> current = networks.getOrDefault(network, List.of());
        if (!current.contains(endpoint)) {
            List<EndpointEntity> updated = new ArrayList<>(current);
            updated.add(endpoint);
            networks.put(network, List.copyOf(updated));
        }
    }

    static void remove(MinecraftServer server, UUID network, EndpointEntity endpoint) {
        Map<UUID, List<EndpointEntity>> networks = SERVERS.get(server);
        if (networks == null) {
            return;
        }
        List<EndpointEntity> current = networks.get(network);
        if (current == null || !current.contains(endpoint)) {
            return;
        }
        if (current.size() == 1) {
            networks.remove(network);
        } else {
            List<EndpointEntity> updated = new ArrayList<>(current);
            updated.remove(endpoint);
            networks.put(network, List.copyOf(updated));
        }
    }

    static List<EndpointEntity> receivers(MinecraftServer server, UUID network) {
        Map<UUID, List<EndpointEntity>> networks = SERVERS.get(server);
        return networks == null ? List.of() : networks.getOrDefault(network, List.of());
    }

    static void clear(MinecraftServer server) {
        SERVERS.remove(server);
    }
}
