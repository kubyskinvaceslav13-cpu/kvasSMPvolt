package ru.kvassmp.volt;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.inventory.ItemStack;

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

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        Material m = event.getBlock().getType();
        if (m.name().endsWith("_LOG")) {
            plugin.getJobsManager().addProgress(event.getPlayer(), JobsManager.JobType.LUMBERJACK, 1);
        } else if (m.name().endsWith("_ORE") || m.name().startsWith("DEEPSLATE_") && m.name().endsWith("_ORE")) {
            plugin.getJobsManager().addProgress(event.getPlayer(), JobsManager.JobType.MINER, 1);
        }
    }

    @EventHandler
    public void onKill(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        EntityType t = event.getEntityType();
        if (t == EntityType.ZOMBIE || t == EntityType.SKELETON || t == EntityType.SPIDER || t == EntityType.CREEPER || t == EntityType.PIG || t == EntityType.COW) {
            plugin.getJobsManager().addProgress(killer, JobsManager.JobType.HUNTER, 1);
        }
    }
}
