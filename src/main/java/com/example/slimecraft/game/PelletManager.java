package com.example.slimecraft.game;

import com.example.slimecraft.SlimeCraftPlugin;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Pellets are glowing items scattered around the arena. Eating them (walking over)
 * grants mass. They respawn automatically to keep the pellet count constant.
 */
public class PelletManager {

    private static final Material[] PELLET_MATERIALS = {
            Material.SLIME_BALL,
            Material.ENDER_PEARL,
            Material.GLOW_BERRIES,
            Material.EXPERIENCE_BOTTLE,
            Material.SUGAR,
            Material.LIME_DYE,
            Material.MAGMA_CREAM
    };

    private final SlimeCraftPlugin plugin;
    private final Map<UUID, Double> pellets = new HashMap<>(); // entityId -> mass value

    public PelletManager(SlimeCraftPlugin plugin) {
        this.plugin = plugin;
    }

    public void spawnInitialPellets() {
        clearAll();
        int count = plugin.getConfig().getInt("pellet.count", 120);
        for (int i = 0; i < count; i++) {
            spawnPellet(randomGroundSpot(), pelletMass());
        }
    }

    public void replenish() {
        if (!plugin.getGameManager().isRunning()) return;
        int target = plugin.getConfig().getInt("pellet.count", 120);
        // Purge stale entries (picked up by other means / despawned).
        pellets.keySet().removeIf(id -> {
            var ent = plugin.getServer().getEntity(id);
            return ent == null || !ent.isValid();
        });
        int missing = target - pellets.size();
        for (int i = 0; i < missing; i++) {
            spawnPellet(randomGroundSpot(), pelletMass());
        }
    }

    private double pelletMass() {
        double min = plugin.getConfig().getDouble("pellet.mass-min", 1);
        double max = plugin.getConfig().getDouble("pellet.mass-max", 3);
        return min + Math.random() * (max - min);
    }

    private Location randomGroundSpot() {
        var arena = plugin.getArena();
        Location base = arena.randomLocation(0.95);
        // Try to snap to a walkable spot: drop from a few blocks above center height.
        base.setY(arena.getCenter().getY() + 1);
        return base;
    }

    public void spawnPellet(Location loc, double mass) {
        Material mat = PELLET_MATERIALS[(int) (Math.random() * PELLET_MATERIALS.length)];
        ItemStack stack = new ItemStack(mat, 1);
        Item item = loc.getWorld().dropItem(loc, stack);
        item.setVelocity(new Vector(0, 0, 0));
        item.setPickupDelay(1);
        item.setGlowing(true);
        item.setPersistent(false);
        pellets.put(item.getUniqueId(), mass);
        try {
            loc.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, loc, 4, 0.2, 0.2, 0.2, 0);
        } catch (Exception ignored) {
        }
    }

    /** Drop the given amount of mass as a cluster of small pellets at a location. */
    public void dropMassAsPellets(Location loc, double totalMass) {
        int count = (int) Math.min(20, Math.max(1, Math.round(totalMass / 2.0)));
        double per = totalMass / count;
        var arena = plugin.getArena();
        for (int i = 0; i < count; i++) {
            Location offset = loc.clone().add(
                    (Math.random() - 0.5) * 3,
                    0.5,
                    (Math.random() - 0.5) * 3);
            spawnPellet(arena.clamp(offset), per);
        }
    }

    /** Returns gained mass if the item was one of our pellets, otherwise -1. */
    public double consume(Item item, Player eater) {
        Double mass = pellets.remove(item.getUniqueId());
        if (mass == null) return -1;
        item.remove();
        try {
            item.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, item.getLocation(), 6, 0.3, 0.3, 0.3, 0);
        } catch (Exception ignored) {
        }
        return mass;
    }

    public boolean isPellet(UUID entityId) {
        return pellets.containsKey(entityId);
    }

    public void clearAll() {
        for (UUID id : pellets.keySet()) {
            var ent = plugin.getServer().getEntity(id);
            if (ent != null) ent.remove();
        }
        pellets.clear();
    }
}
