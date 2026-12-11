package com.walrusone.skywarsreloaded.listeners;

import com.walrusone.skywarsreloaded.SkyWarsReloaded;
import com.walrusone.skywarsreloaded.enums.GameType;
import com.walrusone.skywarsreloaded.game.GameMap;
import com.walrusone.skywarsreloaded.managers.GameMapManager;
import com.walrusone.skywarsreloaded.managers.MatchManager;
import com.walrusone.skywarsreloaded.managers.PlayerStat;
import com.walrusone.skywarsreloaded.utilities.Util;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

public class PlayerJoinListener implements Listener {

    private final Set<UUID> pendingBungeeJoins = new HashSet<>();
    private static final int MAX_BUNGEE_JOIN_ATTEMPTS = 15;

    public PlayerJoinListener() {
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(final PlayerJoinEvent event) {

        final Player player = event.getPlayer();

        new BukkitRunnable() {
            @Override
            public void run() {
                if (SkyWarsReloaded.getCfg().getSpawn() != null && SkyWarsReloaded.getCfg().teleportOnJoin()) {
                    player.teleport(SkyWarsReloaded.getCfg().getSpawn());
                }
            }
        }.runTaskLater(SkyWarsReloaded.get(), 1);

        if (SkyWarsReloaded.getCfg().promptForResource()) {
            new BukkitRunnable() {
                @Override
                public void run() {
                    player.setResourcePack(SkyWarsReloaded.getCfg().getResourceLink());
                }
            }.runTaskLater(SkyWarsReloaded.get(), 20);
        }

        if (PlayerStat.getPlayerStats(player) != null) {
            PlayerStat.removePlayer(player.getUniqueId().toString());
        }

        if (!SkyWarsReloaded.getCfg().bungeeMode()) {
            for (GameMap gMap : SkyWarsReloaded.getGameMapMgr().getMapsCopy()) {
                if (gMap.getCurrentWorld() != null && gMap.getCurrentWorld().equals(player.getWorld())) {
                    if (SkyWarsReloaded.getCfg().getSpawn() != null) {
                        player.teleport(SkyWarsReloaded.getCfg().getSpawn());
                    }
                }
            }
        }

        PlayerStat pStats = new PlayerStat(player);
        PlayerStat.getPlayers().add(pStats);
        pStats.updatePlayerIfInLobby(player);

        // Load player data
        pStats.loadStats(() -> postLoadStats(player));
    }

    /**
     * Handle bungeecord join
     * @param player The joining player
     * @return Whether the player was allowed to join
     */
    public boolean postLoadStats(Player player) {
        // After stats are done loading, move to a game in bungeecord mode.
        if (!SkyWarsReloaded.getCfg().bungeeMode()) return true;
        if (player == null || !player.isOnline()) return false;
        if (SkyWarsReloaded.getCfg().isLobbyServer()) return true;

        scheduleBungeeJoin(player);
        return true;
    }

    private void scheduleBungeeJoin(final Player player) {
        final UUID uuid = player.getUniqueId();
        if (!pendingBungeeJoins.add(uuid)) return;
        new BukkitRunnable() {
            private int attempts;

            @Override
            public void run() {
                if (!player.isOnline() || !SkyWarsReloaded.get().isEnabled()) {
                    pendingBungeeJoins.remove(uuid);
                    cancel();
                    return;
                }
                attempts++;
                Bukkit.getLogger().log(Level.WARNING, "Trying to let " + player.getName()
                        + " join a game (attempt " + attempts + "/" + MAX_BUNGEE_JOIN_ATTEMPTS + ")");
                if (MatchManager.get().joinGame(player, GameType.ALL) != null) {
                    pendingBungeeJoins.remove(uuid);
                    cancel();
                    return;
                }
                if (attempts < MAX_BUNGEE_JOIN_ATTEMPTS) return;

                pendingBungeeJoins.remove(uuid);
                cancel();
                Bukkit.getLogger().log(Level.WARNING, "Failed to put " + player.getName() + " in a game after retries");
                if (player.hasPermission("sw.admin")) {
                    player.sendMessage(ChatColor.RED +
                            "Skywars could not find an available arena on this bungeecord server.");
                } else {
                    SkyWarsReloaded.get().sendBungeeMsg(player, "Connect", SkyWarsReloaded.getCfg().getBungeeLobby());
                    kickPlayerIfStillOnline(player, 20);
                }
            }
        }.runTaskTimer(SkyWarsReloaded.get(), 0L, 20L);
    }

    // UTILS

    public void kickPlayerIfStillOnline(Player player, long ticks) {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (player.isOnline()) player.kickPlayer("");
            }
        }.runTaskLater(SkyWarsReloaded.get(), ticks);
    }
}