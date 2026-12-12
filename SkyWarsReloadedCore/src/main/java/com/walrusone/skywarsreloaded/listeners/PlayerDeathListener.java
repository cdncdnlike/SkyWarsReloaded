package com.walrusone.skywarsreloaded.listeners;

import com.walrusone.skywarsreloaded.SkyWarsReloaded;
import com.walrusone.skywarsreloaded.enums.MatchState;
import com.walrusone.skywarsreloaded.enums.PlayerRemoveReason;
import com.walrusone.skywarsreloaded.game.GameMap;
import com.walrusone.skywarsreloaded.game.PlayerData;
import com.walrusone.skywarsreloaded.managers.MatchManager;
import com.walrusone.skywarsreloaded.menus.gameoptions.objects.CoordLoc;
import com.walrusone.skywarsreloaded.utilities.Util;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Map;

/** Handles deaths and custom void rescue logic.
 * @author Codex
 */
public class PlayerDeathListener implements org.bukkit.event.Listener {
    public PlayerDeathListener() {
    }

    /**
     * Golden axes must lose durability when they are used, including when an
     * enchantment such as Unbreaking would otherwise make the calculated item
     * damage zero. Handling the item-damage event is more reliable than
     * inspecting the stack one tick after an attack because the vanilla server
     * may already have changed the durability by then.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void damageGoldenAxe(PlayerItemDamageEvent event) {
        ItemStack item = event.getItem();
        if (!isGoldenAxe(item) || item.getType().getMaxDurability() <= 0) return;
        if (event.getDamage() < 1) {
            event.setDamage(1);
        }
    }
    private boolean isGoldenAxe(ItemStack item) {
        String type = item.getType().name();
        return "GOLD_AXE".equals(type) || "GOLDEN_AXE".equals(type);
    }

    /**
     * Some server versions do not fire PlayerItemDamageEvent when Unbreaking
     * reduces the calculated damage to zero. Keep a one-tick fallback so a
     * golden axe still loses one durability for every successful hit.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void fallbackGoldenAxeDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player)
                || !(event.getEntity() instanceof org.bukkit.entity.LivingEntity)) return;
        final Player attacker = (Player) event.getDamager();
        final ItemStack held = attacker.getInventory().getItemInHand();
        if (held == null || !isGoldenAxe(held) || held.getType().getMaxDurability() <= 0) return;
        final short durabilityBefore = held.getDurability();
        final int amountBefore = held.getAmount();
        final Map<Enchantment, Integer> enchantmentsBefore = new HashMap<>(held.getEnchantments());
        new BukkitRunnable() {
            @Override
            public void run() {
                ItemStack current = attacker.getInventory().getItemInHand();
                if (current == null || !isGoldenAxe(current)
                        || current.getAmount() != amountBefore
                        || !current.getEnchantments().equals(enchantmentsBefore)
                        || current.getDurability() != durabilityBefore) return;
                short next = (short) (durabilityBefore + 1);
                if (next >= current.getType().getMaxDurability()) {
                    attacker.getInventory().setItemInHand(new ItemStack(Material.AIR));
                } else {
                    current.setDurability(next);
                }
            }
        }.runTask(SkyWarsReloaded.get());
    }
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void rescueFromVoidWithTotem(EntityDamageEvent e) {
        if (e.isCancelled() || e.getCause() != EntityDamageEvent.DamageCause.VOID
                || !(e.getEntity() instanceof Player)) return;

        Player player = (Player) e.getEntity();
        GameMap gameMap = MatchManager.get().getPlayerMap(player);
        if (gameMap == null) return;
        tryVoidTotemRescue(gameMap, player, e);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeathByDamageEvent(EntityDamageEvent e) {
        // Sanity checks
        if (e.isCancelled()) return;
        if (!(e.getEntity() instanceof Player)) return;

        // Make sure the player is in a game
        Player player = (Player) e.getEntity();
        GameMap gameMap = MatchManager.get().getPlayerMap(player);
        if (gameMap == null) return;

        // Handle fall damage
        if (!gameMap.getAllowFallDamage() && e.getCause() == EntityDamageEvent.DamageCause.FALL) {
            e.setCancelled(true);
            return;
        }
        // If the player doesn't die from damage, ignore
        if (player.getHealth() - e.getFinalDamage() > 0) return;

        // Player fake damage sound if dying
        SkyWarsReloaded.getNMS().playGameSound(
                player.getLocation(),
                "ENTITY_PLAYER_DEATH",
                "PLAYERS",
                1,
                1,
                false);

        // Take into account if the player is holding a totem of undying (1.9+)
        if (e.getCause() != EntityDamageEvent.DamageCause.VOID &&
                e.getCause() != EntityDamageEvent.DamageCause.CUSTOM &&
                SkyWarsReloaded.getNMS().isHoldingTotem(player))
        {
            e.setDamage(player.getHealth() - 1);
            // Apply potion effects (global)
            player.addPotionEffect(
                    new PotionEffect(
                            PotionEffectType.REGENERATION, 20 * 45, 1, false, true));
            player.addPotionEffect(
                    new PotionEffect(
                            PotionEffectType.ABSORPTION, 20 * 5, 1, false, true));
            // Show effect on screen, show particles and apply fire resistance in 1.16.2+
            SkyWarsReloaded.getNMS().applyTotemEffect(player);
            return;
        }

        // Drop player items
        boolean canPickup = player.getCanPickupItems();
        player.setCanPickupItems(false);
        Location playerDeathLoc = player.getLocation().clone();
        World deathWorld = playerDeathLoc.getWorld();
        for (ItemStack item : player.getInventory().getContents()) {
            if (item == null) continue;
            deathWorld.dropItemNaturally(playerDeathLoc, item);
        }

        // Reset health & clear inv
        e.setCancelled(true);
        player.setHealthScale(20);
        player.setMaxHealth(20);
        player.setHealth(20);
        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[] {null, null, null, null});

        // Handle cause of death & player removal
        EntityDamageEvent.DamageCause damageCause = EntityDamageEvent.DamageCause.CUSTOM;
        if (player.getLastDamageCause() != null) {
            damageCause = e.getCause();
        }

        SkyWarsReloaded.get().getPlayerManager().removePlayer(
                player, PlayerRemoveReason.DEATH, damageCause, true);

        // Reset pickup state as it was before now the the player is either in spectator mode or removed
        player.setCanPickupItems(canPickup);

        // Update the scoreboard for all current player
        gameMap.getGameBoard().updateScoreboard();
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDeathByDeathEvent(PlayerDeathEvent event) {
        GameMap gameMap = MatchManager.get().getPlayerMap(event.getEntity());
        if (gameMap == null) return;
        /*event.setDeathMessage("");

        Player player = event.getEntity();
        player.setHealthScale(20);
        player.setMaxHealth(20);
        player.setHealth(20);
        player.getInventory().clear();
        player.getInventory().setArmorContents(null);

        EntityDamageEvent.DamageCause damageCause = EntityDamageEvent.DamageCause.CUSTOM;
        if (player.getLastDamageCause() != null) {
            damageCause = player.getLastDamageCause().getCause();
        }

        SkyWarsReloaded.get().getPlayerManager().removePlayer(player, PlayerRemoveReason.DEATH, damageCause, true);*/
        gameMap.getGameBoard().updateScoreboard();
    }

    @EventHandler
    public void onQuickDeath(PlayerMoveEvent e) {
        if (e.isCancelled()) return;

        Player player = e.getPlayer();
        GameMap gameMap = MatchManager.get().getPlayerMap(player);

        if (gameMap == null) {
            return;
        }

        if (gameMap.getMatchState() == MatchState.ENDING &&
                gameMap.getAlivePlayers().contains(player) &&
                e.getTo().getY() <= SkyWarsReloaded.getCfg().getQuickDeathY()
        ) {
            CoordLoc loc = gameMap.getSpectateSpawn();
            player.teleport(new Location(gameMap.getCurrentWorld(), loc.getX(), loc.getY(), loc.getZ()));
        }

        if (player.getGameMode().equals(GameMode.SURVIVAL)) {
            if (SkyWarsReloaded.getCfg().getEnableQuickDeath()) {
                if (e.getTo().getY() <= SkyWarsReloaded.getCfg().getQuickDeathY()) {
                    if (gameMap.getMatchState() == MatchState.PLAYING) {
                        EntityDamageEvent.DamageCause damageCause = EntityDamageEvent.DamageCause.VOID;
                        if (player.getLastDamageCause() != null) {
                            damageCause = player.getLastDamageCause().getCause();
                        }
                        if (tryVoidTotemRescue(gameMap, player, null)) {
                            return;
                        }
                        SkyWarsReloaded.get().getPlayerManager().removePlayer(
                                player, PlayerRemoveReason.DEATH, damageCause, true);
                        // MatchManager.get().removeAlivePlayer(e.getPlayer(), damageCause, false, true);
                    }
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onRespawn(final PlayerRespawnEvent a1) {
        final PlayerData pData = PlayerData.getPlayerData(a1.getPlayer().getUniqueId());
        if (pData != null) {
            if (SkyWarsReloaded.getCfg().spectateEnable()) {
                final GameMap gMap = MatchManager.get().getDeadPlayerMap(a1.getPlayer());
                if (gMap != null) {
                    World world = gMap.getCurrentWorld();
                    CoordLoc cLoc = gMap.getSpectateSpawn();
                    Location respawn = new Location(world, cLoc.getX(), cLoc.getY(), cLoc.getZ());
                    a1.setRespawnLocation(respawn);
                   /* new BukkitRunnable() {
                        public void run() {
                            SkyWarsReloaded.get().getPlayerManager().addSpectator(gMap, a1.getPlayer());
                        }
                    }.runTaskLater(SkyWarsReloaded.get(), 1L);*/
                }
            } else {
                GameMap gMap = MatchManager.get().getDeadPlayerMap(a1.getPlayer());
                if (gMap != null) {
                    World world = gMap.getCurrentWorld();
                    Location respawn = SkyWarsReloaded.getCfg().getSpawn();
                    if (respawn == null) respawn = new Location(world, 0.0D, 200.0D, 0.0D);
                    a1.setRespawnLocation(respawn);
                    new BukkitRunnable() {
                        public void run() {
                            pData.restoreToBeforeGameState(false);
                        }
                    }.runTaskLater(SkyWarsReloaded.get(), 1L);
                }
            }
        }
        if (Util.get().isSpawnWorld(a1.getPlayer().getWorld())) {
            a1.setRespawnLocation(SkyWarsReloaded.getCfg().getSpawn());
            com.walrusone.skywarsreloaded.managers.PlayerStat.updatePlayer(a1.getPlayer().getUniqueId().toString());
        }
    }

    private boolean tryVoidTotemRescue(GameMap gameMap, Player player, EntityDamageEvent event) {
        if (event != null && event.isCancelled()) return false;
        if (!consumeInventoryTotem(player)) return false;
        if (event != null) event.setCancelled(true);
        activateTotemEffect(player);
        teleportToSpectateSpawn(gameMap, player);
        gameMap.getGameBoard().updateScoreboard();
        return true;
    }

    private boolean consumeInventoryTotem(Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (isTotem(item)) {
                consumeItem(contents, i, item);
                player.getInventory().setContents(contents);
                return true;
            }
        }

        // getContents() does not include the off-hand slot on all Bukkit versions.
        ItemStack offHand = player.getInventory().getItemInOffHand();
        if (isTotem(offHand)) {
            consumeItem(null, -1, offHand);
            player.getInventory().setItemInOffHand(offHand);
            return true;
        }
        return false;
    }

    private boolean isTotem(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return false;
        String name = item.getType().name();
        return "TOTEM".equals(name) || "TOTEM_OF_UNDYING".equals(name);
    }

    private void consumeItem(ItemStack[] contents, int slot, ItemStack item) {
        if (item.getAmount() <= 1) {
            if (contents != null) contents[slot] = new ItemStack(Material.AIR);
            else item.setType(Material.AIR);
        } else {
            item.setAmount(item.getAmount() - 1);
        }
    }

    private void activateTotemEffect(Player player) {
        player.setHealth(Math.min(player.getMaxHealth(), 1.0D));
        player.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 20 * 45, 1, false, true));
        player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 20 * 5, 1, false, true));
        try {
            EntityEffect effect = Enum.valueOf(EntityEffect.class, "TOTEM_RESURRECT");
            player.playEffect(effect);
        } catch (Throwable ignored) {
            // Older server versions do not expose the totem visual effect.
        }
    }


    private void teleportToSpectateSpawn(GameMap gameMap, Player player) {
        CoordLoc spec = gameMap.getSpectateSpawn();
        if (spec == null || gameMap.getCurrentWorld() == null) {
            SkyWarsReloaded.get().getLogger().warning(
                    "Cannot teleport " + player.getName() + " after void totem rescue: spectator spawn is not set for " + gameMap.getName());
            return;
        }
        player.setGameMode(GameMode.SURVIVAL);
        player.setFallDistance(0.0F);
        player.teleport(new Location(gameMap.getCurrentWorld(), spec.getX(), spec.getY(), spec.getZ()));
    }

}
