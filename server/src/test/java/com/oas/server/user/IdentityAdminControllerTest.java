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
    var service = mock(IdentityAdminService.class);
    var mvc =
        MockMvcBuilders.standaloneSetup(new IdentityAdminController(service))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setControllerAdvice(new ApiErrors())
            .build();
    var user = "/api/v1/users/00000000-0000-0000-0000-000000000001";
    var assignment = "00000000-0000-0000-0000-000000000002";
    for (var request :
        java.util.List.of(
            patch(user).content("{\"displayName\":\"Renamed\"}"),
            post(user + "/change-role")
                .content("{\"roleId\":\"" + assignment + "\",\"reason\":\"New role\"}"),
            post(user + "/transfer-unit")
                .content("{\"unitId\":\"" + assignment + "\",\"reason\":\"New unit\"}"),
            post(user + "/disable").content("{\"reason\":\"Disabled\"}"),
            post(user + "/enable").content("{\"reason\":\"Enabled\",\"expectedVersion\":null}"))) {
      mvc.perform(request.contentType(MediaType.APPLICATION_JSON))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }
    verifyNoInteractions(service);
  }
}
