package ru.kvassmp.volt;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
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
        if (cmd != null) cmd.setExecutor(this);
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
                if (sender instanceof Player p) shopManager.openShop(p);
                return true;
            }
            case "shopadmin" -> {
                if (!(sender instanceof Player p) || !p.hasPermission("kvassmp.volt.admin")) return true;
                if (args.length >= 4 && args[0].equalsIgnoreCase("addhand")) {
                    ItemStack hand = p.getInventory().getItemInMainHand();
                    Material mat = hand.getType() == Material.AIR ? Material.STONE : hand.getType();
                    int price = Integer.parseInt(args[1]);
                    double chance = Double.parseDouble(args[2]);
                    int max = Integer.parseInt(args[3]);
                    String id = mat.name().toLowerCase(Locale.ROOT) + "_" + System.currentTimeMillis() % 1000;
                    shopManager.addOrUpdateEntry(id, ShopManager.EntryType.ITEM, mat, "&f" + mat.name(), price, chance, max, id);
                    p.sendMessage(Component.text("Добавлено в пул: " + id, NamedTextColor.GREEN));
                    return true;
                }
                if (args.length >= 5 && args[0].equalsIgnoreCase("add")) {
                    String id = args[1];
                    Material mat = Material.matchMaterial(args[2].toUpperCase(Locale.ROOT));
                    if (mat == null) {
                        p.sendMessage(Component.text("Неверный материал.", NamedTextColor.RED));
                        return true;
                    }
                    int price = Integer.parseInt(args[3]);
                    double chance = Double.parseDouble(args[4]);
                    int max = args.length >= 6 ? Integer.parseInt(args[5]) : 1;
                    shopManager.addOrUpdateEntry(id, ShopManager.EntryType.ITEM, mat, "&f" + id, price, chance, max, id);
                    p.sendMessage(Component.text("Добавлено в пул: " + id, NamedTextColor.GREEN));
                    return true;
                }
                p.sendMessage(Component.text("/shopadmin addhand <цена> <шанс> <макс> или /shopadmin add <id> <MAT> <цена> <шанс> [макс]", NamedTextColor.YELLOW));
                return true;
            }
            case "jobs" -> {
                if (sender instanceof Player p) jobsManager.openJobsMenu(p);
                return true;
            }
            case "coins" -> {
                if (!sender.hasPermission("kvassmp.volt.admin") || args.length < 4 || !args[0].equalsIgnoreCase("give")) return true;
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) return true;
                CurrencyManager.CoinType type = CurrencyManager.CoinType.valueOf(args[2].toUpperCase(Locale.ROOT));
                int amount = Math.max(1, Integer.parseInt(args[3]));
                target.getInventory().addItem(currencyManager.createCoin(type, amount));
                sender.sendMessage(Component.text("Выдано монет: " + amount, NamedTextColor.GREEN));
                return true;
            }
            default -> { return false; }
        }
    }
}
