package com.daqem.grieflogger.database.service;

import com.daqem.grieflogger.command.filter.FilterList;
import com.daqem.grieflogger.database.Database;
import com.daqem.grieflogger.database.repository.BlockRepository;
import com.daqem.grieflogger.model.action.BlockAction;
import com.daqem.grieflogger.model.history.IHistory;
import com.daqem.grieflogger.thread.OnComplete;
import com.daqem.grieflogger.thread.ThreadManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class BlockService {

    private final BlockRepository blockRepository;

    public BlockService(Database database) {
        this.blockRepository = new BlockRepository(database);
    }

    public void createTable() {
        blockRepository.createTable();
    }

    public void createIndexes() {
        blockRepository.createIndexes();
    }

    // 改为异步执行，参考 ChatService
    public void insertMaterial(UUID userUuid, String levelName, BlockPos pos, String material, BlockAction blockAction) {
        long time = System.currentTimeMillis();
        String uuidStr = userUuid.toString();
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        String finalMaterial = material.replace("minecraft:", "");
        int actionId = blockAction.getId();

        ThreadManager.execute(() -> {
            try {
                blockRepository.insertMaterial(time, uuidStr, levelName, x, y, z, finalMaterial, actionId);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    // 改为异步执行，参考 ChatService
    public void insertEntity(UUID userUuid, String levelName, BlockPos pos, String entity, BlockAction blockAction) {
        long time = System.currentTimeMillis();
        String uuidStr = userUuid.toString();
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        String finalEntity = entity.replace("minecraft:", "");
        int actionId = blockAction.getId();

        ThreadManager.execute(() -> {
            try {
                blockRepository.insertEntity(time, uuidStr, levelName, x, y, z, finalEntity, actionId);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    // 涉及数据清理的操作也改为异步
    public void removeInteractionsForPosition(Level level, BlockPos secondPos) {
        String dimensionStr = level.dimension().location().toString();
        int x = secondPos.getX();
        int y = secondPos.getY();
        int z = secondPos.getZ();

        ThreadManager.execute(() -> {
            try {
                blockRepository.removeInteractionsForPosition(dimensionStr, x, y, z);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    /* --- 以下保留原有的查询逻辑 --- */

    public List<IHistory> getBlockHistory(Level level, BlockPos pos) {
        return blockRepository.getBlockHistory(
                level.dimension().location().toString(),
                pos.getX(),
                pos.getY(),
                pos.getZ()
        );
    }

    public void getBlockHistoryAsync(Level level, BlockPos pos, OnComplete<List<IHistory>> onComplete) {
        ThreadManager.submit(() -> getBlockHistory(level, pos), onComplete);
    }

    public List<IHistory> getBlockHistory(Level level, List<BlockPos> pos) {
        List<IHistory> blockHistories = new ArrayList<>();
        for (BlockPos blockPos : pos) {
            blockHistories.addAll(getBlockHistory(level, blockPos));
        }
        return blockHistories.stream()
                .sorted((o1, o2) -> (int) (o2.getTime().time() - o1.getTime().time()))
                .toList();
    }

    public void getBlockHistoryAsync(Level level, List<BlockPos> pos, OnComplete<List<IHistory>> onComplete) {
        ThreadManager.submit(() -> getBlockHistory(level, pos), onComplete);
    }

    public List<IHistory> getInteractionHistory(Level level, BlockPos pos) {
        return blockRepository.getInteractionHistory(
                level.dimension().location().toString(),
                pos.getX(),
                pos.getY(),
                pos.getZ()
        );
    }

    public List<IHistory> getInteractionHistory(Level level, List<BlockPos> pos) {
        List<IHistory> blockHistories = new ArrayList<>();
        for (BlockPos blockPos : pos) {
            blockHistories.addAll(getInteractionHistory(level, blockPos));
        }
        return blockHistories.stream()
                .sorted((o1, o2) -> (int) (o2.getTime().time() - o1.getTime().time()))
                .toList();
    }

    public void getInteractionHistoryAsync(Level level, List<BlockPos> pos, OnComplete<List<IHistory>> onComplete) {
        ThreadManager.submit(() -> getInteractionHistory(level, pos), onComplete);
    }

    public List<IHistory> getFilteredBlockHistory(Level level, FilterList filterList) {
        return blockRepository.getFilteredBlockHistory(
                level.dimension().location().toString(),
                filterList
        );
    }
}