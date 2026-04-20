package com.daqem.grieflogger.database.service;

import com.daqem.grieflogger.command.filter.FilterList;
import com.daqem.grieflogger.database.Database;
import com.daqem.grieflogger.database.repository.SessionRepository;
import com.daqem.grieflogger.model.action.SessionAction;
import com.daqem.grieflogger.model.history.SessionHistory;
import com.daqem.grieflogger.thread.ThreadManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

public class SessionService {

    private final SessionRepository sessionRepository;

    public SessionService(Database database) {
        this.sessionRepository = new SessionRepository(database);
    }

    public void createTable() {
        sessionRepository.createTable();
    }

    public void createIndexes() {
        sessionRepository.createIndexes();
    }

    public void insert(UUID userUuid, Level level, BlockPos pos, SessionAction sessionAction) {
        // 在主线程提前提取基本类型，避免异步线程访问可能变动的 Level 对象
        final long time = System.currentTimeMillis();
        final String uuidStr = userUuid.toString();
        final String dimensionStr = level.dimension().location().toString();
        final int x = pos.getX();
        final int y = pos.getY();
        final int z = pos.getZ();
        final int actionId = sessionAction.getId();

        ThreadManager.execute(() -> {
            try {
                sessionRepository.insert(time, uuidStr, dimensionStr, x, y, z, actionId);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    public List<SessionHistory> getFilteredSessionHistory(Level level, FilterList filterList) {
        return sessionRepository.getFilteredSessionHistory(
                level.dimension().location().toString(),
                filterList
        );
    }
}