package com.vltno.timeloop.commands;

import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.vltno.timeloop.*;
import com.vltno.timeloop.types.LoopTypes;
import com.vltno.timeloop.types.MaxLoopsTypes;
import com.vltno.timeloop.types.RewindTypes;
import com.vltno.timeloop.types.SkinTypes;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.function.Consumer;

public class SettingsCommands {
    public static void register(LiteralArgumentBuilder<CommandSourceStack> parentBuilder) {
        LiteralArgumentBuilder<CommandSourceStack> settingsNode = Commands.literal("settings");

        //region loopType

        var loopTypeNode = Commands.literal("loopType")
                .executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(getLoopTypeText()), false);
                    return 1;
                });

        for (LoopTypes loopType : LoopTypes.values()) {
            String commandName = loopType.getCommandName();

            switch (loopType) {
                case DURATION -> {
                    loopTypeNode.then(Commands.literal(commandName)
                        .then(Commands.argument(commandName, StringArgument.word())
                                .suggests(CommandUtils.suggestions(builder -> CommandUtils.TimeSuggestion(null, builder)))
                                .executes(context -> loopTypeDuration(context, loopType, commandName))));
                }

                case TIME_OF_DAY -> {
                    String argumentName = commandName.split("_")[0];
                    loopTypeNode.then(Commands.literal(commandName)
                        .then(Commands.argument(argumentName, IntegerArgument.integer(0, 24000))
                                .executes(context -> loopType(context, loopType, argumentName, (newTime) -> {
                                    TimeLoop.timeSetting = newTime;
                                    TimeLoop.config.timeSetting = newTime;
                                }))));
                }

                default -> {
                    loopTypeNode.then(Commands.literal(commandName)
                                .executes(context -> loopType(context, loopType, null, null)));
                }
            }
        }

        settingsNode.then(loopTypeNode);
        //endregion

        //region maxLoops
        var maxLoopsNode = Commands.literal("maxLoops")
                .executes(context -> {
                    String message = "Max loops is set to: " + ((TimeLoop.maxLoops == 0) ? TimeLoop.maxLoopsType.getSerializedName() : TimeLoop.maxLoops + " [" + TimeLoop.maxLoopsType.getSerializedName() + "]");
                    context.getSource().sendSuccess(() -> Component.literal(message), false);
                    return 1;
                });

        for (MaxLoopsTypes maxLoopsType : MaxLoopsTypes.values()) {
            String commandName = maxLoopsType.getCommandName();

            switch (maxLoopsType) {
                case DISABLED -> maxLoopsNode.then(Commands.literal(commandName).executes(context -> maxLoops(context, maxLoopsType)));
                default -> maxLoopsNode.then(Commands.literal(commandName)
                        .then(Commands.argument("value", IntegerArgument.integer(1))
                            .executes(context -> maxLoops(context, maxLoopsType))));
            }
        }

        settingsNode.then(maxLoopsNode);

        settingsNode.then(Commands.literal("playDistance")
                .executes(context -> {
                    String message = "Loops play " + (TimeLoop.playDistance > 0 ? "if a player is within " + TimeLoop.playDistance + " blocks of where they start" : "everywhere");
                    context.getSource().sendSuccess(() -> Component.literal(message), false);
                    return 1;
                })
                .then(Commands.argument("blocks", IntegerArgument.integer(0))
                        .executes(context -> {
                            int blocks = IntegerArgument.getInteger(context, "blocks");
                            TimeLoop.playDistance = blocks;
                            TimeLoop.config.playDistance = blocks;
                            TimeLoop.config.save();
                            context.getSource().sendSuccess(() -> Component.literal("Loops play " + (blocks > 0 ? "if a player is within " + blocks + " blocks of where they start, from the next restart on" : "everywhere")), true);
                            return 1;
                        })));
        //endregion

        //region modifyPlayer
        var targetPlayerArg = Commands.argument("targetPlayer", StringArgument.string())
                .suggests(CommandUtils.suggestions(CommandUtils::PlayerSuggestion));

        var newNameArg = Commands.argument("newName", StringArgument.string())
                .executes(context -> modifyPlayer(context, SkinTypes.NAME));

        for (SkinTypes skinType : SkinTypes.values()) {
            String commandName = skinType.getCommandName();

            switch (skinType) {
                default -> {
                    newNameArg.then(Commands.literal(commandName)
                            .then(Commands.argument("newSkin", StringArgument.greedyString())
                                    .executes(context -> modifyPlayer(context, skinType))));
                }
                case FILE -> {
                    newNameArg.then(Commands.literal(commandName)
                            .then(Commands.argument("newSkin", StringArgument.greedyString())
                                    .suggests(CommandUtils.suggestions(builder -> CommandUtils.SkinSuggestion(null, builder)))
                                    .executes(context -> modifyPlayer(context, skinType))));
                }
            }
        }

        var modifyPlayerNode = Commands.literal("modifyPlayer")
                .then(targetPlayerArg.then(newNameArg));

        settingsNode.then(modifyPlayerNode);

        //endregion
        
        settingsNode.then(Commands.literal("rewindType")
                .executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal("Rewind type is set to: " + TimeLoop.rewindType), false);
                    return 1;
                })
                .then(Commands.argument("rewindType", StringArgument.word())
                        .suggests(CommandUtils.suggestions(builder -> CommandUtils.EnumSuggestion(builder, RewindTypes.class)))
                        .executes(SettingsCommands::rewindType)));
        
        //region voice
        registerVoiceCommands(settingsNode);
        //endregion

        TogglesCommands.register(settingsNode);

        parentBuilder.then(settingsNode);
    }

    private static String getLoopTypeText() {
        String text = "Loop type is set to " + TimeLoop.config.loopType.getSerializedName();
        switch (TimeLoop.config.loopType) {
            case DURATION -> text += " [" + TimeLoop.config.loopLengthTicks + " ticks]";

            case TIME_OF_DAY -> text += " [" + TimeLoop.config.timeSetting + " time]";

            case MANUAL -> text += ". Use '/loop skip' to advance to the next iteration.";

            default -> text += ".";
        }

        return text;
    }

    private static int loopTypeDuration(CommandContext<CommandSourceStack> context, LoopTypes loopType, String argumentName) {
        String durationStr = StringArgument.getString(context, argumentName);
        int newTicks;
        try {
            newTicks = CommandUtils.parseDurationToTicks(durationStr);
            if (newTicks < 20) {
                context.getSource().sendFailure(Component.literal("Duration must be at least 1 second (20 ticks)."));
                return 0;
            }
        } catch (IllegalArgumentException e) {
            context.getSource().sendFailure(Component.literal("Invalid duration format: " + durationStr));
            return 0;
        }

        TimeLoop.loopType = loopType;
        TimeLoop.config.loopType = loopType;

        TimeLoop.loopLengthTicks = newTicks;
        TimeLoop.config.loopLengthTicks = newTicks;

        TimeLoop.ticksLeft = newTicks;
        TimeLoop.config.ticksLeft = newTicks;

        TimeLoop.config.save();

        context.getSource().sendSuccess(() -> Component.literal(getLoopTypeText()), false);
        LoopCommands.LOOP_COMMANDS_LOGGER.info(getLoopTypeText());
        return 1;
    }

    private static int loopType(CommandContext<CommandSourceStack> context, LoopTypes loopType, @Nullable String argumentName, @Nullable Consumer<Integer> setter) {
        TimeLoop.loopType = loopType;
        TimeLoop.config.loopType = loopType;

        if (argumentName != null && setter != null) {
            try {
                int value = IntegerArgument.getInteger(context, argumentName);

                setter.accept(value);

            } catch (IllegalArgumentException e) {
                LoopCommands.LOOP_COMMANDS_LOGGER.error(e.getMessage());
                return 0;
            }
        }

        TimeLoop.config.save();

        context.getSource().sendSuccess(() -> Component.literal(getLoopTypeText()), false);
        LoopCommands.LOOP_COMMANDS_LOGGER.info(getLoopTypeText());
        return 1;
    }

    private static int maxLoops(CommandContext<CommandSourceStack> context, MaxLoopsTypes maxLoopsType) {
        CommandSourceStack source = context.getSource();
        if (maxLoopsType == MaxLoopsTypes.DISABLED) {
            TimeLoop.maxLoops = 0;
            TimeLoop.config.maxLoops = 0;
        } else {
            int maxLoops = IntegerArgument.getInteger(context, "value");

            TimeLoop.maxLoops = maxLoops;
            TimeLoop.config.maxLoops = maxLoops;
        }

        TimeLoop.maxLoopsType = maxLoopsType;
        TimeLoop.config.maxLoopsType = maxLoopsType;

        TimeLoop.config.save();

        String message = "Max loops is set to: " + ((TimeLoop.maxLoops == 0) ? TimeLoop.maxLoopsType.getSerializedName() : TimeLoop.maxLoops + " [" + TimeLoop.maxLoopsType.getSerializedName() + "]");
        source.sendSuccess(() -> Component.literal(message), true);
        LoopCommands.LOOP_COMMANDS_LOGGER.info(message);
        return 1;
    }

    private static int modifyPlayer(CommandContext<CommandSourceStack> context, SkinTypes skinType) {
        CommandSourceStack source = context.getSource();
        String targetPlayer = StringArgument.getString(context, "targetPlayer");

        // Validate the target player exists in the loop
        PlayerData targetData = TimeLoop.loopSceneManager.getRecordingPlayer(targetPlayer);
        if (targetData == null) {
            source.sendFailure(Component.literal("Player '" + targetPlayer + "' is not a recording player."));
            return 0;
        }

        String newName = StringArgument.getString(context, "newName").replace(" ", "").toLowerCase();
        if (newName.isEmpty()) {
            source.sendFailure(Component.literal("Player name cannot be empty."));
            return 0;
        }

        Skin finalSkin = new Skin();
        String rawSkinValue;
        try {
            rawSkinValue = StringArgument.getString(context, "newSkin").replace(" ", "").toLowerCase();
        } catch (Exception e) {
            rawSkinValue = newName;
        }

        rawSkinValue = rawSkinValue.replace("\"", "");
        finalSkin.value = rawSkinValue;
        finalSkin.skinType = skinType;

        switch (skinType) {
            case MINESKIN -> {
                finalSkin.value = rawSkinValue.replaceFirst("^https?://", "");
                if (!finalSkin.value.startsWith("minesk.in/") && !finalSkin.value.startsWith("mineskin.org/")) {
                    source.sendFailure(Component.literal("'" + rawSkinValue + "' is not a valid MineSkin URL."));
                    return 0;
                }
            }
            case FILE -> {
                // skins are images, but "list/name" is a text file with skins to choose from randomly
                finalSkin.value = rawSkinValue.replaceFirst("\\.(png|txt)$", "");
                String extension = finalSkin.value.startsWith("list/") ? ".txt" : ".png";
                File skinFile = TimeLoop.worldFolder.resolve("mocap_files").resolve("skins").resolve(finalSkin.value + extension).toFile();

                if (!skinFile.isFile()) {
                    source.sendFailure(Component.literal("Skin file '" + rawSkinValue + "' not found in mocap_files/skins"));
                    return 0;
                }
            }
            default -> {}
        }

        TimeLoop.modifyPlayerAttributes(targetPlayer, newName, finalSkin);
        source.sendSuccess(() -> Component.literal("Modified player " + targetPlayer + " -> '" + newName + "'"), true);
        LoopCommands.LOOP_COMMANDS_LOGGER.info("Modified player {} with name {} and skin {}", targetPlayer, newName, finalSkin.value);
        return 1;
    }

    /**
     * Registers the {@code /loop settings voice} category and its subcommands.
     * <p>
     * The category requires Simple Voice Chat to be installed.
     * Individual subcommands may have additional requirements (e.g.
     * voiceInteraction requires voicechat-interaction).
     */
    private static void registerVoiceCommands(LiteralArgumentBuilder<CommandSourceStack> settingsNode) {
        if (!TimeLoop.voiceChatLoaded) return;

        LiteralArgumentBuilder<CommandSourceStack> voiceNode = Commands.literal("voice");

        // trackVoice - enable/disable voice chat recording
        voiceNode.then(Commands.literal("trackVoice")
                .executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(
                            "Track voice is set to: " + TimeLoop.trackVoice), false);
                    return 1;
                })
                .then(Commands.argument("value", BooleanArgument.bool())
                        .executes(SettingsCommands::trackVoice)));

        // togglePlayerVoiceIcon - always available when SVC is loaded
        voiceNode.then(Commands.literal("togglePlayerVoiceIcon")
                .executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(
                            "Player voice icon is set to: " + TimeLoop.showPlayerVoiceIcon), false);
                    return 1;
                })
                .then(Commands.argument("value", BooleanArgument.bool())
                        .executes(SettingsCommands::togglePlayerVoiceIcon)));

        // voiceInteraction toggle - requires voicechat-interaction
        if (TimeLoop.voiceInteractionLoaded) {
            voiceNode.then(Commands.literal("voiceInteraction")
                    .executes(context -> {
                        context.getSource().sendSuccess(() -> Component.literal(
                                "Voice interaction is set to: " + TimeLoop.voiceInteractionEnabled), false);
                        return 1;
                    })
                    .then(Commands.argument("value", BooleanArgument.bool())
                            .executes(SettingsCommands::voiceInteraction)));
        }

        settingsNode.then(voiceNode);
    }

    private static int trackVoice(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        boolean newValue = BooleanArgument.getBool(context, "value");
        TimeLoop.trackVoice = newValue;
        TimeLoop.config.trackVoice = newValue;
        TimeLoop.updateVoiceSettings();
        TimeLoop.config.save();

        source.sendSuccess(() -> Component.literal("Track voice is set to: " + newValue), true);
        LoopCommands.LOOP_COMMANDS_LOGGER.info("Track voice set to {}", newValue);
        return 1;
    }

    private static int togglePlayerVoiceIcon(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        boolean newValue = BooleanArgument.getBool(context, "value");
        TimeLoop.showPlayerVoiceIcon = newValue;
        TimeLoop.config.showPlayerVoiceIcon = newValue;
        TimeLoop.updateVoiceSettings();
        TimeLoop.config.save();

        source.sendSuccess(() -> Component.literal("Player voice icon is set to: " + newValue), true);
        LoopCommands.LOOP_COMMANDS_LOGGER.info("Player voice icon set to {}", newValue);
        return 1;
    }

    private static int voiceInteraction(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        boolean newValue = BooleanArgument.getBool(context, "value");
        TimeLoop.voiceInteractionEnabled = newValue;
        TimeLoop.config.voiceInteractionEnabled = newValue;
        TimeLoop.updateVoiceSettings();
        TimeLoop.config.save();

        source.sendSuccess(() -> Component.literal("Voice interaction is set to: " + newValue), true);
        LoopCommands.LOOP_COMMANDS_LOGGER.info("Voice interaction set to {}", newValue);
        return 1;
    }

    private static int rewindType(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        String rewindTypeStr = StringArgument.getString(context, "rewindType");
        try {
            RewindTypes newRewindType = RewindTypes.valueOf(rewindTypeStr.toUpperCase());

            TimeLoop.rewindType = newRewindType;
            TimeLoop.config.rewindType = newRewindType;

            TimeLoop.config.save();

            source.sendSuccess(() -> Component.literal("Rewind type is set to: " + newRewindType), true);
            LoopCommands.LOOP_COMMANDS_LOGGER.info("Rewind type set to {}", newRewindType);
            return 1;
        } catch (IllegalArgumentException e) {
            source.sendFailure(Component.literal("Invalid rewind type: " + rewindTypeStr));
            return 0;
        }
    }
}