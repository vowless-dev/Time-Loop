package com.vltno.timeloop.neoforge.client;

import com.vltno.timeloop.client.LoopScreen;

/** Keeps client classes from being loaded on dedicated servers. */
public class LoopScreenAccess {
    public static void onState(String json) {
        LoopScreen.onState(json);
    }
}
