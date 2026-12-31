package com.vltno.timeloop.fabric;

import com.vltno.timeloop.*;
import com.vltno.timeloop.commands.LoopCommands;
import com.vltno.timeloop.fabric.events.*;
import com.vltno.timeloop.network.LoopState;
import com.vltno.timeloop.TimeLoop;
import com.vltno.timeloop.network.StatePayload;
import com.vltno.timeloop.network.StateRequestPayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.minecraft.network.FriendlyByteBuf;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;


public class TimeLoopFabric implements ModInitializer {
    public static final Logger LOOP_LOGGER = LoggerFactory.getLogger("TimeLoop");
    
    @Override
    public void onInitialize() {
        LOOP_LOGGER.info("Initializing TimeLoop mod (Fabric)");

        FabricLoader loader = FabricLoader.getInstance();

        if (isMocapMissing()) {
            LOOP_LOGGER.error("{} {}", MocapCheck.getMessage(), MocapCheck.DOWNLOAD_URL);
            CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> MocapCheck.registerCommands(dispatcher));
            return;
        }

        TimeLoop.voiceChatLoaded = loader.isModLoaded("voicechat");
        TimeLoop.voiceInteractionLoaded = loader.isModLoaded("vcinteraction");

        LOOP_LOGGER.info("Mod detection - voicechat: {}, vcinteraction: {}",
                TimeLoop.voiceChatLoaded, TimeLoop.voiceInteractionLoaded);

        TimeLoop.init();

        ServerPlayNetworking.registerGlobalReceiver(StateRequestPayload.ID, (server, player, handler, buffer, sender) -> server.execute(() -> {
            FriendlyByteBuf response = PacketByteBufs.create();
            LoopState.create().write(response);
            sender.sendPacket(StatePayload.ID, response);
        }));
        TimeLoop.stateSender = (player, payload) -> {
            if (!ServerPlayNetworking.canSend(player, StatePayload.ID)) return false;
            FriendlyByteBuf buffer = PacketByteBufs.create();
            payload.write(buffer);
            ServerPlayNetworking.send(player, StatePayload.ID, buffer);
            return true;
        };

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            // Only register commands on the logical server
            if (environment.includeDedicated || environment.includeIntegrated) {
                LoopCommands.register(dispatcher);
            }
        });

        EntitySleepEvents.STOP_SLEEPING.register((entity, blockPos) -> {
            if (entity.level().isClientSide()) { return; }
            EntitySleepFabricEvent.onStopSleeping(entity, blockPos);
        });

        ServerLifecycleEvents.SERVER_STARTED.register(LifecycleFabricEvent::onServerStart);

        ServerLifecycleEvents.SERVER_STOPPING.register(LifecycleFabricEvent::onServerStopping);

        ServerPlayConnectionEvents.JOIN.register(PlayConnectionFabricEvent::onJoin);

        ServerPlayConnectionEvents.DISCONNECT.register(PlayConnectionFabricEvent::onDisconnect);

        ServerPlayerEvents.AFTER_RESPAWN.register(PlayerFabricEvent::afterRespawn);

        ServerTickEvents.END_SERVER_TICK.register(TickFabricEvent::onEndServerTick);

        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register(PlayerFabricEvent::dimensionChange);

        LOOP_LOGGER.info("TimeLoop mod initialized successfully (Fabric)");
    }

    public static boolean isMocapMissing() {
        Optional<ModContainer> mocap = FabricLoader.getInstance().getModContainer("mocap");
        if (mocap.isEmpty()) return true;

        try {
            MocapCheck.hasOriginalMocap = mocap.get().getMetadata().getVersion().compareTo(Version.parse(MocapCheck.REQUIRED_VERSION)) < 0;
        } catch (VersionParsingException e) {
            LOOP_LOGGER.error("Failed to check version of Mocap Plus", e);
        }
        return MocapCheck.hasOriginalMocap;
    }
    
}