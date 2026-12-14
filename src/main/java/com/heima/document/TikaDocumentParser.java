package com.heima.document;

import java.nio.file.Path;

import lombok.extern.slf4j.Slf4j;
import org.apache.tika.Tika;
import org.springframework.stereotype.Service;

/**
 * Tika 纯文本解析器。
 * <p>支持 PDF / Word / PPT / Excel / TXT / Markdown / HTML 等常见格式，
 * 只提取文字，不保留版式（表格会被压平成文本，扫描件无文字层时结果可能为空）。</p>
 */
@Slf4j
@Service
public class TikaDocumentParser {

    /**
     * 单文档最大提取字符数（避免超大文档撑爆内存）
     */
    private static final int MAX_STRING_LENGTH = 20_000_000;

    /**
     * 解析文件为纯文本。
     *
     * @param file 本地文件
     * @return 规范化后的文本
     */
    public String parse(Path file) {
        try {
            Tika tika = new Tika();
            tika.setMaxStringLength(MAX_STRING_LENGTH);
            String text = tika.parseToString(file);
            return normalize(text);
        } catch (Exception e) {
            throw new IllegalStateException("Tika 解析失败：" + e.getMessage(), e);
        }
    }

    /**
     * 统一换行、压缩空行
     */
    private String normalize(String text) {
        if (text == null) {
            return "";
        }
        String value = text.replace("\r\n", "\n").replace('\r', '\n');
        value = value.replaceAll("[\\t\\u00A0]+", " ");
        value = value.replaceAll("\\n{3,}", "\n\n");
        return value.trim();
    }
}
