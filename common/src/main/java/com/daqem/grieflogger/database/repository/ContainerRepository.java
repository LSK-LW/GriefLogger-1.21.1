package com.daqem.grieflogger.database.repository;

import com.daqem.grieflogger.GriefLogger;
import com.daqem.grieflogger.command.filter.FilterList;
import com.daqem.grieflogger.model.SimpleItemStack;
import com.daqem.grieflogger.database.Database;
import com.daqem.grieflogger.model.action.ItemAction;
import com.daqem.grieflogger.model.history.ContainerHistory;
import com.daqem.grieflogger.model.history.IHistory;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class ContainerRepository extends Repository {

    private final Database database;

    public ContainerRepository(Database database) {
        this.database = database;
    }

    public void createTable() {
        String sql = """
                CREATE TABLE IF NOT EXISTS containers (
                    time integer NOT NULL,
                	user integer NOT NULL,
                	level integer NOT NULL,
                	x integer NOT NULL,
                	y integer NOT NULL,
                	z integer NOT NULL,
                	type integer NOT NULL,
                	data blob DEFAULT NULL,
                	amount integer NOT NULL,
                	action integer NOT NULL,
                	FOREIGN KEY(user) REFERENCES users(id),
                	FOREIGN KEY(level) REFERENCES levels(id),
                	FOREIGN KEY(type) REFERENCES materials(id)
                );
                """;
        if (isMysql()) {
            sql = """
                    CREATE TABLE IF NOT EXISTS containers (
                        time bigint NOT NULL,
                    	user int NOT NULL,
                    	level int NOT NULL,
                    	x int NOT NULL,
                    	y int NOT NULL,
                    	z int NOT NULL,
                    	type int NOT NULL,
                    	data blob DEFAULT NULL,
                    	amount int NOT NULL,
                    	action int NOT NULL,
                    	FOREIGN KEY(user) REFERENCES users(id),
                    	FOREIGN KEY(level) REFERENCES levels(id),
                    	FOREIGN KEY(type) REFERENCES materials(id)
                    )
                    ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;
                    """;
        }
        database.createTable(sql);
    }

    public void createIndexes() {
        String sql = """
                CREATE INDEX IF NOT EXISTS coordinates ON containers (x, y, z);
                """;
        if (isMysql()) {
            sql = """
                    ALTER TABLE containers ADD INDEX coordinates (x, y, z);
                    """;
        }
        database.execute(sql, false);
    }

    /**
     * 注意：levelName 和 tagBytes 必须在主线程提前提取（ContainerService 负责），
     * 本方法只做同步 SQL 写入，由 ContainerService 的 ThreadManager 异步调度。
     */
    public void insert(long time, String userUuid, String levelName, int x, int y, int z,
                       String itemName, byte[] tagBytes, int amount, int itemAction) {
        final String materialQuery = isMysql() ? """
                INSERT IGNORE INTO materials(name) VALUES(?);
                """ : """
                INSERT OR IGNORE INTO materials(name) VALUES(?);
                """;

        final String itemQuery = """
                INSERT INTO containers(time, user, level, x, y, z, type, data, amount, action)
                VALUES(?, (SELECT id FROM users WHERE uuid = ?),
                          (SELECT id FROM levels WHERE name = ?),
                       ?, ?, ?, (SELECT id FROM materials WHERE name = ?), ?, ?, ?);
                """;

        try {
            // 先插入 material 并提交
            PreparedStatement materialPs = database.prepareStatement(materialQuery);
            materialPs.setString(1, itemName);
            materialPs.executeUpdate();
            materialPs.close();
            if (database.getConnection() != null) database.getConnection().commit();

            // 再插入 container 记录
            PreparedStatement itemPs = database.prepareStatement(itemQuery);
            itemPs.setLong(1, time);
            itemPs.setString(2, userUuid);
            itemPs.setString(3, levelName);
            itemPs.setInt(4, x);
            itemPs.setInt(5, y);
            itemPs.setInt(6, z);
            itemPs.setString(7, itemName);
            itemPs.setBytes(8, tagBytes);
            itemPs.setInt(9, amount);
            itemPs.setInt(10, itemAction);
            itemPs.executeUpdate();
            itemPs.close();
            if (database.getConnection() != null) database.getConnection().commit();
        } catch (SQLException e) {
            GriefLogger.LOGGER.error("Failed to insert container item", e);
        }
    }

    /**
     * 批量插入。levelName 和所有 tagBytes 必须在主线程提前提取。
     */
    public void insertList(long time, String userUuid, String levelName, int x, int y, int z,
                           List<String> itemNames, List<byte[]> tagBytesList,
                           List<Integer> amounts, int itemAction) {
        if (itemNames.isEmpty()) return;

        final String materialQuery = isMysql() ? """
                INSERT IGNORE INTO materials(name) VALUES(?);
                """ : """
                INSERT OR IGNORE INTO materials(name) VALUES(?);
                """;

        final String itemQuery = """
                INSERT INTO containers(time, user, level, x, y, z, type, data, amount, action)
                VALUES(?, (SELECT id FROM users WHERE uuid = ?),
                          (SELECT id FROM levels WHERE name = ?),
                       ?, ?, ?, (SELECT id FROM materials WHERE name = ?), ?, ?, ?);
                """;

        try {
            PreparedStatement materialPs = database.prepareStatement(materialQuery);
            PreparedStatement itemPs = database.prepareStatement(itemQuery);

            for (int i = 0; i < itemNames.size(); i++) {
                String itemName = itemNames.get(i);
                materialPs.setString(1, itemName);
                materialPs.addBatch();

                itemPs.setLong(1, time);
                itemPs.setString(2, userUuid);
                itemPs.setString(3, levelName);
                itemPs.setInt(4, x);
                itemPs.setInt(5, y);
                itemPs.setInt(6, z);
                itemPs.setString(7, itemName);
                itemPs.setBytes(8, tagBytesList.get(i));
                itemPs.setInt(9, amounts.get(i));
                itemPs.setInt(10, itemAction);
                itemPs.addBatch();
            }

            materialPs.executeBatch();
            materialPs.close();
            if (database.getConnection() != null) database.getConnection().commit();

            itemPs.executeBatch();
            itemPs.close();
            if (database.getConnection() != null) database.getConnection().commit();
        } catch (SQLException e) {
            GriefLogger.LOGGER.error("Failed to insert container item list", e);
        }
    }

    /**
     * Map 批量插入。levelName 和所有 tagBytes 必须在主线程提前提取。
     */
    public void insertMap(long time, String userUuid, String levelName, int x, int y, int z,
                          Map<Integer, List<Object[]>> actionItemsMap) {
        // actionItemsMap: action -> list of [itemName(String), tagBytes(byte[]), amount(Integer)]
        if (actionItemsMap.isEmpty()) return;

        final String materialQuery = isMysql() ? """
                INSERT IGNORE INTO materials(name) VALUES(?);
                """ : """
                INSERT OR IGNORE INTO materials(name) VALUES(?);
                """;

        final String itemQuery = """
                INSERT INTO containers(time, user, level, x, y, z, type, data, amount, action)
                VALUES(?, (SELECT id FROM users WHERE uuid = ?),
                          (SELECT id FROM levels WHERE name = ?),
                       ?, ?, ?, (SELECT id FROM materials WHERE name = ?), ?, ?, ?);
                """;

        try {
            PreparedStatement materialPs = database.prepareStatement(materialQuery);
            PreparedStatement itemPs = database.prepareStatement(itemQuery);

            for (Map.Entry<Integer, List<Object[]>> entry : actionItemsMap.entrySet()) {
                int action = entry.getKey();
                for (Object[] row : entry.getValue()) {
                    String itemName = (String) row[0];
                    byte[] tagBytes = (byte[]) row[1];
                    int amount = (Integer) row[2];

                    materialPs.setString(1, itemName);
                    materialPs.addBatch();

                    itemPs.setLong(1, time);
                    itemPs.setString(2, userUuid);
                    itemPs.setString(3, levelName);
                    itemPs.setInt(4, x);
                    itemPs.setInt(5, y);
                    itemPs.setInt(6, z);
                    itemPs.setString(7, itemName);
                    itemPs.setBytes(8, tagBytes);
                    itemPs.setInt(9, amount);
                    itemPs.setInt(10, action);
                    itemPs.addBatch();
                }
            }

            materialPs.executeBatch();
            materialPs.close();
            if (database.getConnection() != null) database.getConnection().commit();

            itemPs.executeBatch();
            itemPs.close();
            if (database.getConnection() != null) database.getConnection().commit();
        } catch (SQLException e) {
            GriefLogger.LOGGER.error("Failed to insert container item map", e);
        }
    }

    // ---- 查询方法保持不变（Service 层通过 ThreadManager 异步调用） ----

    public List<IHistory> getHistory(Level level, int x, int y, int z) {
        List<IHistory> containerHistory = new ArrayList<>();
        String query = """
                SELECT containers.time, users.name, users.uuid, containers.x, containers.y, containers.z,
                       materials.name, containers.data, containers.amount, containers.action
                FROM containers
                INNER JOIN users ON containers.user = users.id
                INNER JOIN levels ON containers.level = (SELECT id FROM levels WHERE name = ?)
                INNER JOIN materials ON containers.type = materials.id
                WHERE containers.level = levels.id AND containers.x = ? AND containers.y = ? AND containers.z = ?
                  AND (containers.action = 0 OR containers.action = 1)
                ORDER BY containers.time DESC
                """;

        try (PreparedStatement ps = database.prepareStatement(query)) {
            ps.setString(1, level.dimension().location().toString());
            ps.setInt(2, x);
            ps.setInt(3, y);
            ps.setInt(4, z);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                ByteBuf buf1 = Unpooled.wrappedBuffer(rs.getBytes(8));
                RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(buf1, level.registryAccess());
                DataComponentPatch patch = DataComponentPatch.STREAM_CODEC.decode(buf);
                containerHistory.add(new ContainerHistory(
                        rs.getLong(1), rs.getString(2), rs.getString(3),
                        rs.getInt(4), rs.getInt(5), rs.getInt(6),
                        rs.getString(7), patch, rs.getInt(9), rs.getInt(10)));
            }
        } catch (SQLException e) {
            GriefLogger.LOGGER.error("Failed to get container history", e);
        }
        return containerHistory;
    }

    public List<IHistory> getHistory(Level level, int x, int y, int z, int x2, int y2, int z2) {
        List<IHistory> containerHistory = new ArrayList<>();
        String query = """
                SELECT containers.time, users.name, users.uuid, containers.x, containers.y, containers.z,
                       materials.name, containers.data, containers.amount, containers.action
                FROM containers
                INNER JOIN users ON containers.user = users.id
                INNER JOIN levels ON containers.level = (SELECT id FROM levels WHERE name = ?)
                INNER JOIN materials ON containers.type = materials.id
                WHERE containers.level = levels.id
                  AND containers.x BETWEEN ? AND ? AND containers.y BETWEEN ? AND ? AND containers.z BETWEEN ? AND ?
                  AND (containers.action = 0 OR containers.action = 1)
                ORDER BY containers.time DESC
                """;

        try (PreparedStatement ps = database.prepareStatement(query)) {
            ps.setString(1, level.dimension().location().toString());
            ps.setInt(2, x); ps.setInt(3, x2);
            ps.setInt(4, y); ps.setInt(5, y2);
            ps.setInt(6, z); ps.setInt(7, z2);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                ByteBuf buf1 = Unpooled.wrappedBuffer(rs.getBytes(8));
                RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(buf1, level.registryAccess());
                DataComponentPatch patch = DataComponentPatch.STREAM_CODEC.decode(buf);
                containerHistory.add(new ContainerHistory(
                        rs.getLong(1), rs.getString(2), rs.getString(3),
                        rs.getInt(4), rs.getInt(5), rs.getInt(6),
                        rs.getString(7), patch, rs.getInt(9), rs.getInt(10)));
            }
        } catch (SQLException e) {
            GriefLogger.LOGGER.error("Failed to get container history", e);
        }
        return containerHistory;
    }

    public List<IHistory> getFilteredContainerHistory(Level level, FilterList filterList) {
        @Nullable String actions = filterList.getActionString();
        @Nullable String users = filterList.getUserString();
        @Nullable String includeMaterials = filterList.getIncludeMaterialsString();
        @Nullable String excludeMaterials = filterList.getExcludeMaterialsString();

        String query = """
                SELECT containers.time, users.name, users.uuid, containers.x, containers.y, containers.z,
                       materials.name, containers.data, containers.amount, containers.action
                FROM containers
                INNER JOIN users ON containers.user = users.id
                INNER JOIN levels ON containers.level = levels.id
                INNER JOIN materials ON containers.type = materials.id
                WHERE levels.name = ?
                  AND containers.time > ?
                  AND (? IS NULL OR containers.action IN (%s))
                  AND (? IS NULL OR users.id IN (%s))
                  AND (? IS NULL OR materials.name IN ('%s'))
                  AND (? IS NULL OR materials.name NOT IN ('%s'))
                  AND containers.x BETWEEN ? AND ?
                  AND containers.y BETWEEN ? AND ?
                  AND containers.z BETWEEN ? AND ?
                ORDER BY containers.time DESC
                LIMIT %d;
                """.formatted(actions, users, includeMaterials, excludeMaterials,filterList.getLimit());

        try (PreparedStatement ps = database.prepareStatement(query)) {
            ps.setString(1, level.dimension().location().toString());
            ps.setLong(2, filterList.getTime());
            if (actions == null || actions.isEmpty()) ps.setNull(3, Types.VARCHAR);
            else ps.setString(3, "not null");
            if (users == null || users.isEmpty()) ps.setNull(4, Types.VARCHAR);
            else ps.setString(4, "not null");
            if (includeMaterials == null || includeMaterials.isEmpty()) ps.setNull(5, Types.VARCHAR);
            else ps.setString(5, "not null");
            if (excludeMaterials == null || excludeMaterials.isEmpty()) ps.setNull(6, Types.VARCHAR);
            else ps.setString(6, "not null");
            ps.setInt(7, filterList.getRadiusMinX()); ps.setInt(8, filterList.getRadiusMaxX());
            ps.setInt(9, filterList.getRadiusMinY()); ps.setInt(10, filterList.getRadiusMaxY());
            ps.setInt(11, filterList.getRadiusMinZ()); ps.setInt(12, filterList.getRadiusMaxZ());

            List<IHistory> result = new ArrayList<>();
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                ByteBuf buf1 = Unpooled.wrappedBuffer(rs.getBytes(8));
                RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(buf1, level.registryAccess());
                DataComponentPatch patch = DataComponentPatch.STREAM_CODEC.decode(buf);
                result.add(new ContainerHistory(
                        rs.getLong(1), rs.getString(2), rs.getString(3),
                        rs.getInt(4), rs.getInt(5), rs.getInt(6),
                        rs.getString(7), patch, rs.getInt(9), rs.getInt(10)));
            }
            return result;
        } catch (SQLException exception) {
            GriefLogger.LOGGER.error("Failed to get filtered container history from database", exception);
            return List.of();
        }
    }
}