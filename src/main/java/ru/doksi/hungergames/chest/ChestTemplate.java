package ru.doksi.hungergames.chest;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import ru.doksi.hungergames.HungerGamesPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

public final class ChestTemplate {
    private final String id;
    private volatile String displayName;
    private volatile org.bukkit.Material icon;
    private volatile int minItems;
    private volatile int maxItems;
    private volatile double itemChance;
    // Лут генерируется в потоке региона контейнера, а редактируется из GUI в потоке сотрудника.
    private final List<ItemStack> items = new CopyOnWriteArrayList<>();

    public ChestTemplate(String id, String displayName, org.bukkit.Material icon) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
        this.minItems = 2;
        this.maxItems = 5;
        this.itemChance = 0.85;
    }
    public String id() { return id; }
    public String displayName() { return displayName; }
    public void setDisplayName(String value) { displayName = value; }
    public org.bukkit.Material icon() { return icon; }
    public void setIcon(org.bukkit.Material value) { icon = value; }
    public int minItems() { return minItems; }
    public void setMinItems(int value) { minItems = Math.max(0, value); if (maxItems < minItems) maxItems = minItems; }
    public int maxItems() { return maxItems; }
    public void setMaxItems(int value) { maxItems = Math.max(minItems, value); }
    public double itemChance() { return itemChance; }
    public void setItemChance(double value) { itemChance = Math.max(0.0, Math.min(1.0, value)); }
    public List<ItemStack> items() { return items; }

    public List<ItemStack> generateLoot() {
        List<ItemStack> source = new ArrayList<>();
        for (ItemStack stack : items) {
            if (stack != null && !stack.getType().isAir()) source.add(stack);
        }
        List<ItemStack> result = new ArrayList<>();
        if (source.isEmpty()) return result;
        int min = minItems;
        int count = ThreadLocalRandom.current().nextInt(Math.max(0, maxItems - min) + 1) + min;
        double chance = itemChance;
        for (int i = 0; i < count; i++) {
            if (ThreadLocalRandom.current().nextDouble() > chance) continue;
            ItemStack picked = source.get(ThreadLocalRandom.current().nextInt(source.size())).clone();
            int maxStack = Math.max(1, Math.min(picked.getMaxStackSize(), picked.getAmount()));
            picked.setAmount(ThreadLocalRandom.current().nextInt(1, maxStack + 1));
            randomizeDurability(picked);
            result.add(picked);
        }
        return result;
    }

    /** Броня, инструменты и оружие выпадают с прочностью от 1% до 100% (отключается: loot.random-durability: false). */
    private static void randomizeDurability(ItemStack item) {
        HungerGamesPlugin plugin = HungerGamesPlugin.getInstance();
        if (plugin != null && !plugin.getConfig().getBoolean("loot.random-durability", true)) return;
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable damageable)) return;
        int max = damageable.hasMaxDamage() ? damageable.getMaxDamage() : item.getType().getMaxDurability();
        if (max <= 1) return;
        int percent = ThreadLocalRandom.current().nextInt(1, 101);
        int remaining = Math.max(1, (int) Math.round(max * percent / 100.0));
        damageable.setDamage(Math.min(max - 1, max - remaining));
        item.setItemMeta(meta);
    }
}
