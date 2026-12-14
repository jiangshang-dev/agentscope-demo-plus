package com.heima.document;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

/**
 * 文本分块器：按段落/句子切分，保留少量重叠，避免语义被切断。
 * <p>分块规则：
 * <ol>
 *   <li>先按空行分段；</li>
 *   <li>段落超过块大小时，再按换行 / 句号切；</li>
 *   <li>单句仍超长时硬切；</li>
 *   <li>相邻块保留 overlap 个字符的重叠（从上一块尾部截取，尽量对齐空白）。</li>
 * </ol></p>
 */
@Component
public class ChunkSplitter {

    /**
     * 切分文本。
     *
     * @param text    原文
     * @param size    单块最大字符数
     * @param overlap 相邻块重叠字符数
     */
    public List<String> split(String text, int size, int overlap) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return chunks;
        }
        int chunkSize = Math.max(size, 100);
        int chunkOverlap = Math.max(0, Math.min(overlap, chunkSize / 2));

        List<String> segments = new ArrayList<>();
        for (String paragraph : text.replace("\r\n", "\n").split("\n{2,}")) {
            String value = paragraph.strip();
            if (value.isEmpty()) {
                continue;
            }
            if (value.length() <= chunkSize) {
                segments.add(value);
                continue;
            }
            // 段落过长：先按行，再按句号
            for (String line : value.split("\n")) {
                String stripped = line.strip();
                if (stripped.isEmpty()) {
                    continue;
                }
                if (stripped.length() <= chunkSize) {
                    segments.add(stripped);
                } else {
                    segments.addAll(splitSentences(stripped, chunkSize));
                }
            }
        }

        StringBuilder current = new StringBuilder();
        for (String segment : segments) {
            if (current.length() > 0 && current.length() + segment.length() + 1 > chunkSize) {
                String chunk = current.toString().strip();
                chunks.add(chunk);
                current.setLength(0);
                if (chunkOverlap > 0 && chunk.length() > chunkOverlap) {
                    current.append(tail(chunk, chunkOverlap)).append("\n");
                }
            }
            if (current.length() > 0) {
                current.append('\n');
            }
            current.append(segment);
            // 单段就超长（自定义 size 很小的情况）时按块大小硬切
            while (current.length() > chunkSize * 2) {
                chunks.add(current.substring(0, chunkSize).strip());
                String rest = current.substring(chunkSize);
                current.setLength(0);
                if (chunkOverlap > 0 && rest.length() > chunkOverlap) {
                    current.append(tail(chunks.get(chunks.size() - 1), chunkOverlap)).append("\n");
                }
                current.append(rest);
            }
        }
        if (current.length() > 0) {
            String chunk = current.toString().strip();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }
        }
        return chunks;
    }

    /**
     * 长句按标点切分
     */
    private List<String> splitSentences(String text, int size) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (char c : text.toCharArray()) {
            current.append(c);
            boolean boundary = c == '。' || c == '！' || c == '？' || c == '；' || c == '.' || c == '!' || c == '?';
            if (boundary || current.length() >= size) {
                String value = current.toString().strip();
                if (!value.isEmpty()) {
                    result.add(value);
                }
                current.setLength(0);
            }
        }
        if (current.length() > 0) {
            String value = current.toString().strip();
            if (!value.isEmpty()) {
                result.add(value);
            }
        }
        return result;
    }

    /**
     * 取尾部 overlap 个字符，尽量从空白处开始
     */
    private String tail(String text, int overlap) {
        int start = Math.max(0, text.length() - overlap);
        int space = text.indexOf('\n', start);
        if (space >= 0 && space < text.length() - 1) {
            start = space + 1;
        }
        return text.substring(start);
    }
}
