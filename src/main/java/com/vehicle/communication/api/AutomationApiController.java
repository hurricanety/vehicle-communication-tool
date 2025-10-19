package com.vehicle.communication.api;

import com.vehicle.communication.automation.AutomationService;
import com.vehicle.communication.automation.ScriptExecutor;
import com.vehicle.communication.message.Message;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeoutException;

/**
 * 自动化测试REST API控制器
 */
@RestController
@RequestMapping("/api/automation")
public class AutomationApiController {
    
    @Autowired
    private AutomationService automationService;
    
    @Autowired
    private ScriptExecutor scriptExecutor;

    /**
     * 执行脚本文件
     */
    @PostMapping("/execute-script")
    public ResponseEntity<?> executeScript(@RequestParam("file") MultipartFile file) {
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "No file uploaded"));
        }
        
        try {
            // 保存上传的文件到临时目录
            File tempFile = File.createTempFile("script", "." + getFileExtension(file.getOriginalFilename()));
            file.transferTo(tempFile);
            tempFile.deleteOnExit(); // 程序退出时删除临时文件
            
            // 执行脚本
            ScriptExecutor.ScriptResult result = scriptExecutor.executeScriptFile(tempFile);
            
            if (result.isSuccess()) {
                return ResponseEntity.ok(Map.of(
                        "success", true,
                        "scriptId", result.getScriptId(),
                        "executionTimeMs", result.getExecutionTimeMs(),
                        "result", result.getResult()
                ));
            } else {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                        "success", false,
                        "scriptId", result.getScriptId(),
                        "executionTimeMs", result.getExecutionTimeMs(),
                        "error", result.getException().getMessage()
                ));
            }
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "success", false,
                    "error", e.getMessage()
            ));
        }
    }

    /**
     * 执行脚本字符串
     */
    @PostMapping("/execute-script-string")
    public ResponseEntity<?> executeScriptString(
            @RequestParam("script") String script,
            @RequestParam("language") String language) {
        
        try {
            ScriptExecutor.ScriptResult result = scriptExecutor.executeScriptString(script, language);
            
            if (result.isSuccess()) {
                return ResponseEntity.ok(Map.of(
                        "success", true,
                        "scriptId", result.getScriptId(),
                        "executionTimeMs", result.getExecutionTimeMs(),
                        "result", result.getResult()
                ));
            } else {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                        "success", false,
                        "scriptId", result.getScriptId(),
                        "executionTimeMs", result.getExecutionTimeMs(),
                        "error", result.getException().getMessage()
                ));
            }
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "success", false,
                    "error", e.getMessage()
            ));
        }
    }

    /**
     * 发送消息
     */
    @PostMapping("/send-message")
    public ResponseEntity<?> sendMessage(@RequestBody Message message) {
        try {
            automationService.send(message);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "messageId", message.getMessageId()
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "success", false,
                    "error", e.getMessage()
            ));
        }
    }

    /**
     * 发送消息并等待响应
     */
    @PostMapping("/send-and-wait")
    public ResponseEntity<?> sendAndWait(
            @RequestBody Message message,
            @RequestParam(defaultValue = "5000") long timeoutMs) {
        try {
            Message response = automationService.sendAndWait(message, timeoutMs);
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "messageId", message.getMessageId(),
                    "response", response
            ));
        } catch (TimeoutException e) {
            return ResponseEntity.status(HttpStatus.REQUEST_TIMEOUT).body(Map.of(
                    "success", false,
                    "error", "Timeout waiting for response",
                    "messageId", message.getMessageId()
            ));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "success", false,
                    "error", "Interrupted",
                    "messageId", message.getMessageId()
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "success", false,
                    "error", e.getMessage(),
                    "messageId", message.getMessageId()
            ));
        }
    }

    /**
     * 获取断言结果
     */
    @GetMapping("/assertions")
    public ResponseEntity<?> getAssertions() {
        return ResponseEntity.ok(Map.of(
                "assertions", automationService.getAssertionResults(),
                "stats", automationService.getAssertionStats()
        ));
    }

    /**
     * 清除断言结果
     */
    @DeleteMapping("/assertions")
    public ResponseEntity<?> clearAssertions() {
        automationService.clearAssertionResults();
        return ResponseEntity.ok(Map.of("success", true));
    }

    /**
     * 开始录制
     */
    @PostMapping("/recording/start")
    public ResponseEntity<?> startRecording(@RequestParam String name) {
        try {
            automationService.startRecording(name);
            return ResponseEntity.ok(Map.of("success", true, "name", name));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "success", false,
                    "error", e.getMessage()
            ));
        }
    }

    /**
     * 停止录制
     */
    @PostMapping("/recording/stop")
    public ResponseEntity<?> stopRecording() {
        try {
            automationService.stopRecording();
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "success", false,
                    "error", e.getMessage()
            ));
        }
    }

    /**
     * 回放录制
     */
    @PostMapping("/recording/replay")
    public ResponseEntity<?> replayRecording(@RequestParam String name) {
        try {
            automationService.replayRecording(name);
            return ResponseEntity.ok(Map.of("success", true, "name", name));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "success", false,
                    "error", e.getMessage()
            ));
        }
    }

    /**
     * 获取系统状态
     */
    @GetMapping("/status")
    public ResponseEntity<?> getStatus() {
        return ResponseEntity.ok(Map.of(
                "active", true,
                "assertionStats", automationService.getAssertionStats(),
                "messageHistorySize", automationService.getMessageHistory().size()
        ));
    }

    /**
     * 获取文件扩展名
     */
    private String getFileExtension(String filename) {
        if (filename == null || !filename.contains(".")) {
            return "js"; // 默认JavaScript
        }
        return filename.substring(filename.lastIndexOf(".") + 1).toLowerCase();
    }
}