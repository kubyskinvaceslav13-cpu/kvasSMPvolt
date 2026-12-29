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
        public final int slot;
        public final PoolEntry entry;
        public final int amount;
        public final int totalPrice;

        public ActiveOffer(int slot, PoolEntry entry, int amount, int totalPrice) {
            this.slot = slot;
            this.entry = entry;
            this.amount = amount;
            this.totalPrice = totalPrice;
        }
    }

    private static final int[] SHOP_SLOTS = {0, 1, 2, 3, 5, 6, 7, 8, 9, 10, 11, 12, 14, 15, 16, 17, 18, 19, 20, 21, 23, 24, 25, 26};

    private final KvasSMPVoltPlugin plugin;
    private final Map<String, PoolEntry> pool = new LinkedHashMap<>();
    private final Map<Integer, ActiveOffer> offersBySlot = new HashMap<>();
    private long nextRerollMillis;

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

    public void addOrUpdateEntry(String id, EntryType type, Material material, String displayName,
                                 int price, double chance, int maxAmount, String extra) {
        PoolEntry entry = new PoolEntry(
                id, true, type, material, displayName,
                Math.max(1, price), Math.max(0.1, chance), Math.max(1, maxAmount),
                type == EntryType.CUSTOM_ITEM ? extra : id,
                type == EntryType.PREFIX ? extra : ""
        );
        pool.put(id, entry);
        savePool();
        reroll();
    }

    public void reroll() {
        offersBySlot.clear();
        long mins = Math.max(1L, plugin.getConfig().getLong("settings.shop-reroll-minutes", 60L));
        nextRerollMillis = System.currentTimeMillis() + mins * 60_000L;

        List<PoolEntry> candidates = pool.values().stream().filter(e -> e.enabled && e.chance > 0).toList();
        if (candidates.isEmpty()) return;

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double totalWeight = candidates.stream().mapToDouble(c -> c.chance).sum();

        for (int slot : SHOP_SLOTS) {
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
            offersBySlot.put(slot, new ActiveOffer(slot, chosen, amount, chosen.price * amount));
        }
    }

    public void openShop(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, Component.text("Лавка Кваса"));

        ItemStack glass = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta gm = glass.getItemMeta();
        gm.displayName(Component.text(" "));
        glass.setItemMeta(gm);
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);

        for (ActiveOffer offer : offersBySlot.values()) {
            ItemStack stack = new ItemStack(offer.entry.material, Math.min(64, offer.amount));
            ItemMeta meta = stack.getItemMeta();
            meta.displayName(LegacyComponentSerializer.legacyAmpersand().deserialize(offer.entry.displayName));
            meta.lore(List.of(
                    Component.text("Шанс в пуле: " + offer.entry.chance + "%", NamedTextColor.GRAY),
                    Component.text("Кол-во: " + offer.amount + " (макс. " + offer.entry.maxAmount + ")", NamedTextColor.DARK_GRAY),
                    Component.text("Цена: " + offer.totalPrice + " (в медном эквиваленте)", NamedTextColor.GOLD),
                    Component.text("Клик — купить", NamedTextColor.GREEN)
            ));
            stack.setItemMeta(meta);
            inv.setItem(offer.slot, stack);
        }

        // Центр: 1) время, 2) обмен монет, 3) пул товаров
        long secLeft = Math.max(0L, (nextRerollMillis - System.currentTimeMillis()) / 1000L);
        ItemStack clock = new ItemStack(Material.CLOCK);
        ItemMeta cm = clock.getItemMeta();
        cm.displayName(Component.text("До обновления: " + (secLeft / 60) + "м " + (secLeft % 60) + "с", NamedTextColor.YELLOW));
        clock.setItemMeta(cm);
        inv.setItem(4, clock);

        ItemStack exchange = new ItemStack(Material.EMERALD);
        ItemMeta em = exchange.getItemMeta();
        em.displayName(Component.text("Обмен монет", NamedTextColor.GREEN));
        em.lore(List.of(
                Component.text("10 медных = 1 серебряная", NamedTextColor.GRAY),
                Component.text("10 серебряных = 1 золотая", NamedTextColor.YELLOW),
                Component.text("Клик — разменять инвентарь", NamedTextColor.WHITE)
        ));
        exchange.setItemMeta(em);
        inv.setItem(13, exchange);

        ItemStack poolInfo = new ItemStack(Material.PAPER);
        ItemMeta pm = poolInfo.getItemMeta();
        pm.displayName(Component.text("Пул товаров (" + pool.size() + ")", NamedTextColor.AQUA));
        List<Component> lore = new ArrayList<>();
        for (PoolEntry e : pool.values()) {
            if (!e.enabled) continue;
            lore.add(Component.text(e.id + " — " + e.price + "м | " + e.chance + "%", NamedTextColor.GRAY));
        }
        pm.lore(lore.subList(0, Math.min(lore.size(), 10)));
        poolInfo.setItemMeta(pm);
        inv.setItem(22, poolInfo);

        player.openInventory(inv);
    }

    public void buyOffer(Player player, int slot) {
        ActiveOffer offer = offersBySlot.get(slot);
        if (offer == null) return;

        CurrencyManager cm = plugin.getCurrencyManager();
        if (!cm.withdraw(player, offer.totalPrice)) {
            player.sendMessage(Component.text("Не хватает монет! Нужно: " + offer.totalPrice + " (есть: " + cm.countBalance(player) + ")", NamedTextColor.RED));
            return;
        }

        if (offer.entry.type == EntryType.ITEM) {
            player.getInventory().addItem(new ItemStack(offer.entry.material, offer.amount)).values()
                    .forEach(o -> player.getWorld().dropItemNaturally(player.getLocation(), o));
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
}
