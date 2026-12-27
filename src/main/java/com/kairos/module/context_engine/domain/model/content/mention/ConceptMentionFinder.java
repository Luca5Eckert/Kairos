package com.kairos.module.context_engine.domain.model.content.mention;

import com.kairos.module.context_engine.domain.model.Triple;
import com.kairos.module.context_engine.domain.model.knowledge.Concept;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Finds in the text of a chunk every place where the concepts of its triples are mentioned. */
public final class ConceptMentionFinder {

    private static final String WORD_CHARACTER = "[\\p{L}\\p{M}\\p{N}_]";

    private ConceptMentionFinder() {
    }

    /**
     * Looks for whole words, ignoring line breaks. Case is ignored too, except in concepts written with uppercase
     * letters: they are proper nouns or acronyms, and "IA" is not the word "ia".
     *
     * @return the mentions in reading order, without the ones that are not in the text
     */
    public static List<ConceptMention> find(String content, List<Triple> triples) {
        return triples.stream()
                .flatMap(triple -> Stream.concat(
                        find(content, triple.subject(), triple.subjectMention()),
                        find(content, triple.object(), triple.objectMention())
                ))
                .distinct()
                .sorted(Comparator.comparingInt(ConceptMention::startOffset)
                        .thenComparingInt(ConceptMention::endOffset)
                        .thenComparing(ConceptMention::concept))
                .toList();
    }

    private static Stream<ConceptMention> find(String content, String concept, String mention) {
        if (mention == null || mention.isBlank()) {
            return Stream.empty();
        }
        String key = Concept.create(concept).key();
        return pattern(mention, concept.equals(key)).matcher(content).results()
                .map(match -> new ConceptMention(key, match.start(), match.end()));
    }

    private static Pattern pattern(String mention, boolean ignoreCase) {
        String words = Arrays.stream(mention.strip().split("\\s+"))
                .map(Pattern::quote)
                .collect(Collectors.joining("\\s+"));
        return Pattern.compile(
                "(?<!" + WORD_CHARACTER + ")" + words + "(?!" + WORD_CHARACTER + ")",
                ignoreCase ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0
        );
    }
}
