package com.daqem.grieflogger.database.service;

import com.daqem.grieflogger.database.Database;
import com.daqem.grieflogger.database.repository.ChatRepository;
import com.daqem.grieflogger.thread.ThreadManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.UUID;

public class ChatService {

    private final ChatRepository chatRepository;

    public ChatService(Database database) {
        this.chatRepository = new ChatRepository(database);
    }

    public void createTable() {
        chatRepository.createTable();
    }

    public void createIndexes() {
        chatRepository.createIndexes();
    }

    public void insert(UUID userUuid, Level level, BlockPos pos, String message) {
        // 在主线程提前提取基本类型，避免异步线程访问可能变动的 Level 对象
        final long time = System.currentTimeMillis();
        final String uuidStr = userUuid.toString();
        final String dimensionStr = level.dimension().location().toString();
        final int x = pos.getX();
        final int y = pos.getY();
        final int z = pos.getZ();

        ThreadManager.execute(() -> {
            try {
                chatRepository.insert(time, uuidStr, dimensionStr, x, y, z, message);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }
}