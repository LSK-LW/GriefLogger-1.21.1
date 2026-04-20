package com.daqem.grieflogger.neoforge;

import com.daqem.grieflogger.GriefLogger;
import com.daqem.grieflogger.event.LevelLoadEvent;
import dev.architectury.utils.EnvExecutor;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@Mod(GriefLogger.MOD_ID)
@EventBusSubscriber(modid = "grieflogger", bus = EventBusSubscriber.Bus.GAME)
public class GriefLoggerNeoForge {

    public GriefLoggerNeoForge() {
        EnvExecutor.getEnvSpecific(
                () -> SideProxyNeoForge.Client::new,
                () -> SideProxyNeoForge.Server::new
        );

    }



    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        System.out.println("GriefLogger: 开始全量扫描维度...");

        // 获取当前服务器实例
        var server = event.getServer();

        // 遍历所有当前加载的维度
        for (ServerLevel level : server.getAllLevels()) {
            // 调用你 Common 层的处理逻辑
            LevelLoadEvent.handleLevelLoad(level);
        }

        System.out.println("GriefLogger: 维度扫描完成。");
    }
}
