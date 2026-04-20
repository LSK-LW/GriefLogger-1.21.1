package com.daqem.grieflogger.database.cache;

import com.daqem.grieflogger.database.service.Services;
import com.daqem.grieflogger.database.service.UserService;
import com.daqem.grieflogger.thread.ThreadManager;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

public class UserCache implements ICache {

    private final static UserService userService = Services.USER;

    private static final long CACHE_TTL_MS = 10_000; // 10 秒刷新一次

    // volatile 保证主线程能及时看到异步线程写入的新 Map
    private volatile Map<Integer, String> usernames = new HashMap<>();
    private volatile long usernameTime = 0;

    // 防止多个异步刷新任务同时触发
    private final AtomicBoolean refreshing = new AtomicBoolean(false);

    @Override
    public Map<Integer, String> getAllUsernames() {
        if (usernameTime + CACHE_TTL_MS < System.currentTimeMillis()) {
            triggerAsyncRefresh();
        }
        // 永远只返回内存缓存，不阻塞主线程
        return usernames;
    }

    private void triggerAsyncRefresh() {
        // compareAndSet 保证同一时刻只有一个刷新任务在跑
        if (refreshing.compareAndSet(false, true)) {
            ThreadManager.execute(() -> {
                try {
                    Map<Integer, String> fresh = userService.getAllUsernames();
                    usernames = fresh; // 原子替换，主线程下次读到新数据
                    usernameTime = System.currentTimeMillis();
                } catch (Exception e) {
                    // 刷新失败时保留旧数据，不影响主线程
                } finally {
                    refreshing.set(false);
                }
            });
        }
    }
}