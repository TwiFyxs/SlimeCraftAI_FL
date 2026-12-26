package com.example.slimecraft.arena;

import com.example.slimecraft.SlimeCraftPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/**
 * Spherical arena around a center point. Configurable via config.yml or /slime start radius.
 */
public class Arena {

    private final SlimeCraftPlugin plugin;

    private World world;
    private Location center;
    private double radius;

    public Arena(SlimeCraftPlugin plugin) {
        this.plugin = plugin;
        loadFromConfig();
    }

    public void loadFromConfig() {
        String worldName = plugin.getConfig().getString("arena.world", "");
        World w = worldName.isEmpty() ? null : Bukkit.getWorld(worldName);
        if (w == null && !Bukkit.getWorlds().isEmpty()) {
            w = Bukkit.getWorlds().get(0);
        }
        this.world = w;
        double x = plugin.getConfig().getDouble("arena.x", 0);
        double y = plugin.getConfig().getDouble("arena.y", 100);
        double z = plugin.getConfig().getDouble("arena.z", 0);
        this.radius = plugin.getConfig().getDouble("arena.radius", 60);
        if (w != null) {
            this.center = new Location(w, x, y, z);
        }
    }

    /** Set arena from a location (e.g. admin's position when running /slime start). */
    public void setFrom(Location loc, double newRadius) {
        this.world = loc.getWorld();
        this.center = loc.clone();
        this.radius = newRadius;
    }

    public boolean isReady() {
        return world != null && center != null;
    }

    public boolean contains(Location loc) {
        if (!isReady() || loc.getWorld() != world) return false;
        return center.distance(loc) <= radius;
    }

    /** Clamp a location back inside the arena sphere (used to keep players in bounds). */
    public Location clamp(Location loc) {
        if (!isReady() || loc.getWorld() != world) return loc;
        double dx = loc.getX() - center.getX();
        double dy = loc.getY() - center.getY();
        double dz = loc.getZ() - center.getZ();
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist <= radius - 0.5 || dist == 0) return loc;
        double k = (radius - 0.5) / dist;
        return new Location(world,
                center.getX() + dx * k,
                Math.max(center.getY() + dy * k, world.getMinHeight() + 2),
                center.getZ() + dz * k,
                loc.getYaw(), loc.getPitch());
    }

    /** Random location inside the arena near the ground level of the center. */
    public Location randomLocation(double innerFactor) {
        double r = radius * innerFactor * Math.sqrt(Math.random());
        double angle = Math.random() * Math.PI * 2;
        double x = center.getX() + Math.cos(angle) * r;
        double z = center.getZ() + Math.sin(angle) * r;
        double y = center.getY();
        return new Location(world, x, y, z);
    }

    public World getWorld() {
        return world;
    }

    public Location getCenter() {
        return center;
    }

    public double getRadius() {
        return radius;
    }
}
