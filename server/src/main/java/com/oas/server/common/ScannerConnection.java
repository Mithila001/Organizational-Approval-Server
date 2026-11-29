package com.oas.server.common;

import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

@Component
public class ScannerConnection {
  public enum Verdict {
    CLEAN,
    INFECTED,
    UNAVAILABLE
  }

  private static final ScheduledThreadPoolExecutor DEADLINES =
      new ScheduledThreadPoolExecutor(
          1, Thread.ofPlatform().daemon().name("clamav-deadline").factory());

  static {
    DEADLINES.setRemoveOnCancelPolicy(true);
  }

  private final FoundationProperties.Scanner settings;

  public ScannerConnection(FoundationProperties properties) {
    this.settings = properties.scanner();
  }

  public boolean enabled() {
    return settings.enabled();
  }

  public boolean ready() {
    if (!enabled()) return false;
    try (Socket socket = new Socket()) {
      connect(socket, settings.timeout().toMillis());
      socket.getOutputStream().write("zPING\0".getBytes(StandardCharsets.US_ASCII));
      return Arrays.equals(
          socket.getInputStream().readNBytes(5), "PONG\0".getBytes(StandardCharsets.US_ASCII));
    } catch (IOException e) {
      return false;
    }
  }

  public Verdict scan(Path path) {
    if (!enabled()) return Verdict.UNAVAILABLE;
    try (Socket socket = new Socket()) {
      long millis = settings.scanTimeout().toMillis();
      var deadline = DEADLINES.schedule(() -> close(socket), millis, TimeUnit.MILLISECONDS);
      try {
        connect(socket, millis);
        try (var file = Files.newInputStream(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
          var output = new DataOutputStream(socket.getOutputStream());
          output.writeBytes("zINSTREAM\0");
          byte[] chunk = new byte[8192];
          for (int size; (size = file.read(chunk)) != -1; ) {
            output.writeInt(size);
            output.write(chunk, 0, size);
          }
          output.writeInt(0);
          output.flush();
        }

        byte[] response = new byte[1024];
        var input = socket.getInputStream();
        for (int i = 0; i < response.length; i++) {
          int value = input.read();
          if (value == -1) break;
          if (value == 0) {
            if (deadline.isDone() || socket.isClosed()) return Verdict.UNAVAILABLE;
            String reply = new String(response, 0, i, StandardCharsets.US_ASCII);
            if (reply.equals("stream: OK")) return Verdict.CLEAN;
            if (reply.startsWith("stream: ") && reply.endsWith(" FOUND")) return Verdict.INFECTED;
            break;
          }
          response[i] = (byte) value;
        }
        return Verdict.UNAVAILABLE;
      } finally {
        deadline.cancel(false);
      }
    } catch (IOException e) {
      return Verdict.UNAVAILABLE;
    }
  }

  private void connect(Socket socket, long millis) throws IOException {
    int timeout = Math.toIntExact(millis);
    socket.connect(new InetSocketAddress(settings.host(), settings.port()), timeout);
    socket.setSoTimeout(timeout);
  }

  private static void close(Socket socket) {
    try {
      socket.close();
    } catch (IOException ignored) {
      // Closing the socket interrupts blocked reads and writes.
    }
  }
}
