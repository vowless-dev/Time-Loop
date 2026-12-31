package com.vltno.timeloop.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.vltno.timeloop.PlayerData;
import com.vltno.timeloop.TimeLoop;

public class LoopState {
    /** The state, and the menu asks to confirm the reset. */
    public static StatePayload askingReset() {
        com.google.gson.JsonObject state = new com.google.gson.JsonParser().parse(create().json()).getAsJsonObject();
        state.addProperty("askReset", true);
        return new StatePayload(state.toString());
    }

    public static StatePayload create() {
        JsonObject state = new JsonObject();
        state.addProperty("looping", TimeLoop.isLooping);
        state.addProperty("iteration", TimeLoop.loopIteration);
        state.addProperty("ticksLeft", TimeLoop.ticksLeft);
        state.addProperty("loopType", TimeLoop.loopType.getCommandName());
        state.addProperty("loopLength", TimeLoop.loopLengthTicks);
        state.addProperty("timeOfDay", TimeLoop.timeSetting);
        state.addProperty("maxLoopsType", TimeLoop.maxLoopsType.getCommandName());
        state.addProperty("maxLoops", TimeLoop.maxLoops);
        state.addProperty("rewindType", TimeLoop.rewindType.getCommandName());
        state.addProperty("playDistance", TimeLoop.playDistance);

        JsonObject toggles = new JsonObject();
        toggles.addProperty("trackItems", TimeLoop.trackItems);
        toggles.addProperty("trackBlocks", TimeLoop.trackBlocks);
        toggles.addProperty("trackInventory", TimeLoop.trackInventory);
        toggles.addProperty("trackTimeOfDay", TimeLoop.trackTimeOfDay);
        toggles.addProperty("trackChat", TimeLoop.trackChat);
        toggles.addProperty("hurtLoopedPlayers", TimeLoop.hurtLoopedPlayers);
        toggles.addProperty("waitForAllDeaths", TimeLoop.waitForAllDeaths);
        toggles.addProperty("showLoopNumbers", TimeLoop.showLoopNumbers);
        toggles.addProperty("showLoopInfo", TimeLoop.showLoopInfo);
        toggles.addProperty("displayTimeInTicks", TimeLoop.displayTimeInTicks);
        toggles.addProperty("killsDropLoot", TimeLoop.killsDropLoot);
        state.add("toggles", toggles);

        JsonObject voice = new JsonObject();
        if (TimeLoop.voiceChatLoaded) {
            voice.addProperty("trackVoice", TimeLoop.trackVoice);
            voice.addProperty("togglePlayerVoiceIcon", TimeLoop.showPlayerVoiceIcon);
            if (TimeLoop.voiceInteractionLoaded) voice.addProperty("voiceInteraction", TimeLoop.voiceInteractionEnabled);
        }
        state.add("voice", voice);

        JsonArray players = new JsonArray();
        if (TimeLoop.loopSceneManager != null) {
            for (PlayerData data : TimeLoop.loopSceneManager.getRecordingPlayers()) {
                JsonObject player = new JsonObject();
                player.addProperty("name", data.getName());
                player.addProperty("nickname", data.getNickname());
                player.addProperty("skinType", data.getSkin().skinType.getCommandName());
                player.addProperty("skin", data.getSkin().value);
                players.add(player);
            }
        }
        state.add("players", players);
        return new StatePayload(state.toString());
    }
}
