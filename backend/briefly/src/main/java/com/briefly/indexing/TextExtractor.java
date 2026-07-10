package com.briefly.indexing;

import org.apache.tika.exception.TikaException;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.sax.BodyContentHandler;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;

@Component
public class TextExtractor {

    /** 문서당 상한(설계: ~50만 토큰). Tika 기본 10만 자 제한을 넉넉히 풀되 무한대는 아니다. */
    private static final int MAX_CHARS = 2_000_000;

    public String extract(byte[] content) {
        BodyContentHandler handler = new BodyContentHandler(MAX_CHARS);
        try (ByteArrayInputStream input = new ByteArrayInputStream(content)) {
            new AutoDetectParser().parse(input, handler, new Metadata(), new ParseContext());
            return handler.toString();
        } catch (IOException | TikaException | org.xml.sax.SAXException e) {
            throw new ExtractionFailedException("Failed to extract text", e);
        }
    }

    public static class ExtractionFailedException extends RuntimeException {
        ExtractionFailedException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
