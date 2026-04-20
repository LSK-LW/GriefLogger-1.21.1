package com.daqem.grieflogger.database.service;

import com.daqem.grieflogger.database.Database;
import com.daqem.grieflogger.database.repository.MaterialRepository;
import com.daqem.grieflogger.thread.ThreadManager;

public class MaterialService {

    private final MaterialRepository materialRepository;

    public MaterialService(Database database) {
        this.materialRepository = new MaterialRepository(database);
    }

    public void createTable() {
        materialRepository.createTable();
    }

    public void insert(String material) {
        ThreadManager.execute(() -> {
            try {
                materialRepository.insert(material);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }
}