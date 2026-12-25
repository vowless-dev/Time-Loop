package com.vltno.timeloop;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.network.chat.Component;

/**
 * Used when Mocap Plus isn't installed, so it can't use any classes of mocap.
 */
public class MocapCheck {
    public static final String REQUIRED_VERSION = "1.5.0"; // older ones are the original Motion Capture
    public static final String DOWNLOAD_URL = "https://modrinth.com/mod/mocap-plus";

    public static boolean hasOriginalMocap = false;

    public static String getMessage() {
        return hasOriginalMocap
                ? "Time Loop needs Mocap Plus. Remove the original Motion Capture and install Mocap Plus instead."
                : "Time Loop needs Mocap Plus to work.";
    }

    public static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("loop")
                .executes(MocapCheck::sendMessage)
                .then(Commands.argument("args", StringArgumentType.greedyString()).executes(MocapCheck::sendMessage)));
    }

    private static int sendMessage(CommandContext<CommandSourceStack> context) {
        context.getSource().sendFailure(Component.literal(getMessage() + " " + DOWNLOAD_URL));
        return 0;
    }
}
