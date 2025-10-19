package com.vehicle.communication.automation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.script.*;
import java.io.File;
import java.io.FileReader;
import java.util.HashMap;
import java.util.Map;

/**
 * 脚本执行器，支持多种脚本语言进行自动化测试
 */
@Component
public class ScriptExecutor {
    private static final Logger logger = LoggerFactory.getLogger(ScriptExecutor.class);
    private final ScriptEngineManager engineManager = new ScriptEngineManager();
    private final Map<String, ScriptContext> scriptContexts = new HashMap<>();
    
    @Autowired
    private AutomationService automationService;

    /**
     * 执行脚本文件
     */
    public ScriptResult executeScriptFile(File scriptFile) throws Exception {
        String fileName = scriptFile.getName();
        String extension = fileName.substring(fileName.lastIndexOf(".") + 1).toLowerCase();
        
        ScriptEngine engine = getEngineByExtension(extension);
        if (engine == null) {
            throw new UnsupportedScriptException("Unsupported script type: " + extension);
        }
        
        // 创建或获取脚本上下文
        ScriptContext context = getOrCreateContext(fileName);
        
        // 设置自动化服务到脚本上下文中
        context.setAttribute("automation", automationService, ScriptContext.ENGINE_SCOPE);
        
        // 执行脚本
        logger.info("Executing script: {}", scriptFile.getAbsolutePath());
        long startTime = System.currentTimeMillis();
        
        try (FileReader reader = new FileReader(scriptFile)) {
            Object result = engine.eval(reader, context);
            long endTime = System.currentTimeMillis();
            
            return new ScriptResult(
                    fileName,
                    true,
                    result,
                    null,
                    endTime - startTime
            );
        } catch (Exception e) {
            long endTime = System.currentTimeMillis();
            logger.error("Error executing script: {}", fileName, e);
            
            return new ScriptResult(
                    fileName,
                    false,
                    null,
                    e,
                    endTime - startTime
            );
        }
    }

    /**
     * 执行脚本字符串
     */
    public ScriptResult executeScriptString(String scriptCode, String language) throws Exception {
        ScriptEngine engine = getEngineByLanguage(language);
        if (engine == null) {
            throw new UnsupportedScriptException("Unsupported script language: " + language);
        }
        
        // 使用临时上下文
        ScriptContext context = new SimpleScriptContext();
        context.setBindings(engine.createBindings(), ScriptContext.ENGINE_SCOPE);
        context.setAttribute("automation", automationService, ScriptContext.ENGINE_SCOPE);
        
        logger.info("Executing {} script string", language);
        long startTime = System.currentTimeMillis();
        
        try {
            Object result = engine.eval(scriptCode, context);
            long endTime = System.currentTimeMillis();
            
            return new ScriptResult(
                    "inline-" + language,
                    true,
                    result,
                    null,
                    endTime - startTime
            );
        } catch (Exception e) {
            long endTime = System.currentTimeMillis();
            logger.error("Error executing script string", e);
            
            return new ScriptResult(
                    "inline-" + language,
                    false,
                    null,
                    e,
                    endTime - startTime
            );
        }
    }

    /**
     * 根据文件扩展名获取脚本引擎
     */
    private ScriptEngine getEngineByExtension(String extension) {
        switch (extension) {
            case "js":
                return engineManager.getEngineByName("nashorn");
            case "groovy":
                return engineManager.getEngineByName("groovy");
            case "py":
                return engineManager.getEngineByName("jython");
            case "lua":
                return engineManager.getEngineByName("luaj");
            default:
                return engineManager.getEngineByName(extension);
        }
    }

    /**
     * 根据语言名称获取脚本引擎
     */
    private ScriptEngine getEngineByLanguage(String language) {
        return engineManager.getEngineByName(language);
    }

    /**
     * 获取或创建脚本上下文
     */
    private ScriptContext getOrCreateContext(String scriptId) {
        return scriptContexts.computeIfAbsent(scriptId, id -> {
            ScriptContext context = new SimpleScriptContext();
            context.setBindings(new SimpleBindings(), ScriptContext.ENGINE_SCOPE);
            return context;
        });
    }

    /**
     * 清除脚本上下文
     */
    public void clearContext(String scriptId) {
        scriptContexts.remove(scriptId);
    }

    /**
     * 清除所有脚本上下文
     */
    public void clearAllContexts() {
        scriptContexts.clear();
    }

    /**
     * 检查是否支持指定的脚本语言
     */
    public boolean isLanguageSupported(String language) {
        return getEngineByLanguage(language) != null;
    }

    /**
     * 脚本执行结果类
     */
    public static class ScriptResult {
        private final String scriptId;
        private final boolean success;
        private final Object result;
        private final Exception exception;
        private final long executionTimeMs;

        public ScriptResult(String scriptId, boolean success, Object result, Exception exception, long executionTimeMs) {
            this.scriptId = scriptId;
            this.success = success;
            this.result = result;
            this.exception = exception;
            this.executionTimeMs = executionTimeMs;
        }

        // Getters
        public String getScriptId() {
            return scriptId;
        }

        public boolean isSuccess() {
            return success;
        }

        public Object getResult() {
            return result;
        }

        public Exception getException() {
            return exception;
        }

        public long getExecutionTimeMs() {
            return executionTimeMs;
        }

        @Override
        public String toString() {
            if (success) {
                return String.format("Script %s executed successfully in %d ms, result: %s",
                        scriptId, executionTimeMs, result);
            } else {
                return String.format("Script %s failed after %d ms: %s",
                        scriptId, executionTimeMs, exception.getMessage());
            }
        }
    }

    /**
     * 不支持的脚本异常
     */
    public static class UnsupportedScriptException extends RuntimeException {
        public UnsupportedScriptException(String message) {
            super(message);
        }
    }
}