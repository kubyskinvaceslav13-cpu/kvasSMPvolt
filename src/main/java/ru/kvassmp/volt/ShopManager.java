package ru.kvassmp.volt;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class ShopManager {

    public enum EntryType { ITEM, CUSTOM_ITEM, PREFIX }

    public static class PoolEntry {
        public final String id;
        public boolean enabled;
        public EntryType type;
        public Material material;
        public String displayName;
        public int price;
        public double chance;
        public int maxAmount;
        public String customId;
        public String permission;

        public PoolEntry(String id, boolean enabled, EntryType type, Material material,
                         String displayName, int price, double chance, int maxAmount,
                         String customId, String permission) {
            this.id = id;
            this.enabled = enabled;
            this.type = type;
            this.material = material;
            this.displayName = displayName;
            this.price = price;
            this.chance = chance;
            this.maxAmount = maxAmount;
            this.customId = customId;
            this.permission = permission;
        }
    }

    public static class ActiveOffer {
        public final PoolEntry entry;
        public final int amount;
        public final int totalPrice;

        public ActiveOffer(PoolEntry entry, int amount, int totalPrice) {
            this.entry = entry;
            this.amount = amount;
            this.totalPrice = totalPrice;
        }
    }

    private final KvasSMPVoltPlugin plugin;
    private final Map<String, PoolEntry> pool = new LinkedHashMap<>();
    private final List<ActiveOffer> activeOffers = new ArrayList<>();

    public ShopManager(KvasSMPVoltPlugin plugin) {
        this.plugin = plugin;
        loadPool();
        reroll();
    }

    public void loadPool() {
        pool.clear();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("shop-pool");
        if (sec == null) return;

        for (String key : sec.getKeys(false)) {
            ConfigurationSection item = sec.getConfigurationSection(key);
            if (item == null) continue;
            EntryType type;
            try {
                type = EntryType.valueOf(item.getString("type", "ITEM").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                type = EntryType.ITEM;
            }
            Material mat = Material.matchMaterial(item.getString("material", "STONE"));
            if (mat == null) mat = Material.STONE;

            pool.put(key, new PoolEntry(
                    key,
                    item.getBoolean("enabled", true),
                    type,
                    mat,
                    item.getString("display-name", key),
                    Math.max(1, item.getInt("price", 10)),
                    Math.max(0.0, item.getDouble("chance", 10.0)),
                    Math.max(1, item.getInt("max-amount", 1)),
                    item.getString("custom-id", key),
                    item.getString("permission", "")
            ));
        }
    }

    public void savePool() {
        plugin.getConfig().set("shop-pool", null);
        for (PoolEntry e : pool.values()) {
            String base = "shop-pool." + e.id + ".";
            plugin.getConfig().set(base + "enabled", e.enabled);
            plugin.getConfig().set(base + "type", e.type.name());
            plugin.getConfig().set(base + "material", e.material.name());
            plugin.getConfig().set(base + "display-name", e.displayName);
            plugin.getConfig().set(base + "price", e.price);
            plugin.getConfig().set(base + "chance", e.chance);
            plugin.getConfig().set(base + "max-amount", e.maxAmount);
            if (e.type == EntryType.CUSTOM_ITEM) plugin.getConfig().set(base + "custom-id", e.customId);
            if (e.type == EntryType.PREFIX) plugin.getConfig().set(base + "permission", e.permission);
        }
        plugin.saveConfig();
    }

    public void reroll() {
        activeOffers.clear();
        List<PoolEntry> candidates = pool.values().stream().filter(e -> e.enabled && e.chance > 0).toList();
        if (candidates.isEmpty()) return;

        int slots = Math.max(1, Math.min(54, plugin.getConfig().getInt("settings.shop-size", 9)));
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        for (int i = 0; i < slots; i++) {
            double totalWeight = candidates.stream().mapToDouble(c -> c.chance).sum();
            double roll = rng.nextDouble(totalWeight);
            double acc = 0.0;
            PoolEntry chosen = candidates.get(0);
            for (PoolEntry c : candidates) {
                acc += c.chance;
                if (roll <= acc) {
                    chosen = c;
                    break;
                }
            }
            int amount = rng.nextInt(1, chosen.maxAmount + 1);
            int totalPrice = chosen.price * amount;
            activeOffers.add(new ActiveOffer(chosen, amount, totalPrice));
        }
    }

    public void openShop(Player player) {
        int size = Math.max(9, Math.min(54, ((activeOffers.size() + 8) / 9) * 9));
        Inventory inv = Bukkit.createInventory(null, size, Component.text("Лавка Кваса (рандом)"));
        for (int i = 0; i < activeOffers.size() && i < size; i++) {
            ActiveOffer offer = activeOffers.get(i);
            ItemStack stack = new ItemStack(offer.entry.material, Math.min(64, offer.amount));
            ItemMeta meta = stack.getItemMeta();
            meta.displayName(LegacyComponentSerializer.legacyAmpersand().deserialize(offer.entry.displayName));
            meta.lore(List.of(
                    Component.text("Тип: " + offer.entry.type.name(), NamedTextColor.GRAY),
                    Component.text("Кол-во: " + offer.amount + " (макс. " + offer.entry.maxAmount + ")", NamedTextColor.DARK_GRAY),
                    Component.text("Цена: " + offer.totalPrice + " (в медном эквиваленте)", NamedTextColor.GOLD),
                    Component.text("Нажмите для покупки", NamedTextColor.GREEN)
            ));
            stack.setItemMeta(meta);
            inv.setItem(i, stack);
        }
        player.openInventory(inv);
    }

    public void openAdminPanel(Player player) {
        List<PoolEntry> list = new ArrayList<>(pool.values());
        int size = Math.max(9, Math.min(54, ((list.size() + 9) / 9) * 9));
        Inventory inv = Bukkit.createInventory(null, size, Component.text("Админ-панель /shop"));

        for (int i = 0; i < list.size() && i < size - 1; i++) {
            PoolEntry e = list.get(i);
            ItemStack stack = new ItemStack(e.material, 1);
            ItemMeta meta = stack.getItemMeta();
            meta.displayName(LegacyComponentSerializer.legacyAmpersand().deserialize(e.displayName));
            meta.lore(List.of(
                    Component.text("ID: " + e.id + " | " + (e.enabled ? "ВКЛ" : "ВЫКЛ"), e.enabled ? NamedTextColor.GREEN : NamedTextColor.RED),
                    Component.text("Шанс: " + e.chance + "% | Макс: " + e.maxAmount, NamedTextColor.YELLOW),
                    Component.text("ЛКМ: шанс +5% | ПКМ: макс +1 | Shift+ЛКМ: вкл/выкл", NamedTextColor.GRAY)
            ));
            stack.setItemMeta(meta);
            inv.setItem(i, stack);
        }

        ItemStack rerollBtn = new ItemStack(Material.EMERALD);
        ItemMeta rMeta = rerollBtn.getItemMeta();
        rMeta.displayName(Component.text("Пересобрать витрину /shop", NamedTextColor.GREEN));
        rerollBtn.setItemMeta(rMeta);
        inv.setItem(size - 1, rerollBtn);

        player.openInventory(inv);
    }

    public void buyOffer(Player player, int slot) {
        if (slot < 0 || slot >= activeOffers.size()) return;
        ActiveOffer offer = activeOffers.get(slot);
        CurrencyManager cm = plugin.getCurrencyManager();

        if (!cm.withdraw(player, offer.totalPrice)) {
            player.sendMessage(Component.text("Не хватает монет! Нужно: " + offer.totalPrice + " (баланс: " + cm.countBalance(player) + ")", NamedTextColor.RED));
            return;
        }

        if (offer.entry.type == EntryType.ITEM) {
            ItemStack item = new ItemStack(offer.entry.material, offer.amount);
            player.getInventory().addItem(item).values().forEach(
                    overflow -> player.getWorld().dropItemNaturally(player.getLocation(), overflow)
            );
        } else if (offer.entry.type == EntryType.CUSTOM_ITEM) {
            String cmd = plugin.getConfig().getString("settings.custom-item-give-command", "")
                    .replace("%player%", player.getName())
                    .replace("%id%", offer.entry.customId)
                    .replace("%amount%", String.valueOf(offer.amount));
            if (!cmd.isBlank()) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        } else if (offer.entry.type == EntryType.PREFIX) {
            String cmd = plugin.getConfig().getString("settings.prefix-grant-command", "")
                    .replace("%player%", player.getName())
                    .replace("%permission%", offer.entry.permission);
            if (!cmd.isBlank()) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        }

        player.sendMessage(Component.text("Куплено: " + offer.entry.displayName + " x" + offer.amount, NamedTextColor.GREEN));
    }

    public PoolEntry getPoolEntryByIndex(int index) {
        List<PoolEntry> list = new ArrayList<>(pool.values());
        return (index >= 0 && index < list.size()) ? list.get(index) : null;
    }
}
