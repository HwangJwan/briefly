package com.briefly.indexing;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TextChunkerTest {

    private static TextChunker chunker(int size, int overlap) {
        return new TextChunker(new IndexingProperties(size, overlap, 6));
    }

    @Test
    void shortTextBecomesOneChunk() {
        assertThat(chunker(100, 10).chunk("hello")).containsExactly("hello");
    }

    @Test
    void blankTextProducesNothing() {
        assertThat(chunker(100, 10).chunk("   \n  ")).isEmpty();
    }

    @Test
    void chunksOverlapByTheConfiguredAmount() {
        String text = "abcdefghij";                 // 10자
        List<String> chunks = chunker(5, 2).chunk(text);   // step = 3

        assertThat(chunks).containsExactly("abcde", "defgh", "ghij");
        // 겹침이 실제로 문맥을 이어준다
        assertThat(chunks.get(0)).endsWith("de");
        assertThat(chunks.get(1)).startsWith("de");
    }

    /** 겹침이 청크 크기 이상이면 커서가 전진하지 않아 무한 루프가 된다. */
    @Test
    void overlapMustBeSmallerThanChunkSize() {
        assertThatThrownBy(() -> chunker(100, 100)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void everyCharacterAppearsInSomeChunk() {
        String text = "0123456789abcdefghijklmnopqrstuvwxyz";
        List<String> chunks = chunker(8, 3).chunk(text);

        assertThat(String.join("", chunks)).contains("0123").contains("xyz");
        assertThat(chunks).allMatch(chunk -> chunk.length() <= 8);
    }
}
