package com.zinzinc.xaeroearth;

import com.mojang.logging.LogUtils;
import com.zinzinc.xaeroearth.net.Packets;
import com.zinzinc.xaeroearth.server.AtlasServer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(XaeroEarth.MODID)
public final class XaeroEarth {
    public static final String MODID = "xaeroearth";
    public static final Logger LOGGER = LogUtils.getLogger();

    public XaeroEarth(IEventBus bus) {
        bus.addListener(Packets::register);
        NeoForge.EVENT_BUS.register(AtlasServer.class);
    }
}
