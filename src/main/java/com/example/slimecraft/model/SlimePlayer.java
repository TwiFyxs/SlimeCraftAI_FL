package com.example.slimecraft.model;

import org.bukkit.entity.Player;

/**
 * Per-player game state: mass (size), stats and saved inventory snapshot.
 */
public class SlimePlayer {

    private final Player player;

    private double mass;
    private double kills;
    private double deaths;
    private double pelletsEaten;
    private double bestMass;

    // Inventory snapshot so players can rejoin/leave without losing their stuff.
    private boolean inventorySaved = false;

    public SlimePlayer(Player player) {
        this.player = player;
        this.mass = 10.0; // overwritten by GameManager from config on spawn
    }

    public Player getPlayer() {
        return player;
    }

    public double getMass() {
        return mass;
    }

    public void setMass(double mass) {
        this.mass = Math.max(1.0, mass);
        if (this.mass > bestMass) bestMass = this.mass;
    }

    public void addMass(double amount) {
        setMass(mass + amount);
    }

    /** Visual/gameplay size factor derived from mass (agar-like square root growth). */
    public double getSizeFactor() {
        return Math.cbrt(mass / 10.0); // cube-root keeps scaling sane for a 3D "cube"
    }

    /** Radius in blocks within which this slime can eat things. */
    public double getEatRadius(double base) {
        return base + (getSizeFactor() - 1.0) * 1.5;
    }

    public double getKills() {
        return kills;
    }

    public void addKill() {
        kills++;
    }

    public double getDeaths() {
        return deaths;
    }

    public void addDeath() {
        deaths++;
    }

    public double getPelletsEaten() {
        return pelletsEaten;
    }

    public void addPellet() {
        pelletsEaten++;
    }

    public double getBestMass() {
        return bestMass;
    }

    public boolean isInventorySaved() {
        return inventorySaved;
    }

    public void setInventorySaved(boolean inventorySaved) {
        this.inventorySaved = inventorySaved;
    }
}
