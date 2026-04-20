package com.daqem.grieflogger.database.repository;

import com.daqem.grieflogger.GriefLogger;
import com.daqem.grieflogger.database.Database;

import java.sql.PreparedStatement;
import java.sql.SQLException;

public class UsernameRepository extends Repository {

    private final Database database;

    public UsernameRepository(Database database) {
        this.database = database;
    }

    public void createTable() {
        String sql = """
                CREATE TABLE IF NOT EXISTS usernames (
                	id integer PRIMARY KEY,
                	time integer NOT NULL,
                	uuid text NOT NULL,
                	name text NOT NULL,
                	UNIQUE(uuid, name)
                );
                """;
        if (isMysql()) {
            sql = """
                    CREATE TABLE IF NOT EXISTS usernames (
                    	id int PRIMARY KEY AUTO_INCREMENT,
                    	time bigint NOT NULL,
                    	uuid varchar(36) NOT NULL,
                    	name varchar(16) NOT NULL,
                    	UNIQUE(uuid, name)
                    )
                    ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;
                    """;
        }
        database.createTable(sql);
    }

    // 同步执行，由 UsernameService 的 ThreadManager 负责异步调度
    public void insert(long time, String uuid, String name) {
        final String query = isMysql() ? """
                INSERT IGNORE INTO usernames(time, uuid, name) VALUES(?, ?, ?);
                """ : """
                INSERT OR IGNORE INTO usernames(time, uuid, name) VALUES(?, ?, ?);
                """;

        try {
            PreparedStatement ps = database.prepareStatement(query);
            ps.setLong(1, time);
            ps.setString(2, uuid);
            ps.setString(3, name);
            ps.executeUpdate();
            ps.close();
            if (database.getConnection() != null) database.getConnection().commit();
        } catch (SQLException exception) {
            GriefLogger.LOGGER.error("Failed to insert username into database", exception);
        }
    }
}