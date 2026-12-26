package com.example.slimecraft.listeners;

import com.example.slimecraft.SlimeCraftPlugin;
import com.example.slimecraft.game.GameManager;
import com.example.slimecraft.model.SlimePlayer;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/**
 * All gameplay event handling:
 *  - eating pellets (pickup)
 *  - feeding your slime by dropping items (Q) or right-clicking it
 *  - devouring smaller players on contact (via attack)
 *  - cleanup on quit/death
 */
public class GameListener implements Listener {

    private final SlimeCraftPlugin plugin;
    private final GameManager gm;

    public GameListener(SlimeCraftPlugin plugin) {
        this.plugin = plugin;
        this.gm = plugin.getGameManager();
    }

    /* ------------------------------------------------------------------ */
    /* Eating pellets                                                      */
    /* ------------------------------------------------------------------ */

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!gm.isInGame(player)) return;

        Item item = event.getItem();
        double mass = plugin.getPelletManager().consume(item, player);
        if (mass < 0) return; // not our pellet — normal pickup

        SlimePlayer sp = gm.getSlime(player);
        sp.addMass(mass);
        sp.addPellet();
        gm.applyStats(sp);
        gm.burstParticles(player.getLocation(), Particle.SPELL_WITCH, 3);
        // The item was already removed by consume(); cancel vanilla pickup handling.
        event.setCancelled(true);
    }

    /* ------------------------------------------------------------------ */
    /* Feeding: dropped items land on a bigger slime -> absorbed           */
    /* ------------------------------------------------------------------ */

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (!gm.isRunning()) return;
        Player player = event.getPlayer();
        if (!gm.isInGame(player)) return;

        // In-game you only carry the slime block cosmetic; drop = "boost" like slither split:
        // sacrifice a little mass, get a small forward impulse.
        ItemStack dropped = event.getItemDrop();
        if (dropped.getType() == Material.SLIME_BLOCK) {
            dropped.remove();
            SlimePlayer sp = gm.getSlime(player);
            double give = Math.min(5, sp.getMass() * 0.1);
            sp.addMass(-give);
            gm.applyStats(sp);
            var vel = player.getLocation().getDirection().multiply(1.4);
            vel.setY(Math.max(vel.getY(), 0.2));
            player.setVelocity(vel);
            gm.burstParticles(player.getLocation(), Particle.CLOUD, 6);
        }
    }

    /* ------------------------------------------------------------------ */
    /* Right-click another slime to eat / feed                             */
    /* ------------------------------------------------------------------ */

    @EventHandler
    public void onInteractEntity(PlayerInteractAtEntityEvent event) {
        if (!(event.getRightClicked() instanceof Player target)) return;
        Player attacker = event.getPlayer();
        if (!gm.isInGame(attacker) || !gm.isInGame(target)) return;
        event.setCancelled(true);

        SlimePlayer a = gm.getSlime(attacker);
        SlimePlayer b = gm.getSlime(target);
        double dist = attacker.getLocation().distance(target.getLocation());
        if (gm.tryEat(a, b, dist)) {
            attacker.getWorld().playSound(attacker.getLocation(),
                    org.bukkit.Sound.ENTITY_GENERIC_EAT, 1f, 0.7f);
        } else {
            attacker.sendActionBar(net.kyori.adventure.text.Component.text(
                    "§7Слишком мелкий! Нужно §a" +
                            GameManager.fmt(b.getMass() * plugin.getConfig().getDouble("player.min-eat-ratio", 1.15)) +
                            " массы§7, у тебя §c" + GameManager.fmt(a.getMass())));
        }
    }

    /* ------------------------------------------------------------------ */
    /* Contact eating while moving (main agar mechanic)                    */
    /* ------------------------------------------------------------------ */

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamage(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!gm.isInGame(attacker) || !gm.isInGame(victim)) return;

        // In slime mode there is no damage — only eating. Bigger cube eats smaller on contact.
        event.setCancelled(true);

        SlimePlayer a = gm.getSlime(attacker);
        SlimePlayer v = gm.getSlime(victim);
        double dist = attacker.getLocation().distance(victim.getLocation());

        if (gm.tryEat(a, v, dist)) {
            attacker.getWorld().playSound(attacker.getLocation(),
                    org.bukkit.Sound.ENTITY_GENERIC_EAT, 1f, 0.7f);
            return;
        }
        // Victim is too big to eat — it "bounces" the attacker instead (agar.io behaviour).
        if (v.getMass() >= a.getMass() * plugin.getConfig().getDouble("player.min-eat-ratio", 1.15)) {
            Vector push = attacker.getLocation().toVector()
                    .subtract(victim.getLocation().toVector()).normalize().multiply(1.2);
            push.setY(Math.max(push.getY(), 0.35));
            attacker.setVelocity(push);
        }
    }

    /* ------------------------------------------------------------------ */
    /* Deaths & cleanup                                                    */
    /* ------------------------------------------------------------------ */

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player p = event.getEntity();
        if (!gm.isInGame(p)) return;
        event.setKeepInventory(true);
        event.getDrops().clear();
        event.setDeathMessage(null);
        SlimePlayer sp = gm.getSlime(p);
        gm.handleNaturalDeath(sp);
        org.bukkit.Bukkit.broadcastMessage(GameManager.prefix() + "§7" + p.getName()
                + " §7лопнул от неудачи и потерял массу...");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        gm.leave(event.getPlayer(), true);
    }

    @EventHandler
    public void onFoodChange(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player p && gm.isInGame(p)) {
            event.setCancelled(true); // no hunger while playing
        }
    }

    @EventHandler
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        if (gm.isInGame(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @SuppressWarnings("unused")
    private void unusedLoginHook(AsyncPlayerPreLoginEvent event) {
        // placeholder for future reconnect support
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        // Re-apply glow/scale safety: nothing needed unless they auto-rejoin.
    }
}
