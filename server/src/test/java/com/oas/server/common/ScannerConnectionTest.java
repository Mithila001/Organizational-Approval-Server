package com.oas.server.common;

import static org.junit.jupiter.api.Assertions.*;

import java.io.DataInputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ScannerConnectionTest {
  @Test
  void requiresAnExactCleanReplyAfterSendingTheWholeFile(@TempDir Path directory) throws Exception {
    byte[] bytes = new byte[9_000];
    bytes[8_999] = 42;
    Path file = Files.write(directory.resolve("staged"), bytes);
    assertEquals(ScannerConnection.Verdict.CLEAN, exchange(file, bytes, "stream: OK\0").verdict());
    assertEquals(
        ScannerConnection.Verdict.INFECTED,
        exchange(file, bytes, "stream: fixture FOUND\0").verdict());
    assertEquals(
        ScannerConnection.Verdict.UNAVAILABLE, exchange(file, bytes, "stream: OK").verdict());
    assertEquals(
        ScannerConnection.Verdict.UNAVAILABLE,
        exchange(file, bytes, "INSTREAM size limit exceeded. ERROR\0").verdict());
  }

  private static ScannerConnection.ScanResult exchange(Path file, byte[] bytes, String reply)
      throws Exception {
    try (var listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
      listener.setSoTimeout(3000);
      var protocol =
          new FutureTask<Void>(
              () -> {
                try (var socket = listener.accept()) {
                  socket.setSoTimeout(3000);
                  var input = new DataInputStream(socket.getInputStream());
                  assertArrayEquals(
                      "zINSTREAM\0".getBytes(StandardCharsets.US_ASCII), input.readNBytes(10));
                  var payload = new java.io.ByteArrayOutputStream();
                  for (int size; (size = input.readInt()) != 0; ) {
                    assertTrue(size > 0 && size <= 8192);
                    payload.write(input.readNBytes(size));
                  }
                  assertArrayEquals(bytes, payload.toByteArray());
                  socket.getOutputStream().write(reply.getBytes(StandardCharsets.US_ASCII));
                }
                return null;
              });
      Thread.startVirtualThread(protocol);
      var config =
          new FoundationProperties(
              new FoundationProperties.Scanner(
                  true,
                  "127.0.0.1",
                  listener.getLocalPort(),
                  Duration.ofSeconds(2),
                  Duration.ofSeconds(3)),
              null,
              null,
              null,
              null);
      var verdict = new ScannerConnection(config).scan(file);
      protocol.get(4, TimeUnit.SECONDS);
      return verdict;
    }
  }
}
