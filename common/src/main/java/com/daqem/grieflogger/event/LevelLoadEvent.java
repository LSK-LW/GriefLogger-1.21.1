package com.daqem.grieflogger.event;

import com.daqem.grieflogger.database.service.Services;
import dev.architectury.event.events.common.LifecycleEvent;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

public class LevelLoadEvent {

    private static final List<String> registeredLevels = new ArrayList<>();
    // 抽离出来的通用处理逻辑
    public static void handleLevelLoad(ServerLevel level) {
        String levelName = level.dimension().location().toString();
        if (!registeredLevels.contains(levelName)) {
            registeredLevels.add(levelName);
            Services.LEVEL.insert(levelName);
            // 此时控制台应该能看到输出了
            System.out.println("GriefLogger 识别到维度: " + levelName);
        }
    }
    public static void registerEvent() {
        LifecycleEvent.SERVER_LEVEL_LOAD.register(level -> {
            // 使用 ResourceLocation 的字符串表示作为唯一标识
            String levelName = level.dimension().location().toString();

            // 建议增加日志打印，方便在控制台确认模组世界是否触发了该事件
             System.out.println("Loading level: " + levelName);

            if (!registeredLevels.contains(levelName)) {
                registeredLevels.add(levelName);
                Services.LEVEL.insert(levelName);
            }
        });
    }
}
