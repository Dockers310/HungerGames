package ru.doksi.hungergames.game;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import ru.doksi.hungergames.HungerGamesPlugin;
import ru.doksi.hungergames.arena.Arena;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Возвращает арену в состояние до матча через CoreProtect. API вызывается через reflection,
 * поэтому плагин собирается и работает без CoreProtect.
 *
 * Откатываются только изменения участников матча (и «природных» источников из coreprotect.extra-users:
 * TNT, огонь, вода и т. п.) в кубе вокруг арены, начиная с момента старта матча. Начало матча и список
 * игроков хранятся в arenas.yml, поэтому откат выполняется и после аварийной остановки сервера.
 */
public final class RollbackManager {
    private final HungerGamesPlugin plugin;

    public RollbackManager(HungerGamesPlugin plugin) {
        this.plugin = plugin;
    }

    /** Ставит откат в очередь, если матч на арене начинался. Безопасно вызывать повторно. */
    public void rollbackArena(Arena arena) {
        long since = arena.rollbackSince();
        if (since <= 0) return;
        List<String> participants = new ArrayList<>(arena.rollbackUsers());
        arena.clearRollback();
        plugin.getArenaManager().save();
        if (!plugin.getConfig().getBoolean("coreprotect.enabled", true)) return;
        Plugin coreProtect = Bukkit.getPluginManager().getPlugin("CoreProtect");
        if (coreProtect == null || !coreProtect.isEnabled()) {
            plugin.getLogger().warning("Арена " + arena.id() + ": CoreProtect не найден, откат арены пропущен.");
            return;
        }
        World world = arena.worldUid() == null ? null : Bukkit.getWorld(arena.worldUid());
        Location p1 = arena.pos1(), p2 = arena.pos2();
        if (world == null || p1 == null || p2 == null || !plugin.isEnabled()) return;
        // По умолчанию откатывается ВСЁ, что изменилось в области с начала матча (игроки, TNT, кристаллы, якоря,
        // кровати, губки, вагонетки и т. д.). Ограничение только участниками включается coreprotect.only-participants.
        List<String> users = null;
        if (plugin.getConfig().getBoolean("coreprotect.only-participants", false)) {
            users = new ArrayList<>(participants);
            users.addAll(plugin.getConfig().getStringList("coreprotect.extra-users"));
        }
        final List<String> rollbackUsers = users;

        double dx = Math.abs(p2.getBlockX() - p1.getBlockX()) + 1;
        double dy = Math.abs(p2.getBlockY() - p1.getBlockY()) + 1;
        double dz = Math.abs(p2.getBlockZ() - p1.getBlockZ()) + 1;
        int radius = (int) Math.ceil(Math.max(dx, Math.max(dy, dz)) / 2.0) + Math.max(0, plugin.getConfig().getInt("coreprotect.extra-radius", 2));
        Location center = new Location(world, (p1.getX() + p2.getX()) / 2.0, (p1.getY() + p2.getY()) / 2.0, (p1.getZ() + p2.getZ()) / 2.0);
        // CoreProtect пишет изменения в базу с небольшой задержкой: ждём, чтобы последние блоки успели попасть в журнал.
        long delay = Math.max(1L, plugin.getConfig().getLong("coreprotect.delay-seconds", 5L));
        plugin.getServer().getAsyncScheduler().runDelayed(plugin,
                task -> run(coreProtect, arena.id(), rollbackUsers, since, radius, center), delay, TimeUnit.SECONDS);
    }

    private void run(Plugin coreProtect, String arenaId, List<String> users, long since, int radius, Location center) {
        try {
            Object api = coreProtect.getClass().getMethod("getAPI").invoke(coreProtect);
            if (api == null || !Boolean.TRUE.equals(api.getClass().getMethod("isEnabled").invoke(api))) {
                plugin.getLogger().warning("Арена " + arenaId + ": API CoreProtect выключен, откат пропущен.");
                return;
            }
            int seconds = (int) Math.min(Integer.MAX_VALUE, (System.currentTimeMillis() - since) / 1000L + 1L);
            Method rollback = api.getClass().getMethod("performRollback", int.class, List.class, List.class,
                    List.class, List.class, List.class, int.class, Location.class);
            rollback.invoke(api, seconds, users, null, null, null, null, radius, center);
            plugin.getLogger().info("Арена " + arenaId + ": запрошен откат CoreProtect (" + seconds + " с, радиус " + radius + ").");
        } catch (Throwable t) {
            plugin.getLogger().warning("Арена " + arenaId + ": откат через CoreProtect не удался: " + t);
        }
    }
}
