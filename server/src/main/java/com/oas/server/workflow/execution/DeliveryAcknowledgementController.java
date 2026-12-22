package com.oas.server.workflow.execution;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
@RestController
class DeliveryAcknowledgementController {
  record Complete(@Size(max = 1000) String reason) {}

  private final GraphDelivery delivery;

  DeliveryAcknowledgementController(GraphDelivery delivery) {
    this.delivery = delivery;
  }

  @GetMapping("/api/v1/me/delivery-acknowledgements")
  List<GraphDelivery.Acknowledgement> list(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "false") boolean completed,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return delivery.acknowledgements(
        UUID.fromString(jwt.getSubject()),
        ((Number) jwt.getClaims().get("credential_version")).intValue(),
        completed,
        page,
        size);
  }

  @PostMapping("/api/v1/delivery-acknowledgements/{ackId}/complete")
  ResponseEntity<Void> complete(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID ackId,
      @Valid @RequestBody(required = false) Complete body) {
    delivery.acknowledge(
        UUID.fromString(jwt.getSubject()),
        ((Number) jwt.getClaims().get("credential_version")).intValue(),
        ackId,
        body == null ? null : body.reason());
    return ResponseEntity.noContent().build();
  }
}
