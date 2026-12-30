package com.playerboss;

import com.playerboss.config.PlayerBossConfig;
import com.playerboss.event.PlayerBossEvents;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;

@Mod(PlayerBossMod.MOD_ID)
public class PlayerBossMod {
    public static final String MOD_ID = "playerboss";

    public PlayerBossMod() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, PlayerBossConfig.SPEC, "playerboss-common.toml");

        // Allow vanilla clients to connect if installed server-side only, while also working when installed on both sides.
        ModLoadingContext.get().registerExtensionPoint(
                IExtensionPoint.DisplayTest.class,
                () -> new IExtensionPoint.DisplayTest(() -> IExtensionPoint.DisplayTest.IGNORESERVERONLY, (remote, isServer) -> true)
        );

        MinecraftForge.EVENT_BUS.register(new PlayerBossEvents());
    }
}
