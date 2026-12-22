package org.jfxvnc.sample;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.jfxvnc.net.rfb.VncConnection;
import org.jfxvnc.net.rfb.codec.ProtocolState;
import org.jfxvnc.net.rfb.codec.decoder.ServerDecoderEvent;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.exception.VncException;
import org.jfxvnc.net.rfb.render.ConnectInfoEvent;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;
import org.jfxvnc.net.rfb.render.RenderCallback;
import org.jfxvnc.net.rfb.render.RenderProtocol;
import org.jfxvnc.net.rfb.render.rect.ImageRect;

public class SampleVncClient {

  public static void main(String[] args) throws Exception {
    String host =
        args != null && args.length >= 1
            ? args[0]
            : System.getenv().getOrDefault("VNC_HOST", "127.0.0.1");
    int port =
        args != null && args.length >= 2
            ? Integer.parseInt(args[1])
            : Integer.parseInt(System.getenv().getOrDefault("VNC_PORT", "5900"));
    String pwd =
        args != null && args.length >= 3
            ? args[2]
            : System.getenv().getOrDefault("VNC_PASSWORD", "");

    CountDownLatch done = new CountDownLatch(1);
    AtomicInteger rects = new AtomicInteger();

    try (VncConnection connector = new VncConnection()) {
      ProtocolConfiguration config = connector.getConfiguration();
      config.setHost(host);
      config.setPort(port);
      config.setSecurity(SecurityType.AUTO);
      config.setPasswordProvider(pwd::toCharArray);
      config.setShared(true);

      connector.setRenderProtocol(
          new RenderProtocol() {
            @Override
            public void render(ImageRect rect) {
              try {
                int n = rects.incrementAndGet();
                if (n <= 15) {
                  System.out.println("RECT #" + n + ": " + rect);
                }
              } finally {
                rect.release();
              }
            }

            @Override
            public void renderComplete(RenderCallback callback) {
              System.out.println("FRAME COMPLETE (total rects so far: " + rects.get() + ")");
              callback.renderComplete();
              if (rects.get() >= 5) {
                done.countDown();
              }
            }

            @Override
            public void eventReceived(ServerDecoderEvent event) {
              if (event instanceof ConnectInfoEvent info) {
                System.out.println("CONNECTED: " + info);
              } else {
                System.out.println("EVENT: " + event);
              }
            }

            @Override
            public void exceptionCaught(Throwable t) {
              VncException vnc = VncException.from(t);
              System.err.println(
                  "ERROR [" + vnc.getErrorCode() + "]: " + vnc.getLocalizedMessage());
              vnc.printStackTrace(System.err);
              done.countDown();
            }

            @Override
            public void stateChanged(ProtocolState state) {
              System.out.println("STATE: " + state);
            }

            @Override
            public void registerInputEventListener(InputEventListener listener) {}
          });

      System.out.printf("Connecting to %s:%d (security=%s)...%n", host, port, config.getSecurity());
      connector.connect().get(5, TimeUnit.SECONDS);
      done.await(5, TimeUnit.SECONDS);
      System.out.println("Done. Total rects received: " + rects.get());
    }
  }
}
