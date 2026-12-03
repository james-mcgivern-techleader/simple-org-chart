package com.jm.simpleorgchart.history.api;

import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import com.jm.simpleorgchart.history.OrganisationHistoryReadService;
import com.jm.simpleorgchart.history.*;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/history")
@Tag(name="Organisation history")
public class OrganisationHistoryController {
    private final OrganisationHistoryReadService reads;
    private final OrganisationHistoryControlService controls;
    private final OrganisationChangeContextFactory contexts;
    public OrganisationHistoryController(OrganisationHistoryReadService reads, OrganisationHistoryControlService controls, OrganisationChangeContextFactory contexts){this.reads=reads;this.controls=controls;this.contexts=contexts;}
    @PostMapping("/undo") @Operation(summary="Undo the latest active ordinary change")
    public ResponseEntity<HistoryControlResult> undo(@Valid @RequestBody HistoryControlRequest request,@AuthenticationPrincipal LocalOidcUser principal){
        return noStore(controls.undoOne(new HistoryControlCommand(request.expectedRevision(),request.targetChangeSetId(),contexts.undo(principal,UUID.randomUUID(),null,request.targetChangeSetId()),null)));
    }
    @PostMapping("/redo") @Operation(summary="Redo the next change on the redo stack")
    public ResponseEntity<HistoryControlResult> redo(@Valid @RequestBody HistoryControlRequest request,@AuthenticationPrincipal LocalOidcUser principal){
        return noStore(controls.redoOne(new HistoryControlCommand(request.expectedRevision(),request.targetChangeSetId(),contexts.redo(principal,UUID.randomUUID(),null,request.targetChangeSetId()),null)));
    }
    @GetMapping @Operation(summary="Read administrator change history, newest first")
    public ResponseEntity<HistoryPageResponse> page(@RequestParam(required=false) Long beforeRevision,@RequestParam(defaultValue="50") int limit){return noStore(reads.page(beforeRevision,limit));}
    @GetMapping("/head") @Operation(summary="Read the current organisation history heads")
    public ResponseEntity<HistoryHeadResponse> head(){return noStore(reads.head());}
    @GetMapping("/{changeSetId}") @Operation(summary="Read the ordered details of one organisation change")
    public ResponseEntity<HistoryDetailResponse> detail(@PathVariable UUID changeSetId){return noStore(reads.detail(changeSetId));}
    private static <T>ResponseEntity<T> noStore(T body){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);}
}
