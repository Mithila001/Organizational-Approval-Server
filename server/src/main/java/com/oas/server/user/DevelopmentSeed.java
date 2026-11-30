package com.oas.server.user;

import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("dev & !demo & !prod")
@ConditionalOnProperty(name = "oas.dev.seed", havingValue = "true")
public class DevelopmentSeed implements ApplicationRunner {
  @Override
  public void run(ApplicationArguments args) {
    LoggerFactory.getLogger(getClass()).warn("Legacy development seed is unavailable");
  }
}
