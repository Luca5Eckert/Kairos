package com.kairos.module.context_engine.presentation.controller;

import com.kairos.module.context_engine.application.use_case.GetSuggestionsUseCase;
import com.kairos.module.context_engine.presentation.dto.response.SuggestionsResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/suggestions")
@RequiredArgsConstructor
public class SuggestionController {

    private final GetSuggestionsUseCase getSuggestionsUseCase;

    @GetMapping
    public ResponseEntity<SuggestionsResponse> get(@RequestParam String q) {
        return ResponseEntity.ok(SuggestionsResponse.of(getSuggestionsUseCase.execute(q)));
    }
}
