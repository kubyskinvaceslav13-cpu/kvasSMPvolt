package ru.kvassmp.volt;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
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

        Bukkit.getPluginManager().registerEvents(new GuiListener(this), this);

        long rerollTicks = Math.max(60L, getConfig().getLong("settings.shop-reroll-minutes", 60L)) * 60L * 20L;
        Bukkit.getScheduler().runTaskTimer(this, () -> shopManager.reroll(), rerollTicks, rerollTicks);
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
        if (cmd.equals("shop")) {
            if (!(sender instanceof Player p)) return true;
            shopManager.openShop(p);
            return true;
        }
        if (cmd.equals("shopadmin")) {
            if (!(sender instanceof Player p)) return true;
            shopManager.openAdminPanel(p);
            return true;
        }
        if (cmd.equals("jobs")) {
            if (!(sender instanceof Player p)) return true;
            jobsManager.openJobsMenu(p);
            return true;
        }
        if (cmd.equals("coins") && args.length >= 4 && args[0].equalsIgnoreCase("give")) {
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
            int amount = Math.max(1, Integer.parseInt(args[3]));
            target.getInventory().addItem(currencyManager.createCoin(type, amount));
            sender.sendMessage(Component.text("Выдано монет: " + amount, NamedTextColor.GREEN));
            return true;
        }
        return false;
    }
}
