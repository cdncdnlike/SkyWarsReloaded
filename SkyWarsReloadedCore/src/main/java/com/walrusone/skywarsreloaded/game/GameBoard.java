package com.walrusone.skywarsreloaded.game;

import com.walrusone.skywarsreloaded.SkyWarsReloaded;
import com.walrusone.skywarsreloaded.enums.MatchState;
import com.walrusone.skywarsreloaded.enums.ScoreVar;
import com.walrusone.skywarsreloaded.managers.PlayerStat;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.HashSet;
import java.util.Set;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

public class GameBoard {
    private GameMap gMap;
    private int restartTimer;
    private BukkitTask tabColorRefreshTask;

    GameBoard(GameMap gMap) {
        this.gMap = gMap;
        this.restartTimer = -1;
        setupScoreBoard();
    }

    private void setupScoreBoard() {
        // todo add new code for teams
        updateScoreboard();
    }

    public void updateScoreboard() {
        for (Player player : gMap.getAllPlayers()) {
            if (player == null) continue;
            updateScoreboard(player);
        }
    }

    public void updateScoreboard(Player player) {
        String sb = "";
        if (gMap.getMatchState() == MatchState.WAITINGSTART || gMap.getMatchState() == MatchState.WAITINGLOBBY) {
            if (gMap.getAllPlayers().size() >= gMap.getMinTeams() || (gMap.getForceStart() && gMap.getAllPlayers().size() != 0)) {
                sb = "waitboard-countdown";
            } else {
                sb = "waitboard";
            }
        } else if (gMap.getMatchState() == MatchState.PLAYING) {
            sb = "playboard";
        } else if (gMap.getMatchState() == MatchState.ENDING) {
            sb = "endboard";
            if (restartTimer == -1) {
                startRestartTimer();
            }
        }

        PlayerStat.updateScoreboard(player, sb);
        updateTabNames(player);
        if (gMap.getMatchState() == MatchState.PLAYING) {
            startTabColorRefresh();
        } else if (tabColorRefreshTask != null) {
            tabColorRefreshTask.cancel();
            tabColorRefreshTask = null;
        }
    }

    private void startTabColorRefresh() {
        if (tabColorRefreshTask != null) return;
        tabColorRefreshTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (gMap.getMatchState() != MatchState.PLAYING) {
                    cancel();
                    tabColorRefreshTask = null;
                    return;
                }
                for (Player viewer : gMap.getAllPlayers()) {
                    if (viewer != null && viewer.isOnline()) updateTabNames(viewer);
                }
            }
        }.runTaskTimer(SkyWarsReloaded.get(), 1L, 20L);
    }

    private void updateTabNames(Player viewer) {
        Scoreboard scoreboard = PlayerStat.getScoreboard(viewer);
        if (scoreboard == null) scoreboard = viewer.getScoreboard();
        else if (viewer.getScoreboard() != scoreboard) viewer.setScoreboard(scoreboard);
        Team enemies = scoreboard.getTeam("swr_enemy");
        if (enemies == null) enemies = scoreboard.registerNewTeam("swr_enemy");
        Team allies = scoreboard.getTeam("swr_ally");
        if (allies == null) allies = scoreboard.registerNewTeam("swr_ally");

        enemies.setPrefix(ChatColor.RED.toString());
        allies.setPrefix(ChatColor.WHITE.toString());
        setTeamColor(enemies, ChatColor.RED);
        setTeamColor(allies, ChatColor.WHITE);

        Set<String> desiredEnemies = new HashSet<>();
        Set<String> desiredAllies = new HashSet<>();
        boolean inCage = gMap.getMatchState() == MatchState.WAITINGSTART
                || gMap.getMatchState() == MatchState.WAITINGLOBBY;
        PlayerCard viewerCard = gMap.getPlayerCard(viewer);
        for (Player target : gMap.getAllPlayers()) {
            if (target == null || !target.isOnline()) continue;

            boolean enemy = false;
            if (!inCage && gMap.getMatchState() == MatchState.PLAYING) {
                PlayerCard targetCard = gMap.getPlayerCard(target);
                enemy = viewerCard == null || targetCard == null
                        || viewerCard.getTeamCard() != targetCard.getTeamCard();
            }
            (enemy ? desiredEnemies : desiredAllies).add(target.getName());
        }

        for (String entry : new HashSet<String>(enemies.getEntries())) {
            if (!desiredEnemies.contains(entry)) enemies.removeEntry(entry);
        }
        for (String entry : new HashSet<String>(allies.getEntries())) {
            if (!desiredAllies.contains(entry)) allies.removeEntry(entry);
        }
        for (String entry : desiredEnemies) {
            if (!enemies.getEntries().contains(entry)) {
                allies.removeEntry(entry);
                enemies.addEntry(entry);
            }
        }
        for (String entry : desiredAllies) {
            if (!allies.getEntries().contains(entry)) {
                enemies.removeEntry(entry);
                allies.addEntry(entry);
            }
        }
    }

    private void setTeamColor(Team team, ChatColor color) {
        try {
            java.lang.reflect.Method getColor = Team.class.getMethod("getColor");
            java.lang.reflect.Method setColor = Team.class.getMethod("setColor", ChatColor.class);
            if (getColor.invoke(team) != color) {
                setColor.invoke(team, color);
            }
        } catch (NoSuchMethodException ignored) {
            // Older Bukkit versions render team colors through the prefix above.
        } catch (ReflectiveOperationException exception) {
            SkyWarsReloaded.get().getLogger().warning("Could not set TAB team color: " + exception.getMessage());
        }
    }

    public void updateScoreboardVar(ScoreVar var) {
        /*updateScoreboard();*/
    }


    private void startRestartTimer() {
        restartTimer = SkyWarsReloaded.getCfg().getTimeAfterMatch();
        if (SkyWarsReloaded.get().isEnabled()) {
            new BukkitRunnable() {
                @Override
                public void run() {
                    restartTimer--;
                    if (restartTimer == 0) {
                        this.cancel();
                    }
                    updateScoreboard();
                }
            }.runTaskTimer(SkyWarsReloaded.get(), 0, 20);
        }
    }

    public int getRestartTimer() {
        return restartTimer;
    }

    public void setRestartTimer(int i) {
        restartTimer = i;
    }
}