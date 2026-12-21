package org.jfxvnc.sample;

import org.jfxvnc.net.rfb.VncConnection;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;

public class SampleVncClient {

  public static void main(String[] args) {
    try (VncConnection connector = new VncConnection()) {
      ProtocolConfiguration config = connector.getConfiguration();

      if (args != null && args.length >= 3) {
        config.setSecurity(SecurityType.VNC_Auth);
        config.setHost(args[0]);
        config.setPort(Integer.parseInt(args[1]));
        config.setPassword(args[2]);
        config.setShared(true);
      } else {
        String host = System.getenv().getOrDefault("VNC_HOST", "127.0.0.1");
        int port = Integer.parseInt(System.getenv().getOrDefault("VNC_PORT", "5900"));
        String pwd = System.getenv().getOrDefault("VNC_PASSWORD", "");
        config.setSecurity(pwd.isEmpty() ? SecurityType.NONE : SecurityType.VNC_Auth);
        config.setHost(host);
        config.setPort(port);
        config.setPassword(pwd);
        config.setShared(true);
      }

      connector
          .connect()
          .whenComplete((c, th) -> {
            if (th != null) {
              th.printStackTrace();
            }
            if (c != null) {
              c.disconnect();
            }
          })
          .join();
    }
  }
}
