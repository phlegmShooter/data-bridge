package com.data.bridge.engine;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.List;
import java.util.ArrayList;
import java.time.format.DateTimeFormatter;
import java.time.LocalDateTime;

@Component
public class SyncProgressCache {
    private final Map<Integer, Long> progressMap = new ConcurrentHashMap<>();
    private final Map<Integer, String> statusMap = new ConcurrentHashMap<>();
    
    // Rotating cache for logs
    private final Map<Integer, ConcurrentLinkedDeque<String>> logsMap = new ConcurrentHashMap<>();

    private String timeTag() {
        return "[" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + "] ";
    }

    public void updateProgress(Integer taskId, long rows, String status) {
        progressMap.put(taskId, rows);
        statusMap.put(taskId, status);
    }
    
    public void addLog(Integer taskId, String msg) {
        ConcurrentLinkedDeque<String> logs = logsMap.computeIfAbsent(taskId, k -> new ConcurrentLinkedDeque<>());
        logs.addLast(timeTag() + msg);
        while (logs.size() > 50) {
            logs.removeFirst(); // keep bounded size
        }
    }

    public void clearLogs(Integer taskId) {
        logsMap.remove(taskId);
    }

    public long getProgress(Integer taskId) {
        return progressMap.getOrDefault(taskId, 0L);
    }

    public String getStatus(Integer taskId) {
        return statusMap.getOrDefault(taskId, "COMPLETED");
    }
    
    public List<String> getLogs(Integer taskId) {
        ConcurrentLinkedDeque<String> logs = logsMap.get(taskId);
        if (logs == null) return new ArrayList<>();
        return new ArrayList<>(logs);
    }
}
