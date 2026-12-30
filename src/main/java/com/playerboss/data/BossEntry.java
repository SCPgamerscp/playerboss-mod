package com.playerboss.data;

import com.playerboss.config.PlayerBossConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;

import java.util.UUID;

public class BossEntry {
    private static final String[] KANJI_DIGITS = {
            "", "一", "二", "三", "四", "五", "六", "七", "八", "九"
    };

    private final UUID playerId;
    private String bossName;
    private BossEvent.BossBarColor color;
    private int phase;
    private transient ServerBossEvent bossEvent;

    public BossEntry(UUID playerId, String bossName, BossEvent.BossBarColor color, int phase) {
        this.playerId = playerId;
        this.bossName = bossName;
        this.color = color;
        this.phase = Math.max(1, phase);
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public String getBossName() {
        return bossName;
    }

    public void setBossName(String bossName) {
        this.bossName = bossName;
        updateBossBarMeta();
    }

    public BossEvent.BossBarColor getColor() {
        return color;
    }

    public void setColor(BossEvent.BossBarColor color) {
        this.color = color;
        updateBossBarMeta();
    }

    public int getPhase() {
        return phase;
    }

    public void setPhase(int phase) {
        this.phase = Math.max(1, phase);
        updateBossBarMeta();
    }

    public ServerBossEvent getOrCreateBossEvent() {
        if (bossEvent == null) {
            bossEvent = new ServerBossEvent(getDisplayTitle(), color, BossEvent.BossBarOverlay.PROGRESS);
            bossEvent.setVisible(true);
            bossEvent.setDarkenScreen(false);
            bossEvent.setPlayBossMusic(false);
            bossEvent.setCreateWorldFog(false);
        }
        return bossEvent;
    }

    public void updateBossBarMeta() {
        if (bossEvent != null) {
            bossEvent.setName(getDisplayTitle());
            bossEvent.setColor(color);
        }
    }

    public void disposeBossEvent() {
        if (bossEvent != null) {
            bossEvent.removeAllPlayers();
            bossEvent.setVisible(false);
            bossEvent = null;
        }
    }

    public Component getDisplayTitle() {
        if (phase <= 1) {
            return Component.literal(bossName);
        }
        Component phaseComp = formatPhaseComponent(phase);
        String fallback = bossName + "【" + formatKanjiPhaseFallback(phase) + "】";
        return Component.translatableWithFallback("playerboss.bossbar.phase_format", fallback, bossName, phaseComp);
    }

    public static MutableComponent formatPhaseComponent(int phase) {
        int safePhase = Math.max(1, phase);
        String kanjiFallback = formatKanjiPhaseFallback(safePhase);
        if (safePhase <= 99) {
            return Component.translatableWithFallback("playerboss.phase." + safePhase, kanjiFallback);
        }
        return Component.translatableWithFallback("playerboss.phase.generic", kanjiFallback, safePhase);
    }

    public static String formatKanjiPhaseFallback(int phase) {
        if (phase >= 1 && phase <= 999) {
            return "第" + toKanjiNumber(phase) + "形態";
        }
        return "第" + phase + "形態";
    }

    public static String toKanjiNumber(int n) {
        if (n <= 0 || n > 999) {
            return Integer.toString(n);
        }
        StringBuilder sb = new StringBuilder();
        int hundreds = n / 100;
        int tens = (n % 100) / 10;
        int ones = n % 10;

        if (hundreds > 0) {
            if (hundreds > 1) {
                sb.append(KANJI_DIGITS[hundreds]);
            }
            sb.append("百");
        }
        if (tens > 0) {
            if (tens > 1) {
                sb.append(KANJI_DIGITS[tens]);
            }
            sb.append("十");
        }
        if (ones > 0) {
            sb.append(KANJI_DIGITS[ones]);
        }
        return sb.toString();
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("PlayerId", playerId);
        tag.putString("BossName", bossName);
        tag.putString("Color", color.getName());
        tag.putInt("Phase", phase);
        return tag;
    }

    public static BossEntry fromTag(CompoundTag tag) {
        UUID id = tag.getUUID("PlayerId");
        String name = tag.getString("BossName");
        BossEvent.BossBarColor color = PlayerBossConfig.parseColor(tag.getString("Color"), BossEvent.BossBarColor.RED);
        int phase = Math.max(1, tag.getInt("Phase"));
        return new BossEntry(id, name, color, phase);
    }
}
