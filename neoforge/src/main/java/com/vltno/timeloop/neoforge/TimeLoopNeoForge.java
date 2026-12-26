package com.vltno.timeloop.neoforge;

import com.vltno.timeloop.commands.LoopCommands;
import com.vltno.timeloop.MocapCheck;
import com.vltno.timeloop.TimeLoop;
import com.vltno.timeloop.neoforge.client.TimeLoopNeoForgeClient;
import com.vltno.timeloop.neoforge.events.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerWakeUpEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;


@Mod("timeloop")
public class TimeLoopNeoForge {

    public static final Logger LOOP_LOGGER = LoggerFactory.getLogger("TimeLoop");

    public TimeLoopNeoForge() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        LOOP_LOGGER.info("Initializing TimeLoop mod (NeoForge)");
        if (FMLEnvironment.dist.isClient()) { TimeLoopNeoForgeClient.init(modEventBus); }

        if (isMocapMissing()) {
            LOOP_LOGGER.error("{} {}", MocapCheck.getMessage(), MocapCheck.DOWNLOAD_URL);
            MinecraftForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> MocapCheck.registerCommands(event.getDispatcher()));
            return;
        }

        ModList modList = ModList.get();
        TimeLoop.voiceChatLoaded = modList.isLoaded("voicechat");
        TimeLoop.voiceInteractionLoaded = modList.isLoaded("vcinteraction");

        LOOP_LOGGER.info("Mod detection - voicechat: {}, vcinteraction: {}",
                TimeLoop.voiceChatLoaded, TimeLoop.voiceInteractionLoaded);

        TimeLoop.init();
        Network.register();

        // Register gameplay event listeners to the NeoForge EVENT bus
        MinecraftForge.EVENT_BUS.register(this);

        LOOP_LOGGER.info("TimeLoop mod initialized successfully (NeoForge)");
    }

    public static boolean isMocapMissing() {
        Optional<? extends ModContainer> mocap = ModList.get().getModContainerById("mocap");
        if (mocap.isEmpty()) return true;

        MocapCheck.hasOriginalMocap = mocap.get().getModInfo().getVersion().compareTo(new DefaultArtifactVersion(MocapCheck.REQUIRED_VERSION)) < 0;
        return MocapCheck.hasOriginalMocap;
    }

    // Command registration handler
    @SubscribeEvent
    public void registerCommands(RegisterCommandsEvent event) {
        LOOP_LOGGER.info("Registering TimeLoop commands (NeoForge)");
        LoopCommands.register(event.getDispatcher());
    }

    // Server Tick handler
    @SubscribeEvent
    public void onEndServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) { return; }
        TickNeoForgeEvent.onEndServerTick(event.getServer());
    }

    @SubscribeEvent
    public void onPlayerWakeUp(PlayerWakeUpEvent event) {
        if (event.getEntity().level().isClientSide()) { return; }
        EntitySleepNeoForgeEvent.onStopSleeping(event.getEntity());
    }

    // Server Started handler
    @SubscribeEvent
    public void onServerStart(ServerStartedEvent event) {
        LifecycleNeoForgeEvent.onServerStart(event.getServer());
    }

    // Server Stopping handler
    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        LifecycleNeoForgeEvent.onServerStopping(event.getServer());
    }

    // Player Join handler
    @SubscribeEvent
    public void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        // Cast the entity to ServerPlayer to access server-side fields/methods
        if (event.getEntity() instanceof ServerPlayer player) {
            // Get the network connection handler from the player
            ServerGamePacketListenerImpl connection = player.connection;
            MinecraftServer server = player.level().getServer(); // Get server from player
            
            PlayConnectionNeoForgeEvent.onJoin(connection, server);
        } else {
            LOOP_LOGGER.warn("PlayerLoggedInEvent received a non-ServerPlayer entity?");
        }
    }

    // Player Disconnect handler
    @SubscribeEvent
    public void onPlayerDisconnect(PlayerEvent.PlayerLoggedOutEvent event) {
        // Cast the entity to ServerPlayer
        if (event.getEntity() instanceof ServerPlayer player) {
            // Get the network connection handler from the player
            ServerGamePacketListenerImpl connection = player.connection;
            
            PlayConnectionNeoForgeEvent.onDisconnect(connection);
        } else {
            LOOP_LOGGER.warn("PlayerLoggedOutEvent received a non-ServerPlayer entity?");
        }
    }

    // Player Respawn handler
    @SubscribeEvent
    public void afterRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            PlayerNeoForgeEvent.afterRespawn(serverPlayer);
        }
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer serverPlayer) {
            PlayerNeoForgeEvent.dimensionChange(serverPlayer);
        }
    }
}
