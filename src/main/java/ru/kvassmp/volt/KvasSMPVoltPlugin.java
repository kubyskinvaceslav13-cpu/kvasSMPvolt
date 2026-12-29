package ru.kvassmp.volt;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;

public class KvasSMPVoltPlugin extends JavaPlugin {

    private CurrencyManager currencyManager;
    private ShopManager shopManager;
    private JobsManager jobsManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.currencyManager = new CurrencyManager(this);
        this.shopManager = new ShopManager(this);
        this.jobsManager = new JobsManager(this);

        registerCommand("shop");
        registerCommand("shopadmin");
        registerCommand("jobs");
        registerCommand("coins");

        Bukkit.getPluginManager().registerEvents(new GuiListener(this), this);

        long rerollTicks = Math.max(60L, getConfig().getLong("settings.shop-reroll-minutes", 60L)) * 60L * 20L;
        Bukkit.getScheduler().runTaskTimer(this, () -> shopManager.reroll(), rerollTicks, rerollTicks);
    }

    private void registerCommand(String name) {
        PluginCommand cmd = getCommand(name);
        if (cmd != null) {
            cmd.setExecutor(this);
        } else {
            getLogger().warning("Команда /" + name + " не найдена в plugin.yml!");
        }
    }

    @Override
    public void onDisable() {
        if (jobsManager != null) jobsManager.saveAll();
    }

    public CurrencyManager getCurrencyManager() { return currencyManager; }
    public ShopManager getShopManager() { return shopManager; }
    public JobsManager getJobsManager() { return jobsManager; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        switch (cmd) {
            case "shop" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("Команда только для игроков.");
                    return true;
                }
                shopManager.openShop(p);
                return true;
            }
            case "shopadmin" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("Команда только для игроков.");
                    return true;
                }
                if (!p.hasPermission("kvassmp.volt.admin")) {
                    p.sendMessage(Component.text("Нет прав.", NamedTextColor.RED));
                    return true;
                }
                shopManager.openAdminPanel(p);
                return true;
            }
            case "jobs" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("Команда только для игроков.");
                    return true;
                }
                jobsManager.openJobsMenu(p);
                return true;
            }
            case "coins" -> {
                if (!sender.hasPermission("kvassmp.volt.admin")) {
                    sender.sendMessage(Component.text("Нет прав.", NamedTextColor.RED));
                    return true;
                }
                if (args.length < 4 || !args[0].equalsIgnoreCase("give")) {
                    sender.sendMessage(Component.text("Использование: /coins give <игрок> <copper|silver|gold> <кол-во>", NamedTextColor.YELLOW));
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage(Component.text("Игрок не найден.", NamedTextColor.RED));
                    return true;
                }
                CurrencyManager.CoinType type;
                try {
                    type = CurrencyManager.CoinType.valueOf(args[2].toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    sender.sendMessage(Component.text("Тип: copper | silver | gold", NamedTextColor.RED));
                    return true;
                }
                int amount;
                try {
                    amount = Integer.parseInt(args[3]);
                } catch (NumberFormatException e) {
                    sender.sendMessage(Component.text("Количество должно быть числом.", NamedTextColor.RED));
                    return true;
                }
                if (amount < 1) {
                    sender.sendMessage(Component.text("Количество должно быть больше 0.", NamedTextColor.RED));
                    return true;
                }
                target.getInventory().addItem(currencyManager.createCoin(type, amount));
                sender.sendMessage(Component.text("Выдано монет: " + amount, NamedTextColor.GREEN));
                return true;
            }
            default -> {
                return false;
            }
        }
    }
}
