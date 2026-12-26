package com.zinzinc.xaeroearth;

import com.zinzinc.xaeroearth.client.ClientAtlas;
import com.zinzinc.xaeroearth.client.NavigationHud;
import com.zinzinc.xaeroearth.client.WorldPathRenderer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import org.lwjgl.glfw.GLFW;

@Mod(value = XaeroEarth.MODID, dist = Dist.CLIENT)
public final class XaeroEarthClient {
    private final KeyMapping open = new KeyMapping("key.xaeroearth.open", GLFW.GLFW_KEY_G, "key.categories.xaeroearth");

    public XaeroEarthClient(IEventBus bus) {
        bus.addListener((RegisterKeyMappingsEvent event) -> event.register(open));
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(WorldPathRenderer::render);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> ClientAtlas.reset());
        NeoForge.EVENT_BUS.addListener((GameShuttingDownEvent event) -> ClientAtlas.reset());
        bus.addListener(NavigationHud::register);
    }

    private void tick(ClientTickEvent.Post event) {
        ClientAtlas.tick();
        while (open.consumeClick()) {
            if (Minecraft.getInstance().screen == null && ClientAtlas.current() != null) ClientAtlas.current().open(null);
        }
    }
}
