package ru.kvassmp.volt;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class JobsManager {

    public enum JobType {
        HUNTER("hunter", "Охотник", Material.BOW),
        LUMBERJACK("lumberjack", "Лесоруб", Material.IRON_AXE),
        MINER("miner", "Шахтёр", Material.IRON_PICKAXE);

        public final String id;
        public final String title;
        public final Material icon;

        JobType(String id, String title, Material icon) {
            this.id = id;
            this.title = title;
            this.icon = icon;
        }

        public static JobType fromId(String id) {
            if (id == null) return null;
            for (JobType t : values()) if (t.id.equalsIgnoreCase(id)) return t;
            return null;
        }
    }

    public static class PlayerJobData {
        public JobType job;
        public int level = 1;
        public int xp = 0;
        public int questProgress = 0;
        public long joinedAtMillis = System.currentTimeMillis();
        public long tenureSeconds = 0;
    }

    private final KvasSMPVoltPlugin plugin;
    private final File file;
    private final YamlConfiguration data;
    private final Map<UUID, PlayerJobData> cache = new HashMap<>();
    private final Map<UUID, JobType> pendingJoin = new HashMap<>();
    private final Map<UUID, JobType> pendingSwitchFrom = new HashMap<>();

    public JobsManager(KvasSMPVoltPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "jobs_data.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    public PlayerJobData getData(UUID uuid) {
        return cache.computeIfAbsent(uuid, id -> {
            PlayerJobData d = new PlayerJobData();
            String base = "players." + id + ".";
            d.job = JobType.fromId(data.getString(base + "job"));
            d.level = Math.max(1, data.getInt(base + "level", 1));
            d.xp = Math.max(0, data.getInt(base + "xp", 0));
            d.questProgress = Math.max(0, data.getInt(base + "quest", 0));
            d.joinedAtMillis = data.getLong(base + "joined-at", System.currentTimeMillis());
            d.tenureSeconds = Math.max(0, data.getLong(base + "tenure", 0));
            return d;
        });
    }

    public void saveAll() {
        for (Map.Entry<UUID, PlayerJobData> entry : cache.entrySet()) {
            PlayerJobData d = entry.getValue();
            String base = "players." + entry.getKey() + ".";
            data.set(base + "job", d.job != null ? d.job.id : null);
            data.set(base + "level", d.level);
            data.set(base + "xp", d.xp);
            data.set(base + "quest", d.questProgress);
            data.set(base + "joined-at", d.joinedAtMillis);
            data.set(base + "tenure", currentTenureSeconds(d));
        }
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Не удалось сохранить jobs_data.yml: " + e.getMessage());
        }
    }

    public long currentTenureSeconds(PlayerJobData d) {
        if (d.job == null) return d.tenureSeconds;
        return d.tenureSeconds + Math.max(0L, (System.currentTimeMillis() - d.joinedAtMillis) / 1000L);
    }

    public void openJobsMenu(Player player) {
        PlayerJobData d = getData(player.getUniqueId());
        Inventory inv = Bukkit.createInventory(null, 27, Component.text("Гильдия ремёсел (/jobs)"));

        int[] slots = {10, 13, 16};
        JobType[] types = JobType.values();
        for (int i = 0; i < types.length; i++) {
            JobType type = types[i];
            ItemStack item = new ItemStack(type.icon);
            ItemMeta meta = item.getItemMeta();
            boolean isCurrent = d.job == type;
            meta.displayName(Component.text(type.title + (isCurrent ? " [Ваша работа]" : ""), isCurrent ? NamedTextColor.GREEN : NamedTextColor.GOLD));
            if (isCurrent) {
                meta.lore(List.of(
                        Component.text("Уровень: " + d.level, NamedTextColor.YELLOW),
                        Component.text("Квест: " + d.questProgress + "/" + getQuestTarget(type), NamedTextColor.AQUA),
                        Component.text("Стаж: " + formatDuration(currentTenureSeconds(d)), NamedTextColor.GRAY),
                        Component.text("Нажмите — вкладки квестов, уровня и стажа", NamedTextColor.GREEN)
                ));
            } else {
                meta.lore(List.of(
                        Component.text("Средневековое жалование: умеренное", NamedTextColor.GRAY),
                        Component.text("Нажмите для вступления", NamedTextColor.YELLOW)
                ));
            }
            item.setItemMeta(meta);
            inv.setItem(slots[i], item);
        }
        player.openInventory(inv);
    }

    public void openConfirmJoin(Player player, JobType target) {
        PlayerJobData d = getData(player.getUniqueId());
        pendingJoin.put(player.getUniqueId(), target);

        String title = (d.job != null && d.job != target)
                ? "Покинуть " + d.job.title + " ради " + target.title + "?"
                : "Вступить в " + target.title + "?";

        Inventory inv = Bukkit.createInventory(null, 9, Component.text(title));
        ItemStack yes = new ItemStack(Material.LIME_WOOL);
        ItemMeta ym = yes.getItemMeta();
        ym.displayName(Component.text("Да, подтвердить", NamedTextColor.GREEN));
        yes.setItemMeta(ym);

        ItemStack no = new ItemStack(Material.RED_WOOL);
        ItemMeta nm = no.getItemMeta();
        nm.displayName(Component.text("Нет, отмена", NamedTextColor.RED));
        no.setItemMeta(nm);

        inv.setItem(3, yes);
        inv.setItem(5, no);
        player.openInventory(inv);
    }

    public void openJobTabs(Player player, JobType job) {
        PlayerJobData d = getData(player.getUniqueId());
        Inventory inv = Bukkit.createInventory(null, 27, Component.text("Работа: " + job.title));

        ItemStack quests = new ItemStack(Material.BOOK);
        ItemMeta qm = quests.getItemMeta();
        qm.displayName(Component.text("Вкладка: Квесты", NamedTextColor.AQUA));
        qm.lore(List.of(
                Component.text("Прогресс: " + d.questProgress + " / " + getQuestTarget(job), NamedTextColor.WHITE),
                Component.text("Награда: " + getQuestReward(job) + " медных монет", NamedTextColor.GOLD)
        ));
        quests.setItemMeta(qm);

        ItemStack level = new ItemStack(Material.EXPERIENCE_BOTTLE);
        ItemMeta lm = level.getItemMeta();
        lm.displayName(Component.text("Вкладка: Уровень", NamedTextColor.YELLOW));
        lm.lore(List.of(
                Component.text("Текущий уровень: " + d.level, NamedTextColor.GREEN),
                Component.text("Опыт: " + d.xp + " / " + (d.level * 100), NamedTextColor.GRAY)
        ));
        level.setItemMeta(lm);

        ItemStack tenure = new ItemStack(Material.CLOCK);
        ItemMeta tm = tenure.getItemMeta();
        tm.displayName(Component.text("Вкладка: Стаж работы", NamedTextColor.GOLD));
        tm.lore(List.of(
                Component.text("Общий стаж: " + formatDuration(currentTenureSeconds(d)), NamedTextColor.WHITE)
        ));
        tenure.setItemMeta(tm);

        inv.setItem(11, quests);
        inv.setItem(13, level);
        inv.setItem(15, tenure);
        player.openInventory(inv);
    }

    public void confirmPending(Player player, boolean accept) {
        JobType target = pendingJoin.remove(player.getUniqueId());
        if (!accept || target == null) {
            openJobsMenu(player);
            return;
        }
        PlayerJobData d = getData(player.getUniqueId());
        if (d.job != null && d.job != target) {
            d.tenureSeconds = currentTenureSeconds(d);
        }
        d.job = target;
        d.joinedAtMillis = System.currentTimeMillis();
        d.questProgress = 0;
        player.sendMessage(Component.text("Вы устроены на работу: " + target.title, NamedTextColor.GREEN));
        openJobTabs(player, target);
    }

    public void addProgress(Player player, JobType requiredJob, int amount) {
        PlayerJobData d = getData(player.getUniqueId());
        if (d.job != requiredJob) return;

        int rewardCopper = Math.max(1, plugin.getConfig().getInt("jobs." + requiredJob.id + ".reward-copper", 1));
        plugin.getCurrencyManager().giveValue(player, rewardCopper);

        d.xp += amount * 10;
        int needXp = d.level * 100;
        if (d.xp >= needXp) {
            d.xp -= needXp;
            d.level++;
            player.sendMessage(Component.text("Уровень работы " + requiredJob.title + " повышен до " + d.level + "!", NamedTextColor.GOLD));
        }

        d.questProgress += amount;
        int target = getQuestTarget(requiredJob);
        if (d.questProgress >= target) {
            d.questProgress = 0;
            int bonus = getQuestReward(requiredJob);
            plugin.getCurrencyManager().giveValue(player, bonus);
            player.sendMessage(Component.text("Квест выполнен! Награда: " + bonus + " медных монет.", NamedTextColor.GREEN));
        }
    }

    public int getQuestTarget(JobType job) {
        return Math.max(1, plugin.getConfig().getInt("jobs." + job.id + ".quest-target", 10));
    }

    public int getQuestReward(JobType job) {
        return Math.max(1, plugin.getConfig().getInt("jobs." + job.id + ".quest-reward", 15));
    }

    private String formatDuration(long sec) {
        long hours = sec / 3600;
        long mins = (sec % 3600) / 60;
        return hours + "ч " + mins + "м";
    }
}
