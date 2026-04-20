package com.daqem.grieflogger.database.service;

import com.daqem.grieflogger.command.filter.FilterList;
import com.daqem.grieflogger.database.Database;
import com.daqem.grieflogger.database.repository.ContainerRepository;
import com.daqem.grieflogger.model.SimpleItemStack;
import com.daqem.grieflogger.model.action.ItemAction;
import com.daqem.grieflogger.model.history.IHistory;
import com.daqem.grieflogger.thread.ThreadManager;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ContainerService {

    private final ContainerRepository containerRepository;

    public ContainerService(Database database) {
        this.containerRepository = new ContainerRepository(database);
    }

    public void createTable() {
        containerRepository.createTable();
    }

    public void createIndexes() {
        containerRepository.createIndexes();
    }

    public void insert(UUID userUuid, Level level, BlockPos pos, SimpleItemStack item, ItemAction itemAction) {
        if (item.isEmpty()) return;
        ResourceLocation itemLocation = item.getItem().arch$registryName();
        if (itemLocation == null) return;

        // 在主线程提前提取所有需要的数据
        final long time = System.currentTimeMillis();
        final String uuidStr = userUuid.toString();
        final String dimensionStr = level.dimension().location().toString();
        final int x = pos.getX();
        final int y = pos.getY();
        final int z = pos.getZ();
        final String itemName = itemLocation.toString().replace("minecraft:", "");
        final byte[] tagBytes = item.getTagBytes(level);
        final int amount = item.getCount();
        final int actionId = itemAction.getId();

        ThreadManager.execute(() -> {
            try {
                containerRepository.insert(time, uuidStr, dimensionStr, x, y, z, itemName, tagBytes, amount, actionId);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    public void insertList(UUID userUuid, Level level, BlockPos pos, List<SimpleItemStack> items, ItemAction itemAction) {
        // 在主线程提取所有数据
        final long time = System.currentTimeMillis();
        final String uuidStr = userUuid.toString();
        final String dimensionStr = level.dimension().location().toString();
        final int x = pos.getX();
        final int y = pos.getY();
        final int z = pos.getZ();
        final int actionId = itemAction.getId();

        final List<String> itemNames = new ArrayList<>();
        final List<byte[]> tagBytesList = new ArrayList<>();
        final List<Integer> amounts = new ArrayList<>();

        for (SimpleItemStack item : items) {
            if (item.isEmpty()) continue;
            ResourceLocation loc = item.getItem().arch$registryName();
            if (loc == null) continue;
            itemNames.add(loc.toString().replace("minecraft:", ""));
            tagBytesList.add(item.getTagBytes(level));
            amounts.add(item.getCount());
        }

        if (itemNames.isEmpty()) return;

        ThreadManager.execute(() -> {
            try {
                containerRepository.insertList(time, uuidStr, dimensionStr, x, y, z, itemNames, tagBytesList, amounts, actionId);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    public void insertMap(UUID userUuid, Level level, BlockPos pos, Map<ItemAction, List<SimpleItemStack>> itemsMap) {
        // 在主线程提取所有数据，转换为不依赖 Level 的结构
        final long time = System.currentTimeMillis();
        final String uuidStr = userUuid.toString();
        final String dimensionStr = level.dimension().location().toString();
        final int x = pos.getX();
        final int y = pos.getY();
        final int z = pos.getZ();

        // Map<actionId, List<[itemName, tagBytes, amount]>>
        final Map<Integer, List<Object[]>> actionItemsMap = new HashMap<>();

        for (Map.Entry<ItemAction, List<SimpleItemStack>> entry : itemsMap.entrySet()) {
            int actionId = entry.getKey().getId();
            List<Object[]> rows = new ArrayList<>();
            for (SimpleItemStack item : entry.getValue()) {
                if (item.isEmpty()) continue;
                ResourceLocation loc = item.getItem().arch$registryName();
                if (loc == null) continue;
                rows.add(new Object[]{
                        loc.toString().replace("minecraft:", ""),
                        item.getTagBytes(level),
                        item.getCount()
                });
            }
            if (!rows.isEmpty()) {
                actionItemsMap.put(actionId, rows);
            }
        }

        if (actionItemsMap.isEmpty()) return;

        ThreadManager.execute(() -> {
            try {
                containerRepository.insertMap(time, uuidStr, dimensionStr, x, y, z, actionItemsMap);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }

    public List<IHistory> getHistory(Level level, BlockPos pos) {
        return containerRepository.getHistory(level, pos.getX(), pos.getY(), pos.getZ());
    }

    public List<IHistory> getHistory(Level level, BlockPos pos, BlockPos connectionPos) {
        return containerRepository.getHistory(
                level,
                pos.getX(), pos.getY(), pos.getZ(),
                connectionPos.getX(), connectionPos.getY(), connectionPos.getZ()
        );
    }

    public List<IHistory> getFilteredContainerHistory(Level level, FilterList filterList) {
        return containerRepository.getFilteredContainerHistory(level, filterList);
    }
}