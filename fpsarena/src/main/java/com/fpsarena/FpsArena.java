package com.fpsarena;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(FpsArena.MODID)
public class FpsArena {
    public static final String MODID = "fpsarena";
    public static final Logger LOGGER = LogUtils.getLogger();

    public FpsArena(IEventBus modEventBus, ModContainer modContainer) {
        LOGGER.info("[FPS Arena] Initializing NeoForge 1.21.1 FPS Server Mod");
    }
}
