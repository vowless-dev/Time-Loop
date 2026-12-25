package com.vltno.timeloop.neoforge.client;

import com.vltno.timeloop.client.MissingMocapScreen;
import com.vltno.timeloop.neoforge.TimeLoopNeoForge;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = "timeloop", dist = Dist.CLIENT)
public class TimeLoopNeoForgeClient {
    public TimeLoopNeoForgeClient() {
        if (TimeLoopNeoForge.isMocapMissing()) {
            NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> MissingMocapScreen.onClientTick(Minecraft.getInstance()));
        }
    }
}
