package com.daqem.grieflogger.database.service;

import com.daqem.grieflogger.database.Database;
import com.daqem.grieflogger.database.repository.UsernameRepository;
import com.daqem.grieflogger.thread.ThreadManager;

import java.util.UUID;

public class UsernameService {

    private final UsernameRepository usernameRepository;

    public UsernameService(Database database) {
        this.usernameRepository = new UsernameRepository(database);
    }

    public void createTable() {
        usernameRepository.createTable();
    }

    public void insert(UUID uuid, String name) {
        final long time = System.currentTimeMillis();
        final String uuidStr = uuid.toString();

        ThreadManager.execute(() -> {
            try {
                usernameRepository.insert(time, uuidStr, name);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }
}