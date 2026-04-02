package com.data.bridge.controller;

import com.data.bridge.engine.SyncProgressCache;
import com.data.bridge.engine.SyncTaskExecutor;
import com.data.bridge.entity.SyncTask;
import com.data.bridge.mapper.SyncTaskMapper;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/task")
@CrossOrigin(origins = "*")
public class SyncTaskController {

    private final SyncTaskMapper syncTaskMapper;
    private final SyncTaskExecutor taskExecutor;
    private final SyncProgressCache progressCache;

    public SyncTaskController(SyncTaskMapper syncTaskMapper, SyncTaskExecutor taskExecutor, SyncProgressCache progressCache) {
        this.syncTaskMapper = syncTaskMapper;
        this.taskExecutor = taskExecutor;
        this.progressCache = progressCache;
    }

    @GetMapping
    public List<SyncTask> getAllTasks() {
        return syncTaskMapper.findAll();
    }

    @PostMapping
    public SyncTask createTask(@RequestBody SyncTask syncTask) {
        if (syncTask.getStatus() == null) {
            syncTask.setStatus("IDLE");
        }
        syncTaskMapper.insert(syncTask);
        return syncTask;
    }

    @PostMapping("/{id}/start")
    public String startTask(@PathVariable Integer id) {
        SyncTask task = syncTaskMapper.findAll().stream()
                .filter(t -> t.getId().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Task not found"));
        
        taskExecutor.execute(task);
        return "Started";
    }

    @PostMapping("/{id}/stop")
    public String stopTask(@PathVariable Integer id) {
        taskExecutor.stopTask(id);
        return "Stopping";
    }

    @PostMapping("/{id}/resume")
    public String resumeTask(@PathVariable Integer id) {
        taskExecutor.resumeTask(id);
        return "Resuming";
    }

    @GetMapping("/{id}/progress")
    public Map<String, Object> getProgress(@PathVariable Integer id) {
        Map<String, Object> map = new HashMap<>();
        map.put("rows", progressCache.getProgress(id));
        map.put("status", progressCache.getStatus(id));
        map.put("logs", progressCache.getLogs(id));
        return map;
    }

    @PutMapping("/{id}")
    public String updateTask(@PathVariable Integer id, @RequestBody SyncTask syncTask) {
        syncTask.setId(id);
        syncTaskMapper.update(syncTask);
        return "Updated";
    }

    @DeleteMapping("/{id}")
    public String deleteTask(@PathVariable Integer id) {
        syncTaskMapper.delete(id);
        return "Deleted";
    }
}
