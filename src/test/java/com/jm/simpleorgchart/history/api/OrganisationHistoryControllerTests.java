package com.jm.simpleorgchart.history.api;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.jm.simpleorgchart.history.OrganisationHistoryReadService;

class OrganisationHistoryControllerTests {
    final OrganisationHistoryReadService reads=mock(OrganisationHistoryReadService.class);
    final com.jm.simpleorgchart.history.compare.OrganisationHistoryCompareService comparisons=mock(com.jm.simpleorgchart.history.compare.OrganisationHistoryCompareService.class);
    MockMvc mvc;
    @BeforeEach void setup(){mvc=MockMvcBuilders.standaloneSetup(new OrganisationHistoryController(reads,mock(com.jm.simpleorgchart.history.OrganisationHistoryControlService.class),mock(com.jm.simpleorgchart.history.OrganisationChangeContextFactory.class),mock(com.jm.simpleorgchart.history.OrganisationHistoryRangeService.class),comparisons)).setControllerAdvice(new OrganisationHistoryApiExceptionHandler()).build();}
    @Test void resourceLimitErrorsAreSanitizedAndNonCacheable() throws Exception {
        when(comparisons.compare(any(),any())).thenThrow(new com.jm.simpleorgchart.history.compare.HistoryComparisonException(com.jm.simpleorgchart.history.compare.HistoryComparisonException.Code.HISTORY_COMPARISON_LIMIT));
        mvc.perform(get("/api/history/compare").param("from","2026-01-01T00:00:00Z").param("to","2026-01-02T00:00:00Z")).andExpect(status().isServiceUnavailable()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.code").value("HISTORY_COMPARISON_LIMIT")).andExpect(jsonPath("$.message").value("Historical comparison is unavailable"));
    }
    @Test void malformedArgumentsAreSanitizedAndNotCached() throws Exception {
        mvc.perform(get("/api/history").param("limit","private-invalid-value")).andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.code").value("INVALID_REQUEST")).andExpect(jsonPath("$.message").value("History request is invalid"));verifyNoInteractions(reads);
    }
    @Test void unexpectedExceptionsDoNotExposeInternalMessages() throws Exception {
        when(reads.head()).thenThrow(new IllegalStateException("secret-person-value"));
        mvc.perform(get("/api/history/head")).andExpect(status().isServiceUnavailable()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.code").value("HISTORY_UNAVAILABLE")).andExpect(jsonPath("$.message").value("History is unavailable; contact an administrator"));
    }
}
