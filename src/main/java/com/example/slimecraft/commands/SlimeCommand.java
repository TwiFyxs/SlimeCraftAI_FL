package com.example.slimecraft.commands;

import com.example.slimecraft.SlimeCraftPlugin;
import com.example.slimecraft.game.GameManager;
import com.example.slimecraft.model.SlimePlayer;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /slime <join|leave|start|stop|stats|top|force|help> [radius <r>|player mass]
 */
public class SlimeCommand implements CommandExecutor, TabCompleter {

    private final SlimeCraftPlugin plugin;

    public SlimeCommand(SlimeCraftPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "help";

        switch (sub) {
            case "start" -> handleStart(sender, args);
            case "stop" -> handleStop(sender);
            case "join" -> handleJoin(sender);
            case "leave" -> handleLeave(sender);
            case "stats" -> handleStats(sender, args);
            case "top" -> handleTop(sender);
            case "force" -> handleForce(sender, args);
            default -> sendHelp(sender);
        }
        return true;
    }

    /* ------------------------------------------------------------------ */

    private void handleStart(CommandSender sender, String[] args) {
        if (!sender.hasPermission("slimecraft.admin")) {
            sender.sendMessage(GameManager.prefix() + "§cНет прав (slimecraft.admin).");
            return;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(GameManager.prefix() + "§cС консоли используй настройки arena.* в config.yml и перезагрузи плагин.");
            return;
        }
        double radius = plugin.getConfig().getDouble("arena.radius", 60);
        // /slime start 45   OR   /slime start radius 45
        if (args.length >= 2) {
            String raw = args[1].equalsIgnoreCase("radius") && args.length >= 3 ? args[2] : args[1];
            try {
                radius = Double.parseDouble(raw);
            } catch (NumberFormatException e) {
                sender.sendMessage(GameManager.prefix() + "§cНекорректный радиус: §e" + raw);
                return;
            }
        }
        if (plugin.getGameManager().isRunning()) {
            plugin.getGameManager().stop();
        }
        plugin.getArena().setFrom(player.getLocation(), Math.max(10, radius));
        plugin.getGameManager().start();
        sender.sendMessage(GameManager.prefix() + "§aАрена запущена: радиус §e" + (int) radius +
                "§a блоков вокруг тебя. Игроки могут заходить через §e/slime join");
    }

    private void handleStop(CommandSender sender) {
        if (!sender.hasPermission("slimecraft.admin")) {
            sender.sendMessage(GameManager.prefix() + "§cНет прав (slimecraft.admin).");
            return;
        }
        if (!plugin.getGameManager().isRunning()) {
            sender.sendMessage(GameManager.prefix() + "§cИгра и так не запущена.");
            return;
        }
        plugin.getGameManager().stop();
    }

    private void handleJoin(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(GameManager.prefix() + "§cТолько для игроков.");
            return;
        }
        if (!player.hasPermission("slimecraft.use")) {
            player.sendMessage(GameManager.prefix() + "§cНет прав.");
            return;
        }
        plugin.getGameManager().join(player);
    }

    private void handleLeave(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(GameManager.prefix() + "§cТолько для игроков.");
            return;
        }
        if (!plugin.getGameManager().isInGame(player)) {
            player.sendMessage(GameManager.prefix() + "§cТы не в игре.");
            return;
        }
        plugin.getGameManager().leave(player, true);
    }

    private void handleStats(CommandSender sender, String[] args) {
        Player target;
        if (args.length >= 2) {
            target = org.bukkit.Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(GameManager.prefix() + "§cИгрок §e" + args[1] + " §cне найден или не в сети.");
                return;
            }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            sender.sendMessage(GameManager.prefix() + "§cИспользуй: /slime stats <игрок>");
            return;
        }

        SlimePlayer sp = plugin.getGameManager().getSlime(target);
        if (sp == null) {
            sender.sendMessage(GameManager.prefix() + "§e" + target.getName() + " §7сейчас не в игре.");
            return;
        }
        List<SlimePlayer> board = plugin.getGameManager().getLeaderboard();
        int place = 1;
        for (SlimePlayer other : board) {
            if (other.getPlayer().getUniqueId().equals(target.getUniqueId())) break;
            place++;
        }
        sender.sendMessage(GameManager.prefix() + "§bСтатистика §f" + target.getName());
        sender.sendMessage("§7  Масса: §a" + GameManager.fmt(sp.getMass()) + " §7(место §e#" + place + "§7)");
        sender.sendMessage("§7  Рекорд массы: §a" + GameManager.fmt(sp.getBestMass()));
        sender.sendMessage("§7  Съедено игроков: §c" + (int) sp.getKills());
        sender.sendMessage("§7  Съедено пеллетов: §e" + (int) sp.getPelletsEaten());
        sender.sendMessage("§7  Смертей: §7" + (int) sp.getDeaths());
    }

    private void handleTop(CommandSender sender) {
        List<SlimePlayer> board = plugin.getGameManager().getLeaderboard();
        if (board.isEmpty()) {
            sender.sendMessage(GameManager.prefix() + "§7Пока никто не играет. §e/slime join");
            return;
        }
        sender.sendMessage(GameManager.prefix() + "§6— Топ slime-кубиков —");
        int i = 0;
        for (SlimePlayer sp : board) {
            if (++i > 10) break;
            String medal = switch (i) {
                case 1 -> "§6🥇";
                case 2 -> "§7🥈";
                case 3 -> "§c🥉";
                default -> "§8" + i + ".";
            };
            sender.sendMessage(medal + " §f" + sp.getPlayer().getName() + " §7— §a" + GameManager.fmt(sp.getMass()));
        }
    }

    private void handleForce(CommandSender sender, String[] args) {
        if (!sender.hasPermission("slimecraft.admin")) {
            sender.sendMessage(GameManager.prefix() + "§cНет прав (slimecraft.admin).");
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(GameManager.prefix() + "§cИспользуй: /slime force <игрок> <масса>");
            return;
        }
        Player target = org.bukkit.Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(GameManager.prefix() + "§cИгрок не найден.");
            return;
        }
        SlimePlayer sp = plugin.getGameManager().getSlime(target);
        if (sp == null) {
            sender.sendMessage(GameManager.prefix() + "§cИгрок не в игре.");
            return;
        }
        double mass;
        try {
            mass = Double.parseDouble(args[2]);
        } catch (NumberFormatException e) {
            sender.sendMessage(GameManager.prefix() + "§cНекорректная масса.");
            return;
        }
        sp.setMass(Math.max(1, mass));
        plugin.getGameManager().applyStats(sp);
        sender.sendMessage(GameManager.prefix() + "§aВыдана масса §e" + GameManager.fmt(mass) + " §aигроку §f" + target.getName());
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(GameManager.prefix() + "§aSlimeCraft §7— agario/slitherio в Майнкрафте");
        sender.sendMessage("§e/slime join §7— стать кубиком и играть");
        sender.sendMessage("§e/slime leave §7— выйти из игры");
        sender.sendMessage("§e/slime top §7— таблица лидеров");
        sender.sendMessage("§e/slime stats [игрок] §7— статистика");
        if (sender.hasPermission("slimecraft.admin")) {
            sender.sendMessage("§e/slime start [radius <r>] §7— запустить игру вокруг себя");
            sender.sendMessage("§e/slime stop §7— остановить игру");
            sender.sendMessage("§e/slime force <игрок> <масса> §7— выдать массу");
        }
        sender.sendMessage("§7Как играть: ешь светящиеся пеллеты, расти. Игроков меньше тебя —");
        sender.sendMessage("§7съедай, подходя вплотную или ударив. Бросок предмета (Q) = рывок!");
    }

    /* ------------------------------------------------------------------ */

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String partial = args[0].toLowerCase(Locale.ROOT);
            for (String s : List.of("join", "leave", "top", "stats", "help", "start", "stop", "force")) {
                if (s.startsWith(partial)) out.add(s);
            }
        } else if (args.length == 2) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "stats", "force" -> {
                    for (Player p : org.bukkit.Bukkit.getOnlinePlayers()) {
                        if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) {
                            out.add(p.getName());
                        }
                    }
                }
                case "start" -> out.addAll(List.of("radius"));
                default -> {
                }
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("start") && args[1].equalsIgnoreCase("radius")) {
            out.addAll(List.of("30", "60", "100"));
        } else if (args.length == 3 && args[0].equalsIgnoreCase("force")) {
            out.addAll(List.of("10", "50", "100", "500"));
        }
        return out;
    }
}
