package com.kairos.module.context_engine.presentation.controller;

import com.kairos.module.context_engine.application.use_case.GetConceptUseCase;
import com.kairos.module.context_engine.presentation.dto.response.ConceptResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/concepts")
@RequiredArgsConstructor
public class ConceptController {

    private final GetConceptUseCase getConceptUseCase;

    @GetMapping
    public ResponseEntity<ConceptResponse> get(@RequestParam String name) {
        return ResponseEntity.ok(ConceptResponse.of(getConceptUseCase.execute(name)));
    }
}
