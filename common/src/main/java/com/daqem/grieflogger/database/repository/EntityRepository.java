package com.daqem.grieflogger.database.repository;

import com.daqem.grieflogger.GriefLogger;
import com.daqem.grieflogger.database.Database;

import java.sql.PreparedStatement;
import java.sql.SQLException;

public class EntityRepository extends Repository {

    private final Database database;

    public EntityRepository(Database database) {
        this.database = database;
    }

    public void createTable() {
        String sql = """
                CREATE TABLE IF NOT EXISTS entities (
                    id integer PRIMARY KEY,
                    name text NOT NULL UNIQUE
                )
                """;
        if (isMysql()) {
            sql = """
                    CREATE TABLE IF NOT EXISTS entities (
                        id int PRIMARY KEY AUTO_INCREMENT,
                        name varchar(256) NOT NULL UNIQUE
                    )
                    ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;
                    """;
        }
        database.createTable(sql);
    }

    // 同步执行，由 EntityService 的 ThreadManager 负责异步调度
    public void insert(String name) {
        final String query = isMysql() ? """
                INSERT IGNORE INTO entities(name) VALUES(?);
                """ : """
                INSERT OR IGNORE INTO entities(name) VALUES(?);
                """;

        try {
            PreparedStatement ps = database.prepareStatement(query);
            ps.setString(1, name);
            ps.executeUpdate();
            ps.close();
            if (database.getConnection() != null) {
                database.getConnection().commit();
            }
        } catch (SQLException exception) {
            GriefLogger.LOGGER.error("Failed to insert entity into database", exception);
        }
    }
}