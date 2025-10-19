package com.vehicle.communication.api;

import com.vehicle.communication.ota.OtaService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * OTA固件升级REST API控制器
 */
@RestController
@RequestMapping("/api/ota")
public class OtaApiController {
    
    @Autowired
    private OtaService otaService;
    
    /**
     * 查询ECU固件版本
     */
    @GetMapping("/version/{ecuId}")
    public ResponseEntity<?> queryFirmwareVersion(@PathVariable String ecuId) {
        try {
            CompletableFuture<OtaService.OtaResponse> future = otaService.queryFirmwareVersion(ecuId);
            OtaService.OtaResponse response = future.get();
            
            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("ecuId", ecuId);
            result.put("currentVersion", response.getCurrentVersion());
            result.put("status", response.getStatus());
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", "Failed to query firmware version");
            error.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
    }
    
    /**
     * 开始固件升级
     */
    @PostMapping("/upgrade/start")
    public ResponseEntity<?> startFirmwareUpgrade(
            @RequestParam String ecuId,
            @RequestParam String targetVersion) {
        try {
            CompletableFuture<OtaService.OtaResponse> future = otaService.startFirmwareUpgrade(ecuId, targetVersion);
            OtaService.OtaResponse response = future.get();
            
            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("sessionId", response.getSessionId());
            result.put("ecuId", ecuId);
            result.put("targetVersion", targetVersion);
            result.put("status", response.getStatus());
            result.put("message", response.getMessage());
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", "Failed to start firmware upgrade");
            error.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
    }
    
    /**
     * 下载固件分片
     */
    @PostMapping("/download/{sessionId}")
    public ResponseEntity<?> downloadFirmwareChunk(
            @PathVariable String sessionId,
            @RequestParam int chunkIndex) {
        try {
            CompletableFuture<OtaService.OtaResponse> future = otaService.downloadFirmware(sessionId, chunkIndex);
            OtaService.OtaResponse response = future.get();
            
            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("sessionId", sessionId);
            result.put("chunkIndex", response.getChunkIndex());
            result.put("chunkSize", response.getChunkSize());
            result.put("checksum", response.getChecksum());
            result.put("status", response.getStatus());
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", "Failed to download firmware chunk");
            error.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
    }
    
    /**
     * 安装固件
     */
    @PostMapping("/install/{sessionId}")
    public ResponseEntity<?> installFirmware(@PathVariable String sessionId) {
        try {
            CompletableFuture<OtaService.OtaResponse> future = otaService.installFirmware(sessionId);
            OtaService.OtaResponse response = future.get();
            
            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("sessionId", sessionId);
            result.put("status", response.getStatus());
            result.put("message", response.getMessage());
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", "Failed to install firmware");
            error.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
    }
    
    /**
     * 激活固件
     */
    @PostMapping("/activate/{sessionId}")
    public ResponseEntity<?> activateFirmware(@PathVariable String sessionId) {
        try {
            CompletableFuture<OtaService.OtaResponse> future = otaService.activateFirmware(sessionId);
            OtaService.OtaResponse response = future.get();
            
            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("sessionId", sessionId);
            result.put("status", response.getStatus());
            result.put("message", response.getMessage());
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", "Failed to activate firmware");
            error.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
    }
    
    /**
     * 获取升级任务状态
     */
    @GetMapping("/task/{sessionId}")
    public ResponseEntity<?> getUpgradeTaskStatus(@PathVariable String sessionId) {
        try {
            OtaService.OtaTask task = otaService.getUpgradeTaskStatus(sessionId);
            if (task == null) {
                return ResponseEntity.notFound().build();
            }
            
            Map<String, Object> taskInfo = new HashMap<>();
            taskInfo.put("sessionId", task.getSessionId());
            taskInfo.put("ecuId", task.getEcuId());
            taskInfo.put("targetVersion", task.getTargetVersion());
            taskInfo.put("status", task.getStatus().name());
            taskInfo.put("createdAt", task.getCreatedAt());
            taskInfo.put("completedAt", task.getCompletedAt());
            
            return ResponseEntity.ok(taskInfo);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", "Failed to get upgrade task status");
            error.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
    }
    
    /**
     * 获取所有活跃的OTA会话
     */
    @GetMapping("/sessions")
    public ResponseEntity<?> getActiveSessions() {
        try {
            Map<String, OtaService.OtaSession> sessions = otaService.getActiveSessions();
            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("activeSessions", sessions.size());
            result.put("sessions", sessions);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", "Failed to get active sessions");
            error.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
    }
    
    /**
     * 获取所有升级任务
     */
    @GetMapping("/tasks")
    public ResponseEntity<?> getAllUpgradeTasks() {
        try {
            Map<String, OtaService.OtaTask> tasks = otaService.getAllUpgradeTasks();
            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("totalTasks", tasks.size());
            result.put("tasks", tasks);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", "Failed to get upgrade tasks");
            error.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
    }
    
    /**
     * 注册新的固件版本
     */
    @PostMapping("/firmware/register")
    public ResponseEntity<?> registerFirmwareVersion(
            @RequestParam String ecuId,
            @RequestParam String version,
            @RequestParam String description,
            @RequestParam String fileName) {
        try {
            otaService.registerFirmwareVersion(ecuId, version, description, fileName);
            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("message", "Firmware version registered successfully");
            result.put("ecuId", ecuId);
            result.put("version", version);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", "Failed to register firmware version");
            error.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
    }
    
    /**
     * 获取OTA服务状态
     */
    @GetMapping("/status")
    public ResponseEntity<?> getOtaServiceStatus() {
        try {
            Map<String, Object> status = new HashMap<>();
            status.put("activeSessions", otaService.getActiveSessions().size());
            status.put("totalTasks", otaService.getAllUpgradeTasks().size());
            status.put("serviceStatus", "RUNNING");
            
            return ResponseEntity.ok(status);
        } catch (Exception e) {
            Map<String, String> error = new HashMap<>();
            error.put("error", "Failed to get OTA service status");
            error.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
    }
}