package com.walrusone.skywarsreloaded.managers;

import com.walrusone.skywarsreloaded.SkyWarsReloaded;
import com.walrusone.skywarsreloaded.enums.MatchState;
import com.walrusone.skywarsreloaded.game.GameMap;
import com.walrusone.skywarsreloaded.game.PlayerCard;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Level;

public class PlayerDisplayManager {

    private static final String TEAM_ENEMY = "swr_enemy";
    private static final String TEAM_SELF = "swr_self";
    private static final String HEALTH_OBJECTIVE = "swr_health";
    private static final String DEFAULT_HEALTH_DISPLAY = "&c❤";
    private static final long REFRESH_INTERVAL_TICKS = 5L;

    private static Method craftPlayerGetHandleMethod;
    private static Method absorptionGetterMethod;
    private static boolean absorptionLookupFailed;

    private final GameMap gMap;
    private BukkitTask refreshTask;

    public PlayerDisplayManager(GameMap gMap) {
        this.gMap = gMap;
    }

    public void update(Player viewer) {
        updateTabNames(viewer);
        if (gMap.getMatchState() == MatchState.PLAYING) {
            updateHealthDisplay(viewer);
            startRefreshTask();
        } else {
            clearHealthDisplay(viewer);
            stopRefreshTask();
        }
    }

    private void startRefreshTask() {
        if (refreshTask != null) return;
        refreshTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (gMap.getMatchState() != MatchState.PLAYING) {
                    stopRefreshTask();
                    return;
                }
                for (Player viewer : gMap.getAllPlayers()) {
                    if (viewer == null || !viewer.isOnline()) continue;
                    updateTabNames(viewer);
                    updateHealthDisplay(viewer);
                }
            }
        }.runTaskTimer(SkyWarsReloaded.get(), 1L, REFRESH_INTERVAL_TICKS);
    }

    private void stopRefreshTask() {
        if (refreshTask == null) return;
        refreshTask.cancel();
        refreshTask = null;
    }

    private void updateTabNames(Player viewer) {
        Scoreboard scoreboard = getViewerScoreboard(viewer);
        if (scoreboard == null) return;

        Team enemies = scoreboard.getTeam(TEAM_ENEMY);
        if (enemies == null) {
            enemies = scoreboard.registerNewTeam(TEAM_ENEMY);
            enemies.setPrefix(ChatColor.RED.toString());
            setTeamColor(enemies, ChatColor.RED);
        }
        Team self = scoreboard.getTeam(TEAM_SELF);
        if (self == null) {
            self = scoreboard.registerNewTeam(TEAM_SELF);
            self.setPrefix(ChatColor.GREEN.toString());
            setTeamColor(self, ChatColor.GREEN);
        }

        Set<String> desiredEnemies = new HashSet<>();
        Set<String> desiredSelf = new HashSet<>();
        boolean inCage = gMap.getMatchState() == MatchState.WAITINGSTART
                || gMap.getMatchState() == MatchState.WAITINGLOBBY;
        PlayerCard viewerCard = gMap.getPlayerCard(viewer);
        for (Player target : gMap.getAllPlayers()) {
            if (target == null || !target.isOnline()) continue;

            if (target.equals(viewer)) {
                desiredSelf.add(target.getName());
                continue;
            }
            if (!inCage && gMap.getMatchState() == MatchState.PLAYING) {
                PlayerCard targetCard = gMap.getPlayerCard(target);
                boolean enemy = viewerCard == null || targetCard == null
                        || viewerCard.getTeamCard() != targetCard.getTeamCard();
                if (enemy) desiredEnemies.add(target.getName());
            }
        }

        for (String entry : new HashSet<String>(enemies.getEntries())) {
            if (!desiredEnemies.contains(entry)) enemies.removeEntry(entry);
        }
        for (String entry : new HashSet<String>(self.getEntries())) {
            if (!desiredSelf.contains(entry)) self.removeEntry(entry);
        }
        for (String entry : desiredSelf) {
            enemies.removeEntry(entry);
            if (!self.getEntries().contains(entry)) self.addEntry(entry);
        }
        for (String entry : desiredEnemies) {
            if (!enemies.getEntries().contains(entry)) {
                self.removeEntry(entry);
                enemies.addEntry(entry);
            }
        }
    }

    private Scoreboard getViewerScoreboard(Player viewer) {
        Scoreboard scoreboard = PlayerStat.getScoreboard(viewer);
        if (scoreboard == null) return viewer.getScoreboard();
        if (viewer.getScoreboard() != scoreboard) viewer.setScoreboard(scoreboard);
        return scoreboard;
    }

    private void updateHealthDisplay(Player viewer) {
        Scoreboard scoreboard = getViewerScoreboard(viewer);
        if (scoreboard == null) return;
        Objective objective = scoreboard.getObjective(HEALTH_OBJECTIVE);
        if (objective == null) {
            objective = scoreboard.registerNewObjective(HEALTH_OBJECTIVE, "dummy");
            objective.setDisplaySlot(DisplaySlot.BELOW_NAME);
            objective.setDisplayName(getHealthDisplayName());
        }
        for (Player target : gMap.getAllPlayers()) {
            if (target == null || !target.isOnline()) continue;
            objective.getScore(target.getName()).setScore(getDisplayedHealth(target));
        }
    }

    private String getHealthDisplayName() {
        String displayName = SkyWarsReloaded.getMessaging().getFile().getString("scoreboards.health-display", DEFAULT_HEALTH_DISPLAY);
        return ChatColor.translateAlternateColorCodes('&', displayName);
    }

    private void clearHealthDisplay(Player viewer) {
        Scoreboard scoreboard = getViewerScoreboard(viewer);
        if (scoreboard == null) return;
        Objective objective = scoreboard.getObjective(HEALTH_OBJECTIVE);
        if (objective != null) objective.unregister();
    }

    private int getDisplayedHealth(Player player) {
        int health = (int) (player.getHealth() + getAbsorptionAmount(player));
        return Math.max(health, 0);
    }

    private double getAbsorptionAmount(Player player) {
        if (absorptionLookupFailed) return 0.0D;
        try {
            Method getHandle = craftPlayerGetHandleMethod;
            if (getHandle == null) {
                getHandle = player.getClass().getMethod("getHandle");
                craftPlayerGetHandleMethod = getHandle;
            }
            Object handle = getHandle.invoke(player);
            Method getter = absorptionGetterMethod;
            if (getter == null) {
                getter = findAbsorptionGetter(handle.getClass());
                if (getter == null) {
                    absorptionLookupFailed = true;
                    return 0.0D;
                }
                absorptionGetterMethod = getter;
            }
            Object value = getter.invoke(handle);
            return value instanceof Number ? ((Number) value).doubleValue() : 0.0D;
        } catch (ReflectiveOperationException exception) {
            absorptionLookupFailed = true;
            SkyWarsReloaded.get().getLogger().log(Level.FINE, "Could not read absorption hearts for " + player.getName(), exception);
            return 0.0D;
        }
    }

    private Method findAbsorptionGetter(Class<?> handleClass) {
        for (Method method : handleClass.getMethods()) {
            if (method.getParameterCount() != 0) continue;
            if (method.getName().equals("getAbsorptionHearts") || method.getName().equals("getAbsorptionAmount")) {
                return method;
            }
        }
        return null;
    }

    private void setTeamColor(Team team, ChatColor color) {
        try {
            Method getColor = Team.class.getMethod("getColor");
            Method setColor = Team.class.getMethod("setColor", ChatColor.class);
            if (getColor.invoke(team) != color) {
                setColor.invoke(team, color);
            }
        } catch (NoSuchMethodException ignored) {
        } catch (ReflectiveOperationException exception) {
            SkyWarsReloaded.get().getLogger().warning("Could not set team color: " + exception.getMessage());
        }
    }
}
