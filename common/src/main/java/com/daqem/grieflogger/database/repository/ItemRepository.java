package com.daqem.grieflogger.database.repository;

import com.daqem.grieflogger.GriefLogger;
import com.daqem.grieflogger.command.filter.FilterList;
import com.daqem.grieflogger.database.Database;
import com.daqem.grieflogger.model.history.ItemHistory;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class ItemRepository extends Repository {

    private final Database database;

    public ItemRepository(Database database) {
        this.database = database;
    }

    public void createTable() {
        String sql = """
                CREATE TABLE IF NOT EXISTS items (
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
                    CREATE TABLE IF NOT EXISTS items (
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
                CREATE INDEX IF NOT EXISTS coordinates ON items (x, y, z);
                """;
        if (isMysql()) {
            sql = """
                    ALTER TABLE items ADD INDEX coordinates (x, y, z);
                    """;
        }
        database.execute(sql, false);
    }

    /**
     * 同步执行。levelName 和 tagBytes 必须在主线程提前提取（ItemService 负责）。
     */
    public void insert(long time, String userUuid, String levelName, int x, int y, int z,
                       String itemName, byte[] tagBytes, int amount, int action) {
        final String materialQuery = isMysql() ? """
                INSERT IGNORE INTO materials(name) VALUES(?);
                """ : """
                INSERT OR IGNORE INTO materials(name) VALUES(?);
                """;

        final String itemQuery = """
                INSERT INTO items(time, user, level, x, y, z, type, data, amount, action)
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

            // 再插入 item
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
            itemPs.setInt(10, action);
            itemPs.executeUpdate();
            itemPs.close();
            if (database.getConnection() != null) database.getConnection().commit();
        } catch (SQLException exception) {
            GriefLogger.LOGGER.error("Failed to insert item into database", exception);
        }
    }

    /**
     * Map 批量插入。levelName 和所有 tagBytes 必须在主线程提前提取（ItemService 负责）。
     * actionItemsMap: actionId -> list of [itemName(String), tagBytes(byte[]), amount(Integer)]
     */
    public void insertMap(long time, String userUuid, String levelName, int x, int y, int z,
                          Map<Integer, List<Object[]>> actionItemsMap) {
        if (actionItemsMap.isEmpty()) return;

        final String materialQuery = isMysql() ? """
                INSERT IGNORE INTO materials(name) VALUES(?);
                """ : """
                INSERT OR IGNORE INTO materials(name) VALUES(?);
                """;

        final String itemQuery = """
                INSERT INTO items(time, user, level, x, y, z, type, data, amount, action)
                VALUES(?, (SELECT id FROM users WHERE uuid = ?),
                          (SELECT id FROM levels WHERE name = ?),
                       ?, ?, ?, (SELECT id FROM materials WHERE name = ?), ?, ?, ?);
                """;

        try {
            PreparedStatement materialPs = database.prepareStatement(materialQuery);
            PreparedStatement itemPs = database.prepareStatement(itemQuery);

            for (Map.Entry<Integer, List<Object[]>> entry : actionItemsMap.entrySet()) {
                int actionId = entry.getKey();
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
                    itemPs.setInt(10, actionId);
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
            GriefLogger.LOGGER.error("Failed to insert item map", e);
        }
    }

    // 查询方法保持同步（调用方按需异步）
    public List<ItemHistory> getFilteredItemHistory(Level level, FilterList filterList) {
        @Nullable String actions = filterList.getActionString();
        @Nullable String users = filterList.getUserString();
        @Nullable String includeMaterials = filterList.getIncludeMaterialsString();
        @Nullable String excludeMaterials = filterList.getExcludeMaterialsString();

        String query = """
                SELECT items.time, users.name, users.uuid, items.x, items.y, items.z,
                       materials.name, items.data, items.amount, items.action
                FROM items
                INNER JOIN users ON items.user = users.id
                INNER JOIN levels ON items.level = levels.id
                INNER JOIN materials ON items.type = materials.id
                WHERE levels.name = ?
                  AND items.time > ?
                  AND (? IS NULL OR items.action IN (%s))
                  AND (? IS NULL OR users.id IN (%s))
                  AND (? IS NULL OR materials.name IN ('%s'))
                  AND (? IS NULL OR materials.name NOT IN ('%s'))
                  AND items.x BETWEEN ? AND ?
                  AND items.y BETWEEN ? AND ?
                  AND items.z BETWEEN ? AND ?
                ORDER BY items.time DESC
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

            List<ItemHistory> itemHistory = new ArrayList<>();
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                ByteBuf buf1 = Unpooled.wrappedBuffer(rs.getBytes(8));
                RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(buf1, level.registryAccess());
                DataComponentPatch patch = DataComponentPatch.STREAM_CODEC.decode(buf);
                itemHistory.add(new ItemHistory(
                        rs.getLong(1), rs.getString(2), rs.getString(3),
                        rs.getInt(4), rs.getInt(5), rs.getInt(6),
                        rs.getString(7), patch, rs.getInt(9), rs.getInt(10)));
            }
            return itemHistory;
        } catch (SQLException exception) {
            GriefLogger.LOGGER.error("Failed to get item history from database", exception);
            return List.of();
        }
    }
}