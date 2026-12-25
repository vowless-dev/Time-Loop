package com.vltno.timeloop.compat;

import com.vltno.timeloop.TimeLoop;
import net.mt1006.mocap.api.v1.MocapAPI;
import net.mt1006.mocap.api.v1.events.MocapEvents;
import net.mt1006.mocap.api.v1.extension.MocapExtension;
import net.mt1006.mocap.api.v1.extension.MocapRecordingContext;
import net.mt1006.mocap.api.v1.extension.MocapRecordingData;
import net.mt1006.mocap.api.v1.extension.actions.MocapAction;
import net.mt1006.mocap.api.v1.extension.actions.MocapActionContext;
import net.mt1006.mocap.api.v1.io.CommandOutput;
import net.mt1006.mocap.mocap.files.RecordingData;
import net.mt1006.mocap.mocap.playing.playable.RecordingFile;
import net.mt1006.mocap.mocap.recording.RecordingContext;

/**
 * Time Loop as a Motion Capture extension. It saves which loop iteration a recording comes from in the recording itself,
 * so it's still known after the file is renamed.
 */
public final class TimeLoopExtension {
    public static final String ID = "timeloop";
    public static final String RECORDING_SOURCE = "+" + ID;
    private static final short VERSION = 1;
    private static final int LOOP_INFO_ACTION = 0;

    private TimeLoopExtension() {}

    public static void register() {
        MocapAPI.executeAfterInit(() -> {
            MocapExtension extension = MocapAPI.registerExtension(ID, VERSION, false);
            if (extension == null) {
                TimeLoop.LOOP_LOGGER.error("Failed to register mocap extension!");
                return;
            }

            extension.registerAction(LOOP_INFO_ACTION, (reader, data) -> new LoopInfo(reader));
            MocapEvents.RECORDING_START_NOW.register((recording) -> onRecordingStart(recording.getContext()));
            TimeLoop.LOOP_LOGGER.info("Registered mocap extension");
        });
    }

    private static void onRecordingStart(MocapRecordingContext context) {
        if (!TimeLoop.isLooping || !(context instanceof RecordingContext ctx) || !ctx.source.name.equals(RECORDING_SOURCE)) return;
        ctx.addAction(new LoopInfo(TimeLoop.loopIteration, TimeLoop.tickCounter));
    }

    /**
     * Returns number of the loop iteration in which the recording was made or -1 if it's unknown.
     * Older recordings don't contain it, so their names are used.
     */
    public static int getIteration(String recordingName) {
        for (String part : recordingName.split("_")) {
            if (!part.startsWith("loop")) continue;
            try {
                return Integer.parseInt(part.substring("loop".length()));
            } catch (NumberFormatException e) {
                break;
            }
        }

        RecordingFile file = RecordingFile.get(CommandOutput.DUMMY, recordingName);
        RecordingData data = new RecordingData();
        if (file == null || !file.exists() || !data.load(CommandOutput.LOGS, file)) return -1;

        for (MocapAction action : data.actions) {
            if (action instanceof LoopInfo loopInfo) return loopInfo.iteration;
        }
        return -1;
    }

    /** It doesn't do anything during playback, it only stores data. */
    private static class LoopInfo implements MocapAction {
        private final int iteration;
        private final int startTick;

        private LoopInfo(int iteration, int startTick) {
            this.iteration = iteration;
            this.startTick = startTick;
        }

        private LoopInfo(Reader reader) {
            iteration = reader.readInt();
            startTick = reader.readInt();
        }

        @Override
        public void write(Writer writer, MocapRecordingData data) {
            writer.addInt(iteration);
            writer.addInt(startTick);
        }

        @Override
        public Result execute(MocapActionContext ctx) {
            return Result.OK;
        }
    }
}
