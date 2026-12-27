package com.kairos.module.context_engine.domain.model.content.mention;

import com.kairos.module.context_engine.domain.model.Triple;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ConceptMentionFinderTest {

    @Test
    void findsEveryPlaceWhereAConceptIsMentioned() {
        String content = "O outbox evita evento duplicado. Um evento\nduplicado custa caro. Outbox!";

        List<ConceptMention> mentions = ConceptMentionFinder.find(content, List.of(
                triple("outbox", "outbox", "evento duplicado", "evento duplicado")));

        assertThat(mentions).extracting(ConceptMention::concept)
                .containsExactly("outbox", "evento duplicado", "evento duplicado", "outbox");
        assertThat(mentions).extracting(mention -> content.substring(mention.startOffset(), mention.endOffset()))
                .containsExactly("outbox", "evento duplicado", "evento\nduplicado", "Outbox");
    }

    @Test
    void matchesOnlyWholeWordsAndKeepsAccentsAndSymbols() {
        String content = "Partição e partições. C++ não é C.";

        List<ConceptMention> mentions = ConceptMentionFinder.find(content, List.of(
                triple("partição", "partição", "C", "C"), triple("C++", "C++", "ções", "ções")));

        assertThat(mentions).extracting(mention -> content.substring(mention.startOffset(), mention.endOffset()))
                .containsExactly("Partição", "C", "C++", "C");
    }

    @Test
    void doesNotConfuseAnAcronymWithACommonWord() {
        String content = "A IA aprende. Ele ia sair, e os processos usam o OS.";

        List<ConceptMention> mentions = ConceptMentionFinder.find(content, List.of(triple("IA", "IA", "OS", "OS")));

        assertThat(mentions).containsExactly(new ConceptMention("ia", 2, 4), new ConceptMention("os", 49, 51));
    }

    @Test
    void usesOneKeyForSpellingsThatDifferOnlyInCase() {
        List<ConceptMention> mentions = ConceptMentionFinder.find("Kafka usa log", List.of(
                triple("Kafka", "Kafka", "log", "log"), triple("kafka", "Kafka", "log", "log")));

        assertThat(mentions).containsExactly(new ConceptMention("kafka", 0, 5), new ConceptMention("log", 10, 13));
    }

    @Test
    void ignoresAMentionThatIsNotInTheText() {
        assertThat(ConceptMentionFinder.find("Kafka usa log", List.of(
                triple("broker", "o broker", "log", null), triple("x", " ", "y", "")))).isEmpty();
    }

    private static Triple triple(String subject, String subjectMention, String object, String objectMention) {
        return new Triple(subject, "usa", object, 0.9, subjectMention, objectMention);
    }
}
