package com.oas.server.letter;

import static org.mockito.Mockito.mock;

import com.oas.server.orchestration.GraphLetterActions;
import com.oas.server.orchestration.LetterUploads;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class GraphLetterRoutesTest {
  @Test
  void graphAndReadControllersRegisterWithoutConflictingRoutes() {
    MockMvcBuilders.standaloneSetup(
            new LetterController(
                mock(LetterService.class),
                mock(LetterUploads.class),
                mock(com.oas.server.workspace.WorkspaceReader.class)),
            new GraphLetterActionController(mock(GraphLetterActions.class)))
        .build();
  }
}
