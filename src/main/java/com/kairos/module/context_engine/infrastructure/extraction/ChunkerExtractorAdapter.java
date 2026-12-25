package com.kairos.module.context_engine.infrastructure.extraction;

import com.kairos.module.context_engine.domain.model.content.SourceSegment;
import com.kairos.module.context_engine.domain.port.embedding.TokenCounter;
import com.kairos.module.context_engine.domain.port.extraction.ChunkerExtractor;
import com.kairos.module.context_engine.infrastructure.config.ChunkingProperties;
import org.springframework.stereotype.Component;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Splits a source by paragraph. A paragraph above the token limit is split by sentence, then by word,
 * and only a single word above the limit is cut.
 *
 * <p>Token counts of neighboring spans are added instead of counted again. The model tokenizer never
 * creates a token across whitespace, so the sum is exact and the cost stays linear.
 */
@Component
public class ChunkerExtractorAdapter implements ChunkerExtractor {

    private static final Pattern BLANK_LINES = Pattern.compile("(?>\\r\\n|\\r|\\n)(?>\\h*(?>\\r\\n|\\r|\\n))+");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    private final TokenCounter tokenCounter;
    private final int maxTokens;
    private final int minTokens;

    public ChunkerExtractorAdapter(TokenCounter tokenCounter, ChunkingProperties properties) {
        if (properties.maxTokens() > tokenCounter.limit()) {
            throw new IllegalArgumentException("kairos.ingestion.chunking.max-tokens must be at most "
                    + tokenCounter.limit() + ", the limit of the embedding model");
        }
        this.tokenCounter = tokenCounter;
        this.maxTokens = properties.maxTokens();
        this.minTokens = properties.minTokens();
    }

    @Override
    public List<SourceSegment> extract(String content) {
        if (content == null || content.isBlank()) {
            return List.of();
        }

        List<Span> spans = new ArrayList<>();
        for (Span paragraph : separate(content, 0, content.length(), BLANK_LINES)) {
            spans.addAll(split(content, paragraph, Level.SENTENCE));
        }

        return joinShort(spans).stream()
                .map(span -> new SourceSegment(content.substring(span.start(), span.end()), span.start(), span.end()))
                .toList();
    }

    private List<Span> split(String content, Span span, Level level) {
        if (span.tokens() <= maxTokens || span.length() == 1) {
            return List.of(span);
        }
        return switch (level) {
            case SENTENCE -> pack(splitAll(content, sentences(content, span), Level.WORD));
            case WORD -> pack(splitAll(content, separate(content, span.start(), span.end(), WHITESPACE), Level.CHARACTER));
            case CHARACTER -> cutInHalf(content, span);
        };
    }

    private List<Span> splitAll(String content, List<Span> spans, Level level) {
        List<Span> result = new ArrayList<>();
        spans.forEach(span -> result.addAll(split(content, span, level)));
        return result;
    }

    private List<Span> cutInHalf(String content, Span span) {
        int middle = span.start() + span.length() / 2;
        if (Character.isSurrogatePair(content.charAt(middle - 1), content.charAt(middle))) {
            middle++;
        }
        if (middle == span.end()) {
            return List.of(span);
        }
        return splitAll(content, List.of(
                span(content, span.start(), middle),
                span(content, middle, span.end())
        ), Level.CHARACTER);
    }

    /** Joins neighbors while they fit in the limit. */
    private List<Span> pack(List<Span> spans) {
        List<Span> packed = new ArrayList<>();
        for (Span span : spans) {
            if (!packed.isEmpty() && fitsTogether(packed.getLast(), span)) {
                packed.add(packed.removeLast().join(span));
            } else {
                packed.add(span);
            }
        }
        return packed;
    }

    /** Joins a short span to the next one, so a heading stays with its text, or else to the previous one. */
    private List<Span> joinShort(List<Span> spans) {
        List<Span> joined = new ArrayList<>();
        for (int i = 0; i < spans.size(); i++) {
            Span span = spans.get(i);
            Span previous = joined.isEmpty() ? null : joined.getLast();
            boolean fitsNext = i + 1 < spans.size() && fitsTogether(span, spans.get(i + 1));

            if (previous != null && fitsTogether(previous, span)
                    && (isShort(previous) || (isShort(span) && !fitsNext))) {
                joined.add(joined.removeLast().join(span));
            } else {
                joined.add(span);
            }
        }
        return joined;
    }

    private boolean isShort(Span span) {
        return span.tokens() < minTokens;
    }

    private boolean fitsTogether(Span first, Span second) {
        return first.tokens() + second.tokens() <= maxTokens;
    }

    private List<Span> sentences(String content, Span span) {
        BreakIterator iterator = BreakIterator.getSentenceInstance(Locale.ROOT);
        iterator.setText(content.substring(span.start(), span.end()));

        List<Span> sentences = new ArrayList<>();
        int start = iterator.first();
        for (int end = iterator.next(); end != BreakIterator.DONE; start = end, end = iterator.next()) {
            addTrimmed(sentences, content, span.start() + start, span.start() + end);
        }
        return sentences;
    }

    private List<Span> separate(String content, int start, int end, Pattern separator) {
        List<Span> parts = new ArrayList<>();
        Matcher matcher = separator.matcher(content).region(start, end);
        int partStart = start;
        while (matcher.find()) {
            addTrimmed(parts, content, partStart, matcher.start());
            partStart = matcher.end();
        }
        addTrimmed(parts, content, partStart, end);
        return parts;
    }

    private void addTrimmed(List<Span> spans, String content, int start, int end) {
        while (start < end && isSpace(content.charAt(start))) {
            start++;
        }
        while (end > start && isSpace(content.charAt(end - 1))) {
            end--;
        }
        if (start < end) {
            spans.add(span(content, start, end));
        }
    }

    private Span span(String content, int start, int end) {
        return new Span(start, end, tokenCounter.count(content.substring(start, end)));
    }

    private static boolean isSpace(char character) {
        return Character.isWhitespace(character) || Character.isSpaceChar(character);
    }

    private enum Level { SENTENCE, WORD, CHARACTER }

    private record Span(int start, int end, int tokens) {

        int length() {
            return end - start;
        }

        Span join(Span next) {
            return new Span(start, next.end, tokens + next.tokens);
        }
    }
}
