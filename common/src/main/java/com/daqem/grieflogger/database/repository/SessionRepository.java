package com.daqem.grieflogger.database.repository;

import com.daqem.grieflogger.GriefLogger;
import com.daqem.grieflogger.command.filter.*;
import com.daqem.grieflogger.database.Database;
import com.daqem.grieflogger.model.history.SessionHistory;
import org.jetbrains.annotations.Nullable;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class SessionRepository extends Repository {

    private final Database database;

    public SessionRepository(Database database) {
        this.database = database;
    }

    public void createTable() {
        String sql = """
                CREATE TABLE IF NOT EXISTS sessions (
                    time integer NOT NULL,
                    user integer NOT NULL,
                    level integer NOT NULL,
                    x integer NOT NULL,
                    y integer NOT NULL,
                    z integer NOT NULL,
                    action integer NOT NULL,
                    FOREIGN KEY(user) REFERENCES users(id),
                    FOREIGN KEY(level) REFERENCES levels(id)
                );
                """;
        if (isMysql()) {
            sql = """
                    CREATE TABLE IF NOT EXISTS sessions (
                        time bigint NOT NULL,
                        user int NOT NULL,
                        level int NOT NULL,
                        x int NOT NULL,
                        y int NOT NULL,
                        z int NOT NULL,
                        action int NOT NULL,
                        FOREIGN KEY(user) REFERENCES users(id),
                        FOREIGN KEY(level) REFERENCES levels(id)
                    )
                    ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;
                    """;
        }
        database.createTable(sql);
    }

    public void createIndexes() {
        String sql = """
                CREATE INDEX IF NOT EXISTS coordinates ON sessions (x, y, z);
                """;
        if (isMysql()) {
            sql = """
                    ALTER TABLE sessions ADD INDEX coordinates (x, y, z);
                    """;
        }
        database.execute(sql, false);
    }

    // 同步执行，由 SessionService 的 ThreadManager 负责异步调度
    public void insert(long time, String userUuid, String levelName, int x, int y, int z, int sessionAction) {
        final String query = isMysql() ? """
                INSERT IGNORE INTO sessions(time, user, level, x, y, z, action)
                VALUES(?, (SELECT id FROM users WHERE uuid = ?),
                          (SELECT id FROM levels WHERE name = ?),
                       ?, ?, ?, ?);
                """ : """
                INSERT OR IGNORE INTO sessions(time, user, level, x, y, z, action)
                VALUES(?, (SELECT id FROM users WHERE uuid = ?),
                          (SELECT id FROM levels WHERE name = ?),
                       ?, ?, ?, ?);
                """;

        try {
            PreparedStatement ps = database.prepareStatement(query);
            ps.setLong(1, time);
            ps.setString(2, userUuid);
            ps.setString(3, levelName);
            ps.setInt(4, x);
            ps.setInt(5, y);
            ps.setInt(6, z);
            ps.setInt(7, sessionAction);
            ps.executeUpdate();
            ps.close();
            if (database.getConnection() != null) database.getConnection().commit();
        } catch (SQLException exception) {
            GriefLogger.LOGGER.error("Failed to insert session into database", exception);
        }
    }

    // 查询方法保持同步（调用方按需异步）
    public List<SessionHistory> getFilteredSessionHistory(String levelName, FilterList filterList) {
        @Nullable String actions = filterList.getActionString();
        @Nullable String users = filterList.getUserString();

        String query = """
                SELECT sessions.time, users.name, users.uuid, sessions.x, sessions.y, sessions.z, sessions.action
                FROM sessions
                INNER JOIN users ON sessions.user = users.id
                INNER JOIN levels ON sessions.level = levels.id
                WHERE levels.name = ?
                  AND sessions.time > ?
                  AND (? IS NULL OR sessions.action IN (%s))
                  AND (? IS NULL OR users.id IN (%s))
                  AND sessions.x BETWEEN ? AND ?
                  AND sessions.y BETWEEN ? AND ?
                  AND sessions.z BETWEEN ? AND ?
                ORDER BY sessions.time DESC
                LIMIT %d;
                """.formatted(actions, users,filterList.getLimit());

        try (PreparedStatement ps = database.prepareStatement(query)) {
            ps.setString(1, levelName);
            ps.setLong(2, filterList.getTime());
            if (actions == null || actions.isEmpty()) ps.setNull(3, Types.VARCHAR);
            else ps.setString(3, actions);
            if (users == null || users.isEmpty()) ps.setNull(4, Types.VARCHAR);
            else ps.setString(4, users);
            ps.setInt(5, filterList.getRadiusMinX()); ps.setInt(6, filterList.getRadiusMaxX());
            ps.setInt(7, filterList.getRadiusMinY()); ps.setInt(8, filterList.getRadiusMaxY());
            ps.setInt(9, filterList.getRadiusMinZ()); ps.setInt(10, filterList.getRadiusMaxZ());

            List<SessionHistory> sessionHistory = new ArrayList<>();
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                sessionHistory.add(new SessionHistory(
                        rs.getLong("time"), rs.getString("name"), rs.getString("uuid"),
                        rs.getInt("x"), rs.getInt("y"), rs.getInt("z"), rs.getInt("action")));
            }
            return sessionHistory;
        } catch (SQLException exception) {
            GriefLogger.LOGGER.error("Failed to get session history from database", exception);
            return List.of();
        }
    }
}