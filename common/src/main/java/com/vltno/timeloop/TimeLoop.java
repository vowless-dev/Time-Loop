package com.vltno.timeloop;

import com.vltno.timeloop.compat.TimeLoopExtension;
import com.mojang.serialization.DynamicOps;
import com.vltno.timeloop.types.LoopTypes;
import com.vltno.timeloop.types.MaxLoopsTypes;
import com.vltno.timeloop.types.RewindTypes;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.mt1006.mocap.api.v1.controller.MocapController;
import net.mt1006.mocap.api.v1.controller.config.MocapRecordingConfig;
import net.mt1006.mocap.api.v1.controller.playable.*;
import net.mt1006.mocap.api.v1.io.CommandInfo;
import net.mt1006.mocap.api.v1.io.CommandOutput;
import net.mt1006.mocap.mocap.playing.playable.SceneFile;
import net.mt1006.mocap.mocap.playing.playable.RecordingFile;
import net.mt1006.mocap.mocap.files.SceneFiles;
import net.mt1006.mocap.api.v1.modifiers.MocapModifiers;
import net.mt1006.mocap.api.v1.modifiers.MocapPlayerSkin;
import net.mt1006.mocap.api.v1.modifiers.MocapTime;
import net.mt1006.mocap.api.v1.modifiers.MocapTimeModifiers;
import net.mt1006.mocap.mocap.playing.PlaybackManager;
import net.mt1006.mocap.mocap.playing.playable.ActiveRecording;
import net.mt1006.mocap.mocap.recording.RecordingContext;
import net.mt1006.mocap.mocap.recording.RecordingManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class TimeLoop {
	public static final Logger LOOP_LOGGER = LoggerFactory.getLogger("TimeLoop");
	public static MinecraftServer server;
	public static ServerLevel serverLevel;

	// TODO!!! - MAKE COMPAT FOR ALL MINECRAFT VERSIONS SO IT CAN BE THE SAME BRANCH

	// Mocap API controller - created on server start
	public static MocapController mocapController;

	// Per-player active recordings keyed by player name (for stop/save)
	public static final Map<String, MocapActiveRecording> activeRecordings = new ConcurrentHashMap<>();

	public static LoopBossBar loopBossBar;

	// Initialised from the config
	public static int loopIteration;
	public static int loopLengthTicks;
	public static long startTimeOfDay;
	public static long timeSetting;
	public static boolean trackTimeOfDay;
	public static boolean isLooping;
	public static int maxLoops;
    public static MaxLoopsTypes maxLoopsType;
	public static int tickCounter; // Tracks elapsed ticks
	public static int ticksLeft;

	// Whether mocap scene playback has been started for the current iteration.
	// Reset on iteration advance and server start. Used to trigger playback
	// when the first player joins mid-loop (e.g. after a server restart).
	public static boolean playbackStartedThisIteration;

	public static boolean showLoopInfo;
	public static boolean displayTimeInTicks;
	public static boolean trackItems;
	private static final List<Entity> recordedItems = new ArrayList<>(); // dropped items and placed vehicles saved in the last recordings
	public static int entityTrackingDistance;
	public static LoopTypes loopType;
	public static boolean trackChat;
	public static boolean hurtLoopedPlayers;
	public static RewindTypes rewindType;
	public static boolean trackInventory;

    public static boolean voiceChatLoaded;
    public static boolean voiceInteractionLoaded;

    // Voice interaction settings (sculk / warden game events)
    public static boolean voiceInteractionEnabled;
    public static int voiceInteractionThresholdDb;
    public static int voiceInteractionCooldownTicks;
    public static float voiceAudioDistance;

    // Whether to show the SVC speaker icon above looped player entities
    public static boolean showPlayerVoiceIcon;

    // Whether voice chat audio is recorded during the loop
    public static boolean trackVoice;
		public static TimeLoopConfig config;
	public static LoopSceneManager loopSceneManager;
	public static Path worldFolder;

	// Looped players place and break blocks
	public static boolean trackBlocks;
	// With the "death" loop type it only restarts after everyone died
	public static boolean waitForAllDeaths;
	// Adds the number of the loop to names of looped players
	public static boolean showLoopNumbers;
	public static int playDistance;
	public static boolean killsDropLoot;
	public static final Set<String> diedPlayers = new HashSet<>();

	/** Vehicles without this tag aren't recorded, otherwise every horse and pig near players would be duplicated. */
	private static final String VEHICLE_TAG = "timeloop_vehicle";
	private static final List<Entity> newVehicles = new ArrayList<>();
	private static final Set<Entity> placedVehicles = new HashSet<>();

	public static final java.util.Queue<Runnable> delayedTasks = new java.util.concurrent.ConcurrentLinkedQueue<>();

	public static void queueTask(Runnable task) {
		delayedTasks.add(task);
	}

	public static void init() {
		loopBossBar = new LoopBossBar();
		TimeLoopExtension.register();

		LOOP_LOGGER.info("Initializing TimeLoop mod (Common)");
	}

	/**
	 * Returns the {@link CommandInfo} for the current server level from the mocap controller.
	 */
	public static CommandInfo getMocapCommandInfo() {
		return mocapController.getCommandInfo();
	}

    public static void handlePlayerDimensionChange(ServerPlayer player) {
        if (!isLooping) return;

        PlayerData playerData = loopSceneManager.getRecordingPlayer(player.getName().getString());
        if (playerData == null || !playerData.getActive()) return;

        ResourceKey<Level> currentDimension = player.level().dimension();
        ResourceKey<Level> lastDimension = playerData.getLastDimensionKey();

        // Check if dimension has actually changed since the last update
        if (currentDimension.equals(lastDimension)) {
            return;
        }

        playerData.incrementActiveRecordingIndex();
        playerData.nextSegment();

        playerData.addTempOffset(convertTicksToSeconds(tickCounter));

        LOOP_LOGGER.info("Player '{}' changed dimension. New active recording index is now {}. Temp offsets are {}",
                player.getName().getString(), playerData.getActiveRecordingIndex(), playerData.getTempOffsets());

        // Update the player's state
        playerData.setLastDimensionKey(currentDimension);
    }

	/** Called when an entity is created, but not when it's loaded with a chunk. */
	public static void onEntityCreated(Entity entity) {
		if (isLooping && entity instanceof VehicleEntity) { newVehicles.add(entity); }
	}

	/** Marks vehicles which are ridden or were placed by recorded players. */
	public static void updateVehicles() {
		List<ServerPlayer> players = new ArrayList<>();
		loopSceneManager.forEachRecordingPlayer(playerData -> {
			ServerPlayer player = playerData.getActive() ? server.getPlayerList().getPlayerByName(playerData.getName()) : null;
			if (player != null) { players.add(player); }
		});

		for (ServerPlayer player : players) {
			if (player.getVehicle() != null) { markVehicle(player.getVehicle()); }
		}
		for (Entity entity : newVehicles) {
			boolean nearPlayer = players.stream().anyMatch(player -> player.level() == entity.level() && player.distanceTo(entity) < 8.0f);
			if (nearPlayer && markVehicle(entity)) { placedVehicles.add(entity); }
		}
		newVehicles.clear();
	}

	private static boolean markVehicle(Entity entity) {
		if (entity.entityTags().contains(PlaybackManager.MOCAP_ENTITY_TAG)) return false;
		if (!entity.entityTags().contains(VEHICLE_TAG)) { entity.addTag(VEHICLE_TAG); }
		return true;
	}

	/** Called when a player respawns or leaves. */
	public static void checkDeaths() {
		if (!isLooping || !loopType.equals(LoopTypes.DEATH) || diedPlayers.isEmpty()) return;

		List<String> alive = new ArrayList<>();
		loopSceneManager.forEachRecordingPlayer(playerData -> {
			String name = playerData.getName();
			if (playerData.getActive() && !diedPlayers.contains(name) && server.getPlayerList().getPlayerByName(name) != null) { alive.add(name); }
		});

		if (alive.isEmpty() || !waitForAllDeaths) {
			runLoopIteration();
			return;
		}
		for (String name : diedPlayers) {
			ServerPlayer player = server.getPlayerList().getPlayerByName(name);
			if (player != null) { player.sendSystemMessage(Component.literal("Waiting for " + String.join(", ", alive))); }
		}
	}

	/**
	 * Runs the next iteration of the loop.
	 */
	public static void runLoopIteration() {
        if (!isLooping) {
            LOOP_LOGGER.warn("Tried to iterate but not looping!");
            return;
        }
        if (loopIteration + 1 >= maxLoops && maxLoops != 0 && maxLoopsType == MaxLoopsTypes.STOP_LOOP) {
            stopLoop();
            return;
        }
		LOOP_LOGGER.info("Starting iteration {} of loop", loopIteration);
		diedPlayers.clear();
		recordedItems.clear();
		saveRecordings();
		recordedItems.forEach(Entity::discard); // looped players will drop or place them again
		recordedItems.clear();
		newVehicles.clear();
		placedVehicles.clear();
		removeOldSceneEntries();
		PlaybackManager.stopAll(CommandOutput.DUMMY, null);
		playbackStartedThisIteration = false;
		startRecordings();
		if (trackTimeOfDay) { setDayTime(startTimeOfDay); }

		tickCounter = 0;
		ticksLeft = loopLengthTicks;

        loopIteration++;

		// Rewind active players (inventory, position) before starting playback
		loopSceneManager.forEachRecordingPlayer(playerData -> {
            if (!playerData.getActive()) return;

			String playerName = playerData.getName();
			Vec3 startPosition = playerData.getStartPosition();
			Vec3 joinPosition = playerData.getJoinPosition();
			CompoundTag inventoryTag = playerData.getInventoryTag();

			Player player = server.getPlayerList().getPlayerByName(playerName);
            if (player == null) {
                LOOP_LOGGER.warn("Player {} is offline, skipping rewind.", playerName);
                return;
            }

			HolderLookup.Provider provider = server.registryAccess();

			if (trackInventory) {
				loadFullInventory(player, inventoryTag, provider);
			}

            if (!rewindType.equals(RewindTypes.NONE)) {
                // Teleport to the dimension the player was in when the loop started,
                // not whatever dimension they happen to be in now.
                ResourceKey<Level> startDimKey = playerData.getStartDimensionKey();
                ServerLevel targetLevel = startDimKey != null
                        ? server.getLevel(startDimKey)
                        : (ServerLevel) player.level();
                if (targetLevel == null) targetLevel = (ServerLevel) player.level();
                Set<Relative> absoluteMovement = Collections.emptySet();
                float yaw = player.getYRot();
                float pitch = player.getXRot();
                boolean setCamera = false;

                Vec3 teleportPosition = Vec3.ZERO;
                switch (rewindType) {
                    case START_POSITION -> {
                        if (startPosition == null) {
                            LOOP_LOGGER.error("Player {} has no start position yet. Defaulting to join position.", playerName);
                            teleportPosition = joinPosition;
                        } else {
                            teleportPosition = startPosition;
                        }
                    }
                    case JOIN_POSITION -> {
                        if (joinPosition == null) {
                            LOOP_LOGGER.error("Player {} has no join position yet. (somehow??)", playerName);
                            return;
                        }
                        teleportPosition = joinPosition;
                    }
                    case CHECKPOINT -> {
                        Vec3 checkpoint = playerData.getCheckpoint();
                        if (checkpoint == null) {
                            teleportPosition = startPosition != null ? startPosition : joinPosition; // no checkpoint yet
                        } else {
                            teleportPosition = checkpoint;
                            for (ServerLevel level : server.getAllLevels()) {
                                if (level.dimension().toString().equals(playerData.getCheckpointDimension())) targetLevel = level;
                            }
                        }
                    }
                    case SPAWN_POSITION -> {
                        Vec3 spawnPosition = Vec3.atBottomCenterOf(server.overworld().getRespawnData().pos());
                        if (spawnPosition == null) {
                            LOOP_LOGGER.error("Server has no spawn position yet. (somehow??)");
                            return;
                        }
                        teleportPosition = spawnPosition;
                    }
                }
                player.teleportTo(targetLevel, teleportPosition.x, teleportPosition.y, teleportPosition.z, absoluteMovement, yaw, pitch, setCamera);
            }
            playerData.setLastDimensionKey(player.level().dimension());
		});

		// Start mocap scene + playback for all players
		startPlaybackForAllPlayers();

		config.loopIteration = loopIteration;
		config.save();
		LOOP_LOGGER.info("Completed loop iteration {}", loopIteration - 1);
	}

	/**
	 * Starts and initialises the loop.
	 */
	public static void startLoop() {
		if (isLooping) {
			LOOP_LOGGER.info("Attempted to start already running recording loop");
			return;
		}
		if (showLoopInfo) {
			loopBossBar.visible(loopType.equals(LoopTypes.DURATION) || loopType.equals(LoopTypes.TIME_OF_DAY));
		}

		loopSceneManager.forEachRecordingPlayer(playerData -> {
            if (!playerData.getActive()) return;

			String playerName = playerData.getName();
			Player player = server.getPlayerList().getPlayerByName(playerName);
			if (player == null) {
				LOOP_LOGGER.warn("Cannot initialize loop for offline player: {}", playerName);
				return;
			}

			HolderLookup.Provider provider = server.registryAccess();

			CompoundTag invTag = saveFullInventory(player, provider);
    		playerData.setInventoryTag(invTag);

			playerData.setStartPosition(player.position());
			playerData.setStartDimensionKey(player.level().dimension());
			playerData.setLastDimensionKey(player.level().dimension());
		});

        startTimeOfDay = getDayTime();
		isLooping = true;
		config.isLooping = true;
		tickCounter = 0;
		ticksLeft = loopLengthTicks;
		playbackStartedThisIteration = false;
		diedPlayers.clear();
		newVehicles.clear();
		placedVehicles.clear();
		LOOP_LOGGER.info("Starting Loop");
		startRecordings();
	}

	/**
	 * Starts the recordings via the mocap API.
	 */
	public static void startRecordings() {
		loopSceneManager.forEachRecordingPlayer(playerData -> {
            if (!playerData.getActive()) return;

			String playerName = playerData.getName();
			playerData.resetActiveRecordingIndex();
			playerData.resetTempOffsets();
			playerData.resetSegments();

			ServerPlayer player = server.getPlayerList().getPlayerByName(playerName);
			if (player == null) {
				LOOP_LOGGER.warn("Cannot start recording for offline player: {}", playerName);
				return;
			}

			MocapRecordingConfig recConfig = MocapRecordingConfig.createFromSettings();
			MocapActiveRecording recording = mocapController.startRecording(player, recConfig, true);
			if (recording != null) {
				activeRecordings.put(playerName, recording);
				LOOP_LOGGER.info("Started mocap recording for player: {}", playerName);
			} else {
				LOOP_LOGGER.error("Failed to start mocap recording for player: {}", playerName);
			}
		});
	}

	/**
	 * Saves the recordings via the mocap API for all active players.
	 */
	private static void addRecordedItems(RecordingContext ctx) {
		ctx.getTrackedEntities().forEach(tracked -> {
			if (tracked.getEntity() instanceof ItemEntity || placedVehicles.contains(tracked.getEntity())) { recordedItems.add(tracked.getEntity()); }
		});
	}

	public static void saveRecordings() {
		loopSceneManager.forEachRecordingPlayer(playerData -> {
			if (!playerData.getActive()) return;
			saveRecordingForPlayer(playerData);
		});
	}

	/**
	 * Saves <b>all</b> mocap recordings for a single player and adds them to
	 * the player's scene file.
	 */
	public static void saveRecordingForPlayer(PlayerData playerData) {
		CommandOutput out = CommandOutput.LOGS;
		String playerName = playerData.getName();
		String playerSceneName = loopSceneManager.getPlayerSceneName(playerName);

		MocapSceneFile sceneFile = SceneFile.get(out, playerSceneName);
		if (sceneFile == null || !sceneFile.exists()) {
			LOOP_LOGGER.error("Scene file '{}' not found for player: {}", playerSceneName, playerName);
			return;
		}

		ArrayList<Float> offsets = playerData.getTempOffsets();
		int recordingIndex = 0;

		// -- 1. Save the primary recording FIRST ------------------------------
		MocapActiveRecording primaryRec = activeRecordings.remove(playerName);
		if (primaryRec != null && primaryRec.exists()) {
			RecordingContext primaryCtx = ((ActiveRecording) primaryRec).ctx;
			primaryCtx.stop(out);

			if (primaryCtx.getState() == RecordingContext.State.WAITING_FOR_DECISION) {
				String recordingName = String.format("%s_loop%d", playerName.toLowerCase(), loopIteration);
				MocapRecordingFile savedFile = primaryRec.save(out, recordingName);
				if (savedFile != null) {
					float delay = (recordingIndex < offsets.size()) ? offsets.get(recordingIndex) : 0f;
					sceneFile.add(out, savedFile, buildDelayModifiers(delay));
					addRecordedItems(primaryCtx);
					LOOP_LOGGER.info("Saved '{}' to scene '{}' with delay {}s",
							recordingName, playerSceneName, delay);
					recordingIndex++;
				} else {
					LOOP_LOGGER.error("Failed to save primary recording '{}' for player: {}",
							recordingName, playerName);
				}
			} else {
				LOOP_LOGGER.warn("Primary recording for '{}' failed to stop properly (state: {}). Skipping save.", playerName, primaryCtx.getState());
			}
		} else {
			LOOP_LOGGER.warn("No primary mocap recording found for player: {}", playerName);
		}

		// -- 2. Find and save split recording contexts ----------------------
		List<RecordingContext> splitContexts = new ArrayList<>();
		for (RecordingContext ctx : new ArrayList<>(RecordingManager.allContexts())) {
			if (!ctx.source.name.equals(TimeLoopExtension.RECORDING_SOURCE)) continue;
			if (!ctx.recordedPlayer.getName().getString().equals(playerName)) continue;
			if (ctx.getState().removed) continue;
			splitContexts.add(ctx);
		}

		for (RecordingContext ctx : splitContexts) {
			ctx.stop(out);
			if (ctx.getState() != RecordingContext.State.WAITING_FOR_DECISION) {
				LOOP_LOGGER.warn("Split context for {} in unexpected state: {}, skipping",
						playerName, ctx.getState());
				continue;
			}

			MocapActiveRecording splitRec = ActiveRecording.get(ctx);
			String recordingName = String.format("%s_loop%d_%d",
					playerName.toLowerCase(), loopIteration, recordingIndex + 1);

			MocapRecordingFile savedFile = splitRec.save(out, recordingName);
			if (savedFile != null) {
				float delay = (recordingIndex < offsets.size()) ? offsets.get(recordingIndex) : 0f;
				sceneFile.add(out, savedFile, buildDelayModifiers(delay));
				addRecordedItems(ctx);
				LOOP_LOGGER.info("Saved split '{}' to scene '{}' with delay {}s",
						recordingName, playerSceneName, delay);
				recordingIndex++;
			} else {
				LOOP_LOGGER.error("Failed to save split recording '{}' for player: {}",
						recordingName, playerName);
			}
		}

		if (recordingIndex == 0) {
			LOOP_LOGGER.warn("No recordings saved for player: {}", playerName);
		}
	}

	/**
	 * Builds a {@link MocapModifiers} with a start delay, or empty if delay is zero.
	 */
	private static MocapModifiers buildDelayModifiers(float delaySeconds) {
		MocapModifiers modifiers = MocapModifiers.empty();
		if (delaySeconds > 0f) {
			MocapTimeModifiers timeMods = modifiers.getTimeModifiers()
					.withStartDelay(MocapTime.fromSeconds(delaySeconds));
			modifiers = modifiers.withTimeModifiers(timeMods);
		}
		return modifiers;
	}

	/**
	 * Stops the loop.
	 */
	public static void stopLoop() {
		if (isLooping) {
			LOOP_LOGGER.info("Stopping loop");

			isLooping = false;
            config.isLooping = false;

            tickCounter = 0;
            config.tickCounter = 0;

            ticksLeft = loopLengthTicks;
            config.ticksLeft = loopLengthTicks;

			loopBossBar.visible(false);
			saveRecordings();
			loopSceneManager.saveRecordingPlayers();
			PlaybackManager.stopAll(CommandOutput.DUMMY, null);
    			config.save();
			LOOP_LOGGER.info("Loop stopped!");
		}
	}

	/**
	 * Starts mocap scene playback and playback for all recording players
	 * that have previous iterations.
	 */
	public static void startPlaybackForAllPlayers() {
		if (loopIteration <= 0) return;

		LOOP_LOGGER.info("Starting playback for all players (iteration {})", loopIteration);

		CommandInfo info = getMocapCommandInfo();

		loopSceneManager.forEachRecordingPlayer(playerData -> {
			String playerName = playerData.getName();
			String playerNickname = playerData.getNickname();
			Skin playerSkin = playerData.getSkin();
			String playerSceneName = loopSceneManager.getPlayerSceneName(playerName);

			MocapPlayerSkin mocapSkin = switch (playerSkin.skinType) {
				case MINESKIN -> MocapPlayerSkin.fromMineSkin(playerSkin.value);
				case FILE -> MocapPlayerSkin.fromFile(playerSkin.value);
				default -> MocapPlayerSkin.fromPlayer(playerSkin.value);
			};
			MocapModifiers modifiers = MocapModifiers.playerName(playerNickname)
					.withPlayerSkin(mocapSkin);

			MocapSceneFile sceneFile = SceneFile.get(CommandOutput.LOGS, playerSceneName);
			if (sceneFile != null && sceneFile.exists()) {
				try {
					updateLoopNumbers(sceneFile, playerNickname);
					startLoops(sceneFile, info, modifiers);
					LOOP_LOGGER.info("Started mocap playback for scene '{}' as '{}'", playerSceneName, playerNickname);
				} catch (Exception e) {
					LOOP_LOGGER.error("Failed to start mocap playback for scene '{}': {}", playerSceneName, e.getMessage(), e);
				}
			} else {
				LOOP_LOGGER.warn("Scene file '{}' not found, skipping playback for player: {}", playerSceneName, playerName);
			}
		});

		playbackStartedThisIteration = true;
	}

	/** Paused loops, and with playDistance loops that start far from every player, are left out (issue #25). */
	private static void startLoops(MocapSceneFile sceneFile, CommandInfo info, MocapModifiers modifiers) {
		List<? extends MocapSceneElement> elements = sceneFile.getAll(CommandOutput.LOGS);
		if (elements == null) return;
		List<MocapSceneElement> toPlay = new ArrayList<>();
		for (MocapSceneElement element : elements) {
			if (shouldPlay(element)) toPlay.add(element);
		}
		if (toPlay.size() == elements.size()) {
			sceneFile.startPlayback(info, modifiers);
			return;
		}
		for (MocapSceneElement element : toPlay) {
			MocapPlayable playable = element.getPlayable(info);
			if (playable != null) playable.startPlayback(info, element.getModifiers().mergeWithParent(modifiers));
		}
		LOOP_LOGGER.info("Started {} of {} loops of scene '{}'", toPlay.size(), elements.size(), sceneFile.getName());
	}

	private static boolean shouldPlay(MocapSceneElement element) {
		if (config.pausedLoops != null && config.pausedLoops.contains(element.getName())) return false;
		if (playDistance <= 0 || element.getName().startsWith(".") || server == null) return true; // a scene: a loop split by a dimension change

		MocapRecordingFile file = MocapRecordingFile.get(CommandOutput.LOGS, element.getName());
		MocapRecordingFile.Info recording = file != null ? file.getInfo(CommandOutput.LOGS) : null;
		if (recording == null) return true;
		Object dimension = recording.assignedDimensionId();
		for (net.minecraft.server.level.ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player instanceof net.mt1006.mocap.utils.FakePlayer) continue;
			if (dimension != null && !player.level().dimension().toString().contains(dimension + "]")) continue;
			if (player.position().distanceTo(recording.startPos()) <= playDistance) return true;
		}
		return false;
	}

	/**
	 * Pauses or resumes loops of a player, the first loop has number 1. Paused loops don't play until they're resumed.
	 *
	 * @return number of changed loops, -1 if the player doesn't exist
	 */
	public static int pauseLoops(String playerName, int from, int to, boolean pause) {
		PlayerData playerData = loopSceneManager.getRecordingPlayer(playerName);
		MocapSceneFile sceneFile = playerData != null ? SceneFile.get(CommandOutput.LOGS, loopSceneManager.getPlayerSceneName(playerData.getName())) : null;
		List<? extends MocapSceneElement> elements = sceneFile != null && sceneFile.exists() ? sceneFile.getAll(CommandOutput.LOGS) : null;
		if (elements == null) return -1;

		Set<Integer> changed = new HashSet<>();
		for (MocapSceneElement element : elements) {
			int number = TimeLoopExtension.getIteration(element.getName()) + 1;
			if (number <= 0 || number < from || number > to) continue;
			boolean paused = config.pausedLoops.contains(element.getName());
			if (paused == pause) continue;
			if (pause) config.pausedLoops.add(element.getName());
			else config.pausedLoops.remove(element.getName());
			changed.add(number);
		}
		if (!changed.isEmpty()) config.save();
		return changed.size();
	}

	/** Names of scene elements are used instead of the name of the scene. */
	private static void updateLoopNumbers(MocapSceneFile sceneFile, String nickname) {
		List<? extends MocapSceneElement> elements = sceneFile.getAll(CommandOutput.LOGS);
		if (elements == null) return;

		boolean changed = false;
		List<MocapSceneElement> newElements = new ArrayList<>();
		for (MocapSceneElement element : elements) {
			String name = null;
			int iteration = showLoopNumbers ? TimeLoopExtension.getIteration(element.getName()) : -1;
			if (iteration != -1) {
				String number = "#" + (iteration + 1);
				name = nickname.substring(0, Math.min(nickname.length(), 16 - number.length())) + number;
			}
			changed |= !Objects.equals(name, element.getModifiers().getPlayerName());
			newElements.add(element.withModifiers(element.getModifiers().withPlayerName(name)));
		}
		if (changed) { sceneFile.replaceAll(CommandOutput.LOGS, newElements); }
	}

	/**
	 * Deletes recordings of a player from given loops, the first loop has number 1.
	 *
	 * @return number of deleted loops, -1 if the player doesn't exist
	 */
	public static int deleteLoops(String playerName, int from, int to) {
		PlayerData playerData = loopSceneManager.getRecordingPlayer(playerName);
		MocapSceneFile sceneFile = playerData != null ? SceneFile.get(CommandOutput.LOGS, loopSceneManager.getPlayerSceneName(playerData.getName())) : null;
		List<? extends MocapSceneElement> elements = sceneFile != null && sceneFile.exists() ? sceneFile.getAll(CommandOutput.LOGS) : null;
		if (elements == null) return -1;

		List<MocapSceneElement> toKeep = new ArrayList<>(), toDelete = new ArrayList<>();
		Set<Integer> deleted = new HashSet<>();
		for (MocapSceneElement element : elements) {
			int number = TimeLoopExtension.getIteration(element.getName()) + 1;
			boolean delete = number > 0 && number >= from && number <= to;
			(delete ? toDelete : toKeep).add(element);
			if (delete) { deleted.add(number); }
		}
		if (toDelete.isEmpty()) return 0;

		sceneFile.replaceAll(CommandOutput.LOGS, toKeep);
		toDelete.forEach(element -> removeRecording(element.getName()));
		return deleted.size();
	}

	public static void modifyPlayerAttributes(String targetPlayerName, String newPlayerNickname, Skin newSkin) {
        PlayerData targetPlayer = loopSceneManager.getRecordingPlayer(targetPlayerName);
        if (targetPlayer == null) {
            LOOP_LOGGER.error("Cannot modify attributes: player '{}' not found in recording players", targetPlayerName);
            return;
        }

        targetPlayer.setNickname(newPlayerNickname);
        targetPlayer.setSkin(newSkin);
        LOOP_LOGGER.info("Modified loop attributes for player '{}' -> '{}' with skin '{}'", targetPlayerName, newPlayerNickname, newSkin.value);
	}

	/**
	 * Updates the entities to be tracked for recording and playback settings.
	 */
	public static void updateEntitiesToTrack(boolean items) {
		if (mocapController == null) return;
		mocapController.setSetting("track_entities", "$" + VEHICLE_TAG + (items ? ";@items" : ""));
		mocapController.setSetting("play_entities", "@vehicles;@minecarts" + (items ? ";@items" : ""));
		mocapController.setSetting("entity_tracking_distance", String.valueOf(entityTrackingDistance));
	}

	/** Voices are recorded and played by Motion Capture, it only applies Time Loop settings to it. */
	public static void updateVoiceSettings() {
		if (mocapController == null) return;
		// 0 means the same distance as the one used by Simple Voice Chat
		float distance = voiceAudioDistance != TimeLoopConfig.DEFAULT_VOICE_DISTANCE ? voiceAudioDistance : 0.0f;

		mocapController.setSetting("record_voice", String.valueOf(trackVoice));
		mocapController.setSetting("voice_distance", String.valueOf(distance));
		mocapController.setSetting("show_voice_icon", String.valueOf(showPlayerVoiceIcon));
		mocapController.setSetting("voice_vibrations", String.valueOf(voiceInteractionEnabled));
		mocapController.setSetting("voice_vibrations_threshold", String.valueOf((double) voiceInteractionThresholdDb));
		mocapController.setSetting("voice_vibrations_cooldown", String.valueOf(convertTicksToSeconds(voiceInteractionCooldownTicks)));
	}

	public static void updateInfoBar(int time, int timeLeft) {
		if (showLoopInfo && isLooping) {
			if (displayTimeInTicks) { loopBossBar.setBossBarName("Time Left: " + timeLeft); }
			else {loopBossBar.setBossBarName("Time Left: " + convertTicksToTime(timeLeft));}

			loopBossBar.setBossBarPercentage(time, timeLeft);
		}
	}

	/**
	 * Removes a recording through mocap, which also forgets it (command suggestions and so on).
	 */
	public static void removeRecording(String recording) {
		RecordingFile file = RecordingFile.get(CommandOutput.LOGS, recording);
		if (file != null && file.exists() && file.remove(CommandOutput.LOGS)) {
			LOOP_LOGGER.info("Removed recording '{}'", recording);
		} else {
			LOOP_LOGGER.error("Failed to remove recording '{}'", recording);
		}
	}

	/** Sends the state of the loop to a player, false if the client of the player doesn't have Time Loop. Set by the loader. */
	public static java.util.function.BiPredicate<net.minecraft.server.level.ServerPlayer, com.vltno.timeloop.network.StatePayload> stateSender = (player, payload) -> false;

	/**
	 * Resets the loop: looped players are gone and the next loop starts at 0. The recordings of the loop are removed through mocap,
	 * which forgets them too, and the scenes of the loop are removed and made again empty.
	 * @return what was done, for the player
	 */
	public static String resetLoop() {
		if (isLooping) stopLoop();
		PlaybackManager.stopAll(CommandOutput.DUMMY, null);
		int removed = loopRecordingNames().size();
		removeAllRecordings();

		for (String sceneName : loopSceneManager.getAllPlayerSceneNames()) {
			SceneFile scene = SceneFile.get(CommandOutput.LOGS, sceneName);
			if (scene != null && scene.exists()) scene.remove(CommandOutput.LOGS);
			SceneFiles.add(CommandOutput.LOGS, sceneName);
		}

		loopIteration = 0;
		config.loopIteration = 0;
		config.save();
		return "Loop reset, removed " + removed + (removed == 1 ? " recording" : " recordings");
	}

	/** @return names of the recordings of the loop, "<player>_loop..." of every looped player */
	private static List<String> loopRecordingNames() {
		List<String> names = new ArrayList<>();
		Path recordingsDir = worldFolder.resolve("mocap_files").resolve("recordings");
		if (!Files.isDirectory(recordingsDir)) return names;
		Set<String> prefixes = new HashSet<>();
		loopSceneManager.forEachRecordingPlayer(pd -> prefixes.add(pd.getName().toLowerCase() + "_loop"));
		try (var stream = Files.newDirectoryStream(recordingsDir, "*.mcmocap_rec")) {
			for (Path file : stream) {
				String fileName = file.getFileName().toString();
				String stem = fileName.substring(0, fileName.length() - ".mcmocap_rec".length());
				if (prefixes.stream().anyMatch(stem::startsWith)) names.add(stem);
			}
		} catch (IOException e) {
			LOOP_LOGGER.error("Failed to list the recordings of the loop", e);
		}
		return names;
	}

	public static void removeAllRecordings() {
		loopRecordingNames().forEach(TimeLoop::removeRecording);
	}

	/**
	 * Removes outdated entries from the scene file to ensure the number of subscenes does not exceed the maximum allowed loops.
	 */
	private static void removeOldSceneEntries() {
		if (maxLoops < 1) return;
		if (maxLoopsType != MaxLoopsTypes.KEEP_NEWEST && maxLoopsType != MaxLoopsTypes.KEEP_NEWEST_DELETE) return;
		if ((loopIteration + 1) <= maxLoops) return;

		CommandOutput out = CommandOutput.LOGS;
		int entriesToRemove = loopIteration - maxLoops;

		loopSceneManager.forEachRecordingPlayer(playerData -> {
			String playerSceneName = loopSceneManager.getPlayerSceneName(playerData.getName());
			if (playerSceneName == null || playerSceneName.isBlank()) return;

			MocapSceneFile sceneFile = SceneFile.get(out, playerSceneName);
			if (sceneFile == null || !sceneFile.exists()) return;

			List<? extends MocapSceneElement> elements = sceneFile.getAll(out);
			if (elements == null || elements.size() <= maxLoops) return;

			List<MocapSceneElement> toKeep = new ArrayList<>();
			for (MocapSceneElement element : elements) {
				String name = element.getName();
				int elemLoop = TimeLoopExtension.getIteration(name);
				if (elemLoop == -1 || elemLoop > entriesToRemove) {
					toKeep.add(element);
				} else if (maxLoopsType == MaxLoopsTypes.KEEP_NEWEST_DELETE) {
					removeRecording(name);
				}
			}

			sceneFile.replaceAll(out, toKeep);
			LOOP_LOGGER.info("Trimmed scene '{}': kept {} of {} entries",
					playerSceneName, toKeep.size(), elements.size());
		});
	}

	/**
	 * Converts time in ticks to HH:MM:SS
	 */
	public static String convertTicksToTime(int ticks) {
		int time = ticks / 20;
		int hours = time / 3600;
		int minutes = (time % 3600) / 60;
		int seconds = time % 60;
		return String.format("%02d:%02d:%02d", hours, minutes, seconds);
	}

    public static float convertTicksToSeconds(int ticks) {
        return ticks / 20f;
    }

    public static long getDayTime() {
        return serverLevel.getOverworldClockTime();
    }

    public static void setDayTime(long time) {
        serverLevel.clockManager().setTotalTicks(serverLevel.registryAccess().getOrThrow(WorldClocks.OVERWORLD), time);
    }

    private static final EquipmentSlot[] ARMOR_SLOTS = new EquipmentSlot[] {
            EquipmentSlot.FEET,
            EquipmentSlot.LEGS,
            EquipmentSlot.CHEST,
            EquipmentSlot.HEAD
    };

    private static CompoundTag stackToNbt(ItemStack stack, HolderLookup.Provider provider) {
        if (stack.isEmpty()) {
            return new CompoundTag();
        }

        DynamicOps<Tag> ops = provider.createSerializationContext(NbtOps.INSTANCE);

        Tag resultTag = ItemStack.CODEC.encodeStart(ops, stack)
                .getOrThrow(error -> new IllegalStateException("Failed to encode ItemStack: " + error));

        return (CompoundTag) resultTag;
    }

    private static ItemStack stackFromNbt(CompoundTag itemTag, HolderLookup.Provider provider) {
        if (itemTag.isEmpty()) {
            return ItemStack.EMPTY;
        }

        DynamicOps<Tag> ops = provider.createSerializationContext(NbtOps.INSTANCE);

        return ItemStack.CODEC.parse(ops, itemTag)
                .result().orElse(ItemStack.EMPTY);
    }

    public static CompoundTag saveFullInventory(Player player, HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        Inventory inventory = player.getInventory();

        // 1. Main inventory (Slots 0-35)
        ListTag main = new ListTag();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = inventory.getItem(i); // Use getItem(index)

            main.add(stackToNbt(stack, provider)); // Use Codec helper
        }
        tag.put("main", main);

        // 2. Armour (Iterate using the explicit, fixed array)
        ListTag armor = new ListTag();
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack stack = player.getItemBySlot(slot); // Use player.getItemBySlot()

            armor.add(stackToNbt(stack, provider)); // Use Codec helper
        }
        tag.put("armor", armor);

        // 3. Offhand (Single slot)
        ListTag offhand = new ListTag();
        ItemStack offhandStack = player.getItemBySlot(EquipmentSlot.OFFHAND);

        offhand.add(stackToNbt(offhandStack, provider)); // Use Codec helper
        tag.put("offhand", offhand);

        return tag;
    }

    public static void loadFullInventory(Player player, CompoundTag tag, HolderLookup.Provider provider) {
        Inventory inventory = player.getInventory();

        // FIX 1: CompoundTag.getList(String key) now returns Optional<ListTag>.
        // We use .orElseGet(ListTag::new) to handle the Optional and missing tag.
        ListTag main = tag.getList("main").orElseGet(ListTag::new);

        // 1. Main inventory
        for (int i = 0; i < 36; i++) {

            // FIX 2: ListTag.getCompound(i) returns Optional<CompoundTag>.
            // We check bounds and unwrap the Optional, defaulting to a new empty tag.
            Optional<CompoundTag> optionalItemTag = i < main.size()
                    ? main.getCompound(i)
                    : Optional.empty();

            CompoundTag itemTag = optionalItemTag.orElseGet(CompoundTag::new);

            // FIX 3: Use stackFromNbt helper to handle ItemStack deserialization.
            ItemStack stack = stackFromNbt(itemTag, provider);

            inventory.setItem(i, stack);
        }

        // 2. Armour (Load using the explicit, fixed array)
        // FIX 1: CompoundTag.getList(String key) now returns Optional<ListTag>.
        ListTag armor = tag.getList("armor").orElseGet(ListTag::new);

        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            EquipmentSlot slot = ARMOR_SLOTS[i];

            // FIX 2: ListTag.getCompound(i) returns Optional<CompoundTag>.
            Optional<CompoundTag> optionalItemTag = i < armor.size()
                    ? armor.getCompound(i)
                    : Optional.empty();

            CompoundTag itemTag = optionalItemTag.orElseGet(CompoundTag::new);

            // FIX 3: Use stackFromNbt helper.
            ItemStack stack = stackFromNbt(itemTag, provider);

            player.setItemSlot(slot, stack);
        }

        // 3. Offhand (Single slot)
        // FIX 1: CompoundTag.getList(String key) now returns Optional<ListTag>.
        ListTag offhand = tag.getList("offhand").orElseGet(ListTag::new);

        if (!offhand.isEmpty()) {
            // FIX 2: ListTag.getCompound(0) returns Optional<CompoundTag>.
            Optional<CompoundTag> optionalItemTag = offhand.getCompound(0);

            CompoundTag itemTag = optionalItemTag.orElseGet(CompoundTag::new);

            // FIX 3: Use stackFromNbt helper.
            ItemStack stack = stackFromNbt(itemTag, provider);

            player.setItemSlot(EquipmentSlot.OFFHAND, stack);
        } else {
            player.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        }
    }
}