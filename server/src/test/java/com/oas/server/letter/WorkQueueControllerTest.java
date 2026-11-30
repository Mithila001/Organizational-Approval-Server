package com.oas.server.letter;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.oas.server.common.ApiErrors;
import com.oas.server.common.ListQuery;
import com.oas.server.common.PageResult;
import com.oas.server.workspace.WorkspaceReader;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class WorkQueueControllerTest {
  @AfterEach
  void clearAuthentication() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void missingWorkspaceOrInvalidKindReturnsStructuredValidationError() throws Exception {
    var reader = mock(WorkspaceReader.class);
    var mvc =
        MockMvcBuilders.standaloneSetup(new WorkQueueController(reader))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setControllerAdvice(new ApiErrors())
            .build();
    mvc.perform(get("/api/v1/me/work-queue"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    mvc.perform(
            get("/api/v1/me/work-queue")
                .param("workflowId", UUID.randomUUID().toString())
                .param("kind", "WAITING"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    verifyNoInteractions(reader);
  }

  @Test
  void omittedKindRequestsTheUnifiedCollectionWithTheWorkspaceFilter() throws Exception {
    UUID user = UUID.randomUUID(), workflow = UUID.randomUUID();
    Jwt jwt =
        Jwt.withTokenValue("test")
            .header("alg", "none")
            .subject(user.toString())
            .claim("credential_version", 3)
            .build();
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    var reader = mock(WorkspaceReader.class);
    when(reader.queue(any(), eq(workflow), isNull(), isNull(), any(), eq("createdAt")))
        .thenReturn(new PageResult<>(List.of(), 0, 20, 0, 0));
    var mvc =
        MockMvcBuilders.standaloneSetup(new WorkQueueController(reader))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setControllerAdvice(new ApiErrors())
            .build();
    mvc.perform(
            get("/api/v1/me/work-queue")
                .param("workflowId", workflow.toString())
                .param("search", "retained"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalItems").value(0));
    verify(reader)
        .queue(
            eq(new LetterService.Actor(user, 3)),
            eq(workflow),
            isNull(),
            isNull(),
            eq(new ListQuery(0, 20, "retained", ListQuery.Direction.DESC)),
            eq("createdAt"));
  }
}
