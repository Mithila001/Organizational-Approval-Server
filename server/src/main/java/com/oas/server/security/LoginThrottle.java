package com.oas.server.security;

import java.time.Instant;
import java.util.LinkedHashMap;
import org.springframework.stereotype.Component;

@Component
public class LoginThrottle {
  private record Attempt(int failures, Instant since) {}

  private final LinkedHashMap<String, Attempt> attempts = new LinkedHashMap<>(256, 0.75f, true);

  public synchronized void check(String key) {
    Instant now = Instant.now();
    prune(now);
    Attempt attempt = attempts.get(key);
    if (attempt != null
        && attempt.failures() >= 10
        && now.isBefore(attempt.since().plusSeconds(60))) throw new Throttled();
  }

  public synchronized void failed(String key) {
    Instant now = Instant.now();
    prune(now);
    Attempt old = attempts.get(key);
    Attempt next =
        old == null || now.isAfter(old.since().plusSeconds(60))
            ? new Attempt(1, now)
            : new Attempt(old.failures() + 1, old.since());
    attempts.put(key, next);
    while (attempts.size() > 5000) attempts.remove(attempts.keySet().iterator().next());
  }

  public synchronized void succeeded(String key) {
    attempts.remove(key);
  }

  private void prune(Instant now) {
    attempts.entrySet().removeIf(e -> now.isAfter(e.getValue().since().plusSeconds(60)));
  }

  public static class Throttled extends RuntimeException {}
}
