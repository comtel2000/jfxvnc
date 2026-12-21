package org.jfxvnc.net.rfb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.jfxvnc.net.rfb.codec.ProtocolState;
import org.jfxvnc.net.rfb.codec.decoder.ServerDecoderEvent;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.render.ConnectInfoEvent;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;
import org.jfxvnc.net.rfb.render.RenderCallback;
import org.jfxvnc.net.rfb.render.RenderProtocol;
import org.jfxvnc.net.rfb.render.rect.ImageRect;
import org.junit.jupiter.api.Test;

class VncLoopbackSimulationTest {

  @Test
  void endToEndHandshakeAndFrameDecodeAgainstMockServer() throws Exception {
    try (MockVncServer server = new MockVncServer(320, 240, "Loopback Sim");
        VncConnection connection = new VncConnection()) {

      int port = server.start(0);

      ProtocolConfiguration config = connection.getConfiguration();
      config.setHost("127.0.0.1");
      config.setPort(port);
      config.setSecurity(SecurityType.NONE);
      config.setRreEnc(true);
      config.setTargetFps(60);

      CountDownLatch connectLatch = new CountDownLatch(1);
      CountDownLatch frameLatch = new CountDownLatch(2);
      AtomicReference<ConnectInfoEvent> connectInfoRef = new AtomicReference<>();
      AtomicReference<Throwable> errorRef = new AtomicReference<>();

      connection.setRenderProtocol(
          new RenderProtocol() {
            @Override
            public void render(ImageRect rect) {
              try {
                assertEquals(320, rect.width());
                assertEquals(240, rect.height());
                frameLatch.countDown();
              } finally {
                rect.release();
              }
            }

            @Override
            public void renderComplete(RenderCallback callback) {
              if (frameLatch.getCount() > 0) {
                callback.renderComplete();
              }
            }

            @Override
            public void eventReceived(ServerDecoderEvent event) {
              if (event instanceof ConnectInfoEvent info) {
                connectInfoRef.set(info);
                connectLatch.countDown();
              }
            }

            @Override
            public void exceptionCaught(Throwable t) {
              errorRef.set(t);
            }

            @Override
            public void stateChanged(ProtocolState state) {}

            @Override
            public void registerInputEventListener(InputEventListener listener) {}
          });

      connection.connect().get(5, TimeUnit.SECONDS);

      assertTrue(connectLatch.await(5, TimeUnit.SECONDS), "Handshake did not complete in time");
      assertNotNull(connectInfoRef.get());
      assertEquals("Loopback Sim", connectInfoRef.get().serverName());
      assertEquals(320, connectInfoRef.get().frameWidth());
      assertEquals(240, connectInfoRef.get().frameHeight());

      assertTrue(
          frameLatch.await(5, TimeUnit.SECONDS),
          "Expected at least 2 rendered frames from mock server");
      assertEquals(null, errorRef.get());

      connection.disconnect().get(5, TimeUnit.SECONDS);
    }
  }
}
