package org.jfxvnc.net.rfb.exception;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * Lightweight {@link ResourceBundle}-backed i18n message formatter for {@link VncErrorCode} and
 * {@link VncException}.
 */
public final class VncMessages {

  public static final String BUNDLE_NAME = "org.jfxvnc.net.rfb.messages";

  private VncMessages() {}

  public static String get(VncErrorCode code, Object... args) {
    return get(Locale.getDefault(), code, args);
  }

  public static String get(Locale locale, VncErrorCode code, Object... args) {
    if (code == null) {
      return "";
    }
    Locale effectiveLocale = locale != null ? locale : Locale.ROOT;
    String pattern = lookup(effectiveLocale, code.messageKey());
    if (args == null || args.length == 0) {
      return pattern;
    }
    return new MessageFormat(pattern, effectiveLocale).format(args);
  }

  /** Formats any {@link Throwable} in the default locale, translating {@link VncException}s. */
  public static String format(Throwable cause) {
    return format(Locale.getDefault(), cause);
  }

  /** Formats any {@link Throwable} in the given locale, translating {@link VncException}s. */
  public static String format(Locale locale, Throwable cause) {
    if (cause == null) {
      return "";
    }
    VncException vnc = VncException.from(cause);
    return vnc.getLocalizedMessage(locale);
  }

  private static String lookup(Locale locale, String key) {
    try {
      ResourceBundle bundle =
          ResourceBundle.getBundle(BUNDLE_NAME, locale, VncMessages.class.getClassLoader());
      if (bundle.containsKey(key)) {
        return bundle.getString(key);
      }
    } catch (MissingResourceException ignored) {
      // fall through to root bundle
    }
    try {
      ResourceBundle root =
          ResourceBundle.getBundle(BUNDLE_NAME, Locale.ROOT, VncMessages.class.getClassLoader());
      if (root.containsKey(key)) {
        return root.getString(key);
      }
    } catch (MissingResourceException ignored) {
      // fall through to key
    }
    return key;
  }
}
