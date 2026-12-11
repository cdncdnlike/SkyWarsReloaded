package com.walrusone.skywarsreloaded.game;

import com.walrusone.skywarsreloaded.SkyWarsReloaded;
import com.walrusone.skywarsreloaded.enums.MatchState;
import com.walrusone.skywarsreloaded.enums.ScoreVar;
import com.walrusone.skywarsreloaded.managers.PlayerDisplayManager;
import com.walrusone.skywarsreloaded.managers.PlayerStat;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

public class GameBoard {

    private final GameMap gMap;
    private final PlayerDisplayManager displayManager;
    private int restartTimer;
    private BukkitTask restartTimerTask;

    GameBoard(GameMap gMap) {
        this.gMap = gMap;
        this.displayManager = new PlayerDisplayManager(gMap);
        this.restartTimer = -1;
        setupScoreBoard();
    }

    private void setupScoreBoard() {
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
        displayManager.update(player);
    }

    public void updateScoreboardVar(ScoreVar var) {
    }

    private void startRestartTimer() {
        if (restartTimerTask != null) return;
        restartTimer = Math.max(0, SkyWarsReloaded.getCfg().getTimeAfterMatch());
        if (restartTimer == 0 || !SkyWarsReloaded.get().isEnabled()) {
            updateScoreboard();
            return;
        }
        restartTimerTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (gMap.getMatchState() != MatchState.ENDING || restartTimer <= 0) {
                    restartTimer = Math.max(0, restartTimer);
                    restartTimerTask = null;
                    cancel();
                    updateScoreboard();
                    return;
                }
                restartTimer--;
                updateScoreboard();
                if (restartTimer <= 0) {
                    restartTimer = 0;
                    restartTimerTask = null;
                    cancel();
                }
            }
        }.runTaskTimer(SkyWarsReloaded.get(), 20L, 20L);
    }

    public int getRestartTimer() {
        return Math.max(0, restartTimer);
    }

    public void setRestartTimer(int i) {
        if (i < 0 && restartTimerTask != null) {
            restartTimerTask.cancel();
            restartTimerTask = null;
        }
        restartTimer = Math.max(-1, i);
    }
}