package ru.kvassmp.volt;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

public class CurrencyManager {

    public enum CoinType {
        COPPER(1, Material.RAW_COPPER, "медная монета", NamedTextColor.GOLD),
        SILVER(10, Material.IRON_NUGGET, "серебряная монета", NamedTextColor.GRAY),
        GOLD(100, Material.GOLD_NUGGET, "золотая монета", NamedTextColor.YELLOW);

        public final int value;
        public final Material material;
        public final String label;
        public final NamedTextColor color;

        CoinType(int value, Material material, String label, NamedTextColor color) {
            this.value = value;
            this.material = material;
            this.label = label;
            this.color = color;
        }
    }

    private final NamespacedKey coinKey;

    public CurrencyManager(KvasSMPVoltPlugin plugin) {
        this.coinKey = new NamespacedKey(plugin, "coin_type");
    }

    public ItemStack createCoin(CoinType type, int amount) {
        ItemStack stack = new ItemStack(type.material, Math.max(1, amount));
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text(type.label, type.color).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Ценность: " + type.value, NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("Платёжное средство KvasSMP", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)
        ));
        meta.getPersistentDataContainer().set(coinKey, PersistentDataType.STRING, type.name());
        stack.setItemMeta(meta);
        return stack;
    }

    public CoinType getCoinType(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return null;
        String raw = stack.getItemMeta().getPersistentDataContainer().get(coinKey, PersistentDataType.STRING);
        if (raw == null) return null;
        try {
            return CoinType.valueOf(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public int countBalance(Player player) {
        int total = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            CoinType type = getCoinType(item);
            if (type != null) total += type.value * item.getAmount();
        }
        return total;
    }

    public boolean withdraw(Player player, int cost) {
        if (cost <= 0) return true;
        if (countBalance(player) < cost) return false;

        int remaining = cost;
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            CoinType type = getCoinType(item);
            if (type == null) continue;

            int need = (remaining + type.value - 1) / type.value;
            int take = Math.min(item.getAmount(), need);
            remaining -= take * type.value;

            int left = item.getAmount() - take;
            contents[i] = left <= 0 ? null : createCoin(type, left);
        }
        player.getInventory().setContents(contents);

        if (remaining < 0) giveValue(player, -remaining);
        return true;
    }

    public void giveValue(Player player, int amount) {
        int rem = amount;
        int gold = rem / 100; rem %= 100;
        int silver = rem / 10; rem %= 10;
        int copper = rem;

        if (gold > 0) giveOrDrop(player, createCoin(CoinType.GOLD, gold));
        if (silver > 0) giveOrDrop(player, createCoin(CoinType.SILVER, silver));
        if (copper > 0) giveOrDrop(player, createCoin(CoinType.COPPER, copper));
    }

    public boolean exchangeCoins(Player player) {
        int total = countBalance(player);
        if (total < 10) return false;

        for (int i = 0; i < player.getInventory().getSize(); i++) {
            if (getCoinType(player.getInventory().getItem(i)) != null) {
                player.getInventory().setItem(i, null);
            }
        }
        giveValue(player, total);
        return true;
    }

    private void giveOrDrop(Player player, ItemStack stack) {
        player.getInventory().addItem(stack).values().forEach(
                overflow -> player.getWorld().dropItemNaturally(player.getLocation(), overflow)
        );
    }
}
