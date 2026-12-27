package com.kairos.module.context_engine.presentation.controller;

import com.kairos.module.context_engine.application.use_case.GetConceptGraphUseCase;
import com.kairos.module.context_engine.domain.model.knowledge.graph.GraphFilter;
import com.kairos.module.context_engine.presentation.dto.response.ConceptGraphResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/graph")
@RequiredArgsConstructor
public class GraphController {

    private final GetConceptGraphUseCase getConceptGraphUseCase;

    @GetMapping
    public ResponseEntity<ConceptGraphResponse> get(
            @RequestParam(required = false) Integer minDegree,
            @RequestParam(required = false) String concept,
            @RequestParam(required = false) Integer depth,
            @RequestParam(required = false) UUID sourceId,
            @RequestParam(required = false) Integer limit
    ) {
        return ResponseEntity.ok(ConceptGraphResponse.of(getConceptGraphUseCase.execute(GraphFilter.of(minDegree, concept, depth, sourceId, limit))));
    }
}
