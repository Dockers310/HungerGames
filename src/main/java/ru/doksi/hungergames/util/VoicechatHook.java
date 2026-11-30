package ru.doksi.hungergames.util;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import org.bukkit.entity.Player;
import ru.doksi.hungergames.HungerGamesPlugin;

/**
 * Мут голоса для обычных игроков в режиме наблюдения (/hg spectator).
 * Класс загружается только если на сервере установлен simple-voice-chat (см. HungerGamesPlugin#onEnable).
 */
public final class VoicechatHook implements VoicechatPlugin {
    private final HungerGamesPlugin plugin;

    public VoicechatHook(HungerGamesPlugin plugin) {
        this.plugin = plugin;
    }

    /** @return true, если сервис simple-voice-chat найден и плагин зарегистрирован */
    public boolean register() {
        BukkitVoicechatService service = plugin.getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (service == null) return false;
        service.registerPlugin(this);
        return true;
    }

    @Override
    public String getPluginId() {
        return "hungergames";
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(MicrophonePacketEvent.class, this::onMicrophone);
    }

    private void onMicrophone(MicrophonePacketEvent event) {
        VoicechatConnection sender = event.getSenderConnection();
        if (sender == null) return;
        if (!(sender.getPlayer().getPlayer() instanceof Player player)) return;
        // Вызывается из потока голосового сервера: проверяется только потокобезопасное множество.
        if (plugin.getGameManager() != null && plugin.getGameManager().isRestrictedSpectator(player.getUniqueId())) {
            event.cancel();
        }
    }
}
