package com.playerboss.data;

import com.playerboss.config.PlayerBossConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public class PlayerBossSavedData extends SavedData {
    private static final String DATA_NAME = "playerboss_data";
    public static final UUID MAX_HEALTH_MODIFIER_UUID = UUID.fromString("9e7d12f4-4c6e-4b3a-8b91-7a5e2f8c3101");
    private static final int BUFF_DURATION_TICKS = 400; // 20 seconds, refreshed every 10 ticks
    private static final int BUFF_REFRESH_THRESHOLD = 220;

    private final Map<UUID, BossEntry> bosses = new LinkedHashMap<>();

    public static PlayerBossSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                PlayerBossSavedData::load,
                PlayerBossSavedData::new,
                DATA_NAME
        );
    }

    public static PlayerBossSavedData load(CompoundTag tag) {
        PlayerBossSavedData data = new PlayerBossSavedData();
        ListTag list = tag.getList("Bosses", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            BossEntry entry = BossEntry.fromTag(list.getCompound(i));
            data.bosses.put(entry.getPlayerId(), entry);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (BossEntry entry : bosses.values()) {
            list.add(entry.toTag());
        }
        tag.put("Bosses", list);
        return tag;
    }

    public boolean isBoss(UUID playerId) {
        return bosses.containsKey(playerId);
    }

    @Nullable
    public BossEntry getBoss(UUID playerId) {
        return bosses.get(playerId);
    }

    public Collection<BossEntry> getAllBosses() {
        return Collections.unmodifiableCollection(bosses.values());
    }

    public BossEntry setBoss(ServerPlayer player, String bossName, BossEvent.BossBarColor color, boolean announce) {
        UUID id = player.getUUID();
        BossEntry existing = bosses.get(id);
        BossEntry entry;
        if (existing != null) {
            existing.setBossName(bossName);
            existing.setColor(color);
            existing.setPhase(1);
            entry = existing;
        } else {
            entry = new BossEntry(id, bossName, color, 1);
            bosses.put(id, entry);
        }

        applyBossMaxHealth(player, true);
        ensureBossBuffs(player);
        syncBossBar(player, entry);
        setDirty();

        if (announce && PlayerBossConfig.ENABLE_SUMMON_EFFECTS.get()) {
            playSummonEffects(player, entry);
        }
        return entry;
    }

    public boolean clearBoss(MinecraftServer server, UUID playerId, @Nullable ServerPlayer onlinePlayer, boolean resetPlayer) {
        BossEntry removed = bosses.remove(playerId);
        if (removed == null) {
            return false;
        }
        removed.disposeBossEvent();
        if (onlinePlayer != null && resetPlayer) {
            removeBossMaxHealth(onlinePlayer);
            removeBossBuffs(onlinePlayer);
        }
        setDirty();
        return true;
    }

    public boolean setBossName(ServerPlayer player, String newName) {
        BossEntry entry = bosses.get(player.getUUID());
        if (entry == null) {
            return false;
        }
        entry.setBossName(newName);
        syncBossBar(player, entry);
        setDirty();
        return true;
    }

    public boolean setBossColor(ServerPlayer player, BossEvent.BossBarColor newColor) {
        BossEntry entry = bosses.get(player.getUUID());
        if (entry == null) {
            return false;
        }
        entry.setColor(newColor);
        syncBossBar(player, entry);
        setDirty();
        return true;
    }

    public boolean setBossPhase(ServerPlayer player, int newPhase, boolean announce) {
        BossEntry entry = bosses.get(player.getUUID());
        if (entry == null) {
            return false;
        }
        entry.setPhase(Math.max(1, newPhase));
        syncBossBar(player, entry);
        setDirty();
        if (announce && entry.getPhase() >= 2 && PlayerBossConfig.ENABLE_PHASE_EFFECTS.get()) {
            playPhaseTransitionEffects(player, entry);
        }
        return true;
    }

    public void advancePhaseOnTotem(ServerPlayer player) {
        BossEntry entry = bosses.get(player.getUUID());
        if (entry == null) {
            return;
        }
        entry.setPhase(entry.getPhase() + 1);

        // Clear any harmful effects, ensure max health & boss buffs, and fully restore HP.
        player.removeAllEffects();
        applyBossMaxHealth(player, true);
        ensureBossBuffs(player);
        player.setHealth(player.getMaxHealth());
        player.invulnerableTime = PlayerBossConfig.PHASE_INVULNERABLE_TICKS.get();

        // Trigger vanilla Totem pop animation on the boss player's screen.
        player.level().broadcastEntityEvent(player, (byte) 35);

        syncBossBar(player, entry);
        setDirty();

        if (PlayerBossConfig.ENABLE_PHASE_EFFECTS.get()) {
            playPhaseTransitionEffects(player, entry);
        }
    }

    public void handleBossDefeat(ServerPlayer player) {
        BossEntry entry = bosses.get(player.getUUID());
        if (entry == null) {
            return;
        }
        String bossName = entry.getBossName();

        if (PlayerBossConfig.ENABLE_DEFEAT_EFFECTS.get()) {
            playDefeatEffects(player, bossName);
        }

        // Remove boss status immediately so boss bar vanishes and respawned player returns to 20 HP.
        clearBoss(player.server, player.getUUID(), player, true);
    }

    public void syncBossBar(ServerPlayer bossPlayer, BossEntry entry) {
        ServerBossEvent bar = entry.getOrCreateBossEvent();
        bar.setName(entry.getDisplayTitle());
        bar.setColor(entry.getColor());
        float progress = bossPlayer.getMaxHealth() > 0.0F
                ? Mth.clamp(bossPlayer.getHealth() / bossPlayer.getMaxHealth(), 0.0F, 1.0F)
                : 0.0F;
        bar.setProgress(progress);

        MinecraftServer server = bossPlayer.server;
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (!bar.getPlayers().contains(viewer)) {
                bar.addPlayer(viewer);
            }
        }
    }

    public void syncProgressOnly(ServerPlayer bossPlayer, BossEntry entry) {
        ServerBossEvent bar = entry.getOrCreateBossEvent();
        float progress = bossPlayer.getMaxHealth() > 0.0F
                ? Mth.clamp(bossPlayer.getHealth() / bossPlayer.getMaxHealth(), 0.0F, 1.0F)
                : 0.0F;
        bar.setProgress(progress);
    }

    public void onPlayerLogin(ServerPlayer joinedPlayer) {
        for (BossEntry entry : bosses.values()) {
            ServerBossEvent bar = entry.getOrCreateBossEvent();
            if (!bar.getPlayers().contains(joinedPlayer)) {
                bar.addPlayer(joinedPlayer);
            }
        }

        BossEntry ownEntry = bosses.get(joinedPlayer.getUUID());
        if (ownEntry != null) {
            applyBossMaxHealth(joinedPlayer, false);
            ensureBossBuffs(joinedPlayer);
            syncBossBar(joinedPlayer, ownEntry);
        }
    }

    public void disposeAllBossBars() {
        for (BossEntry entry : bosses.values()) {
            entry.disposeBossEvent();
        }
    }

    public void applyBossMaxHealth(ServerPlayer player, boolean healToFull) {
        AttributeInstance attr = player.getAttribute(Attributes.MAX_HEALTH);
        if (attr == null) {
            return;
        }
        double targetMax = PlayerBossConfig.MAX_HEALTH.get();
        double desiredBonus = targetMax - attr.getBaseValue();

        AttributeModifier existing = attr.getModifier(MAX_HEALTH_MODIFIER_UUID);
        if (existing == null || Math.abs(existing.getAmount() - desiredBonus) > 0.001) {
            if (existing != null) {
                attr.removeModifier(MAX_HEALTH_MODIFIER_UUID);
            }
            attr.addPermanentModifier(new AttributeModifier(
                    MAX_HEALTH_MODIFIER_UUID,
                    "PlayerBossMaxHealth",
                    desiredBonus,
                    AttributeModifier.Operation.ADDITION
            ));
        }

        if (healToFull) {
            player.setHealth(player.getMaxHealth());
        }
    }

    public void removeBossMaxHealth(ServerPlayer player) {
        AttributeInstance attr = player.getAttribute(Attributes.MAX_HEALTH);
        if (attr != null) {
            attr.removeModifier(MAX_HEALTH_MODIFIER_UUID);
        }
        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }

    public void ensureBossBuffs(ServerPlayer player) {
        applyBuffIfConfigured(player, MobEffects.MOVEMENT_SPEED, PlayerBossConfig.SPEED_LEVEL.get());
        applyBuffIfConfigured(player, MobEffects.DIG_SPEED, PlayerBossConfig.HASTE_LEVEL.get());
        applyBuffIfConfigured(player, MobEffects.DAMAGE_BOOST, PlayerBossConfig.STRENGTH_LEVEL.get());
        applyBuffIfConfigured(player, MobEffects.JUMP, PlayerBossConfig.JUMP_BOOST_LEVEL.get());
        applyBuffIfConfigured(player, MobEffects.DAMAGE_RESISTANCE, PlayerBossConfig.RESISTANCE_LEVEL.get());
    }

    private void applyBuffIfConfigured(ServerPlayer player, MobEffect effect, int level) {
        if (level <= 0) {
            return;
        }
        int amplifier = level - 1;
        MobEffectInstance current = player.getEffect(effect);
        // Do not overwrite stronger temporary effects (e.g. potions/golden apples).
        if (current != null && current.getAmplifier() > amplifier) {
            return;
        }
        if (current == null || current.getAmplifier() < amplifier || current.getDuration() < BUFF_REFRESH_THRESHOLD) {
            boolean showParticles = PlayerBossConfig.SHOW_BUFF_PARTICLES.get();
            boolean showIcon = PlayerBossConfig.SHOW_BUFF_ICONS.get();
            player.addEffect(new MobEffectInstance(effect, BUFF_DURATION_TICKS, amplifier, false, showParticles, showIcon));
        }
    }

    public void removeBossBuffs(ServerPlayer player) {
        if (PlayerBossConfig.SPEED_LEVEL.get() > 0) player.removeEffect(MobEffects.MOVEMENT_SPEED);
        if (PlayerBossConfig.HASTE_LEVEL.get() > 0) player.removeEffect(MobEffects.DIG_SPEED);
        if (PlayerBossConfig.STRENGTH_LEVEL.get() > 0) player.removeEffect(MobEffects.DAMAGE_BOOST);
        if (PlayerBossConfig.JUMP_BOOST_LEVEL.get() > 0) player.removeEffect(MobEffects.JUMP);
        if (PlayerBossConfig.RESISTANCE_LEVEL.get() > 0) player.removeEffect(MobEffects.DAMAGE_RESISTANCE);
    }

    private void playSummonEffects(ServerPlayer bossPlayer, BossEntry entry) {
        MinecraftServer server = bossPlayer.server;
        ServerLevel level = bossPlayer.serverLevel();

        Component title = Component.literal(entry.getBossName()).withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
        String customSubtitle = PlayerBossConfig.BOSS_SUMMON_SUBTITLE.get();
        Component subtitle = (customSubtitle != null && !customSubtitle.isBlank())
                ? Component.literal(customSubtitle).withStyle(ChatFormatting.GOLD)
                : Component.translatableWithFallback("playerboss.summon.subtitle", "最強のラスボスが降臨した！").withStyle(ChatFormatting.GOLD);
        broadcastTitle(server, title, subtitle, 10, 60, 20);
        broadcastSound(server, SoundEvents.WITHER_SPAWN, 0.85F, 1.0F);

        spawnVisualLightning(level, bossPlayer.getX(), bossPlayer.getY(), bossPlayer.getZ());
        level.sendParticles(ParticleTypes.FLAME, bossPlayer.getX(), bossPlayer.getY() + 1.0, bossPlayer.getZ(), 60, 1.2, 1.2, 1.2, 0.08);
        level.sendParticles(ParticleTypes.END_ROD, bossPlayer.getX(), bossPlayer.getY() + 1.0, bossPlayer.getZ(), 40, 1.0, 1.5, 1.0, 0.05);
    }

    private void playPhaseTransitionEffects(ServerPlayer bossPlayer, BossEntry entry) {
        MinecraftServer server = bossPlayer.server;
        ServerLevel level = bossPlayer.serverLevel();

        Component title = BossEntry.formatPhaseComponent(entry.getPhase()).withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD);
        Component subtitle = Component.literal(entry.getBossName()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        broadcastTitle(server, title, subtitle, 10, 60, 20);
        broadcastSound(server, SoundEvents.ENDER_DRAGON_GROWL, 1.0F, 0.9F);
        broadcastSound(server, SoundEvents.TOTEM_USE, 0.75F, 1.0F);

        spawnVisualLightning(level, bossPlayer.getX(), bossPlayer.getY(), bossPlayer.getZ());
        level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, bossPlayer.getX(), bossPlayer.getY() + 1.0, bossPlayer.getZ(), 80, 1.2, 1.2, 1.2, 0.25);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, bossPlayer.getX(), bossPlayer.getY() + 1.0, bossPlayer.getZ(), 50, 1.0, 1.2, 1.0, 0.08);
    }

    private void playDefeatEffects(ServerPlayer bossPlayer, String bossName) {
        MinecraftServer server = bossPlayer.server;
        ServerLevel level = bossPlayer.serverLevel();

        String customTitle = PlayerBossConfig.BOSS_DEFEAT_TITLE.get();
        Component title = (customTitle != null && !customTitle.isBlank())
                ? Component.literal(customTitle).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                : Component.translatableWithFallback("playerboss.defeat.title", "ボス撃破！").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);

        String customSubtitle = PlayerBossConfig.BOSS_DEFEAT_SUBTITLE_FORMAT.get();
        Component subtitle = (customSubtitle != null && !customSubtitle.isBlank())
                ? Component.literal(customSubtitle.replace("%s", bossName)).withStyle(ChatFormatting.YELLOW)
                : Component.translatableWithFallback("playerboss.defeat.subtitle", bossName + " を討伐した", bossName).withStyle(ChatFormatting.YELLOW);

        broadcastTitle(server, title, subtitle, 10, 70, 20);
        broadcastSound(server, SoundEvents.ENDER_DRAGON_DEATH, 0.7F, 1.0F);
        broadcastSound(server, SoundEvents.GENERIC_EXPLODE, 1.0F, 0.85F);

        spawnVisualLightning(level, bossPlayer.getX(), bossPlayer.getY(), bossPlayer.getZ());
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, bossPlayer.getX(), bossPlayer.getY() + 1.0, bossPlayer.getZ(), 4, 1.2, 1.0, 1.2, 0.0);
        level.sendParticles(ParticleTypes.FIREWORK, bossPlayer.getX(), bossPlayer.getY() + 1.2, bossPlayer.getZ(), 60, 1.5, 1.5, 1.5, 0.15);
    }

    private void broadcastTitle(MinecraftServer server, Component title, Component subtitle, int fadeIn, int stay, int fadeOut) {
        ClientboundSetTitlesAnimationPacket anim = new ClientboundSetTitlesAnimationPacket(fadeIn, stay, fadeOut);
        ClientboundSetTitleTextPacket titlePacket = new ClientboundSetTitleTextPacket(title);
        ClientboundSetSubtitleTextPacket subtitlePacket = new ClientboundSetSubtitleTextPacket(subtitle);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            player.connection.send(anim);
            player.connection.send(subtitlePacket);
            player.connection.send(titlePacket);
        }
    }

    private void broadcastSound(MinecraftServer server, SoundEvent sound, float volume, float pitch) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            player.playNotifySound(sound, SoundSource.MASTER, volume, pitch);
        }
    }

    private void spawnVisualLightning(ServerLevel level, double x, double y, double z) {
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(x, y, z);
            bolt.setVisualOnly(true);
            level.addFreshEntity(bolt);
        }
    }
}
