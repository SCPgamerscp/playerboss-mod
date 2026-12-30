package com.playerboss.config;

import net.minecraft.world.BossEvent;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.Locale;

public class PlayerBossConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.DoubleValue MAX_HEALTH;
    public static final ForgeConfigSpec.IntValue SPEED_LEVEL;
    public static final ForgeConfigSpec.IntValue HASTE_LEVEL;
    public static final ForgeConfigSpec.IntValue STRENGTH_LEVEL;
    public static final ForgeConfigSpec.IntValue JUMP_BOOST_LEVEL;
    public static final ForgeConfigSpec.IntValue RESISTANCE_LEVEL;

    public static final ForgeConfigSpec.BooleanValue SHOW_BUFF_ICONS;
    public static final ForgeConfigSpec.BooleanValue SHOW_BUFF_PARTICLES;

    public static final ForgeConfigSpec.ConfigValue<String> DEFAULT_BOSS_BAR_COLOR;
    public static final ForgeConfigSpec.IntValue PHASE_INVULNERABLE_TICKS;

    public static final ForgeConfigSpec.BooleanValue ENABLE_SUMMON_EFFECTS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_PHASE_EFFECTS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_DEFEAT_EFFECTS;

    public static final ForgeConfigSpec.ConfigValue<String> BOSS_SUMMON_SUBTITLE;
    public static final ForgeConfigSpec.ConfigValue<String> BOSS_DEFEAT_TITLE;
    public static final ForgeConfigSpec.ConfigValue<String> BOSS_DEFEAT_SUBTITLE_FORMAT;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.push("stats");
        MAX_HEALTH = builder
                .comment("Maximum health of a Boss player (default: 200.0).")
                .defineInRange("maxHealth", 200.0, 20.0, 1024.0);
        PHASE_INVULNERABLE_TICKS = builder
                .comment("Invulnerability ticks granted after a Totem phase transition to prevent multi-hit double consumption (default: 20 = 1 second).")
                .defineInRange("phaseInvulnerableTicks", 20, 0, 200);
        builder.pop();

        builder.push("buffs");
        SPEED_LEVEL = builder
                .comment("Speed effect level (1 = Speed I, 2 = Speed II, 0 = disabled). Default: 2")
                .defineInRange("speedLevel", 2, 0, 255);
        HASTE_LEVEL = builder
                .comment("Haste effect level (1 = Haste I, 2 = Haste II, 0 = disabled). Default: 2")
                .defineInRange("hasteLevel", 2, 0, 255);
        STRENGTH_LEVEL = builder
                .comment("Strength effect level (1 = Strength I, 2 = Strength II, 0 = disabled). Default: 2")
                .defineInRange("strengthLevel", 2, 0, 255);
        JUMP_BOOST_LEVEL = builder
                .comment("Jump Boost effect level (1 = Jump Boost I, 2 = Jump Boost II, 0 = disabled). Default: 2")
                .defineInRange("jumpBoostLevel", 2, 0, 255);
        RESISTANCE_LEVEL = builder
                .comment("Resistance effect level (4 = Resistance IV, 0 = disabled). Default: 4")
                .defineInRange("resistanceLevel", 4, 0, 255);
        SHOW_BUFF_ICONS = builder
                .comment("Whether to show boss buff icons in the top-right HUD (default: true).")
                .define("showBuffIcons", true);
        SHOW_BUFF_PARTICLES = builder
                .comment("Whether boss buffs emit swirling potion particles (default: false for clean PvP/recording).")
                .define("showBuffParticles", false);
        builder.pop();

        builder.push("bossbar");
        DEFAULT_BOSS_BAR_COLOR = builder
                .comment("Default boss bar color: pink, blue, red, green, yellow, purple, white (default: red).")
                .define("defaultBossBarColor", "red");
        builder.pop();

        builder.push("effects");
        ENABLE_SUMMON_EFFECTS = builder
                .comment("Play title, sound, and lightning effects when a player becomes a boss (default: true).")
                .define("enableSummonEffects", true);
        ENABLE_PHASE_EFFECTS = builder
                .comment("Play title, sound, and lightning effects on Totem phase transitions (default: true).")
                .define("enablePhaseEffects", true);
        ENABLE_DEFEAT_EFFECTS = builder
                .comment("Play title, explosion particles, lightning, and sound when a boss is defeated (default: true).")
                .define("enableDefeatEffects", true);
        BOSS_SUMMON_SUBTITLE = builder
                .comment("Custom subtitle shown when a player becomes a boss. Leave empty (\"\") to use automatic multilingual translation.")
                .define("bossSummonSubtitle", "");
        BOSS_DEFEAT_TITLE = builder
                .comment("Custom title shown when a boss is defeated. Leave empty (\"\") to use automatic multilingual translation.")
                .define("bossDefeatTitle", "");
        BOSS_DEFEAT_SUBTITLE_FORMAT = builder
                .comment("Custom subtitle format when a boss is defeated (%s = boss name). Leave empty (\"\") to use automatic multilingual translation.")
                .define("bossDefeatSubtitleFormat", "");
        builder.pop();

        SPEC = builder.build();
    }

    public static BossEvent.BossBarColor getDefaultBossBarColor() {
        return parseColor(DEFAULT_BOSS_BAR_COLOR.get(), BossEvent.BossBarColor.RED);
    }

    public static BossEvent.BossBarColor parseColor(String name, BossEvent.BossBarColor fallback) {
        if (name == null || name.isBlank()) {
            return fallback;
        }
        return switch (name.trim().toLowerCase(Locale.ROOT)) {
            case "pink" -> BossEvent.BossBarColor.PINK;
            case "blue" -> BossEvent.BossBarColor.BLUE;
            case "red" -> BossEvent.BossBarColor.RED;
            case "green" -> BossEvent.BossBarColor.GREEN;
            case "yellow" -> BossEvent.BossBarColor.YELLOW;
            case "purple" -> BossEvent.BossBarColor.PURPLE;
            case "white" -> BossEvent.BossBarColor.WHITE;
            default -> fallback;
        };
    }
}
