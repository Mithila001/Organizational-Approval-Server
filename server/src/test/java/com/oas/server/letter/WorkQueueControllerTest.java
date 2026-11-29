package com.oas.server.letter;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.oas.server.common.ApiErrors;
import org.junit.jupiter.api.Test;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class WorkQueueControllerTest {
  @Test
  void missingOrInvalidKindReturnsStructuredValidationError() throws Exception {
    var letters = mock(LetterService.class);
    var mvc =
        MockMvcBuilders.standaloneSetup(new WorkQueueController(letters))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setControllerAdvice(new ApiErrors())
            .build();
    mvc.perform(get("/api/v1/me/work-queue"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    mvc.perform(get("/api/v1/me/work-queue").param("kind", "WAITING"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    verifyNoInteractions(letters);
  }
}
