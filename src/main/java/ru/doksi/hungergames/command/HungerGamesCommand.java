package ru.doksi.hungergames.command;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import ru.doksi.hungergames.HungerGamesPlugin;
import ru.doksi.hungergames.arena.Arena;
import ru.doksi.hungergames.arena.BorderMode;
import ru.doksi.hungergames.game.GameManager;

import java.util.*;

public final class HungerGamesCommand implements CommandExecutor, TabCompleter {
    private final HungerGamesPlugin plugin;
    public HungerGamesCommand(HungerGamesPlugin plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) { sender.sendMessage("Команда доступна только игроку."); return true; }

        if (args.length > 0 && (args[0].equalsIgnoreCase("join"))) {
            if (plugin.getGameManager().findPlayerArena(player.getUniqueId()).isPresent()) {
                plugin.send(player, "already-in-other-arena");
                return true;
            }
            if (args.length < 2) {
                Arena arena = plugin.getGameManager().findJoinableArena();
                if (arena == null) {
                    plugin.send(player, "no-open-arenas");
                    return true;
                }
                plugin.getGameManager().join(player, arena);
                return true;
            }
            Arena arena = plugin.getArenaManager().get(args[1]);
            if (arena == null) { plugin.send(player, "unknown-arena", "arena", args[1]); return true; }
            plugin.getGameManager().join(player, arena);
            return true;
        }
        if (args.length > 0 && (args[0].equalsIgnoreCase("leave"))) {
            plugin.getGameManager().leave(player);
            return true;
        }
        if (args.length > 0 && (args[0].equalsIgnoreCase("spec") || args[0].equalsIgnoreCase("spectator"))) {
            handleSpectator(player, args);
            return true;
        }

        if (!plugin.getAccessManager().hasAccess(player)) { return true; }
        if (args.length == 0) { plugin.getGuiManager().openMain(player); return true; }
        return handleAdmin(player, args);
    }

    private boolean isJoinCommand(String value) {
        return value.equalsIgnoreCase("join");
    }

    private boolean isLeaveCommand(String value) {
        return value.equalsIgnoreCase("leave");
    }

    private boolean handleAdmin(Player player, String[] args) {
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "gui" -> plugin.getGuiManager().openMain(player);
            case "arena" -> handleArena(player, args);
            case "point1" -> setPoint(player, 1, args);
            case "point2" -> setPoint(player, 2, args);
            case "lobby" -> setLobby(player);
            case "spawn" -> handleSpawn(player, args);
            case "collect" -> handleCollect(player, args);
            case "participant", "participants" -> handleParticipant(player, args);
            case "observe", "watch" -> observe(player);
            case "results" -> openResults(player);
            case "chest" -> handleChest(player, args);
            case "final" -> handleFinal(player, args);
            case "start" -> start(player);
            case "stop" -> stop(player);
            case "time" -> handleTime(player, args);
            case "border" -> handleBorder(player, args);
            case "access" -> handleAccess(player, args);
            case "reload" -> { plugin.reloadPluginData(); plugin.send(player, "config-reloaded"); }
            default -> { }
        }
        return true;
    }

    /** /hg spec [arena] — доступно всем: наблюдение за идущей игрой без чата, голоса и команд. */
    private void handleSpectator(Player player, String[] args) {
        Arena arena = plugin.getGameManager().findObservableArena(args.length >= 2 ? args[1] : null);
        if (arena == null) { plugin.send(player, "observe-not-running"); return; }
        boolean restricted = !plugin.getAccessManager().hasAccess(player);
        plugin.getGameManager().observe(player, arena, true, restricted);
    }

    private void handleFinal(Player p, String[] args) {
        Arena arena = selected(p); if (arena == null) return;
        String op = args.length < 2 ? "" : args[1].toLowerCase(Locale.ROOT);
        switch (op) {
            case "tool" -> { p.getInventory().addItem(plugin.getFinalSelectionWand()); plugin.send(p, "final-wand-given"); }
            case "marker" -> { p.getInventory().addItem(plugin.getFinalSpawnWand()); plugin.send(p, "final-spawn-wand-given"); }
            case "pos1", "pos2" -> {
                if (!p.getWorld().getUID().equals(arena.worldUid())) { plugin.send(p, "final-wrong-world"); return; }
                if (args.length >= 3 && args[2].equalsIgnoreCase("remove")) {
                    if (op.equals("pos1")) arena.setFinalPos1(null); else arena.setFinalPos2(null);
                    plugin.send(p, "final-" + op.replace("pos", "point") + "-removed");
                } else {
                    org.bukkit.Location loc = p.getLocation();
                    if (op.equals("pos1")) arena.setFinalPos1(loc); else arena.setFinalPos2(loc);
                    plugin.send(p, "final-" + op.replace("pos", "point") + "-set", "x", loc.getBlockX(), "y", loc.getBlockY(), "z", loc.getBlockZ());
                }
                plugin.getArenaManager().save();
            }
            case "spawn" -> {
                if (!p.getWorld().getUID().equals(arena.worldUid()) || !arena.insideOuter(p.getLocation(), 1.0)) { plugin.send(p, "final-spawn-outside"); return; }
                arena.addFinalSpawn(p.getLocation());
                plugin.getArenaManager().save();
                plugin.send(p, "final-spawn-added", "count", arena.finalSpawns().size());
            }
            case "players", "countdown" -> {
                int value;
                try { value = Integer.parseInt(args.length >= 3 ? args[2] : ""); }
                catch (NumberFormatException ex) { plugin.send(p, "invalid-number"); return; }
                if (op.equals("players")) arena.settings().finalBattlePlayers = Math.max(2, value);
                else arena.settings().finalBattleCountdownSeconds = Math.max(0, value);
                plugin.getArenaManager().save();
                plugin.getGuiManager().openFinal(p, arena);
            }
            case "clearspawns" -> { arena.clearFinalSpawns(); plugin.getArenaManager().save(); plugin.send(p, "final-spawns-cleared"); }
            case "on", "off" -> { arena.settings().finalBattleEnabled = op.equals("on"); plugin.getArenaManager().save(); plugin.send(p, op.equals("on") ? "final-enabled" : "final-disabled"); }
            default -> plugin.getGuiManager().openFinal(p, arena);
        }
    }

    private Arena selected(Player player) {
        Arena arena = plugin.getArenaManager().get(plugin.getSelectedArena(player.getUniqueId()));
        if (arena == null) plugin.send(player, "not-selected");
        return arena;
    }

    private void handleArena(Player player, String[] args) {
        if (args.length < 2) { plugin.getGuiManager().openArenaList(player); return; }
        String op = args[1].toLowerCase(Locale.ROOT);
        if (op.equals("create")) {
            if (args.length < 3) return;
            Arena arena = plugin.getArenaManager().create(args[2], player.getWorld());
            if (arena == null) { plugin.send(player, "arena-exists"); return; }
            plugin.selectArena(player.getUniqueId(), arena.id()); plugin.send(player, "arena-created", "arena", arena.id());
        } else if (op.equals("delete")) {
            if (args.length < 3) return;
            Arena arena = plugin.getArenaManager().get(args[2]); if (arena == null) { plugin.send(player, "unknown-arena", "arena", args[2]); return; }
            // Арену с идущей игрой удалять нельзя: участники остались бы без вещей и без матча.
            if (plugin.getGameManager().deleteArena(arena)) plugin.send(player, "arena-deleted", "arena", arena.id());
            else plugin.send(player, "arena-busy", "arena", arena.id());
        } else if (op.equals("select")) {
            if (args.length < 3) return;
            Arena arena = plugin.getArenaManager().get(args[2]); if (arena == null) { plugin.send(player, "unknown-arena", "arena", args[2]); return; }
            plugin.selectArena(player.getUniqueId(), arena.id()); plugin.send(player, "arena-selected", "arena", arena.id());
        } else plugin.getGuiManager().openArenaList(player);
    }

    private void setPoint(Player p, int point, String[] args) {
        Arena arena = selected(p); if (arena == null) return;
        if (args.length >= 2 && args[1].equalsIgnoreCase("remove")) {
            if (point == 1) arena.setPos1(null); else arena.setPos2(null);
            arena.prepareShrink();
            plugin.getArenaManager().save();
            plugin.send(p, point == 1 ? "point1-removed" : "point2-removed");
            return;
        }
        org.bukkit.Location loc = parseLocation(p, args, 1); if (loc == null) return;
        if (point == 1) { arena.setPos1(loc); plugin.send(p, "point1-set", "x", loc.getBlockX(), "y", loc.getBlockY(), "z", loc.getBlockZ()); }
        else { arena.setPos2(loc); plugin.send(p, "point2-set", "x", loc.getBlockX(), "y", loc.getBlockY(), "z", loc.getBlockZ()); }
        arena.prepareShrink(); plugin.getArenaManager().save();
    }

    private org.bukkit.Location parseLocation(Player p, String[] args, int index) {
        if (args.length < index + 3) return p.getLocation().clone();
        try { return new org.bukkit.Location(p.getWorld(), Double.parseDouble(args[index]), Double.parseDouble(args[index+1]), Double.parseDouble(args[index+2]), p.getLocation().getYaw(), p.getLocation().getPitch()); }
        catch (NumberFormatException e) { plugin.send(p, "invalid-coordinate"); return null; }
    }

    private void setLobby(Player p) { Arena arena = selected(p); if (arena == null) return; arena.setLobby(p.getLocation()); plugin.getArenaManager().save(); plugin.send(p, "lobby-set"); }

    private void handleSpawn(Player p, String[] args) {
        Arena arena = selected(p); if (arena == null) return;
        if (args.length < 2 || args[1].equalsIgnoreCase("add")) {
            arena.addSpawn(p.getLocation()); plugin.getArenaManager().save(); plugin.send(p, "spawn-added", "count", arena.spawns().size());
        } else if (args[1].equalsIgnoreCase("remove")) {
            if (args.length < 3) { plugin.send(p, "usage-spawn-remove"); return; }
            try {
                int index = Integer.parseInt(args[2]) - 1;
                if (!arena.removeSpawn(index)) { plugin.send(p, "spawn-index-invalid"); return; }
                plugin.getArenaManager().save();
                plugin.send(p, "spawn-removed-index", "index", index + 1);
            } catch (NumberFormatException ex) { plugin.send(p, "invalid-number"); }
        } else if (args[1].equalsIgnoreCase("tool")) {
            p.getInventory().addItem(plugin.getSpawnWand());
            plugin.send(p, "spawn-wand-given");
        }
    }

    private void handleCollect(Player p, String[] args) {
        Arena arena = selected(p); if (arena == null) return;
        if (args.length < 2 || args[1].equalsIgnoreCase("open")) { arena.setCollecting(true); plugin.send(p, "collecting-opened"); }
        else if (args[1].equalsIgnoreCase("close")) { arena.setCollecting(false); plugin.send(p, "collecting-closed"); }
        plugin.getArenaManager().save();
    }

    private void handleParticipant(Player p, String[] args) {
        Arena arena = selected(p);
        if (arena == null) return;
        if (args.length < 2) { plugin.getGuiManager().openParticipants(p, arena); return; }
        String op = args[1].toLowerCase(Locale.ROOT);
        if (op.equals("add")) {
            if (args.length < 3) { plugin.send(p, "usage-participant-add"); return; }
            org.bukkit.OfflinePlayer target = Bukkit.getOfflinePlayer(args[2]);
            String targetName = target.getName() == null ? args[2] : target.getName();
            switch (plugin.getGameManager().addParticipant(arena, target.getUniqueId())) {
                case OK -> plugin.send(p, "participant-added", "player", targetName);
                case LOCKED -> plugin.send(p, "participants-locked");
                case ALREADY -> plugin.send(p, "already-participant-target", "player", args[2]);
                case IN_OTHER_ARENA -> plugin.send(p, "target-in-other-arena", "player", targetName);
                case NO_SLOT -> plugin.send(p, "no-spawn-slots");
                default -> plugin.send(p, "join-full");
            }
        } else if (op.equals("remove")) {
            if (args.length < 3) { plugin.send(p, "usage-participant-remove"); return; }
            org.bukkit.OfflinePlayer target = Bukkit.getOfflinePlayer(args[2]);
            GameManager.ParticipantChange result = plugin.getGameManager().removeParticipant(arena, target.getUniqueId());
            if (result == GameManager.ParticipantChange.OK) plugin.send(p, "participant-removed", "player", target.getName() == null ? args[2] : target.getName());
            else if (result == GameManager.ParticipantChange.LOCKED) plugin.send(p, "participants-locked");
            else plugin.send(p, "not-participant-target", "player", args[2]);
        } else {
            plugin.getGuiManager().openParticipants(p, arena);
        }
    }

    private void openParticipants(Player p) { Arena arena = selected(p); if (arena != null) plugin.getGuiManager().openParticipants(p, arena); }
    private void openResults(Player p) { Arena arena = selected(p); if (arena != null) plugin.getGuiManager().openResults(p, arena); }
    private void observe(Player p) { Arena arena = selected(p); if (arena != null) plugin.getGuiManager().openObserveMenu(p, arena); }

    private void handleChest(Player p, String[] args) {
        Arena arena = selected(p); if (arena == null) return;
        String op = args.length < 2 ? "" : args[1].toLowerCase(Locale.ROOT);
        if (op.equals("type") && args.length >= 3) {
            Block block = p.getTargetBlockExact(6); if (block == null || !plugin.getChestManager().isLootContainer(block)) { plugin.send(p, "chest-not-found"); return; }
            if (plugin.getChestManager().template(args[2]) == null) { plugin.send(p, "template-not-found", "type", args[2]); return; }
            if (plugin.getChestManager().setContainer(arena, block, args[2])) plugin.send(p, "chest-assigned", "type", args[2]);
            else plugin.send(p, "container-outside-arena");
        } else if (op.equals("remove")) {
            Block block = p.getTargetBlockExact(6); if (block == null) { plugin.send(p, "chest-not-found"); return; }
            plugin.getChestManager().removeChest(arena, block); plugin.send(p, "chest-unassigned");
        } else if (op.equals("template") && args.length >= 3) {
            if (plugin.getChestManager().template(args[2]) == null) { plugin.send(p, "template-not-found", "type", args[2]); return; }
            plugin.getGuiManager().openTemplate(p, plugin.getChestManager().template(args[2]));
        } else if (op.equals("assign")) {
            plugin.getGuiManager().startBulkAssign(p, arena);
        } else plugin.getGuiManager().openArenaLoot(p, arena);
    }

    private void start(Player p) {
        Arena arena = selected(p); if (arena == null) return;
        if (arena.collecting()) { plugin.send(p, "close-collect-first"); return; }
        if (arena.participants().size() < arena.startMinPlayers()) { plugin.send(p, "minimum-not-reached", "min", arena.startMinPlayers()); return; }
        if (arena.spawns().isEmpty()) { plugin.send(p, "no-spawns"); return; }
        if (!plugin.getGameManager().start(arena)) plugin.send(p, "game-already-running");
    }
    private void stop(Player p) { Arena arena = selected(p); if (arena != null) plugin.getGameManager().stop(arena, true); }

    private void handleTime(Player p, String[] args) {
        Arena arena = selected(p); if (arena == null || args.length < 3) { if (arena != null) plugin.getGuiManager().openTimeSettings(p, arena); return; }
        String key = args[1].toLowerCase(Locale.ROOT);
        try { long value = Long.parseLong(args[2]);
            if (key.equals("protection")) arena.settings().protectionSeconds = Math.max(0, value);
            else if (key.equals("chests")) arena.settings().chestRefillSeconds = Math.max(0, value);
            else if (key.equals("shrink")) arena.settings().shrinkStageDurationSeconds = Math.max(1, value);
            else if (key.equals("shrink-start")) arena.settings().shrinkStartDelaySeconds = Math.max(0, value);
            else if (key.equals("countdown")) arena.settings().countdownSeconds = (int) Math.max(1L, value);
            else if (key.equals("border-change")) arena.settings().borderChangeAfterSeconds = Math.max(0L, value);
            else if (key.equals("border-transition")) arena.settings().borderChangeTransitionSeconds = Math.max(0L, value);
            else { plugin.getGuiManager().openTimeSettings(p, arena); return; }
            plugin.getArenaManager().save();
        } catch (NumberFormatException e) { plugin.send(p, "invalid-number"); }
    }

    private void handleBorder(Player p, String[] args) {
        Arena arena = selected(p);
        if (arena == null) return;
        if (args.length < 2) {
            arena.setBorderMode(arena.settings().borderMode.next());
        } else {
            String mode = args[1].toLowerCase(Locale.ROOT);
            if (mode.equals("damage") || mode.equals("hard")) {
                arena.setBorderMode(BorderMode.DAMAGE);
            } else if (mode.equals("soft") || mode.equals("teleport")) {
                arena.setBorderMode(BorderMode.SOFT_TELEPORT);
            } else if (mode.equals("changing") || mode.equals("change")) {
                arena.setBorderMode(BorderMode.CHANGING);
            } else {
                return;
            }
        }
        plugin.getArenaManager().save();
        plugin.getGuiManager().openTimeSettings(p, arena);
    }

    private void handleAccess(Player p, String[] args) {
        if (args.length < 2) { plugin.getGuiManager().openAccess(p); return; }
        String op = args[1].toLowerCase(Locale.ROOT);
        if (op.equals("add")) {
            if (args.length < 3) return;
            if (!plugin.getAccessManager().add(args[2])) { plugin.send(p, "access-add-failed", "player", args[2]); return; }
            plugin.send(p, "access-added", "player", args[2]);
        } else if (op.equals("remove")) {
            if (args.length < 3) return;
            boolean removed = plugin.getAccessManager().remove(args[2]);
            // Доступ по нику задаётся в config.yml и командой не снимается.
            if (plugin.getAccessManager().isCreatorName(args[2])) { plugin.send(p, "access-by-name", "player", args[2]); return; }
            if (!removed) { plugin.send(p, "access-remove-failed", "player", args[2]); return; }
            plugin.send(p, "access-removed", "player", args[2]);
        } else if (op.equals("list")) plugin.getGuiManager().openAccess(p);
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player player)) return Collections.emptyList();
        boolean access = plugin.getAccessManager().hasAccess(player);

        if (args.length == 1) {
            List<String> result = new ArrayList<>();
            Collections.addAll(result, "join", "leave", "spec", "spectator");
            if (access) {
                Collections.addAll(result, "gui", "arena", "point1", "point2", "lobby", "spawn", "collect", "participant",
                        "observe", "results", "chest", "final", "start", "stop", "time", "border", "access", "reload");
            }
            return filter(result, args[0]);
        }

        if (args.length == 2 && (args[0].equalsIgnoreCase("spec") || args[0].equalsIgnoreCase("spectator"))) {
            List<String> names = new ArrayList<>();
            for (Arena arena : plugin.getArenaManager().all()) if (arena.state() != ru.doksi.hungergames.arena.ArenaState.WAITING) names.add(arena.id());
            return filter(names, args[1]);
        }

        if (args.length >= 2 && isJoinCommand(args[0])) {
            List<String> arenas = new ArrayList<>();
            for (Arena arena : plugin.getArenaManager().all()) {
                if (arena.state() == ru.doksi.hungergames.arena.ArenaState.WAITING && arena.collecting()
                        && arena.spawns().size() > arena.participants().size()
                        && arena.participants().size() < arena.maxPlayers()) {
                    arenas.add(arena.id());
                }
            }
            return filter(arenas, args[args.length - 1]);
        }

        if (!access) return Collections.emptyList();

        String sub = args[0].toLowerCase(Locale.ROOT);
        String last = args[args.length - 1];
        if (args.length == 2) {
            switch (sub) {
                case "arena" -> { return filter(Arrays.asList("create", "delete", "select", "list"), last); }
                case "collect" -> { return filter(Arrays.asList("open", "close"), last); }
                case "access" -> { return filter(Arrays.asList("add", "remove", "list"), last); }
                case "spawn" -> { return filter(Arrays.asList("add", "remove", "tool"), last); }
                case "participant", "participants" -> { return filter(Arrays.asList("add", "remove"), last); }
                case "chest" -> { return filter(Arrays.asList("type", "remove", "template", "assign"), last); }
                case "final" -> { return filter(Arrays.asList("tool", "marker", "pos1", "pos2", "spawn", "clearspawns", "on", "off", "players", "countdown"), last); }
                case "time" -> { return filter(Arrays.asList("protection", "chests", "shrink", "shrink-start", "countdown", "border-change", "border-transition"), last); }
                case "border" -> { return filter(Arrays.asList("damage", "soft", "changing"), last); }
                default -> { }
            }
        }
        return Collections.emptyList();
    }

    private List<String> filter(Collection<String> values, String prefix) {
        String p = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        return values.stream().filter(v -> v.toLowerCase(Locale.ROOT).startsWith(p)).toList();
    }
}
