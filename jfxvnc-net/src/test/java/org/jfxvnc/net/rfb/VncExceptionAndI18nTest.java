package org.jfxvnc.net.rfb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.channel.ConnectTimeoutException;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.DecoderException;
import java.io.EOFException;
import java.net.ConnectException;
import java.net.ServerSocket;
import java.net.UnknownHostException;
import java.nio.channels.ClosedChannelException;
import java.util.Locale;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.SSLException;
import org.jfxvnc.net.rfb.codec.ProtocolHandler;
import org.jfxvnc.net.rfb.codec.ProtocolState;
import org.jfxvnc.net.rfb.codec.decoder.ServerDecoderEvent;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.codec.handshaker.event.SecurityResultEvent;
import org.jfxvnc.net.rfb.codec.handshaker.event.SecurityTypesEvent;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.codec.security.vncauth.VncAuthEncoder;
import org.jfxvnc.net.rfb.codec.security.vncauth.VncAuthSecurityMessage;
import org.jfxvnc.net.rfb.exception.AuthenticationException;
import org.jfxvnc.net.rfb.exception.ConnectionException;
import org.jfxvnc.net.rfb.exception.SecurityException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;
import org.jfxvnc.net.rfb.exception.VncException;
import org.jfxvnc.net.rfb.exception.VncMessages;
import org.jfxvnc.net.rfb.render.DefaultProtocolConfiguration;
import org.jfxvnc.net.rfb.render.RenderCallback;
import org.jfxvnc.net.rfb.render.RenderProtocol;
import org.jfxvnc.net.rfb.render.rect.ImageRect;
import org.junit.jupiter.api.Test;

class VncExceptionAndI18nTest {

  @Test
  void allErrorCodesHaveTranslationsInAllSupportedLocales() {
    Locale[] locales = {
      Locale.GERMAN,
      Locale.FRENCH,
      Locale.of("es"),
      Locale.ITALIAN,
      Locale.of("pt"),
      Locale.JAPANESE,
      Locale.CHINESE
    };
    for (VncErrorCode code : VncErrorCode.values()) {
      String en = VncMessages.get(Locale.ROOT, code, "arg0", "arg1");
      assertFalse(en.isBlank(), "Missing EN message for " + code);
      assertNotEquals(code.messageKey(), en, "Key fell back for EN: " + code);

      for (Locale locale : locales) {
        String translated = VncMessages.get(locale, code, "arg0", "arg1");
        assertFalse(translated.isBlank(), "Missing " + locale + " message for " + code);
        assertNotEquals(code.messageKey(), translated, "Key fell back for " + locale + ": " + code);
        assertNotEquals(en, translated, "Expected distinct EN and " + locale + " for " + code);
      }
    }
  }

  @Test
  void wrapsTransportExceptionsIntoTypedConnectionExceptions() {
    VncException refused =
        VncException.from(new ConnectException("Connection refused"), "127.0.0.1", 5900);
    assertInstanceOf(ConnectionException.class, refused);
    assertEquals(VncErrorCode.CONNECTION_REFUSED, refused.getErrorCode());
    assertEquals("Connection refused by 127.0.0.1:5900", refused.getLocalizedMessage(Locale.ROOT));
    assertEquals(
        "Verbindung von 127.0.0.1:5900 abgelehnt", refused.getLocalizedMessage(Locale.GERMAN));

    VncException timeout =
        VncException.from(new ConnectTimeoutException("timed out"), "vnc.local", 5901);
    assertInstanceOf(ConnectionException.class, timeout);
    assertEquals(VncErrorCode.CONNECTION_TIMEOUT, timeout.getErrorCode());
    assertTrue(timeout.getLocalizedMessage(Locale.GERMAN).contains("vnc.local:5901"));

    VncException unknownHost =
        VncException.from(new UnknownHostException("bad.host"), "bad.host", 5900);
    assertEquals(VncErrorCode.HOST_UNKNOWN, unknownHost.getErrorCode());
    assertEquals("Unbekannter Host: bad.host", unknownHost.getLocalizedMessage(Locale.GERMAN));

    VncException ssl = VncException.from(new SSLException("bad cert"));
    assertEquals(VncErrorCode.SSL_HANDSHAKE_FAILED, ssl.getErrorCode());

    assertEquals(
        VncErrorCode.CONNECTION_CLOSED,
        VncException.from(new ClosedChannelException()).getErrorCode());
    assertEquals(
        VncErrorCode.CONNECTION_CLOSED, VncException.from(new EOFException()).getErrorCode());
  }

  @Test
  void unwrapsDecoderAndCompletionExceptionsPreservingVncException() {
    AuthenticationException auth =
        new SecurityException(VncErrorCode.AUTH_FAILED_REASON, "Too many failures");
    VncException unwrapped = VncException.from(new DecoderException(new CompletionException(auth)));
    assertInstanceOf(SecurityException.class, unwrapped);
    assertEquals(VncErrorCode.AUTH_FAILED_REASON, unwrapped.getErrorCode());
    assertEquals(
        "Authentication failed: Too many failures", unwrapped.getLocalizedMessage(Locale.ROOT));
    assertEquals(
        "Authentifizierung fehlgeschlagen: Too many failures",
        unwrapped.getLocalizedMessage(Locale.GERMAN));
    assertEquals(
        "Authentifizierung fehlgeschlagen: Too many failures",
        VncMessages.format(Locale.GERMAN, new DecoderException(auth)));
  }

  @Test
  void handshakeHandlerFiresTypedAuthenticationExceptions() {
    DefaultProtocolConfiguration config = new DefaultProtocolConfiguration();
    config.setSecurity(SecurityType.VNC_Auth);

    AtomicReference<Throwable> caught = new AtomicReference<>();
    RenderProtocol render = recordingRender(caught);
    EmbeddedChannel channel = new EmbeddedChannel(new ProtocolHandler(render, config));
    try {
      channel.writeInbound(new SecurityTypesEvent(true, SecurityType.NONE));
      AuthenticationException ex = assertInstanceOf(AuthenticationException.class, caught.get());
      assertEquals(VncErrorCode.AUTH_TYPE_NOT_SUPPORTED, ex.getErrorCode());
      assertTrue(ex.getLocalizedMessage(Locale.ROOT).contains("VNC_Auth"));
      assertTrue(ex.getLocalizedMessage(Locale.GERMAN).contains("VNC_Auth"));
    } finally {
      channel.finishAndReleaseAll();
    }

    AtomicReference<Throwable> failedAuth = new AtomicReference<>();
    EmbeddedChannel channel2 =
        new EmbeddedChannel(new ProtocolHandler(recordingRender(failedAuth), config));
    try {
      channel2.writeInbound(new SecurityResultEvent(false));
      AuthenticationException ex =
          assertInstanceOf(AuthenticationException.class, failedAuth.get());
      assertEquals(VncErrorCode.AUTH_FAILED, ex.getErrorCode());
    } finally {
      channel2.finishAndReleaseAll();
    }
  }

  @Test
  void vncAuthEncoderRejectsInvalidChallengeLength() {
    EmbeddedChannel channel = new EmbeddedChannel(new VncAuthEncoder());
    try {
      VncAuthSecurityMessage msg = new VncAuthSecurityMessage(new byte[8]);
      msg.setCredentials(new DefaultProtocolConfiguration());
      Throwable thrown = null;
      try {
        channel.writeOutbound(msg);
      } catch (Throwable t) {
        thrown = t;
      }
      VncException ex = VncException.from(thrown);
      assertInstanceOf(AuthenticationException.class, ex);
      assertEquals(VncErrorCode.AUTH_INVALID_CHALLENGE, ex.getErrorCode());
    } finally {
      channel.finishAndReleaseAll();
    }
  }

  @Test
  void connectionRefusedProducesTypedConnectionException() throws Exception {
    int unusedPort;
    try (ServerSocket socket = new ServerSocket(0)) {
      unusedPort = socket.getLocalPort();
    }

    DefaultProtocolConfiguration config = new DefaultProtocolConfiguration();
    config.setHost("127.0.0.1");
    config.setPort(unusedPort);

    AtomicReference<Throwable> fault = new AtomicReference<>();
    try (VncConnection con = new VncConnection()) {
      con.getConfiguration().setHost("127.0.0.1");
      con.getConfiguration().setPort(unusedPort);
      con.setRenderProtocol(recordingRender(new AtomicReference<>()));
      con.addFaultListener(fault::set);

      Throwable futureError = null;
      try {
        con.connect().get(5, TimeUnit.SECONDS);
      } catch (Exception e) {
        futureError = e.getCause();
      }
      ConnectionException ex = assertInstanceOf(ConnectionException.class, futureError);
      assertEquals(VncErrorCode.CONNECTION_REFUSED, ex.getErrorCode());
      assertInstanceOf(ConnectionException.class, fault.get());
    }
  }

  private static RenderProtocol recordingRender(AtomicReference<Throwable> caught) {
    return new RenderProtocol() {
      @Override
      public void render(ImageRect rect) {
        rect.release();
      }

      @Override
      public void renderComplete(RenderCallback callback) {}

      @Override
      public void eventReceived(ServerDecoderEvent event) {}

      @Override
      public void exceptionCaught(Throwable t) {
        caught.set(t);
      }

      @Override
      public void stateChanged(ProtocolState state) {}

      @Override
      public void registerInputEventListener(InputEventListener listener) {}
    };
  }
}
