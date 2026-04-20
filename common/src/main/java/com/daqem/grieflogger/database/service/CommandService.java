package com.daqem.grieflogger.database.service;

import com.daqem.grieflogger.database.Database;
import com.daqem.grieflogger.database.repository.CommandRepository;
import com.daqem.grieflogger.thread.ThreadManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.UUID;

public class CommandService {

    private final CommandRepository commandRepository;

    public CommandService(Database database) {
        this.commandRepository = new CommandRepository(database);
    }

    public void createTable() {
        commandRepository.createTable();
    }

    public void createIndexes() {
        commandRepository.createIndexes();
    }

    public void insert(UUID userUuid, Level level, BlockPos pos, String command) {
        // 在主线程提前提取基本类型，避免异步线程访问可能变动的 Level 对象
        final long time = System.currentTimeMillis();
        final String uuidStr = userUuid.toString();
        final String dimensionStr = level.dimension().location().toString();
        final int x = pos.getX();
        final int y = pos.getY();
        final int z = pos.getZ();

        ThreadManager.execute(() -> {
            try {
                commandRepository.insert(time, uuidStr, dimensionStr, x, y, z, command);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }
}