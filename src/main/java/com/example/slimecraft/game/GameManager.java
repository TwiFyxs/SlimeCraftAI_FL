package com.example.slimecraft.game;

import com.example.slimecraft.SlimeCraftPlugin;
import com.example.slimecraft.model.SlimePlayer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Core game logic: joining/leaving, mass -> size scaling, eating players,
 * auto-growth, leaderboard and actionbar.
 */
public class GameManager {

    private final SlimeCraftPlugin plugin;
    private final Map<UUID, SlimePlayer> players = new HashMap<>();

    private boolean running = false;
    private final List<BukkitTask> tasks = new ArrayList<>();

    // Saved inventories of participants so leaving restores them.
    private final Map<UUID, ItemStack[][]> savedInventories = new HashMap<>();

    public GameManager(SlimeCraftPlugin plugin) {
        this.plugin = plugin;
    }

    /* ------------------------------------------------------------------ */
    /* Game lifecycle                                                      */
    /* ------------------------------------------------------------------ */

    public void start() {
        if (running) return;
        running = true;
        plugin.getPelletManager().spawnInitialPellets();
        Bukkit.broadcastMessage(prefix() + "§aИгра началась! §e/slime join§a — чтобы вступить.");
    }

    public void stop() {
        if (!running) return;
        running = false;
        for (UUID id : new ArrayList<>(players.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) leave(p, true);
        }
        plugin.getPelletManager().clearAll();
        Bukkit.broadcastMessage(prefix() + "§cИгра остановлена.");
    }

    public void shutdown() {
        running = false;
        for (BukkitTask t : tasks) t.cancel();
        tasks.clear();
        // Restore everyone on plugin disable.
        for (UUID id : new ArrayList<>(players.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) leave(p, true);
        }
    }

    public boolean isRunning() {
        return running;
    }

    /** Scheduled from plugin onEnable so tasks survive stop/start cycles. */
    public void startTasks() {
        // Auto-growth tick
        long growthInterval = Math.max(1, plugin.getConfig().getInt("growth.auto-interval-seconds", 5)) * 20L;
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (running) autoGrow();
        }, growthInterval, growthInterval));

        // Actionbar + keep in bounds
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (running) updateHudAndBounds();
        }, 10L, 10L));

        // Contact eating check (agar-style: just touch a smaller player to eat them)
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (running) contactEatCheck();
        }, 4L, 4L));

        // Pellet replenish
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (running) plugin.getPelletManager().replenish();
        }, 100L, 100L));
    }

    /* ------------------------------------------------------------------ */
    /* Join / leave                                                        */
    /* ------------------------------------------------------------------ */

    public boolean join(Player player) {
        if (!running) {
            player.sendMessage(prefix() + "§cИгра не запущена. Попроси админа выполнить §e/slime start");
            return false;
        }
        if (players.containsKey(player.getUniqueId())) {
            player.sendMessage(prefix() + "§cТы уже в игре!");
            return false;
        }
        if (!plugin.getArena().isReady()) {
            player.sendMessage(prefix() + "§cАрена не настроена! Админ может встать на место арены и написать §e/slime start radius <r>");
            return false;
        }

        saveInventory(player);

        SlimePlayer sp = new SlimePlayer(player);
        sp.setMass(plugin.getConfig().getInt("player.start-mass", 10));
        players.put(player.getUniqueId(), sp);

        spawn(sp);
        applyStats(sp);

        player.sendMessage(prefix() + "§aТы — кубик! Ешь пеллеты и игроков поменьше. Твоя масса: §e"
                + fmt(sp.getMass()));
        Bukkit.broadcastMessage(prefix() + "§7" + player.getName() + " влетел в слизь! 🟢");
        return true;
    }

    public void leave(Player player, boolean restoreInventory) {
        SlimePlayer sp = players.remove(player.getUniqueId());
        if (sp == null) return;

        resetStats(player);
        if (restoreInventory) {
            restoreInventory(player);
        } else {
            player.getInventory().clear();
        }
        player.setGameMode(GameMode.SURVIVAL);
        player.sendMessage(prefix() + "§7Ты вышел из игры.");
    }

    public void leave(UUID id, boolean restoreInventory) {
        Player p = Bukkit.getPlayer(id);
        SlimePlayer sp = players.remove(id);
        if (sp == null) return;
        if (p != null && p.isOnline()) {
            resetStats(p);
            if (restoreInventory) restoreInventory(p);
        }
    }

    public boolean isInGame(Player player) {
        return players.containsKey(player.getUniqueId());
    }

    public SlimePlayer getSlime(Player player) {
        return players.get(player.getUniqueId());
    }

    public Collection<SlimePlayer> getSlimes() {
        return players.values();
    }

    /* ------------------------------------------------------------------ */
    /* Spawning & sizing                                                   */
    /* ------------------------------------------------------------------ */

    public void spawn(SlimePlayer sp) {
        Player p = sp.getPlayer();
        applyStats(sp); // sets max health BEFORE teleport/health restore
        Location loc = findSafeSpawn();
        p.teleport(loc);
        p.setFoodLevel(20);
        p.setFireTicks(0);
        p.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
        p.setHealth(getMaxHealth(sp));

        // Give a "slime cube" look: a slime block in hand as cosmetic item.
        p.getInventory().clear();
        p.getInventory().setHelmet(null);
        p.getInventory().setItem(0, new ItemStack(Material.SLIME_BLOCK));
        p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 20 * 600, 0, true, false));
    }

    private Location findSafeSpawn() {
        var arena = plugin.getArena();
        for (int i = 0; i < 30; i++) {
            Location candidate = arena.randomLocation(0.8);
            boolean safe = true;
            for (SlimePlayer other : players.values()) {
                if (other.getMass() > 30 && other.getPlayer().getLocation().distanceSquared(candidate) < 25) {
                    safe = false;
                    break;
                }
            }
            if (safe) return candidate;
        }
        return arena.getCenter().clone();
    }

    /** Update scale/hitbox/speed attributes from mass. Called whenever mass changes. */
    public void applyStats(SlimePlayer sp) {
        Player p = sp.getPlayer();
        double size = sp.getSizeFactor();

        setAttribute(p, Attribute.GENERIC_SCALE, clamp(size, 0.6, 4.0));
        setAttribute(p, Attribute.PLAYER_ATTACK_RANGE, clamp(3.0 + (size - 1.0) * 2.5, 3.0, 9.0));
        setAttribute(p, Attribute.GENERIC_MOVEMENT_SPEED,
                clamp(baseSpeed() * (1.0 - (size - 1.0) * plugin.getConfig().getDouble("player.speed-per-size", 0.12)),
                        baseSpeed() * 0.45, baseSpeed() * 1.2));
        updateMaxHealth(p, sp);

        p.setFlySpeed((float) clamp(0.2 / Math.max(size, 1.0), 0.05, 0.4));
    }

    private double baseSpeed() {
        return plugin.getConfig().getDouble("player.base-speed", 0.1);
    }

    private void setAttribute(Player p, Attribute attr, double value) {
        AttributeInstance instance = p.getAttribute(attr);
        if (instance != null) {
            try {
                instance.setBaseValue(value);
            } catch (IllegalArgumentException ignored) {
                // Some servers cap attribute values; ignore out-of-range failures.
            }
        }
    }

    private void resetStats(Player p) {
        setAttribute(p, Attribute.GENERIC_SCALE, 1.0);
        setAttribute(p, Attribute.GENERIC_ATTACK_RANGE, 3.0);
        setAttribute(p, Attribute.GENERIC_MOVEMENT_SPEED, 0.1);
    }

    /** Update max health so big slimes are tankier. */
    private void updateMaxHealth(Player p, SlimePlayer sp) {
        AttributeInstance instance = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        if (instance != null) {
            double max = getMaxHealth(sp);
            try {
                instance.setBaseValue(max);
                if (p.getHealth() > max) p.setHealth(max);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public double getMaxHealth(SlimePlayer sp) {
        return clamp(20 + (sp.getSizeFactor() - 1) * 10, 20, 120);
    }

    /* ------------------------------------------------------------------ */
    /* Eating                                                              */
    /* ------------------------------------------------------------------ */

    /**
     * Attempt: eater consumes victim if eater is big enough.
     * Rules (agar.io style): eater.mass >= victim.mass * minEatRatio AND distance within eat radius.
     */
    public boolean tryEat(SlimePlayer eater, SlimePlayer victim, double distance) {
        double ratio = plugin.getConfig().getDouble("player.min-eat-ratio", 1.15);
        double needed = victim.getMass() * ratio;
        double reach = eater.getEatRadius(plugin.getConfig().getDouble("player.eat-radius-base", 2.2));

        if (eater.getMass() < needed || distance > reach) {
            return false;
        }

        // Consume!
        double gained = victim.getMass() * plugin.getConfig().getDouble("player.eat-gain-ratio", 0.7);
        eater.addMass(gained);
        eater.addKill();
        applyStats(eater);

        burstParticles(victim.getPlayer().getLocation(), Particle.EXPLOSION_LARGE, 12);
        burstParticles(eater.getPlayer().getLocation(), Particle.HAPPY_VILLAGER, 8);

        Bukkit.broadcastMessage(prefix() + "§c" + eater.getPlayer().getName()
                + " §7съел §c" + victim.getPlayer().getName()
                + " §7(+§a" + fmt(gained) + " массы§7)!");

        killVictim(victim, eater);
        return true;
    }

    private void killVictim(SlimePlayer victim, SlimePlayer killer) {
        Player p = victim.getPlayer();
        victim.addDeath();

        // Fully respawn at a safe spot with starting mass; remains drop as pellets.
        double droppedMass = victim.getMass() * plugin.getConfig().getDouble("death.lost-ratio", 0.7);
        if (plugin.getConfig().getBoolean("death.drop-pellets", true)) {
            plugin.getPelletManager().dropMassAsPellets(p.getLocation(), droppedMass);
        }

        victim.setMass(plugin.getConfig().getInt("player.start-mass", 10));
        applyStats(victim);
        spawn(victim);
    }

    /** Called when a player dies to environment (lava/fall/mobs). */
    public void handleNaturalDeath(SlimePlayer sp) {
        sp.addDeath();
        double lost = sp.getMass() * plugin.getConfig().getDouble("death.lost-ratio", 0.7);
        if (plugin.getConfig().getBoolean("death.drop-pellets", true)) {
            plugin.getPelletManager().dropMassAsPellets(sp.getPlayer().getLocation(), lost);
        }
        sp.setMass(plugin.getConfig().getInt("player.start-mass", 10));
        applyStats(sp);
    }

    /**
     * Agar-style contact eating: every few ticks check all pairs of players —
     * the bigger slime devours the smaller one if it is close enough.
     */
    private void contactEatCheck() {
        List<SlimePlayer> list = new ArrayList<>(players.values());
        for (int i = 0; i < list.size(); i++) {
            SlimePlayer a = list.get(i);
            Player pa = a.getPlayer();
            if (!pa.isOnline() || pa.isDead()) continue;
            for (int j = 0; j < list.size(); j++) {
                if (i == j) continue;
                SlimePlayer b = list.get(j);
                Player pb = b.getPlayer();
                if (!pb.isOnline() || pb.isDead()) continue;
                if (a.getMass() <= b.getMass()) continue; // only bigger eats smaller
                double dist = pa.getLocation().distance(pb.getLocation());
                if (dist > 6) continue; // cheap early-out
                if (tryEat(a, b, dist)) {
                    break; // 'a' may have grown / b respawned, move on to next eater
                }
            }
        }
    }

    /* ------------------------------------------------------------------ */
    /* Growth & HUD                                                        */
    /* ------------------------------------------------------------------ */

    private void autoGrow() {
        if (players.isEmpty()) return;
        double amount = plugin.getConfig().getDouble("growth.auto-amount", 1.0);
        double maxMass = 0;
        for (SlimePlayer sp : players.values()) maxMass = Math.max(maxMass, sp.getMass());

        for (SlimePlayer sp : players.values()) {
            // The leader doesn't auto-grow (keeps competition fair).
            if (sp.getMass() >= maxMass && players.size() > 1) continue;
            sp.addMass(amount);
            applyStats(sp);
            burstParticles(sp.getPlayer().getLocation(), Particle.END_ROD, 2);
        }
    }

    private void updateHudAndBounds() {
        if (!running) return;
        List<SlimePlayer> sorted = getLeaderboard();
        for (SlimePlayer sp : new ArrayList<>(players.values())) {
            Player p = sp.getPlayer();
            if (!p.isOnline()) {
                leave(p.getUniqueId(), false);
                continue;
            }
            // Keep inside arena
            Location clamped = plugin.getArena().clamp(p.getLocation());
            if (clamped.distanceSquared(p.getLocation()) > 0.01) {
                p.teleport(clamped);
                burstParticles(clamped, Particle.CRIT, 4);
            }
            int place = placeOf(sorted, sp);
            p.sendActionBar(net.kyori.adventure.text.Component.text(
                    "§7Масса: §a" + fmt(sp.getMass()) +
                            " §8| §7Место: §e#" + place +
                            " §8| §7Убийств: §c" + (int) sp.getKills()));
        }
    }

    private int placeOf(List<SlimePlayer> sorted, SlimePlayer sp) {
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).getPlayer().getUniqueId().equals(sp.getPlayer().getUniqueId())) {
                return i + 1;
            }
        }
        return sorted.size();
    }

    public List<SlimePlayer> getLeaderboard() {
        List<SlimePlayer> list = new ArrayList<>(players.values());
        list.sort(Comparator.comparingDouble(SlimePlayer::getMass).reversed());
        return list;
    }

    /* ------------------------------------------------------------------ */
    /* Inventory saving                                                    */
    /* ------------------------------------------------------------------ */

    private void saveInventory(Player p) {
        savedInventories.put(p.getUniqueId(), new ItemStack[][]{p.getInventory().getContents()});
    }

    private void restoreInventory(Player p) {
        ItemStack[][] saved = savedInventories.remove(p.getUniqueId());
        if (saved != null && saved.length > 0) {
            p.getInventory().setContents(saved[0]);
        } else {
            p.getInventory().clear();
        }
    }

    /* ------------------------------------------------------------------ */
    /* Helpers                                                             */
    /* ------------------------------------------------------------------ */

    public static String prefix() {
        return "§8[§aSlime§3Craft§8] ";
    }

    public static String fmt(double v) {
        if (v >= 1000) return String.format("%.1fk", v / 1000.0);
        return String.valueOf((long) v);
    }

    public static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    public void burstParticles(Location loc, Particle particle, int count) {
        try {
            loc.getWorld().spawnParticle(particle, loc.clone().add(0, 1, 0), count, 0.4, 0.4, 0.4, 0.05);
        } catch (Exception ignored) {
        }
    }
}
