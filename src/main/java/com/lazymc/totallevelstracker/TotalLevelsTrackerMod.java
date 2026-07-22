package com.lazymc.totallevelstracker;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.WorldSavePath;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public class TotalLevelsTrackerMod implements ModInitializer {
    public static final String MOD_ID = "totallevelstracker";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final Map<UUID, Long> TOTALS = new ConcurrentHashMap<>();
    private static final Set<UUID> DIRTY = ConcurrentHashMap.newKeySet();
    // Every actual disk write (the only I/O this mod does) happens on this single background
    // thread instead of the server tick thread - reads (on join) are small and rare enough to
    // stay synchronous, but writes can be triggered by 200-tick batches/disconnects at any time.
    private static final ExecutorService IO_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "total-levels-tracker-io");
        thread.setDaemon(true);
        return thread;
    });
    private static Path dataDir;

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTING.register(server ->
            dataDir = server.getSavePath(WorldSavePath.ROOT).resolve(MOD_ID));

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity player = handler.getPlayer();
            UUID id = player.getUuid();
            long stored = load(id);
            if (stored == 0 && player.totalExperience > 0) {
                // No file yet (or a stored total of exactly 0) - back-fill from whatever vanilla
                // XP the player already has, instead of silently discarding it as untracked.
                stored = player.totalExperience;
                DIRTY.add(id);
            }
            TOTALS.put(id, stored);
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
            flush(handler.getPlayer().getUuid()));

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % 200 == 0) {
                flushAll();
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            flushAll();
            shutdownIoExecutor();
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(literal("totallevels")
                .executes(ctx -> reportSelf(ctx.getSource()))
                .then(argument("player", StringArgumentType.word())
                    .executes(ctx -> reportOther(ctx.getSource(), StringArgumentType.getString(ctx, "player"))))));
    }

    public static void addXp(ServerPlayerEntity player, int amount) {
        UUID id = player.getUuid();
        long updated = TOTALS.merge(id, (long) amount, Long::sum);
        DIRTY.add(id);
        LOGGER.debug("{} earned {} xp (lifetime total now {})", player.getGameProfile().name(), amount, updated);
    }

    public static long getTotal(UUID playerId) {
        return TOTALS.getOrDefault(playerId, 0L);
    }

    private static int reportSelf(ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Only a player can check their own total - pass a player name instead"));
            return 0;
        }
        long total = getTotal(player.getUuid());
        int level = ExperienceLevelMath.levelForTotalXp(total);
        source.sendFeedback(() -> Text.literal("Total level: " + level + " (" + total + " lifetime XP)"), false);
        return 1;
    }

    private static int reportOther(ServerCommandSource source, String playerName) {
        ServerPlayerEntity target = source.getServer().getPlayerManager().getPlayer(playerName);
        if (target == null) {
            source.sendError(Text.literal("Player '" + playerName + "' is not online"));
            return 0;
        }
        long total = getTotal(target.getUuid());
        int level = ExperienceLevelMath.levelForTotalXp(total);
        String name = target.getGameProfile().name();
        source.sendFeedback(() -> Text.literal(name + "'s total level: " + level + " (" + total + " lifetime XP)"), false);
        return 1;
    }

    private static long load(UUID playerId) {
        Path file = dataDir.resolve(playerId + ".json");
        if (!Files.exists(file)) return 0L;
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            PlayerData data = GSON.fromJson(reader, PlayerData.class);
            return data != null ? data.totalXp : 0L;
        } catch (IOException e) {
            LOGGER.error("Could not read {} - starting from 0", file, e);
            return 0L;
        }
    }

    private static void flush(UUID playerId) {
        DIRTY.remove(playerId);
        Long total = TOTALS.get(playerId);
        if (total == null) return;
        long snapshot = total;
        try {
            IO_EXECUTOR.submit(() -> writeToDisk(playerId, snapshot));
        } catch (java.util.concurrent.RejectedExecutionException e) {
            // Executor already shut down (server past the STOPPING flush) - write inline as a
            // last resort so a late disconnect doesn't silently lose its total.
            writeToDisk(playerId, snapshot);
        }
    }

    private static void writeToDisk(UUID playerId, long total) {
        try {
            Files.createDirectories(dataDir);
            Path file = dataDir.resolve(playerId + ".json");
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(new PlayerData(total), writer);
            }
        } catch (IOException e) {
            LOGGER.error("Could not save lifetime xp for {}", playerId, e);
        }
    }

    private static void flushAll() {
        for (UUID id : List.copyOf(DIRTY)) {
            flush(id);
        }
    }

    private static void shutdownIoExecutor() {
        IO_EXECUTOR.shutdown();
        try {
            if (!IO_EXECUTOR.awaitTermination(5, TimeUnit.SECONDS)) {
                LOGGER.warn("Total Levels Tracker I/O executor did not finish saving in time on shutdown");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class PlayerData {
        long totalXp;

        PlayerData(long totalXp) {
            this.totalXp = totalXp;
        }
    }
}
