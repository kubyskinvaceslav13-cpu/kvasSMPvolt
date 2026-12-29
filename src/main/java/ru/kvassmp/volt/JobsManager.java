package ru.kvassmp.volt;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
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

    public static class QuestDef {
        public final String id;
        public final String title;
        public final String difficulty;
        public final int target;
        public final CurrencyManager.CoinType rewardType;
        public final int rewardAmount;

        public QuestDef(String id, String title, String difficulty, int target,
                        CurrencyManager.CoinType rewardType, int rewardAmount) {
            this.id = id;
            this.title = title;
            this.difficulty = difficulty;
            this.target = target;
            this.rewardType = rewardType;
            this.rewardAmount = rewardAmount;
        }
    }

    public static class PlayerJobData {
        public JobType job;
        public int level = 1;
        public int xp = 0;
        public long joinedAtMillis = System.currentTimeMillis();
        public long tenureSeconds = 0;
        public final Map<String, Integer> progress = new HashMap<>();
        public final Set<String> completedQuests = new HashSet<>();
    }

    private final KvasSMPVoltPlugin plugin;
    private final File file;
    private final YamlConfiguration data;
    private final Map<UUID, PlayerJobData> cache = new HashMap<>();
    private final Map<UUID, JobType> pendingJoin = new HashMap<>();

    public JobsManager(KvasSMPVoltPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "jobs_data.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    public List<QuestDef> getQuestsForJob(JobType job, int level) {
        List<?> raw = plugin.getConfig().getList("jobs." + job.id + ".quests");
        List<QuestDef> all = new ArrayList<>();
        if (raw != null) {
            for (Object item : raw) {
                if (!(item instanceof Map<?, ?> m)) continue;
                String id = String.valueOf(m.get("id"));
                String title = String.valueOf(m.get("title"));

                Object rawDiff = m.get("difficulty");
                String diff = rawDiff != null ? String.valueOf(rawDiff) : "EASY";

                Object rawTarget = m.get("target");
                int target = rawTarget != null ? Integer.parseInt(String.valueOf(rawTarget)) : 10;

                Object rawType = m.get("reward-type");
                String typeName = rawType != null ? String.valueOf(rawType) : "COPPER";
                CurrencyManager.CoinType type;
                try {
                    type = CurrencyManager.CoinType.valueOf(typeName.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    type = CurrencyManager.CoinType.COPPER;
                }

                Object rawAmount = m.get("reward-amount");
                int baseAmount = rawAmount != null ? Integer.parseInt(String.valueOf(rawAmount)) : 3;

                int scaledAmount = Math.max(1, (int) Math.round(baseAmount * (1.0 + (level - 1) * 0.25)));
                all.add(new QuestDef(id, title, diff, target, type, scaledAmount));
            }
        }

        int step = Math.max(1, plugin.getConfig().getInt("settings.quests-per-level-step", 2));
        int maxQ = Math.max(1, plugin.getConfig().getInt("settings.max-quests", 5));
        int limit = Math.min(all.size(), Math.min(maxQ, 1 + (level - 1) / step));
        return all.subList(0, limit);
    }

    public PlayerJobData getData(UUID uuid) {
        return cache.computeIfAbsent(uuid, id -> {
            PlayerJobData d = new PlayerJobData();
            String base = "players." + id + ".";
            d.job = JobType.fromId(data.getString(base + "job"));
            d.level = Math.max(1, data.getInt(base + "level", 1));
            d.xp = Math.max(0, data.getInt(base + "xp", 0));
            d.joinedAtMillis = data.getLong(base + "joined-at", System.currentTimeMillis());
            d.tenureSeconds = Math.max(0, data.getLong(base + "tenure", 0));
            ConfigurationSection pSec = data.getConfigurationSection(base + "progress");
            if (pSec != null) {
                for (String k : pSec.getKeys(false)) d.progress.put(k, pSec.getInt(k, 0));
            }
            d.completedQuests.addAll(data.getStringList(base + "completed"));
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
            data.set(base + "joined-at", d.joinedAtMillis);
            data.set(base + "tenure", currentTenureSeconds(d));
            data.set(base + "progress", null);
            for (Map.Entry<String, Integer> pe : d.progress.entrySet()) {
                data.set(base + "progress." + pe.getKey(), pe.getValue());
            }
            data.set(base + "completed", new ArrayList<>(d.completedQuests));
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
                int activeLeft = (int) getQuestsForJob(type, d.level).stream().filter(q -> !d.completedQuests.contains(q.id)).count();
                meta.lore(List.of(
                        Component.text("Уровень: " + d.level, NamedTextColor.YELLOW),
                        Component.text("Активных квестов: " + activeLeft, NamedTextColor.AQUA),
                        Component.text("Стаж: " + formatDuration(currentTenureSeconds(d)), NamedTextColor.GRAY)
                ));
            } else {
                meta.lore(List.of(Component.text("Нажмите для вступления", NamedTextColor.YELLOW)));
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
        qm.displayName(Component.text("Квесты (нажми для списка)", NamedTextColor.AQUA));
        quests.setItemMeta(qm);

        ItemStack level = new ItemStack(Material.EXPERIENCE_BOTTLE);
        ItemMeta lm = level.getItemMeta();
        lm.displayName(Component.text("Уровень: " + d.level, NamedTextColor.YELLOW));
        lm.lore(List.of(Component.text("Опыт: " + d.xp + " / " + (d.level * 100), NamedTextColor.GRAY)));
        level.setItemMeta(lm);

        ItemStack tenure = new ItemStack(Material.CLOCK);
        ItemMeta tm = tenure.getItemMeta();
        tm.displayName(Component.text("Стаж: " + formatDuration(currentTenureSeconds(d)), NamedTextColor.GOLD));
        tenure.setItemMeta(tm);

        inv.setItem(11, quests);
        inv.setItem(13, level);
        inv.setItem(15, tenure);
        player.openInventory(inv);
    }

    public void openQuestsList(Player player, JobType job) {
        PlayerJobData d = getData(player.getUniqueId());
        List<QuestDef> active = getQuestsForJob(job, d.level).stream()
                .filter(q -> !d.completedQuests.contains(q.id))
                .toList();

        Inventory inv = Bukkit.createInventory(null, 27, Component.text("Квесты: " + job.title));
        for (int i = 0; i < active.size() && i < 27; i++) {
            QuestDef q = active.get(i);
            int cur = d.progress.getOrDefault(q.id, 0);
            ItemStack paper = new ItemStack(Material.WRITABLE_BOOK);
            ItemMeta meta = paper.getItemMeta();
            meta.displayName(Component.text(q.title + " [" + q.difficulty + "]", NamedTextColor.GOLD));
            meta.lore(List.of(
                    Component.text("Прогресс: " + cur + " / " + q.target, NamedTextColor.WHITE),
                    Component.text("Награда: " + q.rewardAmount + " " + q.rewardType.label, NamedTextColor.GREEN)
            ));
            paper.setItemMeta(meta);
            inv.setItem(i, paper);
        }
        player.openInventory(inv);
    }

    public void confirmPending(Player player, boolean accept) {
        JobType target = pendingJoin.remove(player.getUniqueId());
        if (!accept || target == null) {
            openJobsMenu(player);
            return;
        }
        PlayerJobData d = getData(player.getUniqueId());
        if (d.job != null && d.job != target) d.tenureSeconds = currentTenureSeconds(d);
        d.job = target;
        d.joinedAtMillis = System.currentTimeMillis();
        d.progress.clear();
        d.completedQuests.clear();
        player.sendMessage(Component.text("Вы устроены на работу: " + target.title, NamedTextColor.GREEN));
        openJobTabs(player, target);
    }

    public void addProgress(Player player, JobType requiredJob, int amount) {
        PlayerJobData d = getData(player.getUniqueId());
        if (d.job != requiredJob) return;

        List<QuestDef> quests = getQuestsForJob(requiredJob, d.level);
        for (QuestDef q : quests) {
            if (d.completedQuests.contains(q.id)) continue;
            int next = d.progress.getOrDefault(q.id, 0) + amount;
            d.progress.put(q.id, next);

            if (next >= q.target) {
                d.completedQuests.add(q.id);
                player.getInventory().addItem(plugin.getCurrencyManager().createCoin(q.rewardType, q.rewardAmount))
                        .values().forEach(o -> player.getWorld().dropItemNaturally(player.getLocation(), o));

                d.xp += 35;
                if (d.xp >= d.level * 100) {
                    d.xp -= d.level * 100;
                    d.level++;
                    player.sendMessage(Component.text("Уровень работы повышен до " + d.level + "!", NamedTextColor.GOLD));
                }
                player.sendMessage(Component.text(
                        "Квест выполнен: " + q.title + "! Награда: " + q.rewardAmount + " " + q.rewardType.label,
                        NamedTextColor.GREEN
                ));
            }
        }
    }

    private String formatDuration(long sec) {
        return (sec / 3600) + "ч " + ((sec % 3600) / 60) + "м";
    }
}
