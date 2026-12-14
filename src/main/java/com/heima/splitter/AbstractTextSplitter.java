package com.heima.splitter;

import java.util.Collections;
import java.util.List;

/**
 * 文本切片器基类
 */
public abstract class AbstractTextSplitter {

    public List<String> split(String text) {
        if (text == null || text.isEmpty()) {
            return Collections.emptyList();
        }
        return splitText(text);
    }

    protected abstract List<String> splitText(String text);
}
