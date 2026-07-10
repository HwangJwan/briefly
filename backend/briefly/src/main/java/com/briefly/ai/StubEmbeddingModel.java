package com.briefly.ai;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * API 키 없이 파이프라인을 완성하기 위한 가짜 임베딩. Spring AI의
 * {@link EmbeddingModel}을 구현하므로, 나중에 OpenAI 스타터를 추가하면 이 빈만 빠진다.
 *
 * <p>단어를 해시해 차원에 흩뿌리는 bag-of-words 방식이라 <strong>결정적이고,
 * 겹치는 단어가 많을수록 코사인 유사도가 커진다.</strong> 덕분에 pgvector 검색·테넌트 격리·
 * 후필터 같은 진짜 문제를 가짜 임베딩으로도 그대로 검증할 수 있다.
 *
 * <p>물론 의미(semantic)는 담지 못한다. 동의어는 전혀 가깝지 않다.
 */
public class StubEmbeddingModel implements EmbeddingModel {

    static final int DIMENSIONS = 1536;

    /**
     * Java 의 {@code \W} 는 기본값이 {@code [^a-zA-Z0-9_]} 라 <strong>한글이 전부 비단어 문자로
     * 취급된다.</strong> 그러면 한글 문장의 토큰이 0개가 되어 모두 같은 벡터가 되어 버린다.
     * 유니코드 문자·숫자를 기준으로 자른다.
     */
    private static final java.util.regex.Pattern NON_WORD = java.util.regex.Pattern.compile("[^\\p{L}\\p{N}]+");

    @Override
    public float[] embed(String text) {
        float[] vector = new float[DIMENSIONS];
        for (String token : NON_WORD.split(text.toLowerCase(Locale.ROOT))) {
            if (token.isEmpty()) {
                continue;
            }
            int hash = token.hashCode();
            int index = Math.floorMod(hash, DIMENSIONS);
            // 부호를 섞어야 서로 다른 단어가 같은 칸에서 무조건 더해지지 않는다.
            vector[index] += (hash & 1) == 0 ? 1f : -1f;
        }
        return normalize(vector);
    }

    @Override
    public float[] embed(Document document) {
        return embed(document.getText());
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<Embedding> embeddings = new ArrayList<>();
        List<String> instructions = request.getInstructions();
        for (int i = 0; i < instructions.size(); i++) {
            embeddings.add(new Embedding(embed(instructions.get(i)), i));
        }
        return new EmbeddingResponse(embeddings);
    }

    @Override
    public int dimensions() {
        return DIMENSIONS;
    }

    /** 코사인 거리를 쓰려면 영벡터가 나오면 안 된다. */
    private static float[] normalize(float[] vector) {
        double sumOfSquares = 0;
        for (float value : vector) {
            sumOfSquares += value * value;
        }
        if (sumOfSquares == 0) {
            vector[0] = 1f;
            return vector;
        }
        float magnitude = (float) Math.sqrt(sumOfSquares);
        for (int i = 0; i < vector.length; i++) {
            vector[i] /= magnitude;
        }
        return vector;
    }
}
