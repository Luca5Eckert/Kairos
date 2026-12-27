package com.kairos.module.context_engine.presentation.controller;

import com.kairos.module.context_engine.application.command.UploadSourceCommand;
import com.kairos.module.context_engine.application.query.SearchSourceQuery;
import com.kairos.module.context_engine.application.use_case.GetAllSourceProgressUploadUseCase;
import com.kairos.module.context_engine.application.use_case.SearchSourceUseCase;
import com.kairos.module.context_engine.application.use_case.RetrySourceContextUseCase;
import com.kairos.module.context_engine.application.use_case.UploadSourceUseCase;
import com.kairos.module.context_engine.presentation.dto.request.GenerateSourceContextRequest;
import com.kairos.module.context_engine.presentation.dto.request.UploadSourceRequest;
import com.kairos.module.context_engine.presentation.dto.response.ContextResponse;
import com.kairos.module.context_engine.presentation.dto.response.ProgressUploadResponse;
import com.kairos.module.context_engine.presentation.mapper.SourceMapper;
import com.kairos.module.context_engine.presentation.dto.response.UploadSourceResponse;
import com.kairos.module.context_engine.application.use_case.GetSourceUseCase;
import com.kairos.module.context_engine.presentation.dto.response.SourceResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/sources")
public class SourceController {

    private final UploadSourceUseCase uploadSourceUseCase;
    private final SearchSourceUseCase searchSourceUseCase;
    private final GetAllSourceProgressUploadUseCase getAllSourceProgressUploadUseCase;
    private final RetrySourceContextUseCase retrySourceContextUseCase;
    private final GetSourceUseCase getSourceUseCase;

    private final SourceMapper mapper;

    public SourceController(UploadSourceUseCase uploadSourceUseCase, SearchSourceUseCase searchSourceUseCase,
                            GetAllSourceProgressUploadUseCase getAllSourceProgressUploadUseCase,
                            RetrySourceContextUseCase retrySourceContextUseCase, GetSourceUseCase getSourceUseCase,
                            SourceMapper mapper) {
        this.uploadSourceUseCase = uploadSourceUseCase;
        this.searchSourceUseCase = searchSourceUseCase;
        this.getAllSourceProgressUploadUseCase = getAllSourceProgressUploadUseCase;
        this.retrySourceContextUseCase = retrySourceContextUseCase;
        this.getSourceUseCase = getSourceUseCase;
        this.mapper = mapper;
    }

    @PostMapping
    public ResponseEntity<UploadSourceResponse> uploadSource(
            @RequestBody @Valid UploadSourceRequest request
    ) {
        var command = UploadSourceCommand.of(
                request.title(),
                request.content()
        );
        UUID sourceId = uploadSourceUseCase.execute(command);

        return ResponseEntity
                .created(URI.create("/sources/" + sourceId))
                .body(new UploadSourceResponse(sourceId));
    }

    @PostMapping("/search")
    public ResponseEntity<ContextResponse> searchSourceContext(
            @RequestBody @Valid GenerateSourceContextRequest request
    ) {
        var query = new SearchSourceQuery(request.termQuery(), request.questionId());
        var result = searchSourceUseCase.execute(query);

        return ResponseEntity.ok(mapper.toContextResponse(result));
    }

    @GetMapping("/progress")
    public ResponseEntity<ProgressUploadResponse> getAllSourceProgressUpload() {
        var result = getAllSourceProgressUploadUseCase.execute();

        return ResponseEntity.ok(mapper.toProgressUploadResponse(result));
    }

    @GetMapping("/{sourceId}")
    public ResponseEntity<SourceResponse> getSource(@PathVariable UUID sourceId) {
        return ResponseEntity.ok(SourceResponse.of(getSourceUseCase.execute(sourceId)));
    }

    @PostMapping("/{sourceId}/retry")
    public ResponseEntity<Void> retrySourceContext(@PathVariable UUID sourceId) {
        retrySourceContextUseCase.execute(sourceId);
        return ResponseEntity.accepted().build();
    }

}
