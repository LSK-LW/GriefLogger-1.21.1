package com.daqem.grieflogger.database.repository;

import com.daqem.grieflogger.GriefLogger;
import com.daqem.grieflogger.database.Database;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;

public class UserRepository extends Repository {

    private final Database database;

    public UserRepository(Database database) {
        this.database = database;
    }

    public void createTable() {
        String sql = """
                CREATE TABLE IF NOT EXISTS users (
                	id integer PRIMARY KEY,
                	name text NOT NULL,
                	uuid text DEFAULT NULL UNIQUE
                );
                """;
        if (isMysql()) {
            sql = """
                    CREATE TABLE IF NOT EXISTS users (
                    	id int PRIMARY KEY AUTO_INCREMENT,
                    	name varchar(16) NOT NULL,
                    	uuid varchar(36) DEFAULT NULL UNIQUE
                    )
                    ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;
                    """;
        }
        database.createTable(sql);
    }

    // 同步执行，由 UserService 的 ThreadManager 负责异步调度
    public void insertOrUpdateName(String name, String uuid) {
        final String query = isMysql() ? """
                INSERT INTO users(name, uuid) VALUES(?, ?)
                ON DUPLICATE KEY UPDATE name = ?
                """ : """
                INSERT INTO users(name, uuid) VALUES(?, ?)
                ON CONFLICT(uuid) DO UPDATE SET name = ?
                """;

        try {
            PreparedStatement ps = database.prepareStatement(query);
            ps.setString(1, name);
            ps.setString(2, uuid);
            ps.setString(3, name);
            ps.executeUpdate();
            ps.close();
            if (database.getConnection() != null) database.getConnection().commit();
        } catch (SQLException exception) {
            GriefLogger.LOGGER.error("Failed to insert/update user into database", exception);
        }
    }

    // 同步执行，由 UserService 的 ThreadManager 负责异步调度
    public void insertNonPlayer(String name) {
        final String query = isMysql() ? """
                INSERT INTO users(name) VALUES(?) ON DUPLICATE KEY UPDATE name = name
                """ : """
                INSERT INTO users(name) VALUES(?) ON CONFLICT(name) DO NOTHING
                """;

        try {
            PreparedStatement ps = database.prepareStatement(query);
            ps.setString(1, name);
            ps.executeUpdate();
            ps.close();
            if (database.getConnection() != null) database.getConnection().commit();
        } catch (SQLException exception) {
            GriefLogger.LOGGER.error("Failed to insert non-player user into database", exception);
        }
    }

    // 查询方法保持同步（调用方按需异步）
    public Map<Integer, String> getAllUsernames() {
        Map<Integer, String> usernames = new HashMap<>();
        String query = "SELECT id, name FROM users";

        try (PreparedStatement ps = database.prepareStatement(query)) {
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                usernames.put(rs.getInt(1), rs.getString(2));
            }
        } catch (SQLException exception) {
            GriefLogger.LOGGER.error("Failed to get all usernames from database", exception);
        }
        return usernames;
    }
}