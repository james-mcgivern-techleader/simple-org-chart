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
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import com.jm.simpleorgchart.importworkflow.ImportRequestBoundary;

@RestController
@RequestMapping("/api/history")
@Tag(name="Organisation history")
public class OrganisationHistoryController {
    private final OrganisationHistoryReadService reads;
    private final OrganisationHistoryControlService controls;
    private final OrganisationChangeContextFactory contexts;
    private final OrganisationHistoryRangeService ranges;
    private final com.jm.simpleorgchart.history.compare.OrganisationHistoryCompareService comparisons;
    public OrganisationHistoryController(OrganisationHistoryReadService reads, OrganisationHistoryControlService controls, OrganisationChangeContextFactory contexts,OrganisationHistoryRangeService ranges,com.jm.simpleorgchart.history.compare.OrganisationHistoryCompareService comparisons){this.reads=reads;this.controls=controls;this.contexts=contexts;this.ranges=ranges;this.comparisons=comparisons;}
    @GetMapping("/boundaries") @Operation(summary="Read the available completed historical interval")
    public ResponseEntity<HistoryBoundariesResponse> boundaries(){return noStore(comparisons.boundaries());}
    @GetMapping("/compare") @Operation(summary="Compare two complete historical organisation charts")
    public ResponseEntity<HistoryCompareResponse> compare(@RequestParam String from,@RequestParam String to,HttpServletRequest request){
        if(request.getParameterValues("from").length!=1||request.getParameterValues("to").length!=1)throw new IllegalArgumentException();
        return noStore(comparisons.compare(instant(from),instant(to)));
    }
    private static java.time.Instant instant(String value){
        if(value==null||value.length()>35||!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,9})?(Z|[+-][0-9]{2}:[0-9]{2})"))throw new IllegalArgumentException();
        try{return java.time.OffsetDateTime.parse(value).toInstant();}catch(java.time.DateTimeException e){throw new IllegalArgumentException();}
    }
    @PostMapping("/undo-range") @Operation(summary="Undo a contiguous range serially with durable partial results")
    @Parameter(name="Idempotency-Key",in=ParameterIn.HEADER,required=true,schema=@Schema(type="string",format="uuid"))
    public ResponseEntity<HistoryRangeReceiptResponse> undoRange(@Valid @RequestBody HistoryRangeRequest body,@AuthenticationPrincipal LocalOidcUser principal,HttpServletRequest request) {
        return noStore(HistoryRangeReceiptResponse.from(ranges.undoRange(rangeCommand(body,principal,request))));
    }
    @PostMapping("/redo-range") @Operation(summary="Redo a contiguous range serially with durable partial results")
    @Parameter(name="Idempotency-Key",in=ParameterIn.HEADER,required=true,schema=@Schema(type="string",format="uuid"))
    public ResponseEntity<HistoryRangeReceiptResponse> redoRange(@Valid @RequestBody HistoryRangeRequest body,@AuthenticationPrincipal LocalOidcUser principal,HttpServletRequest request) {
        return noStore(HistoryRangeReceiptResponse.from(ranges.redoRange(rangeCommand(body,principal,request))));
    }
    @GetMapping("/ranges/{receiptId}") @Operation(summary="Read the requesting administrator's durable range receipt")
    public ResponseEntity<HistoryRangeReceiptResponse> rangeReceipt(@PathVariable UUID receiptId,@AuthenticationPrincipal LocalOidcUser principal) {
        return noStore(HistoryRangeReceiptResponse.from(ranges.receipt(principal.localUserId(),receiptId)));
    }
    private static HistoryRangeCommand rangeCommand(HistoryRangeRequest body,LocalOidcUser principal,HttpServletRequest request) {
        return new HistoryRangeCommand(principal.localUserId(),body.expectedRevision(),body.targetChangeSetIds(),ImportRequestBoundary.idempotencyKey(request).value());
    }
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
