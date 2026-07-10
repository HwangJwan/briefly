package com.briefly.indexing;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class TextChunker {

    private final IndexingProperties properties;

    public TextChunker(IndexingProperties properties) {
        if (properties.overlapChars() >= properties.chunkSizeChars()) {
            throw new IllegalArgumentException("overlapChars must be smaller than chunkSizeChars");
        }
        this.properties = properties;
    }

    /** 고정 크기 슬라이딩 윈도우. 겹침만큼 뒤로 물러나며 자른다. */
    public List<String> chunk(String text) {
        String normalized = text.strip();
        if (normalized.isEmpty()) {
            return List.of();
        }

        int size = properties.chunkSizeChars();
        int step = size - properties.overlapChars();

        List<String> chunks = new ArrayList<>();
        for (int start = 0; start < normalized.length(); start += step) {
            String chunk = normalized.substring(start, Math.min(start + size, normalized.length())).strip();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }
            if (start + size >= normalized.length()) {
                break;
            }
        }
        return chunks;
    }
}
