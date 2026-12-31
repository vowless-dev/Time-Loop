package com.vltno.timeloop.commands;

import com.vltno.timeloop.PlayerData;

import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.vltno.timeloop.*;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import com.vltno.timeloop.network.LoopState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerPlayer;
import net.mt1006.mocap.api.v1.io.CommandOutput;
import net.mt1006.mocap.mocap.playing.playable.SceneFile;
import net.mt1006.mocap.mocap.files.SceneFiles;
import net.mt1006.mocap.mocap.playing.PlaybackManager;

import java.util.List;

public class BaseCommands {
    public static void register(LiteralArgumentBuilder<CommandSourceStack> parentBuilder) {

        parentBuilder.then(Commands.literal("start")
                .executes(BaseCommands::start));
        
        parentBuilder.then(Commands.literal("skip")
                .executes(BaseCommands::skip));
        
        parentBuilder.then(Commands.literal("stop")
                .executes(BaseCommands::stop));

        parentBuilder.then(Commands.literal("reset")
                .executes(BaseCommands::askReset)
                .then(Commands.literal("confirm").executes(BaseCommands::reset)));

        var deletePlayer = Commands.argument("player", StringArgument.string())
                .suggests(CommandUtils.suggestions(builder -> {
                    TimeLoop.loopSceneManager.forEachRecordingPlayer(playerData -> builder.suggest(com.mojang.brigadier.arguments.StringArgumentType.escapeIfRequired(playerData.getName())));
                    return builder.buildFuture();
                }));
        parentBuilder.then(Commands.literal("delete").then(deletePlayer
                .then(Commands.argument("loop", IntegerArgument.integer(1))
                        .executes(context -> delete(context, IntegerArgument.getInteger(context, "loop")))
                        .then(Commands.argument("lastLoop", IntegerArgument.integer(1))
                                .executes(context -> delete(context, IntegerArgument.getInteger(context, "lastLoop")))))));

        var pausePlayer = Commands.argument("player", StringArgument.string())
                .suggests(CommandUtils.suggestions(builder -> {
                    TimeLoop.loopSceneManager.forEachRecordingPlayer(playerData -> builder.suggest(com.mojang.brigadier.arguments.StringArgumentType.escapeIfRequired(playerData.getName())));
                    return builder.buildFuture();
                }));
        parentBuilder.then(Commands.literal("pause").then(pausePlayer
                .then(Commands.argument("loop", IntegerArgument.integer(1))
                        .executes(context -> pause(context, IntegerArgument.getInteger(context, "loop"), true))
                        .then(Commands.argument("lastLoop", IntegerArgument.integer(1))
                                .executes(context -> pause(context, IntegerArgument.getInteger(context, "lastLoop"), true))))));

        var resumePlayer = Commands.argument("player", StringArgument.string())
                .suggests(CommandUtils.suggestions(builder -> {
                    TimeLoop.loopSceneManager.forEachRecordingPlayer(playerData -> builder.suggest(com.mojang.brigadier.arguments.StringArgumentType.escapeIfRequired(playerData.getName())));
                    return builder.buildFuture();
                }));
        parentBuilder.then(Commands.literal("resume").then(resumePlayer
                .then(Commands.argument("loop", IntegerArgument.integer(1))
                        .executes(context -> pause(context, IntegerArgument.getInteger(context, "loop"), false))
                        .then(Commands.argument("lastLoop", IntegerArgument.integer(1))
                                .executes(context -> pause(context, IntegerArgument.getInteger(context, "lastLoop"), false))))));

        parentBuilder.then(Commands.literal("checkpoint")
                .executes(context -> checkpoint(context, true))
                .then(Commands.literal("clear").executes(context -> checkpoint(context, false))));

        parentBuilder.then(Commands.literal("status")
                .executes(BaseCommands::status));
    }

    private static int start(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (!TimeLoop.isLooping) {
            
            if (TimeLoop.serverLevel == null) {
                source.sendFailure(Component.literal("Error: Server world not available yet."));
                return 0;
            }
            TimeLoop.startTimeOfDay = TimeLoop.getDayTime();
            TimeLoop.config.startTimeOfDay = TimeLoop.startTimeOfDay;
            TimeLoop.startLoop();
            
            source.sendSuccess(() -> Component.literal("Loop started!"), true);
            LoopCommands.LOOP_COMMANDS_LOGGER.info("Loop started");
            return 1;
        }
        source.sendFailure(Component.literal("Loop already running!"));
        return 0;
    }

    private static int skip(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (TimeLoop.isLooping) {
            TimeLoop.runLoopIteration();
          
            source.sendSuccess(() -> Component.literal("Loop skipped!"), true);
            LoopCommands.LOOP_COMMANDS_LOGGER.info("Loop skipped");
            return 1;
        }
        source.sendFailure(Component.literal("Loop not running"));
        return 0;
    }

    private static int stop(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (TimeLoop.isLooping) {
            TimeLoop.stopLoop();
            source.sendSuccess(() -> Component.literal("Loop stopped"), true);
            LoopCommands.LOOP_COMMANDS_LOGGER.info("Loop stopped");
            return 1;
        } else {
            source.sendFailure(Component.literal("Loop not running"));
        }
        return 0;
    }

    private static int checkpoint(CommandContext<CommandSourceStack> context, boolean set) {
        CommandSourceStack source = context.getSource();
        if (!(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)) {
            source.sendFailure(Component.literal("Only players have checkpoints"));
            return 0;
        }
        PlayerData playerData = TimeLoop.loopSceneManager.getRecordingPlayer(player.getName().getString());
        if (playerData == null) {
            source.sendFailure(Component.literal("Start the loop first"));
            return 0;
        }
        playerData.setCheckpoint(set ? player.position() : null, set ? player.level().dimension().toString() : null);
        TimeLoop.config.save();
        String rewind = TimeLoop.rewindType == com.vltno.timeloop.types.RewindTypes.CHECKPOINT ? "" : " Set the rewind type to checkpoint to go back there.";
        source.sendSuccess(() -> Component.literal(set ? "Checkpoint set, you go back here when the loop restarts." + rewind : "Checkpoint removed"), false);
        return 1;
    }

    private static int pause(CommandContext<CommandSourceStack> context, int lastLoop, boolean pause) {
        CommandSourceStack source = context.getSource();
        String player = com.mojang.brigadier.arguments.StringArgumentType.getString(context, "player");
        int changed = TimeLoop.pauseLoops(player, IntegerArgument.getInteger(context, "loop"), lastLoop, pause);
        if (changed < 0) {
            source.sendFailure(Component.literal("Player '" + player + "' not found"));
            return 0;
        }
        String loops = changed == 1 ? " loop" : " loops";
        source.sendSuccess(() -> Component.literal((pause ? "Paused " : "Resumed ") + changed + loops + (TimeLoop.isLooping ? ", from the next restart on" : "")), true);
        return changed;
    }

    private static int delete(CommandContext<CommandSourceStack> context, int lastLoop) {
        CommandSourceStack source = context.getSource();
        String player = StringArgument.getString(context, "player");
        int deleted = TimeLoop.deleteLoops(player, IntegerArgument.getInteger(context, "loop"), lastLoop);
        if (deleted <= 0) {
            source.sendFailure(Component.literal(deleted == -1 ? "Player '" + player + "' not found" : "Loop not found"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Deleted " + deleted + (deleted == 1 ? " loop" : " loops") + (TimeLoop.isLooping ? ", they disappear after the next restart" : "")), true);
        return deleted;
    }

    private static int status(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();

        List<String> trackedItems = CommandUtils.getTrackedItemsFromReflection();

        String tracking;
        int count = trackedItems.size();

        if (count == 0) {
            tracking = ""; // Nothing tracked
        } else if (count == 1) {
            // Only one thing is being tracked
            tracking = "Tracking " + trackedItems.get(0) + ".";
        } else {
            // Two or more are being tracked
            tracking = "Tracking " + CommandUtils.formatList(trackedItems) + ".";
        }

        String loopTypeName = TimeLoop.loopType.getSerializedName();

        String extras = "Looping on " + loopTypeName + ".\n"
                + ("Max loops is set to: " + ((TimeLoop.maxLoops == 0) ? TimeLoop.maxLoopsType.getSerializedName() + "\n" : TimeLoop.maxLoops + " [" + TimeLoop.maxLoopsType.getSerializedName() + "].\n"))
                + (tracking.isEmpty() ? "" : tracking) + "\n";

        String voice = "Simple Voice Chat: " + (TimeLoop.voiceChatLoaded ? "Installed" : "Not present") + ".\n"
                + "Voice Chat Interaction: " + (TimeLoop.voiceInteractionLoaded ? "Installed" : "Not present") + ".\n";

        String status = (TimeLoop.isLooping ?
                "Loop is running.\n" : "Loop is not running.\n") + "Iteration: " + TimeLoop.loopIteration + ".\n" + extras + voice;

        source.sendSuccess(() -> Component.literal(status), false);
        LoopCommands.LOOP_COMMANDS_LOGGER.info("Status requested: {}", status);
        return 1;
    }

    /** Asks first, as it deletes files: in a popup when the client has Time Loop, otherwise in the chat. */
    private static int askReset(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (source.getEntity() instanceof ServerPlayer player && TimeLoop.stateSender.test(player, LoopState.askingReset())) return 1;

        Component confirm = Component.literal("[Confirm]").withStyle(style -> style.withColor(ChatFormatting.RED)
                .withClickEvent(new ClickEvent.RunCommand("/loop reset confirm"))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal("Runs /loop reset confirm"))));
        source.sendSuccess(() -> Component.literal("Reset the loop? The looped players and their recordings and scenes will be deleted. ").append(confirm), false);
        return 1;
    }

    private static int reset(CommandContext<CommandSourceStack> context) {
        String result = TimeLoop.resetLoop();
        context.getSource().sendSuccess(() -> Component.literal(result), true);
        return 1;
    }
}