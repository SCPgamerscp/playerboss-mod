package com.playerboss.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.playerboss.config.PlayerBossConfig;
import com.playerboss.data.BossEntry;
import com.playerboss.data.PlayerBossSavedData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

public class PlayerBossCommand {
    private static final List<String> VALID_COLORS = List.of(
            "pink", "blue", "red", "green", "yellow", "purple", "white"
    );

    private static final SuggestionProvider<CommandSourceStack> COLOR_SUGGESTIONS =
            (context, builder) -> SharedSuggestionProvider.suggest(VALID_COLORS, builder);

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("playerboss")
                .requires(source -> source.hasPermission(2))

                // /playerboss set <targets> [bossName...] [color]
                // Uses greedyString() so Kanji, Japanese, Chinese, Korean, symbols, and spaces work without quotes!
                .then(Commands.literal("set")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> setBoss(
                                        ctx.getSource(),
                                        EntityArgument.getPlayers(ctx, "targets"),
                                        null,
                                        PlayerBossConfig.getDefaultBossBarColor()
                                ))
                                .then(Commands.argument("bossName", StringArgumentType.greedyString())
                                        .executes(ctx -> setBossFromGreedyInput(
                                                ctx.getSource(),
                                                EntityArgument.getPlayers(ctx, "targets"),
                                                StringArgumentType.getString(ctx, "bossName")
                                        ))
                                )
                        )
                )

                // /playerboss clear <targets>
                .then(Commands.literal("clear")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> clearBoss(
                                        ctx.getSource(),
                                        EntityArgument.getPlayers(ctx, "targets")
                                ))
                        )
                )

                // /playerboss name <targets> <bossName...>
                .then(Commands.literal("name")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("bossName", StringArgumentType.greedyString())
                                        .executes(ctx -> renameBoss(
                                                ctx.getSource(),
                                                EntityArgument.getPlayers(ctx, "targets"),
                                                stripSurroundingQuotes(StringArgumentType.getString(ctx, "bossName"))
                                        ))
                                )
                        )
                )

                // /playerboss color <targets> <color>
                .then(Commands.literal("color")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("color", StringArgumentType.word())
                                        .suggests(COLOR_SUGGESTIONS)
                                        .executes(ctx -> {
                                            String colorStr = StringArgumentType.getString(ctx, "color");
                                            BossEvent.BossBarColor color = parseColorStrict(ctx.getSource(), colorStr);
                                            if (color == null) {
                                                return 0;
                                            }
                                            return recolorBoss(
                                                    ctx.getSource(),
                                                    EntityArgument.getPlayers(ctx, "targets"),
                                                    color
                                            );
                                        })
                                )
                        )
                )

                // /playerboss phase <targets> <phase>
                .then(Commands.literal("phase")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("phase", IntegerArgumentType.integer(1, 999))
                                        .executes(ctx -> setPhase(
                                                ctx.getSource(),
                                                EntityArgument.getPlayers(ctx, "targets"),
                                                IntegerArgumentType.getInteger(ctx, "phase")
                                        ))
                                )
                        )
                )

                // /playerboss list
                .then(Commands.literal("list")
                        .executes(ctx -> listBosses(ctx.getSource()))
                )
        );
    }

    /**
     * Parses greedy input for `/playerboss set <targets> <input>`:
     * - Supports unquoted Kanji/Unicode/spaces directly: `/playerboss set @s 最強の魔王`
     * - Supports optional trailing color: `/playerboss set @s 最強の魔王 purple` or `/playerboss set @s "最強の魔王" purple`
     * - Strips optional surrounding quotes `"..."`
     */
    private static int setBossFromGreedyInput(CommandSourceStack source, Collection<ServerPlayer> targets, String rawInput) {
        String trimmed = rawInput.trim();
        BossEvent.BossBarColor color = PlayerBossConfig.getDefaultBossBarColor();
        String bossName = trimmed;

        int lastSpace = trimmed.lastIndexOf(' ');
        if (lastSpace > 0) {
            String candidateColor = trimmed.substring(lastSpace + 1).trim().toLowerCase(Locale.ROOT);
            if (VALID_COLORS.contains(candidateColor)) {
                color = PlayerBossConfig.parseColor(candidateColor, color);
                bossName = trimmed.substring(0, lastSpace).trim();
            }
        }

        bossName = stripSurroundingQuotes(bossName);
        return setBoss(source, targets, bossName, color);
    }

    private static String stripSurroundingQuotes(String input) {
        String s = input.trim();
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            return s.substring(1, s.length() - 1).trim();
        }
        return s;
    }

    private static BossEvent.BossBarColor parseColorStrict(CommandSourceStack source, String colorStr) {
        if (!VALID_COLORS.contains(colorStr.toLowerCase(Locale.ROOT))) {
            source.sendFailure(Component.translatableWithFallback(
                    "playerboss.command.invalid_color",
                    "Invalid color: " + colorStr + " (valid: pink, blue, red, green, yellow, purple, white)",
                    colorStr
            ));
            return null;
        }
        return PlayerBossConfig.parseColor(colorStr, BossEvent.BossBarColor.RED);
    }

    private static int setBoss(CommandSourceStack source, Collection<ServerPlayer> targets, String bossName, BossEvent.BossBarColor color) {
        PlayerBossSavedData data = PlayerBossSavedData.get(source.getServer());
        int count = 0;
        for (ServerPlayer player : targets) {
            String resolvedName = (bossName != null && !bossName.isBlank())
                    ? bossName
                    : player.getGameProfile().getName();
            data.setBoss(player, resolvedName, color, true);
            count++;
        }
        int finalCount = count;
        source.sendSuccess(() -> Component.translatableWithFallback(
                "playerboss.command.set.success",
                finalCount + " player(s) set as Boss.",
                finalCount
        ), true);
        return count;
    }

    private static int clearBoss(CommandSourceStack source, Collection<ServerPlayer> targets) {
        PlayerBossSavedData data = PlayerBossSavedData.get(source.getServer());
        int count = 0;
        for (ServerPlayer player : targets) {
            if (data.clearBoss(source.getServer(), player.getUUID(), player, true)) {
                count++;
            }
        }
        if (count == 0) {
            source.sendFailure(Component.translatableWithFallback(
                    "playerboss.command.no_boss_target",
                    "No boss players found in target."
            ));
            return 0;
        }
        int finalCount = count;
        source.sendSuccess(() -> Component.translatableWithFallback(
                "playerboss.command.clear.success",
                "Cleared boss status from " + finalCount + " player(s).",
                finalCount
        ), true);
        return count;
    }

    private static int renameBoss(CommandSourceStack source, Collection<ServerPlayer> targets, String newName) {
        PlayerBossSavedData data = PlayerBossSavedData.get(source.getServer());
        int count = 0;
        for (ServerPlayer player : targets) {
            if (data.setBossName(player, newName)) {
                count++;
            }
        }
        if (count == 0) {
            source.sendFailure(Component.translatableWithFallback(
                    "playerboss.command.no_boss_target",
                    "No boss players found in target."
            ));
            return 0;
        }
        int finalCount = count;
        source.sendSuccess(() -> Component.translatableWithFallback(
                "playerboss.command.name.success",
                "Changed boss name of " + finalCount + " player(s) to " + newName + ".",
                finalCount,
                newName
        ), true);
        return count;
    }

    private static int recolorBoss(CommandSourceStack source, Collection<ServerPlayer> targets, BossEvent.BossBarColor color) {
        PlayerBossSavedData data = PlayerBossSavedData.get(source.getServer());
        int count = 0;
        for (ServerPlayer player : targets) {
            if (data.setBossColor(player, color)) {
                count++;
            }
        }
        if (count == 0) {
            source.sendFailure(Component.translatableWithFallback(
                    "playerboss.command.no_boss_target",
                    "No boss players found in target."
            ));
            return 0;
        }
        int finalCount = count;
        source.sendSuccess(() -> Component.translatableWithFallback(
                "playerboss.command.color.success",
                "Changed boss bar color of " + finalCount + " player(s) to " + color.getName() + ".",
                finalCount,
                color.getName()
        ), true);
        return count;
    }

    private static int setPhase(CommandSourceStack source, Collection<ServerPlayer> targets, int phase) {
        PlayerBossSavedData data = PlayerBossSavedData.get(source.getServer());
        int count = 0;
        for (ServerPlayer player : targets) {
            if (data.setBossPhase(player, phase, true)) {
                count++;
            }
        }
        if (count == 0) {
            source.sendFailure(Component.translatableWithFallback(
                    "playerboss.command.no_boss_target",
                    "No boss players found in target."
            ));
            return 0;
        }
        int finalCount = count;
        Component phaseComp = BossEntry.formatPhaseComponent(phase);
        source.sendSuccess(() -> Component.translatableWithFallback(
                "playerboss.command.phase.success",
                "Changed phase of " + finalCount + " player(s) to Phase " + phase + ".",
                finalCount,
                phaseComp
        ), true);
        return count;
    }

    private static int listBosses(CommandSourceStack source) {
        PlayerBossSavedData data = PlayerBossSavedData.get(source.getServer());
        Collection<BossEntry> all = data.getAllBosses();
        if (all.isEmpty()) {
            source.sendSuccess(() -> Component.translatableWithFallback(
                    "playerboss.command.list.empty",
                    "There are no active player bosses."
            ), false);
            return 0;
        }
        MutableComponent msg = Component.translatableWithFallback(
                "playerboss.command.list.header",
                "Active Player Bosses (" + all.size() + "):",
                all.size()
        );
        for (BossEntry entry : all) {
            msg.append(Component.literal("\n- "))
                    .append(entry.getDisplayTitle())
                    .append(Component.translatableWithFallback(
                            "playerboss.command.list.entry_meta",
                            " [Color: " + entry.getColor().getName() + ", Phase: " + entry.getPhase() + "]",
                            entry.getColor().getName(),
                            entry.getPhase()
                    ));
        }
        source.sendSuccess(() -> msg, false);
        return all.size();
    }
}
