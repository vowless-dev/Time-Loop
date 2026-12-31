package com.vltno.timeloop.events;

import com.vltno.timeloop.LoopSceneManager;
import com.vltno.timeloop.TimeLoopConfig;
import com.vltno.timeloop.compat.OldVoiceConverter;
import com.vltno.timeloop.compat.TimeLoopExtension;
import net.minecraft.server.MinecraftServer;
import com.vltno.timeloop.TimeLoop;
import net.minecraft.world.level.storage.LevelResource;
import net.mt1006.mocap.api.v1.MocapAPI;
import net.mt1006.mocap.api.v1.controller.MocapController;
import net.mt1006.mocap.api.v1.io.CommandOutput;
import net.mt1006.mocap.mocap.files.SceneFiles;

public class LifecycleEvent {
    public static void onServerStart(MinecraftServer server)
    {
        // Load configuration from the config folder
        TimeLoop.worldFolder = server.getWorldPath(LevelResource.ROOT);
        TimeLoop.config = TimeLoopConfig.load(TimeLoop.worldFolder);

        // Loop scene manager
        TimeLoop.loopSceneManager = new LoopSceneManager(TimeLoop.config);

        TimeLoop.loopIteration = TimeLoop.config.loopIteration;
        TimeLoop.isLooping = TimeLoop.config.isLooping;
        TimeLoop.loopLengthTicks = TimeLoop.config.loopLengthTicks;
        TimeLoop.maxLoops = TimeLoop.config.maxLoops;
        TimeLoop.maxLoopsType = TimeLoop.config.maxLoopsType;
        TimeLoop.timeSetting = TimeLoop.config.timeSetting;
        TimeLoop.startTimeOfDay = TimeLoop.config.startTimeOfDay;
        TimeLoop.trackTimeOfDay = TimeLoop.config.trackTimeOfDay;
        TimeLoop.tickCounter = TimeLoop.config.tickCounter;
        TimeLoop.ticksLeft = TimeLoop.config.ticksLeft;

        TimeLoop.showLoopInfo = TimeLoop.config.showLoopInfo;
        TimeLoop.displayTimeInTicks = TimeLoop.config.displayTimeInTicks;
        TimeLoop.trackItems = TimeLoop.config.trackItems;
        TimeLoop.entityTrackingDistance = TimeLoop.config.entityTrackingDistance;
        TimeLoop.loopType = TimeLoop.config.loopType;
        TimeLoop.trackChat = TimeLoop.config.trackChat;
        TimeLoop.hurtLoopedPlayers = TimeLoop.config.hurtLoopedPlayers;
        TimeLoop.rewindType = TimeLoop.config.rewindType;
        TimeLoop.trackInventory = TimeLoop.config.trackInventory;
        TimeLoop.trackBlocks = TimeLoop.config.trackBlocks;
        TimeLoop.waitForAllDeaths = TimeLoop.config.waitForAllDeaths;
        TimeLoop.showLoopNumbers = TimeLoop.config.showLoopNumbers;
        TimeLoop.playDistance = TimeLoop.config.playDistance;
        TimeLoop.killsDropLoot = TimeLoop.config.killsDropLoot;
        if (TimeLoop.config.pausedLoops == null) TimeLoop.config.pausedLoops = new java.util.ArrayList<>();

        // Voice interaction settings
        TimeLoop.voiceInteractionEnabled = TimeLoop.config.voiceInteractionEnabled;
        TimeLoop.voiceInteractionThresholdDb = TimeLoop.config.voiceInteractionThresholdDb;
        TimeLoop.voiceInteractionCooldownTicks = TimeLoop.config.voiceInteractionCooldownTicks;
        TimeLoop.voiceAudioDistance = TimeLoop.config.voiceAudioDistance;
        TimeLoop.showPlayerVoiceIcon = TimeLoop.config.showPlayerVoiceIcon;
        TimeLoop.trackVoice = TimeLoop.config.trackVoice;

        TimeLoop.loopSceneManager.setRecordingPlayers(TimeLoop.config.recordingPlayers);

        TimeLoop.server = server;
        
        TimeLoop.serverLevel = server.overworld();
        
        if (TimeLoop.loopBossBar != null) {
            TimeLoop.loopBossBar.visible(false);
        }
        
        // Create the mocap API controller (must happen after MocapMod has initialized)
        MocapAPI.executeAfterInit(() -> {
            TimeLoop.mocapController = MocapAPI.createController(server, TimeLoopExtension.ID);
            if (TimeLoop.mocapController == null) {
                TimeLoop.LOOP_LOGGER.error("Failed to create MocapController!");
                return;
            }

            MocapController mc = TimeLoop.mocapController;

            // Configure mocap settings via the API
            mc.setSetting("experimental_release_warning", "false");
            mc.setSetting("start_as_recorded", "true");
            mc.setSetting("assign_player_name", "true");
            mc.setSetting("start_instantly", "true");
            mc.setSetting("on_death", "continue_synced");
            mc.setSetting("on_change_dimension", "split_recording");
            mc.setSetting("chat_recording", String.valueOf(TimeLoop.trackChat));
            mc.setSetting("invulnerable_playback", String.valueOf(!TimeLoop.hurtLoopedPlayers));
            mc.setSetting("hurt_by_players", String.valueOf(TimeLoop.hurtLoopedPlayers)); // Mocap Plus 1.5.2
            mc.setSetting("hide_recorded_entities", "false");
            mc.setSetting("use_creative_game_mode", String.valueOf(!TimeLoop.hurtLoopedPlayers));
            mc.setSetting("block_actions_playback", String.valueOf(TimeLoop.trackBlocks));
            mc.setSetting("kills_drop_loot", String.valueOf(TimeLoop.killsDropLoot)); // Mocap Plus 1.5.14
            mc.setSetting("hit_range", "1");

            // updateEntitiesToTrack sets both the entity list AND the tracking distance
            TimeLoop.updateEntitiesToTrack(TimeLoop.trackItems);

            TimeLoop.updateVoiceSettings();

            // Ensure player scene files exist
            try {
                TimeLoop.loopSceneManager.forEachPlayerSceneName(sceneName -> {
                    SceneFiles.add(CommandOutput.LOGS, sceneName);
                });
            } catch (Exception e) {
                TimeLoop.LOOP_LOGGER.error("Failed to create player scenes: {}", e.getMessage(), e);
            }

            OldVoiceConverter.convertAll(TimeLoop.worldFolder, TimeLoop.loopSceneManager);
            TimeLoop.LOOP_LOGGER.info("Mocap API controller initialized");
        });
    }

    public static void onServerStopping()
    {
        if (TimeLoop.isLooping) {
            // Capture loop progress BEFORE stopLoop() resets them
            int savedTickCounter = TimeLoop.tickCounter;
            int savedTicksLeft = TimeLoop.ticksLeft;
            int savedIteration = TimeLoop.loopIteration;

            // stopLoop() saves recordings, resets counters
            TimeLoop.stopLoop();

            // Restore the state so the loop resumes where it left off on next server start
            TimeLoop.config.isLooping = true;
            TimeLoop.config.tickCounter = savedTickCounter;
            TimeLoop.config.ticksLeft = savedTicksLeft;
            TimeLoop.config.loopIteration = savedIteration;

            if (TimeLoop.worldFolder != null) {
                TimeLoop.config.save();
            }
        } else {
            // Ensure config is saved even if not looping, might have pending changes
            if (TimeLoop.worldFolder != null) {
                TimeLoop.config.isLooping = false;
                TimeLoop.config.save();
            }
        }
    }
}