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
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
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
        return m == Material.RAW_COPPER || m == Material.COPPER_INGOT || m == Material.IRON_NUGGET || m == Material.GOLD_NUGGET;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        String title = PlainTextComponentSerializer.plainText().serialize(event.getView().title());

        if (title.equals("Лавка Кваса")) {
            event.setCancelled(true);
            if (event.getClickedInventory() != event.getView().getTopInventory()) return;
            int slot = event.getRawSlot();
            if (slot == 13) {
                if (plugin.getCurrencyManager().exchangeCoins(player)) {
                    player.sendMessage("Монеты разменяны.");
                    plugin.getShopManager().openShop(player);
                }
                return;
            }
            plugin.getShopManager().buyOffer(player, slot);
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
            if (d.job == clicked) plugin.getJobsManager().openJobTabs(player, clicked);
            else plugin.getJobsManager().openConfirmJoin(player, clicked);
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
            if (event.getRawSlot() == 11) {
                JobsManager.JobType job = plugin.getJobsManager().getData(player.getUniqueId()).job;
                if (job != null) plugin.getJobsManager().openQuestsList(player, job);
            }
            return;
        }

        if (title.startsWith("Квесты: ")) {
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
            int gold = rem / 100; rem %= 100;
            int silver = rem / 10; rem %= 10;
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
            plugin.getJobsManager().addProgress(event.getPlayer(), JobsManager.JobType.LUMBERJACK, 1);
        } else if (m.name().endsWith("_ORE") || (m.name().startsWith("DEEPSLATE_") && m.name().endsWith("_ORE"))) {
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
