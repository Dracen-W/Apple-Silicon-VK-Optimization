package io.github.dracenw.asvo.neoforge;

import io.github.dracenw.asvo.AsvoMod;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;

/**
 * NeoForge client entrypoint for Apple Silicon VK Optimization (ASVO).
 */
@Mod(value = AsvoMod.MOD_ID, dist = Dist.CLIENT)
public final class AsvoNeoForgeClient {
    public AsvoNeoForgeClient() {
        AsvoMod.init(FMLPaths.GAMEDIR.get(), "NeoForge 26.3");
    }
}
