package com.example.slimecraft;

import com.example.slimecraft.arena.Arena;
import com.example.slimecraft.commands.SlimeCommand;
import com.example.slimecraft.game.GameManager;
import com.example.slimecraft.game.PelletManager;
import com.example.slimecraft.listeners.GameListener;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Objects;

/**
 * SlimeCraft — Agar.io / Slither.io style minigame inside Minecraft.
 *
 * Players are growing cubes: they eat pellets, grow over time and devour
 * smaller players (bigger cube eats smaller cube).
 */
public final class SlimeCraftPlugin extends JavaPlugin {

    private static SlimeCraftPlugin instance;

    private Arena arena;
    private GameManager gameManager;
    private PelletManager pelletManager;

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        this.arena = new Arena(this);
        this.gameManager = new GameManager(this);
        this.pelletManager = new PelletManager(this);

        PluginCommand command = Objects.requireNonNull(getCommand("slime"), "slime command missing from plugin.yml");
        SlimeCommand executor = new SlimeCommand(this);
        command.setExecutor(executor);
        command.setTabCompleter(executor);

        getServer().getPluginManager().registerEvents(new GameListener(this), this);

        // Main game loop (runs every tick): movement effects, eating checks are event-driven,
        // periodic tasks are scheduled here too.
        gameManager.startTasks();

        getLogger().info("SlimeCraft enabled. Run /slime start to begin!");
    }

    @Override
    public void onDisable() {
        if (gameManager != null) {
            gameManager.shutdown();
        }
        if (pelletManager != null) {
            pelletManager.clearAll();
        }
        Bukkit.getScheduler().cancelTasks(this);
        getLogger().info("SlimeCraft disabled.");
    }

    public static SlimeCraftPlugin getInstance() {
        return instance;
    }

    public Arena getArena() {
        return arena;
    }

    public GameManager getGameManager() {
        return gameManager;
    }

    public PelletManager getPelletManager() {
        return pelletManager;
    }
}
