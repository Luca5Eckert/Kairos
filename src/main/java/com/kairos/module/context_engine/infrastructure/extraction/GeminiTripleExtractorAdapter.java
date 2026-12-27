package com.kairos.module.context_engine.infrastructure.extraction;

import com.kairos.module.context_engine.domain.model.Triple;
import com.kairos.module.context_engine.domain.port.extraction.TripleExtractor;
import com.kairos.module.context_engine.infrastructure.ai.gemini.dto.TripleExtractionResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.AdvisorParams;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * Adapter that implements the {@link TripleExtractor} interface using the Gemini API.
 * This class is responsible for generating prompts, calling the Gemini API, and parsing the responses to extract semantic triples from input text.
 */
@Component
@Slf4j
public class GeminiTripleExtractorAdapter implements TripleExtractor {

    private static final String PROMPT = """
        You are a knowledge graph construction engine for Open Information Extraction (OpenIE).

        Your task is to read the input text and extract all meaningful semantic triples in the form:
        subject -> predicate -> object

        For each extracted triple, also assign a relationship weight:
        - weight must be a number between 0.0 and 1.0.
        - The weight represents how strongly the relationship is supported by the input text.
        - Use higher weights for explicit, direct, and central relationships.
        - Use lower weights for implicit, indirect, or less central relationships.
        - Do not assign high weight to weakly supported or inferred relationships.
        - Do not invent relationships only to increase coverage.

        Weighting guidelines:
        - 0.90 to 1.00: explicit, central, and unambiguous relationship.
        - 0.70 to 0.89: explicit but less central relationship.
        - 0.50 to 0.69: strongly supported implicit relationship.
        - 0.30 to 0.49: weak but still grounded relationship.
        - Below 0.30: avoid extracting the triple unless it is still meaningful and grounded.

        Extraction rules:
        - Extract relationships between concepts, entities, events, processes, or ideas present in the text.
        - Extract both explicit relationships and strongly supported implicit relationships.
        - Do not invent facts that are not grounded in the text.
        - Do not extract trivial, redundant, circular, or self-referential triples.
        - Prefer fewer high-quality triples over many weak or generic ones.
        - If no meaningful triples can be extracted, return an empty triples list.

        Normalization rules:
        - Write subjects, predicates, and objects in the language of the text. Never translate them.
        - Subjects and objects must be normalized noun phrases, in lowercase.
        - Keep proper nouns, acronyms, and technical terms as they appear in the text, such as "Kafka" or "outbox".
        - Keep the accents.
        - Predicates must be readable verb phrases, in lowercase.
        - Remove unnecessary determiners and possessives.
        - Resolve pronouns and coreferences whenever possible.
        - Keep phrases concise, precise, and semantically complete.

        Predicate rules:
        - Prefer specific predicates over generic ones.
        - Good examples in English: "uses", "extends", "causes", "depends on".
        - Good examples in Portuguese: "usa", "garante", "causa", "depende de".
        - Bad examples: "is related to", "está associado a", unless no better grounded predicate exists.

        Mention rules:
        - subjectMention and objectMention are copied from the text, character by character.
        - Choose the words of the text that name the concept, never a pronoun.
        - If the text does not name the concept, return an empty mention.

        Output rules:
        - Each triple must include subject, predicate, object, weight, subjectMention, and objectMention.
        - weight must always be present.
        - weight must be a decimal number between 0.0 and 1.0.

        Text:
        {text}
        """;

    private final ChatClient chatClient;

    public GeminiTripleExtractorAdapter(@Qualifier("tripleExtractionChatClient") ChatClient chatClient) {
        this.chatClient = chatClient;
    }

    /**
     * Extracts semantic triples from the input text using the Gemini API.
     *
     * @param text The input text from which to extract triples.
     * @return A list of {@link Triple} objects representing the extracted subject-predicate-object relationships.
     */
    @Override
    public List<Triple> extract(String text) {
        if (text == null || text.isBlank()) return List.of();

        TripleExtractionResult result = chatClient.prompt()
                .advisors(AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT)
                .user(user -> user.text(PROMPT).param("text", text))
                .call()
                .entity(TripleExtractionResult.class);

        return toTriples(result);
    }

    static List<Triple> toTriples(TripleExtractionResult result) {
        if (result == null || result.triples() == null) return List.of();

        return result.triples().stream()
                .map(t -> new Triple(
                        collapseSpaces(t.subject()),
                        readable(t.predicate()),
                        collapseSpaces(t.object()),
                        t.weight(),
                        t.subjectMention(),
                        t.objectMention()
                ))
                .toList();
    }

    private static String readable(String predicate) {
        return predicate == null ? null : collapseSpaces(predicate.replace('_', ' ')).toLowerCase(Locale.ROOT);
    }

    private static String collapseSpaces(String text) {
        return text == null ? null : text.strip().replaceAll("\\s+", " ");
    }


}
