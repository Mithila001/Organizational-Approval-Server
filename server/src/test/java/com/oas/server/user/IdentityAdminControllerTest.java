package com.oas.server.user;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.oas.server.common.ApiErrors;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class IdentityAdminControllerTest {
  @Test
  void userMutationsRequireAnExplicitVersionBeforeCallingTheService() throws Exception {
    var service = mock(IdentityConfigurationService.class);
    var lifecycle = mock(AccountLifecycleService.class);
    var mvc =
        MockMvcBuilders.standaloneSetup(
                new IdentityAdminController(service), new AccountLifecycleController(lifecycle))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setControllerAdvice(new ApiErrors())
            .build();
    var user = "/api/v1/users/00000000-0000-0000-0000-000000000001";
    var assignment = "00000000-0000-0000-0000-000000000002";
    for (var request :
        java.util.List.of(
            patch("/api/v1/roles/00000000-0000-0000-0000-000000000001")
                .content("{\"displayName\":\"Renamed\"}"),
            post(user + "/change-role")
                .content("{\"roleId\":\"" + assignment + "\",\"reason\":\"New role\"}"),
            post(user + "/transfer-unit")
                .content("{\"unitId\":\"" + assignment + "\",\"reason\":\"New unit\"}"),
            patch(user + "/permission-overrides")
                .content(
                    "{\"expectedVersion\":0,\"changes\":[{\"permissionKey\":\"letter.read\",\"effect\":\"REVOKE\"}]}"),
            post(user + "/disable").content("{\"reason\":\"Disabled\"}"),
            post(user + "/enable").content("{\"reason\":\"Enabled\",\"expectedVersion\":null}"))) {
      mvc.perform(request.contentType(MediaType.APPLICATION_JSON))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }
    verifyNoInteractions(service, lifecycle);
  }

  @Test
  void lifecycleAcceptsPolicyControlledAbsenceAndRejectsLegacyRoutes() throws Exception {
    var configuration = mock(IdentityConfigurationService.class);
    var accounts = mock(AccountLifecycleService.class);
    var mvc =
        MockMvcBuilders.standaloneSetup(
                new IdentityAdminController(configuration),
                new AccountLifecycleController(accounts))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setControllerAdvice(new ApiErrors())
            .build();
    var actor = java.util.UUID.randomUUID();
    var target = java.util.UUID.randomUUID();
    var jwt =
        org.springframework.security.oauth2.jwt.Jwt.withTokenValue("test")
            .header("alg", "RS256")
            .subject(actor.toString())
            .build();
    var context = org.springframework.security.core.context.SecurityContextHolder.getContext();
    context.setAuthentication(
        new org.springframework.security.oauth2.server.resource.authentication
            .JwtAuthenticationToken(jwt));
    try {
      mvc.perform(
              post("/api/v1/users/" + target + "/enable")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"expectedVersion\":0}"))
          .andExpect(status().isNoContent());
      org.mockito.Mockito.verify(accounts)
          .change(actor, target, 0, AccountLifecycleService.Action.ENABLE, null, null);
      mvc.perform(
              org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                      "/api/v1/users/" + target + "/individual-permissions")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{}"))
          .andExpect(status().isNotFound());
      verifyNoInteractions(configuration);
    } finally {
      org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }
  }
}
