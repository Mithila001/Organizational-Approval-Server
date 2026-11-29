package com.oas.server.common;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.springframework.stereotype.Component;

@Component
public class ScannerConnection {
  private final FoundationProperties.Scanner settings;

  public ScannerConnection(FoundationProperties properties) {
    this.settings = properties.scanner();
  }

  public boolean ready() {
    if (!settings.enabled()) return false;
    try (Socket socket = new Socket()) {
      int timeout = Math.toIntExact(settings.timeout().toMillis());
      socket.connect(new InetSocketAddress(settings.host(), settings.port()), timeout);
      socket.setSoTimeout(timeout);
      socket.getOutputStream().write("zPING\0".getBytes(StandardCharsets.US_ASCII));
      return Arrays.equals(
          socket.getInputStream().readNBytes(5), "PONG\0".getBytes(StandardCharsets.US_ASCII));
    } catch (IOException | ArithmeticException e) {
      return false;
    }
  }
}
