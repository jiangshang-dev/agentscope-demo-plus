package com.heima.avatar.pack;

/**
 * 打包进度回调。percent 为 0~100，同一阶段内只增不减。
 */
@FunctionalInterface
public interface PackProgress {
    PackProgress NONE = (stage, percent) -> {
    };

    void report(String stage, int percent);
}
