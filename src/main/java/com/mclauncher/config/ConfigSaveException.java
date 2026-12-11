package com.mclauncher.config;

/** 配置保存失败（加密失败或写盘失败），由调用方负责提示用户 */
public class ConfigSaveException extends RuntimeException {

    public ConfigSaveException(String message) {
        super(message);
    }

    public ConfigSaveException(String message, Throwable cause) {
        super(message, cause);
    }
}
