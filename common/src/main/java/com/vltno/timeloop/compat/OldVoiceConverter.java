package com.vltno.timeloop.compat;

import com.vltno.timeloop.LoopSceneManager;
import com.vltno.timeloop.TimeLoop;
import net.mt1006.mocap.api.v1.controller.playable.MocapSceneElement;
import net.mt1006.mocap.api.v1.controller.playable.MocapSceneFile;
import net.mt1006.mocap.api.v1.extension.actions.MocapAction;
import net.mt1006.mocap.api.v1.extension.actions.MocapTickAction;
import net.mt1006.mocap.api.v1.io.CommandOutput;
import net.mt1006.mocap.mocap.actions.NextTick;
import net.mt1006.mocap.mocap.actions.Voice;
import net.mt1006.mocap.mocap.files.RecordingData;
import net.mt1006.mocap.mocap.files.RecordingTrimmer;
import net.mt1006.mocap.mocap.playing.playable.RecordingFile;
import net.mt1006.mocap.mocap.playing.playable.SceneFile;
import net.mt1006.mocap.voice.VoiceFrame;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Before voices were recorded by Motion Capture, they were saved by Time Loop in separate files.
 * This class moves them to mocap recordings, so voices from old loops aren't lost.
 */
public final class OldVoiceConverter {
    private static final String OLD_DIRECTORY = "timeloop_audio", CONVERTED_DIRECTORY = "timeloop_audio_converted";
    private static final Pattern FILE_PATTERN = Pattern.compile("iter_(\\d+)_seg_(\\d+)\\.tlva");
    private static final int MAGIC = 0x544C5641; // "TLVA"
    private static final int FORMAT_VERSION = 1;

    private OldVoiceConverter() {}

    /** Has to be called after mocap files are initialized. Old files are only moved, not deleted. */
    public static void convertAll(Path worldFolder, LoopSceneManager sceneManager) {
        Path oldDirectory = worldFolder.resolve(OLD_DIRECTORY);
        if (!Files.isDirectory(oldDirectory)) return;

        int[] results = new int[2];
        sceneManager.forEachRecordingPlayer((playerData) ->
                convertPlayer(oldDirectory, playerData.getName().toLowerCase(), sceneManager.getPlayerSceneName(playerData.getName()), results));

        TimeLoop.LOOP_LOGGER.info("Moved {} old voice files to mocap recordings, {} couldn't be moved", results[0], results[1]);
        if (results[1] != 0) return;

        try {
            Path target = worldFolder.resolve(CONVERTED_DIRECTORY);
            for (int i = 2; Files.exists(target); i++) target = worldFolder.resolve(CONVERTED_DIRECTORY + i);
            Files.move(oldDirectory, target);
        } catch (IOException e) {
            TimeLoop.LOOP_LOGGER.error("Failed to rename directory with old voice files", e);
        }
    }

    private static void convertPlayer(Path oldDirectory, String playerName, String sceneName, int[] results) {
        Path playerDirectory = oldDirectory.resolve(playerName);
        if (!Files.isDirectory(playerDirectory)) return;

        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(playerDirectory, "*.tlva")) {
            stream.forEach(files::add);
        } catch (IOException e) {
            TimeLoop.LOOP_LOGGER.error("Failed to list old voice files of {}", playerName, e);
            results[1]++;
            return;
        }

        for (Path file : files) {
            Matcher matcher = FILE_PATTERN.matcher(file.getFileName().toString());
            if (!matcher.matches()) continue;

            int segment = Integer.parseInt(matcher.group(2));
            // the old voice files have the number of the loop they were recorded in, the recording is saved with the next one
            int loop = Integer.parseInt(matcher.group(1)) + 1;
            String recordingName = playerName + "_loop" + loop + (segment > 0 ? "_" + (segment + 1) : "");

            // if recording wasn't really split, then it doesn't have a number of the segment in its name
            boolean hasFirstSegment = Files.exists(playerDirectory.resolve("iter_" + matcher.group(1) + "_seg_0.tlva"));
            RecordingFile segmentFile = RecordingFile.get(CommandOutput.DUMMY, recordingName);
            if (segment > 0 && !hasFirstSegment && (segmentFile == null || !segmentFile.exists())) {
                recordingName = playerName + "_loop" + loop;
            }
            try {
                convertFile(file, recordingName, getStartTick(sceneName, recordingName));
                results[0]++;
            } catch (Exception e) {
                TimeLoop.LOOP_LOGGER.error("Failed to move voice from {} to recording {}", file, recordingName, e);
                results[1]++;
            }
        }
    }

    /** Recordings split by changing dimension start later than the loop, but ticks of voices are counted from its beginning. */
    private static int getStartTick(String sceneName, String recordingName) {
        MocapSceneFile sceneFile = SceneFile.get(CommandOutput.DUMMY, sceneName);
        List<? extends MocapSceneElement> elements = sceneFile != null && sceneFile.exists() ? sceneFile.getAll(CommandOutput.DUMMY) : null;
        if (elements == null) return 0;

        for (MocapSceneElement element : elements) {
            if (element.getName().equals(recordingName)) return element.getModifiers().getTimeModifiers().getStartDelay().ticks;
        }
        return 0;
    }

    private static void convertFile(Path voiceFile, String recordingName, int startTick) throws IOException {
        RecordingFile recordingFile = RecordingFile.get(CommandOutput.LOGS, recordingName);
        if (recordingFile == null || !recordingFile.exists()) {
            TimeLoop.LOOP_LOGGER.warn("Recording {} doesn't exist anymore, skipping its voice", recordingName);
            return;
        }

        RecordingData source = new RecordingData();
        if (!source.load(CommandOutput.LOGS, recordingFile)) throw new IOException("Failed to load recording");
        if (source.actions.stream().anyMatch((a) -> a instanceof Voice)) return; // already converted
        if (!RecordingTrimmer.isSupported(source)) throw new IOException("Recording has a too old format");

        // loaded recordings can't be saved, so it has to be copied first
        RecordingData data = RecordingTrimmer.trim(source, 0, source.tickCount);
        List<MocapAction> newActions = addVoice(data.actions, loadFrames(voiceFile, startTick));
        data.actions.clear();
        data.actions.addAll(newActions);

        Path target = recordingFile.getFile().toPath();
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        try (BufferedOutputStream stream = new BufferedOutputStream(Files.newOutputStream(temporary))) {
            data.save(stream);
        }
        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private static TreeMap<Integer, List<VoiceFrame>> loadFrames(Path file, int startTick) throws IOException {
        TreeMap<Integer, List<VoiceFrame>> frames = new TreeMap<>();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            if (in.readInt() != MAGIC || in.readInt() != FORMAT_VERSION) throw new IOException("Unsupported voice file");

            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                int tick = in.readInt();
                in.skipNBytes(3 * Double.BYTES); // position, voices are now played by actors
                byte[] opus = in.readNBytes(in.readInt());
                frames.computeIfAbsent(Math.max(tick - startTick, 0), (t) -> new ArrayList<>()).add(new VoiceFrame(opus, false));
            }
        }

        // end of speech wasn't saved
        for (int tick : List.copyOf(frames.keySet())) {
            if (!frames.containsKey(tick + 1) && !frames.containsKey(tick + 2)) {
                frames.get(tick).add(new VoiceFrame(new byte[0], false));
            }
        }
        return frames;
    }

    private static List<MocapAction> addVoice(List<MocapAction> actions, TreeMap<Integer, List<VoiceFrame>> frames) {
        List<MocapAction> result = new ArrayList<>();
        int tick = 0;
        for (MocapAction action : actions) {
            if (!(action instanceof MocapTickAction tickAction)) {
                result.add(action);
                continue;
            }

            int count = (int) tickAction.getTickCount();
            boolean hasVoice = !frames.subMap(tick, tick + count).isEmpty();
            if (!hasVoice) {
                result.add(action);
                tick += count;
                continue;
            }

            for (int i = 0; i < count; i++, tick++) {
                frames.getOrDefault(tick, List.of()).forEach((frame) -> result.add(new Voice(frame)));
                result.add(NextTick.INSTANCE);
            }
        }
        return result;
    }
}
