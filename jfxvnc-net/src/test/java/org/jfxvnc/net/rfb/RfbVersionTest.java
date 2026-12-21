package org.jfxvnc.net.rfb;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.jfxvnc.net.rfb.codec.ProtocolVersion;
import org.junit.jupiter.api.Test;

class RfbVersionTest {

  @Test
  void rfbVersionCompare() {

    ProtocolVersion v1 = new ProtocolVersion("RFB 003.003\n");
    assertNotNull(v1);
    assertEquals("RFB 003.003", v1.toString());

    ProtocolVersion v2 = new ProtocolVersion("RFB 003.003");
    assertNotNull(v2);

    assertArrayEquals(new byte[] {82, 70, 66, 32, 48, 48, 51, 46, 48, 48, 51, 10}, v2.getBytes());
    assertEquals(v1, v2);
    assertFalse(v1.isGreaterThan(v2));
    assertFalse(v2.isGreaterThan(v1));

    ProtocolVersion v3 = new ProtocolVersion("RFB 003.008\n");
    assertNotNull(v3);

    assertTrue(v3.isGreaterThan(v2));
    assertFalse(v2.isGreaterThan(v3));

    assertEquals(3, v3.majorVersion());
    assertEquals(8, v3.minorVersion());
    assertEquals(ProtocolVersion.RFB_3_8, v3);

    ProtocolVersion v4 = new ProtocolVersion("RFB 004.002\n");
    assertNotNull(v4);

    assertTrue(v4.isGreaterThan(v2));
    assertFalse(v2.isGreaterThan(v4));

    assertEquals(4, v4.majorVersion());
    assertEquals(2, v4.minorVersion());

    ProtocolVersion v5 = new ProtocolVersion("RFB 003.889\n");
    assertNotNull(v5);
    assertEquals("RFB 003.889", v5.toString());
    assertTrue(v5.isGreaterThan(ProtocolVersion.RFB_3_8));
  }
}
