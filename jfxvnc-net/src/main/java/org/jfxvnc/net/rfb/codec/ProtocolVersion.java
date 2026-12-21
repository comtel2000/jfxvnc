package org.jfxvnc.net.rfb.codec;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record ProtocolVersion(int majorVersion, int minorVersion)
    implements Comparable<ProtocolVersion> {

  public static final ProtocolVersion RFB_3_3 = new ProtocolVersion(3, 3);
  public static final ProtocolVersion RFB_3_7 = new ProtocolVersion(3, 7);
  public static final ProtocolVersion RFB_3_8 = new ProtocolVersion(3, 8);

  private static final Pattern VERSION_PAT = Pattern.compile("RFB ([0-9]{3})\\.([0-9]{3})");

  /** Parses an RFB protocol version string ({@code RFB XXX.YYY}). */
  public ProtocolVersion(String version) {
    this(parseMajor(version), parseMinor(version));
  }

  private static int parseMajor(String version) {
    return Integer.parseInt(match(version).group(1));
  }

  private static int parseMinor(String version) {
    return Integer.parseInt(match(version).group(2));
  }

  private static Matcher match(String version) {
    if (version == null) {
      throw new IllegalArgumentException("null can not parsed to version");
    }
    Matcher matcher = VERSION_PAT.matcher(version);
    if (!matcher.find()) {
      throw new IllegalArgumentException("version: " + version + " not supported");
    }
    return matcher;
  }

  public boolean isGreaterThan(ProtocolVersion o) {
    return compareTo(o) > 0;
  }

  public boolean isGreaterThan(String v) {
    return compareTo(new ProtocolVersion(v)) > 0;
  }

  @Override
  public int compareTo(ProtocolVersion v) {
    int cmp = Integer.compare(majorVersion, v.majorVersion);
    return cmp != 0 ? cmp : Integer.compare(minorVersion, v.minorVersion);
  }

  /** Encoded ASCII bytes including LF. */
  public byte[] getBytes() {
    return String.format("RFB %03d.%03d\n", majorVersion, minorVersion)
        .getBytes(StandardCharsets.US_ASCII);
  }

  @Override
  public String toString() {
    return String.format("RFB %03d.%03d", majorVersion, minorVersion);
  }
}
