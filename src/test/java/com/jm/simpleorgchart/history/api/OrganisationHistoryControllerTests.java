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
    MockMvc mvc;
    @BeforeEach void setup(){mvc=MockMvcBuilders.standaloneSetup(new OrganisationHistoryController(reads,mock(com.jm.simpleorgchart.history.OrganisationHistoryControlService.class),mock(com.jm.simpleorgchart.history.OrganisationChangeContextFactory.class),mock(com.jm.simpleorgchart.history.OrganisationHistoryRangeService.class))).setControllerAdvice(new OrganisationHistoryApiExceptionHandler()).build();}
    @Test void malformedArgumentsAreSanitizedAndNotCached() throws Exception {
        mvc.perform(get("/api/history").param("limit","private-invalid-value")).andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.code").value("INVALID_REQUEST")).andExpect(jsonPath("$.message").value("History request is invalid"));verifyNoInteractions(reads);
    }
    @Test void unexpectedExceptionsDoNotExposeInternalMessages() throws Exception {
        when(reads.head()).thenThrow(new IllegalStateException("secret-person-value"));
        mvc.perform(get("/api/history/head")).andExpect(status().isServiceUnavailable()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.code").value("HISTORY_UNAVAILABLE")).andExpect(jsonPath("$.message").value("History is unavailable; contact an administrator"));
    }
}
