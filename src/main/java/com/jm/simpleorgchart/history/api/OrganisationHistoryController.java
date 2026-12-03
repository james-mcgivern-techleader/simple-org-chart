package com.jm.simpleorgchart.history.api;

import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import com.jm.simpleorgchart.history.OrganisationHistoryReadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/history")
@Tag(name="Organisation history")
public class OrganisationHistoryController {
    private final OrganisationHistoryReadService reads;
    public OrganisationHistoryController(OrganisationHistoryReadService reads){this.reads=reads;}
    @GetMapping @Operation(summary="Read administrator change history, newest first")
    public ResponseEntity<HistoryPageResponse> page(@RequestParam(required=false) Long beforeRevision,@RequestParam(defaultValue="50") int limit){return noStore(reads.page(beforeRevision,limit));}
    @GetMapping("/head") @Operation(summary="Read the current organisation history heads")
    public ResponseEntity<HistoryHeadResponse> head(){return noStore(reads.head());}
    @GetMapping("/{changeSetId}") @Operation(summary="Read the ordered details of one organisation change")
    public ResponseEntity<HistoryDetailResponse> detail(@PathVariable UUID changeSetId){return noStore(reads.detail(changeSetId));}
    private static <T>ResponseEntity<T> noStore(T body){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);}
}
