package ru.kvassmp.volt;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.GameRule;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Iterator;

public class GuiListener implements Listener {

    private final KvasSMPVoltPlugin plugin;

    public GuiListener(KvasSMPVoltPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onCraft(CraftItemEvent event) {
        if (!plugin.getConfig().getBoolean("settings.block-coin-crafting", true)) return;
        ItemStack result = event.getRecipe().getResult();
        if (plugin.getCurrencyManager().getCoinType(result) != null || isRawCoinMaterial(result.getType())) {
            event.setCancelled(true);
        }
    }

    private boolean isRawCoinMaterial(Material m) {
        return m == Material.COPPER_INGOT || m == Material.IRON_NUGGET || m == Material.GOLD_NUGGET;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        String title = PlainTextComponentSerializer.plainText().serialize(event.getView().title());

        if (title.equals("Лавка Кваса (рандом)")) {
            event.setCancelled(true);
            if (event.getClickedInventory() == event.getView().getTopInventory()) {
                plugin.getShopManager().buyOffer(player, event.getRawSlot());
            }
            return;
        }

        if (title.equals("Админ-панель /shop")) {
            event.setCancelled(true);
            int topSize = event.getView().getTopInventory().getSize();
            if (event.getRawSlot() == topSize - 1) {
                plugin.getShopManager().reroll();
                plugin.getShopManager().openAdminPanel(player);
                return;
            }
            ShopManager.PoolEntry entry = plugin.getShopManager().getPoolEntryByIndex(event.getRawSlot());
            if (entry != null) {
                if (event.getClick() == ClickType.SHIFT_LEFT) {
                    entry.enabled = !entry.enabled;
                } else if (event.getClick().isRightClick()) {
                    entry.maxAmount = Math.min(64, entry.maxAmount + 1);
                } else {
                    entry.chance = Math.min(100.0, entry.chance + 5.0);
                }
                plugin.getShopManager().savePool();
                plugin.getShopManager().openAdminPanel(player);
            }
            return;
        }

        if (title.equals("Гильдия ремёсел (/jobs)")) {
            event.setCancelled(true);
            JobsManager.JobType clicked = switch (event.getRawSlot()) {
                case 10 -> JobsManager.JobType.HUNTER;
                case 13 -> JobsManager.JobType.LUMBERJACK;
                case 16 -> JobsManager.JobType.MINER;
                default -> null;
            };
            if (clicked == null) return;
            JobsManager.PlayerJobData d = plugin.getJobsManager().getData(player.getUniqueId());
            if (d.job == clicked) {
                plugin.getJobsManager().openJobTabs(player, clicked);
            } else {
                plugin.getJobsManager().openConfirmJoin(player, clicked);
            }
            return;
        }

        if (title.startsWith("Вступить в ") || title.startsWith("Покинуть ")) {
            event.setCancelled(true);
            if (event.getRawSlot() == 3) plugin.getJobsManager().confirmPending(player, true);
            else if (event.getRawSlot() == 5) plugin.getJobsManager().confirmPending(player, false);
            return;
        }

        if (title.startsWith("Работа: ")) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        CurrencyManager cm = plugin.getCurrencyManager();

        int totalValue = 0;
        Iterator<ItemStack> it = event.getDrops().iterator();
        while (it.hasNext()) {
            ItemStack item = it.next();
            CurrencyManager.CoinType type = cm.getCoinType(item);
            if (type != null) {
                totalValue += type.value * item.getAmount();
                it.remove();
            }
        }

        if (totalValue <= 0) return;

        int dropValue = (int) Math.floor(totalValue * 0.20);
        int keepValue = totalValue - dropValue;

        if (dropValue > 0) {
            int rem = dropValue;
            int gold = rem / 100;
            rem %= 100;
            int silver = rem / 10;
            rem %= 10;
            int copper = rem;

            if (gold > 0) event.getDrops().add(cm.createCoin(CurrencyManager.CoinType.GOLD, gold));
            if (silver > 0) event.getDrops().add(cm.createCoin(CurrencyManager.CoinType.SILVER, silver));
            if (copper > 0) event.getDrops().add(cm.createCoin(CurrencyManager.CoinType.COPPER, copper));
        }

        if (Boolean.TRUE.equals(player.getWorld().getGameRuleValue(GameRule.KEEP_INVENTORY)) && keepValue > 0) {
            cm.giveValue(player, keepValue);
        }
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        Material m = event.getBlock().getType();
        if (m.name().endsWith("_LOG")) {
            plugin.getJobs
