package org.jfxvnc.sample;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.ProtocolState;
import org.jfxvnc.net.rfb.codec.ProtocolVersion;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.exception.AuthenticationException;
import org.jfxvnc.net.rfb.exception.ConnectionException;
import org.jfxvnc.net.rfb.exception.ProtocolException;
import org.jfxvnc.net.rfb.exception.VncException;
import org.jfxvnc.net.rfb.render.ConnectInfoEvent;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;
import org.jfxvnc.net.rfb.render.rect.CopyImageRect;
import org.jfxvnc.net.rfb.render.rect.CursorImageRect;
import org.jfxvnc.net.rfb.render.rect.DesktopSizeRect;
import org.jfxvnc.net.rfb.render.rect.HextileImageRect;
import org.jfxvnc.net.rfb.render.rect.ImageRect;
import org.jfxvnc.net.rfb.render.rect.RawImageRect;
import org.jfxvnc.net.rfb.render.rect.ZlibImageRect;
import org.jfxvnc.swing.control.VncPanel;
import org.jfxvnc.swing.service.VncRenderService;

/**
 * Rich modern dark-themed Java Swing VNC client exposing all {@link ProtocolConfiguration} and
 * {@link VncPanel} settings with zero external UI library dependencies.
 */
public final class SwingVncApp {

  private static final Color BG_CANVAS = new Color(0x0F172A);
  private static final Color BG_SURFACE = new Color(0x1E293B);
  private static final Color BG_INPUT = new Color(0x0F172A);
  private static final Color BORDER_SUBTLE = new Color(0x334155);
  private static final Color TEXT_PRIMARY = new Color(0xF1F5F9);
  private static final Color TEXT_MUTED = new Color(0x94A3B8);
  private static final Color ACCENT_PRIMARY = new Color(0x6366F1);
  private static final Color ACCENT_SUCCESS = new Color(0x10B981);
  private static final Color ACCENT_WARNING = new Color(0xF59E0B);
  private static final Color ACCENT_DANGER = new Color(0xEF4444);

  private static final Font UI_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
  private static final Font UI_FONT_BOLD = new Font(Font.SANS_SERIF, Font.BOLD, 13);
  private static final Font UI_FONT_SMALL = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
  private static final Font SECTION_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 12);

  public record LaunchDefaults(
      String host, int port, String password, boolean ssl, int targetFps) {}

  private enum PixelFormatOption {
    RGB_888("24-bit True Color (RGB 888)", PixelFormat.RGB_888),
    RGB_565("16-bit High Color (RGB 565)", PixelFormat.RGB_565),
    RGB_555("15-bit High Color (RGB 555)", PixelFormat.RGB_555);

    private final String label;
    private final PixelFormat format;

    PixelFormatOption(String label, PixelFormat format) {
      this.label = label;
      this.format = format;
    }

    public PixelFormat format() {
      return format;
    }

    @Override
    public String toString() {
      return label;
    }
  }

  private final VncRenderService service = new VncRenderService();
  private final VncPanel vncPanel = new VncPanel();

  private JFrame frame;
  private JSplitPane splitPane;
  private JPanel sidebarPanel;

  // Toolbar controls
  private JButton connectBtn;
  private JButton disconnectBtn;
  private JLabel stateBadge;
  private JToggleButton fitToggle;
  private JToggleButton fullScreenToggle;
  private JToggleButton sidebarToggle;

  // Connection settings
  private JTextField hostField;
  private JSpinner portSpinner;
  private JComboBox<SecurityType> securityCombo;
  private JPasswordField passwordField;
  private JComboBox<ProtocolVersion> versionCombo;
  private JCheckBox sharedCheck;
  private JCheckBox sslCheck;
  private JCheckBox listeningCheck;
  private JSpinner listeningPortSpinner;

  // Display & Encoding settings
  private JComboBox<PixelFormatOption> pixelFormatCombo;
  private JSpinner targetFpsSpinner;
  private JCheckBox tightCheck;
  private JSpinner tightJpegQualitySpinner;
  private JSpinner tightCompressionSpinner;
  private JCheckBox zrleCheck;
  private JCheckBox hextileCheck;
  private JCheckBox copyRectCheck;
  private JCheckBox rreCheck;
  private JCheckBox zlibCheck;
  private JCheckBox rawCheck;
  private JCheckBox desktopSizeCheck;
  private JCheckBox lastRectCheck;
  private JCheckBox continuousUpdatesCheck;
  private JCheckBox clientCursorCheck;
  private JCheckBox hideLocalCursorCheck;

  // Session info & stats
  private JLabel infoServerLabel;
  private JLabel infoAddressLabel;
  private JLabel infoResolutionLabel;
  private JLabel infoProtocolLabel;
  private JLabel infoSecurityLabel;
  private JLabel infoTransportLabel;
  private JLabel infoServerPfLabel;
  private JLabel infoClientPfLabel;
  private JLabel infoEncodingsLabel;

  private final AtomicLong totalRects = new AtomicLong();
  private final AtomicLong rawRects = new AtomicLong();
  private final AtomicLong hextileRects = new AtomicLong();
  private final AtomicLong copyRects = new AtomicLong();
  private final AtomicLong zlibRects = new AtomicLong();
  private final AtomicLong cursorRects = new AtomicLong();
  private final AtomicLong desktopRects = new AtomicLong();
  private JLabel statTotalLabel;
  private JLabel statRawLabel;
  private JLabel statHextileLabel;
  private JLabel statCopyLabel;
  private JLabel statZlibLabel;
  private JLabel statCursorLabel;
  private JLabel statDesktopLabel;

  // Status bar
  private JLabel statusLabel;
  private JLabel zoomStatusLabel;
  private JLabel resolutionStatusLabel;

  private int lastDividerLocation = 900;
  private volatile long lastBellMs;
  private boolean errorDialogShowing;
  private Throwable lastShownError;

  private SwingVncApp(LaunchDefaults defaults) {
    initUi(defaults);
    wireServiceListeners();
  }

  private void initUi(LaunchDefaults defaults) {
    frame = new JFrame("JFX VNC — Swing Client");
    frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    frame.setMinimumSize(new Dimension(960, 620));
    frame.setSize(1280, 800);
    frame.setLocationRelativeTo(null);
    frame.setLayout(new BorderLayout());
    frame.getContentPane().setBackground(BG_CANVAS);

    frame.add(buildToolbar(), BorderLayout.NORTH);

    JScrollPane viewportScroll = new JScrollPane(vncPanel);
    viewportScroll.setBorder(BorderFactory.createEmptyBorder());
    viewportScroll.getViewport().setBackground(BG_CANVAS);
    viewportScroll.setBackground(BG_CANVAS);

    sidebarPanel = buildSidebar(defaults);

    splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, viewportScroll, sidebarPanel);
    splitPane.setResizeWeight(1.0);
    splitPane.setDividerSize(5);
    splitPane.setBorder(BorderFactory.createEmptyBorder());
    splitPane.setBackground(BORDER_SUBTLE);
    splitPane.setContinuousLayout(true);
    frame.add(splitPane, BorderLayout.CENTER);

    frame.add(buildStatusBar(), BorderLayout.SOUTH);

    frame.addWindowListener(
        new WindowAdapter() {
          @Override
          public void windowClosing(WindowEvent e) {
            service.disconnect();
            vncPanel.releaseRenderResources();
            System.exit(0);
          }
        });

    SwingUtilities.invokeLater(() -> splitPane.setDividerLocation(frame.getWidth() - 360));
    frame.setVisible(true);
  }

  private JPanel buildToolbar() {
    JPanel toolbar = new JPanel(new BorderLayout(12, 0));
    toolbar.setBackground(BG_SURFACE);
    toolbar.setBorder(
        BorderFactory.createCompoundBorder(
            new MatteBorder(0, 0, 1, 0, BORDER_SUBTLE), new EmptyBorder(8, 12, 8, 12)));

    JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
    left.setOpaque(false);

    connectBtn = createAccentButton("Connect", ACCENT_PRIMARY);
    connectBtn.addActionListener(e -> connect());

    disconnectBtn = createAccentButton("Disconnect", ACCENT_DANGER);
    disconnectBtn.setEnabled(false);
    disconnectBtn.addActionListener(e -> disconnect());

    stateBadge = new JLabel("  Disconnected  ");
    stateBadge.setFont(UI_FONT_BOLD);
    stateBadge.setForeground(TEXT_MUTED);
    stateBadge.setOpaque(true);
    stateBadge.setBackground(BG_CANVAS);
    stateBadge.setBorder(
        BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true), new EmptyBorder(4, 8, 4, 8)));

    left.add(connectBtn);
    left.add(disconnectBtn);
    left.add(Box.createHorizontalStrut(4));
    left.add(stateBadge);

    JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    right.setOpaque(false);

    fitToggle = createToggleButton("Fit", true);
    fitToggle.setToolTipText("Scale remote desktop to fit viewport");
    fitToggle.addActionListener(e -> {
      vncPanel.setScaleToFit(fitToggle.isSelected());
      updateZoomStatus();
    });

    JButton zoomOutBtn = createSecondaryButton("−");
    zoomOutBtn.setToolTipText("Zoom out");
    zoomOutBtn.addActionListener(e -> {
      vncPanel.zoomOut();
      fitToggle.setSelected(false);
      updateZoomStatus();
    });

    JButton zoomResetBtn = createSecondaryButton("100%");
    zoomResetBtn.setToolTipText("Reset zoom to 100%");
    zoomResetBtn.addActionListener(e -> {
      vncPanel.resetZoom();
      fitToggle.setSelected(false);
      updateZoomStatus();
    });

    JButton zoomInBtn = createSecondaryButton("+");
    zoomInBtn.setToolTipText("Zoom in");
    zoomInBtn.addActionListener(e -> {
      vncPanel.zoomIn();
      fitToggle.setSelected(false);
      updateZoomStatus();
    });

    JButton cadBtn = createSecondaryButton("Ctrl+Alt+Del");
    cadBtn.setToolTipText("Send Ctrl+Alt+Delete to remote host");
    cadBtn.addActionListener(e -> vncPanel.sendCtrlAltDelete());

    fullScreenToggle = createToggleButton("Fullscreen", false);
    fullScreenToggle.addActionListener(e -> toggleFullScreen(fullScreenToggle.isSelected()));

    sidebarToggle = createToggleButton("Settings", true);
    sidebarToggle.addActionListener(e -> toggleSidebar(sidebarToggle.isSelected()));

    right.add(fitToggle);
    right.add(zoomOutBtn);
    right.add(zoomResetBtn);
    right.add(zoomInBtn);
    right.add(Box.createHorizontalStrut(6));
    right.add(cadBtn);
    right.add(fullScreenToggle);
    right.add(sidebarToggle);

    toolbar.add(left, BorderLayout.WEST);
    toolbar.add(right, BorderLayout.EAST);
    return toolbar;
  }

  private JPanel buildSidebar(LaunchDefaults defaults) {
    JPanel container = new JPanel(new BorderLayout());
    container.setBackground(BG_SURFACE);
    container.setPreferredSize(new Dimension(350, 0));
    container.setMinimumSize(new Dimension(300, 0));

    JTabbedPane tabs = new JTabbedPane();
    tabs.setFont(UI_FONT_BOLD);
    tabs.setBackground(BG_SURFACE);
    tabs.setForeground(TEXT_PRIMARY);
    tabs.addTab("Connection", wrapScrollable(buildConnectionTab(defaults)));
    tabs.addTab("Display", wrapScrollable(buildDisplayTab(defaults)));
    tabs.addTab("Info & Stats", wrapScrollable(buildInfoTab()));

    container.add(tabs, BorderLayout.CENTER);
    return container;
  }

  private JPanel buildConnectionTab(LaunchDefaults defaults) {
    JPanel panel = createFormPanel();
    GridBagConstraints gc = formConstraints();

    addSectionHeader(panel, gc, "REMOTE SERVER");

    hostField = createTextField(defaults.host());
    addLabeledRow(panel, gc, "Host", hostField);

    portSpinner = createSpinner(defaults.port(), 1, 65535, 1);
    addLabeledRow(panel, gc, "Port", portSpinner);

    securityCombo =
        createComboBox(
            new SecurityType[] {
              SecurityType.AUTO,
              SecurityType.Tight,
              SecurityType.VNC_Auth,
              SecurityType.VeNCrypt,
              SecurityType.NONE
            });
    securityCombo.setSelectedItem(
        defaults.password().isEmpty() ? SecurityType.AUTO : SecurityType.VNC_Auth);
    addLabeledRow(panel, gc, "Security", securityCombo);

    passwordField = new JPasswordField(defaults.password());
    styleTextField(passwordField);
    passwordField.setEnabled(securityCombo.getSelectedItem() != SecurityType.NONE);
    securityCombo.addActionListener(
        e -> passwordField.setEnabled(securityCombo.getSelectedItem() != SecurityType.NONE));
    addLabeledRow(panel, gc, "Password", passwordField);

    versionCombo =
        createComboBox(
            new ProtocolVersion[] {
              ProtocolVersion.RFB_3_8, ProtocolVersion.RFB_3_7, ProtocolVersion.RFB_3_3
            });
    addLabeledRow(panel, gc, "RFB Version", versionCombo);

    addSectionHeader(panel, gc, "SESSION OPTIONS");

    sharedCheck = createCheckBox("Shared desktop session", true);
    addFullRow(panel, gc, sharedCheck);

    sslCheck = createCheckBox("Encrypt transport with SSL / TLS", defaults.ssl());
    addFullRow(panel, gc, sslCheck);

    addSectionHeader(panel, gc, "REVERSE / LISTENING MODE");

    listeningCheck = createCheckBox("Listen for incoming VNC server", false);
    addFullRow(panel, gc, listeningCheck);

    listeningPortSpinner = createSpinner(ProtocolConfiguration.DEFAULT_LISTENING_PORT, 1, 65535, 1);
    listeningPortSpinner.setEnabled(false);
    listeningCheck.addActionListener(e -> {
      boolean listen = listeningCheck.isSelected();
      listeningPortSpinner.setEnabled(listen);
      hostField.setEnabled(!listen);
      portSpinner.setEnabled(!listen);
      connectBtn.setText(listen ? "Listen" : "Connect");
    });
    addLabeledRow(panel, gc, "Listen Port", listeningPortSpinner);

    addVerticalGlue(panel, gc);
    return panel;
  }

  private JPanel buildDisplayTab(LaunchDefaults defaults) {
    JPanel panel = createFormPanel();
    GridBagConstraints gc = formConstraints();

    addSectionHeader(panel, gc, "PIXEL FORMAT & PACING");

    pixelFormatCombo = createComboBox(PixelFormatOption.values());
    addLabeledRow(panel, gc, "Color Depth", pixelFormatCombo);

    targetFpsSpinner = createSpinner(defaults.targetFps(), 0, 120, 5);
    targetFpsSpinner.setToolTipText("0 = unlimited (request next frame immediately)");
    addLabeledRow(panel, gc, "Target FPS (0=Max)", targetFpsSpinner);

    addSectionHeader(panel, gc, "ENCODINGS (PRIORITY ORDER)");

    tightCheck = createCheckBox("Tight (JPEG + zlib, best for TightVNC)", true);
    tightJpegQualitySpinner = createSpinner(6, -1, 9, 1);
    tightJpegQualitySpinner.setToolTipText("-1 = lossless (no JPEG), 0..9 = JPEG quality");
    tightCompressionSpinner = createSpinner(6, 0, 9, 1);
    tightCompressionSpinner.setToolTipText("0 = fastest, 9 = highest compression");
    tightCheck.addActionListener(e -> {
      boolean en = tightCheck.isSelected();
      tightJpegQualitySpinner.setEnabled(en);
      tightCompressionSpinner.setEnabled(en);
    });

    zrleCheck = createCheckBox("ZRLE (high compression, 64x64 tiles)", true);
    hextileCheck = createCheckBox("Hextile (balanced 16x16 tiles)", true);
    copyRectCheck = createCheckBox("CopyRect (fast scroll & window drag)", true);
    rreCheck = createCheckBox("RRE (rise-and-run-length)", true);
    zlibCheck = createCheckBox("Zlib (stream compression)", false);
    rawCheck = createCheckBox("RAW (uncompressed fallback)", true);

    addFullRow(panel, gc, tightCheck);
    addLabeledRow(panel, gc, "Tight JPEG (-1=Off)", tightJpegQualitySpinner);
    addLabeledRow(panel, gc, "Tight Compression", tightCompressionSpinner);
    addFullRow(panel, gc, zrleCheck);
    addFullRow(panel, gc, hextileCheck);
    addFullRow(panel, gc, copyRectCheck);
    addFullRow(panel, gc, rreCheck);
    addFullRow(panel, gc, zlibCheck);
    addFullRow(panel, gc, rawCheck);

    addSectionHeader(panel, gc, "PSEUDO-ENCODINGS & CURSOR");

    desktopSizeCheck = createCheckBox("Dynamic Desktop Resize", true);
    lastRectCheck = createCheckBox("LastRect (streamed TightVNC updates)", true);
    continuousUpdatesCheck = createCheckBox("Continuous Updates & Fence", true);
    clientCursorCheck = createCheckBox("Client-side Remote Cursor", true);
    hideLocalCursorCheck = createCheckBox("Hide local OS cursor over viewport", false);
    clientCursorCheck.addActionListener(
        e -> vncPanel.setUseClientCursor(clientCursorCheck.isSelected()));
    hideLocalCursorCheck.addActionListener(
        e -> vncPanel.setHideLocalCursor(hideLocalCursorCheck.isSelected()));
    vncPanel.setUseClientCursor(true);

    addFullRow(panel, gc, desktopSizeCheck);
    addFullRow(panel, gc, lastRectCheck);
    addFullRow(panel, gc, continuousUpdatesCheck);
    addFullRow(panel, gc, clientCursorCheck);
    addFullRow(panel, gc, hideLocalCursorCheck);

    addVerticalGlue(panel, gc);
    return panel;
  }

  private JPanel buildInfoTab() {
    JPanel panel = createFormPanel();
    GridBagConstraints gc = formConstraints();

    addSectionHeader(panel, gc, "SERVER INFORMATION");

    infoServerLabel = addInfoRow(panel, gc, "Server");
    infoAddressLabel = addInfoRow(panel, gc, "Address");
    infoResolutionLabel = addInfoRow(panel, gc, "Resolution");
    infoProtocolLabel = addInfoRow(panel, gc, "Protocol");
    infoSecurityLabel = addInfoRow(panel, gc, "Security");
    infoTransportLabel = addInfoRow(panel, gc, "Transport");
    infoServerPfLabel = addInfoRow(panel, gc, "Server PF");
    infoClientPfLabel = addInfoRow(panel, gc, "Client PF");
    infoEncodingsLabel = addInfoRow(panel, gc, "Encodings");

    addSectionHeader(panel, gc, "DECODED RECTANGLE COUNTERS");

    statTotalLabel = addInfoRow(panel, gc, "Total");
    statRawLabel = addInfoRow(panel, gc, "RAW / RRE / ZRLE");
    statHextileLabel = addInfoRow(panel, gc, "Hextile");
    statCopyLabel = addInfoRow(panel, gc, "CopyRect");
    statZlibLabel = addInfoRow(panel, gc, "Zlib");
    statCursorLabel = addInfoRow(panel, gc, "Cursor");
    statDesktopLabel = addInfoRow(panel, gc, "Desktop Size");

    JButton resetStatsBtn = createSecondaryButton("Reset Counters");
    resetStatsBtn.addActionListener(e -> resetStats());
    addFullRow(panel, gc, resetStatsBtn);

    addVerticalGlue(panel, gc);
    return panel;
  }

  private JPanel buildStatusBar() {
    JPanel bar = new JPanel(new BorderLayout(12, 0));
    bar.setBackground(BG_SURFACE);
    bar.setBorder(
        BorderFactory.createCompoundBorder(
            new MatteBorder(1, 0, 0, 0, BORDER_SUBTLE), new EmptyBorder(5, 12, 5, 12)));

    statusLabel = new JLabel("Ready");
    statusLabel.setFont(UI_FONT_SMALL);
    statusLabel.setForeground(TEXT_MUTED);

    JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 14, 0));
    right.setOpaque(false);

    resolutionStatusLabel = new JLabel("—");
    resolutionStatusLabel.setFont(UI_FONT_SMALL);
    resolutionStatusLabel.setForeground(TEXT_MUTED);

    zoomStatusLabel = new JLabel("Fit");
    zoomStatusLabel.setFont(UI_FONT_SMALL);
    zoomStatusLabel.setForeground(TEXT_MUTED);

    right.add(resolutionStatusLabel);
    right.add(zoomStatusLabel);

    bar.add(statusLabel, BorderLayout.WEST);
    bar.add(right, BorderLayout.EAST);
    return bar;
  }

  private void wireServiceListeners() {
    service.setEventConsumer((event, rect) -> {
      vncPanel.accept(event, rect);
      if (rect != null) {
        recordRectStats(rect);
      }
    });

    service.addPropertyChangeListener(
        VncRenderService.PROP_INPUT_EVENT_LISTENER,
        evt -> {
          if (evt.getNewValue() instanceof InputEventListener listener) {
            vncPanel.registerInputEventListener(listener);
          }
        });

    service.addPropertyChangeListener(
        VncRenderService.PROP_CONNECT_INFO,
        evt -> {
          if (evt.getNewValue() instanceof ConnectInfoEvent info) {
            SwingUtilities.invokeLater(() -> updateConnectInfo(info));
          }
        });

    service.addPropertyChangeListener(
        VncRenderService.PROP_PROTOCOL_STATE,
        evt -> {
          if (evt.getNewValue() instanceof ProtocolState state) {
            SwingUtilities.invokeLater(() -> updateProtocolState(state));
          }
        });

    service.addPropertyChangeListener(
        VncRenderService.PROP_CONNECTED,
        evt -> {
          boolean connected = Boolean.TRUE.equals(evt.getNewValue());
          SwingUtilities.invokeLater(() -> {
            connectBtn.setEnabled(!connected);
            disconnectBtn.setEnabled(connected);
            setConnectionControlsEnabled(!connected);
          });
        });

    service.addPropertyChangeListener(
        VncRenderService.PROP_EXCEPTION_CAUGHT,
        evt -> {
          if (evt.getNewValue() instanceof Throwable th) {
            VncException vnc = VncException.from(th);
            SwingUtilities.invokeLater(() -> {
              statusLabel.setText(vnc.getLocalizedMessage());
              setStateBadge("Error", ACCENT_DANGER);
              connectBtn.setEnabled(true);
              disconnectBtn.setEnabled(false);
              setConnectionControlsEnabled(true);
              showErrorDialog(vnc);
            });
          }
        });

    service.addPropertyChangeListener(
        VncRenderService.PROP_BELL,
        evt -> {
          long now = System.currentTimeMillis();
          if (now - lastBellMs > 1500) {
            lastBellMs = now;
            Toolkit.getDefaultToolkit().beep();
            SwingUtilities.invokeLater(() -> statusLabel.setText("Server bell"));
          }
        });
  }

  private void connect() {
    ProtocolConfiguration cfg = service.getConfiguration();
    cfg.setHost(hostField.getText().trim());
    cfg.setPort(((Number) portSpinner.getValue()).intValue());
    cfg.setListeningPort(((Number) listeningPortSpinner.getValue()).intValue());
    cfg.setSecurity((SecurityType) securityCombo.getSelectedItem());
    cfg.setPassword(null);
    cfg.setPasswordProvider(this::resolvePasswordChars);
    cfg.setVersion((ProtocolVersion) versionCombo.getSelectedItem());
    cfg.setShared(sharedCheck.isSelected());
    cfg.setSsl(sslCheck.isSelected());

    PixelFormatOption pfOpt = (PixelFormatOption) pixelFormatCombo.getSelectedItem();
    if (pfOpt != null) {
      cfg.setClientPixelFormat(pfOpt.format());
    }
    cfg.setTargetFps(((Number) targetFpsSpinner.getValue()).intValue());
    cfg.setTightEnc(tightCheck.isSelected());
    cfg.setTightJpegQuality(((Number) tightJpegQualitySpinner.getValue()).intValue());
    cfg.setTightCompressionLevel(((Number) tightCompressionSpinner.getValue()).intValue());
    cfg.setZrleEnc(zrleCheck.isSelected());
    cfg.setHextileEnc(hextileCheck.isSelected());
    cfg.setCopyRectEnc(copyRectCheck.isSelected());
    cfg.setRreEnc(rreCheck.isSelected());
    cfg.setZlibEnc(zlibCheck.isSelected());
    cfg.setRawEnc(rawCheck.isSelected());
    cfg.setDesktopSize(desktopSizeCheck.isSelected());
    cfg.setLastRect(lastRectCheck.isSelected());
    cfg.setContinuousUpdates(continuousUpdatesCheck.isSelected());
    cfg.setClientCursor(clientCursorCheck.isSelected());

    service.setListeningMode(listeningCheck.isSelected());
    vncPanel.setUseClientCursor(clientCursorCheck.isSelected());
    vncPanel.setHideLocalCursor(hideLocalCursorCheck.isSelected());
    vncPanel.setEnabled(true);

    resetStats();
    connectBtn.setEnabled(false);
    disconnectBtn.setEnabled(true);
    setConnectionControlsEnabled(false);

    if (listeningCheck.isSelected()) {
      setStateBadge("Listening…", ACCENT_WARNING);
      statusLabel.setText("Listening on port " + cfg.getListeningPort() + "…");
    } else {
      setStateBadge("Connecting…", ACCENT_WARNING);
      statusLabel.setText("Connecting to " + cfg.getHost() + ":" + cfg.getPort() + "…");
    }
    service.connect();
  }

  private void disconnect() {
    vncPanel.setEnabled(false);
    vncPanel.unregisterInputEventListener();
    service.disconnect();
    connectBtn.setEnabled(true);
    disconnectBtn.setEnabled(false);
    setConnectionControlsEnabled(true);
    setStateBadge("Disconnected", TEXT_MUTED);
    statusLabel.setText("Disconnected");
  }

  private void setConnectionControlsEnabled(boolean enabled) {
    boolean listen = listeningCheck.isSelected();
    hostField.setEnabled(enabled && !listen);
    portSpinner.setEnabled(enabled && !listen);
    securityCombo.setEnabled(enabled);
    passwordField.setEnabled(enabled && securityCombo.getSelectedItem() != SecurityType.NONE);
    versionCombo.setEnabled(enabled);
    sharedCheck.setEnabled(enabled);
    sslCheck.setEnabled(enabled);
    listeningCheck.setEnabled(enabled);
    listeningPortSpinner.setEnabled(enabled && listen);
    pixelFormatCombo.setEnabled(enabled);
  }

  private void updateProtocolState(ProtocolState state) {
    switch (state) {
      case LISTENING -> {
        setStateBadge("Listening", ACCENT_WARNING);
        statusLabel.setText("Waiting for incoming VNC connection…");
      }
      case HANDSHAKE_STARTED -> {
        setStateBadge("Handshake…", ACCENT_WARNING);
        ProtocolConfiguration cfg = service.getConfiguration();
        statusLabel.setText("Handshaking with " + cfg.getHost() + ":" + cfg.getPort() + "…");
      }
      case SECURITY_COMPLETE -> statusLabel.setText("Authentication succeeded");
      case SECURITY_FAILED -> {
        setStateBadge("Auth Failed", ACCENT_DANGER);
        statusLabel.setText("Authentication failed");
      }
      case HANDSHAKE_COMPLETE -> {
        setStateBadge("Connected", ACCENT_SUCCESS);
        statusLabel.setText("Connected");
        vncPanel.requestFocusInWindow();
      }
      case CLOSED -> {
        setStateBadge("Disconnected", TEXT_MUTED);
        statusLabel.setText("Connection closed");
        connectBtn.setEnabled(true);
        disconnectBtn.setEnabled(false);
        setConnectionControlsEnabled(true);
      }
      default -> {}
    }
  }

  private void updateConnectInfo(ConnectInfoEvent info) {
    frame.setTitle("JFX VNC — " + info.serverName());
    setInfoText(infoServerLabel, info.serverName());
    setInfoText(infoAddressLabel, info.remoteAddress());
    String res = info.frameWidth() + " × " + info.frameHeight();
    setInfoText(infoResolutionLabel, res);
    resolutionStatusLabel.setText(res);
    setInfoText(
        infoProtocolLabel,
        info.rfbProtocol().majorVersion() + "." + info.rfbProtocol().minorVersion());
    setInfoText(infoSecurityLabel, String.valueOf(info.security()));
    setInfoText(infoTransportLabel, info.connectionType());
    setInfoText(infoServerPfLabel, formatPixelFormat(info.serverPF()));
    setInfoText(infoClientPfLabel, formatPixelFormat(info.clientPF()));
    String encodings =
        Arrays.stream(info.supportedEncodings()).map(Enum::name).collect(Collectors.joining(", "));
    setInfoText(infoEncodingsLabel, encodings);
  }

  private static void setInfoText(JLabel label, String text) {
    String value = text != null && !text.isBlank() ? text : "—";
    label.setText(value);
    label.setToolTipText(value);
  }

  private static String formatPixelFormat(PixelFormat pf) {
    return pf.depth() + "-bit (" + pf.bitPerPixel() + "bpp) " + (pf.bigEndian() ? "BE" : "LE");
  }

  private void recordRectStats(ImageRect rect) {
    long total = totalRects.incrementAndGet();
    switch (rect) {
      case RawImageRect ignored -> rawRects.incrementAndGet();
      case HextileImageRect ignored -> hextileRects.incrementAndGet();
      case CopyImageRect ignored -> copyRects.incrementAndGet();
      case ZlibImageRect ignored -> zlibRects.incrementAndGet();
      case CursorImageRect ignored -> cursorRects.incrementAndGet();
      case DesktopSizeRect ignored -> desktopRects.incrementAndGet();
    }
    if ((total & 7) == 0 || total < 10) {
      SwingUtilities.invokeLater(this::refreshStatsLabels);
    }
  }

  private void resetStats() {
    totalRects.set(0);
    rawRects.set(0);
    hextileRects.set(0);
    copyRects.set(0);
    zlibRects.set(0);
    cursorRects.set(0);
    desktopRects.set(0);
    refreshStatsLabels();
  }

  private void refreshStatsLabels() {
    statTotalLabel.setText(Long.toString(totalRects.get()));
    statRawLabel.setText(Long.toString(rawRects.get()));
    statHextileLabel.setText(Long.toString(hextileRects.get()));
    statCopyLabel.setText(Long.toString(copyRects.get()));
    statZlibLabel.setText(Long.toString(zlibRects.get()));
    statCursorLabel.setText(Long.toString(cursorRects.get()));
    statDesktopLabel.setText(Long.toString(desktopRects.get()));
  }

  private void updateZoomStatus() {
    if (vncPanel.isScaleToFit()) {
      zoomStatusLabel.setText("Fit");
    } else {
      zoomStatusLabel.setText(Math.round(vncPanel.getZoomFactor() * 100) + "%");
    }
  }

  private void toggleSidebar(boolean visible) {
    if (visible) {
      sidebarPanel.setVisible(true);
      splitPane.setDividerSize(5);
      splitPane.setDividerLocation(
          lastDividerLocation > 100 ? lastDividerLocation : frame.getWidth() - 360);
    } else {
      lastDividerLocation = splitPane.getDividerLocation();
      sidebarPanel.setVisible(false);
      splitPane.setDividerSize(0);
    }
    splitPane.revalidate();
  }

  private void toggleFullScreen(boolean enable) {
    GraphicsDevice gd = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
    if (gd.isFullScreenSupported()) {
      gd.setFullScreenWindow(enable ? frame : null);
    } else {
      frame.setExtendedState(enable ? JFrame.MAXIMIZED_BOTH : JFrame.NORMAL);
    }
  }

  private char[] resolvePasswordChars() {
    char[] entered = passwordField.getPassword();
    if (entered.length > 0) {
      return entered;
    }
    java.util.concurrent.atomic.AtomicReference<char[]> result =
        new java.util.concurrent.atomic.AtomicReference<>(new char[0]);
    try {
      SwingUtilities.invokeAndWait(() -> {
        JPasswordField field = new JPasswordField(20);
        int opt =
            javax.swing.JOptionPane.showConfirmDialog(
                frame,
                field,
                "VNC Password Required",
                javax.swing.JOptionPane.OK_CANCEL_OPTION,
                javax.swing.JOptionPane.PLAIN_MESSAGE);
        if (opt == javax.swing.JOptionPane.OK_OPTION) {
          result.set(field.getPassword());
        }
      });
    } catch (Exception ignored) {
      // return empty password
    }
    return result.get();
  }

  private void setStateBadge(String text, Color accent) {
    stateBadge.setText("  ● " + text + "  ");
    stateBadge.setForeground(accent);
  }

  private void showErrorDialog(VncException vnc) {
    if (errorDialogShowing || vnc == lastShownError) {
      return;
    }
    lastShownError = vnc;
    errorDialogShowing = true;
    try {
      String title = errorTitleFor(vnc);
      JDialog dialog = new JDialog(frame, title, true);
      dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
      dialog.setResizable(false);

      JPanel root = new JPanel(new BorderLayout(0, 12));
      root.setBackground(BG_SURFACE);
      root.setBorder(new EmptyBorder(16, 18, 14, 18));

      JPanel header = new JPanel(new BorderLayout(8, 0));
      header.setOpaque(false);
      JLabel titleLabel = new JLabel(title);
      titleLabel.setFont(SECTION_FONT);
      titleLabel.setForeground(ACCENT_DANGER);
      JLabel codeLabel = new JLabel(vnc.getErrorCode().name());
      codeLabel.setFont(UI_FONT_SMALL);
      codeLabel.setForeground(TEXT_MUTED);
      header.add(titleLabel, BorderLayout.WEST);
      header.add(codeLabel, BorderLayout.EAST);

      JTextArea messageArea = new JTextArea(vnc.getLocalizedMessage());
      messageArea.setEditable(false);
      messageArea.setLineWrap(true);
      messageArea.setWrapStyleWord(true);
      messageArea.setFont(UI_FONT);
      messageArea.setBackground(BG_CANVAS);
      messageArea.setForeground(TEXT_PRIMARY);
      messageArea.setBorder(
          BorderFactory.createCompoundBorder(
              BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true),
              new EmptyBorder(10, 12, 10, 12)));
      messageArea.setColumns(38);
      messageArea.setRows(3);

      JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
      footer.setOpaque(false);
      JButton okBtn = createAccentButton("OK", ACCENT_PRIMARY);
      okBtn.addActionListener(e -> dialog.dispose());
      footer.add(okBtn);

      root.add(header, BorderLayout.NORTH);
      root.add(messageArea, BorderLayout.CENTER);
      root.add(footer, BorderLayout.SOUTH);

      dialog.getRootPane().setDefaultButton(okBtn);
      dialog
          .getRootPane()
          .registerKeyboardAction(
              e -> dialog.dispose(),
              KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
              JComponent.WHEN_IN_FOCUSED_WINDOW);
      dialog.setContentPane(root);
      dialog.pack();
      dialog.setLocationRelativeTo(frame);
      dialog.setVisible(true);
    } finally {
      errorDialogShowing = false;
    }
  }

  private static String errorTitleFor(VncException ex) {
    if (ex instanceof AuthenticationException) {
      return "Authentication Error";
    }
    if (ex instanceof ConnectionException) {
      return "Connection Error";
    }
    if (ex instanceof ProtocolException) {
      return "Protocol Error";
    }
    return "VNC Error";
  }

  // --- Modern Dark Theme UI Helpers ---

  private static JScrollPane wrapScrollable(JPanel content) {
    JScrollPane scroll = new JScrollPane(content);
    scroll.setBorder(BorderFactory.createEmptyBorder());
    scroll.getViewport().setBackground(BG_SURFACE);
    scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
    scroll.getVerticalScrollBar().setUnitIncrement(16);
    return scroll;
  }

  private static JPanel createFormPanel() {
    JPanel p = new JPanel(new GridBagLayout());
    p.setBackground(BG_SURFACE);
    p.setBorder(new EmptyBorder(12, 14, 12, 14));
    return p;
  }

  private static GridBagConstraints formConstraints() {
    GridBagConstraints gc = new GridBagConstraints();
    gc.gridy = 0;
    gc.insets = new Insets(4, 0, 4, 0);
    gc.fill = GridBagConstraints.HORIZONTAL;
    gc.anchor = GridBagConstraints.WEST;
    return gc;
  }

  private static void addSectionHeader(JPanel panel, GridBagConstraints gc, String title) {
    JLabel label = new JLabel(title);
    label.setFont(SECTION_FONT);
    label.setForeground(ACCENT_PRIMARY);
    label.setBorder(
        BorderFactory.createCompoundBorder(
            new EmptyBorder(gc.gridy == 0 ? 0 : 12, 0, 4, 0),
            new MatteBorder(0, 0, 1, 0, BORDER_SUBTLE)));
    gc.gridx = 0;
    gc.gridwidth = 2;
    gc.weightx = 1.0;
    panel.add(label, gc);
    gc.gridy++;
  }

  private static void addLabeledRow(
      JPanel panel, GridBagConstraints gc, String labelText, JComponent field) {
    JLabel label = new JLabel(labelText);
    label.setFont(UI_FONT);
    label.setForeground(TEXT_MUTED);

    gc.gridx = 0;
    gc.gridwidth = 1;
    gc.weightx = 0.0;
    gc.insets = new Insets(4, 0, 4, 10);
    panel.add(label, gc);

    gc.gridx = 1;
    gc.weightx = 1.0;
    gc.insets = new Insets(4, 0, 4, 0);
    panel.add(field, gc);
    gc.gridy++;
  }

  private static JLabel addInfoRow(JPanel panel, GridBagConstraints gc, String labelText) {
    JLabel value = new JLabel("—");
    value.setFont(UI_FONT_SMALL);
    value.setForeground(TEXT_PRIMARY);
    value.setHorizontalAlignment(SwingConstants.RIGHT);
    value.setMinimumSize(new Dimension(0, 18));
    value.setPreferredSize(new Dimension(180, 18));
    value.setMaximumSize(new Dimension(220, 18));
    addLabeledRow(panel, gc, labelText, value);
    return value;
  }

  private static void addFullRow(JPanel panel, GridBagConstraints gc, JComponent comp) {
    gc.gridx = 0;
    gc.gridwidth = 2;
    gc.weightx = 1.0;
    gc.insets = new Insets(3, 0, 3, 0);
    panel.add(comp, gc);
    gc.gridy++;
  }

  private static void addVerticalGlue(JPanel panel, GridBagConstraints gc) {
    gc.gridx = 0;
    gc.gridwidth = 2;
    gc.weighty = 1.0;
    gc.fill = GridBagConstraints.BOTH;
    JPanel spacer = new JPanel();
    spacer.setOpaque(false);
    spacer.setLayout(new BoxLayout(spacer, BoxLayout.Y_AXIS));
    panel.add(spacer, gc);
  }

  private static JTextField createTextField(String text) {
    JTextField field = new JTextField(text);
    styleTextField(field);
    return field;
  }

  private static void styleTextField(JTextField field) {
    field.setFont(UI_FONT);
    field.setBackground(BG_INPUT);
    field.setForeground(TEXT_PRIMARY);
    field.setCaretColor(TEXT_PRIMARY);
    field.setBorder(
        BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true), new EmptyBorder(5, 8, 5, 8)));
  }

  private static JSpinner createSpinner(int value, int min, int max, int step) {
    JSpinner spinner = new JSpinner(new SpinnerNumberModel(value, min, max, step));
    spinner.setFont(UI_FONT);
    JComponent editor = spinner.getEditor();
    if (editor instanceof JSpinner.DefaultEditor de) {
      de.getTextField().setBackground(BG_INPUT);
      de.getTextField().setForeground(TEXT_PRIMARY);
      de.getTextField().setCaretColor(TEXT_PRIMARY);
      de.getTextField().setFont(UI_FONT);
    }
    return spinner;
  }

  private static <T> JComboBox<T> createComboBox(T[] items) {
    JComboBox<T> combo = new JComboBox<>(items);
    combo.setFont(UI_FONT);
    combo.setBackground(BG_INPUT);
    combo.setForeground(TEXT_PRIMARY);
    return combo;
  }

  private static JCheckBox createCheckBox(String text, boolean selected) {
    JCheckBox cb = new JCheckBox(text, selected);
    cb.setFont(UI_FONT);
    cb.setOpaque(false);
    cb.setForeground(TEXT_PRIMARY);
    cb.setFocusPainted(false);
    return cb;
  }

  private static JButton createAccentButton(String text, Color bg) {
    JButton btn = new JButton(text);
    btn.setFont(UI_FONT_BOLD);
    btn.setBackground(bg);
    btn.setForeground(Color.WHITE);
    btn.setFocusPainted(false);
    btn.setBorder(new EmptyBorder(6, 14, 6, 14));
    return btn;
  }

  private static JButton createSecondaryButton(String text) {
    JButton btn = new JButton(text);
    btn.setFont(UI_FONT_SMALL);
    btn.setBackground(BG_CANVAS);
    btn.setForeground(TEXT_PRIMARY);
    btn.setFocusPainted(false);
    btn.setBorder(
        BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true), new EmptyBorder(5, 10, 5, 10)));
    return btn;
  }

  private static JToggleButton createToggleButton(String text, boolean selected) {
    JToggleButton btn = new JToggleButton(text, selected);
    btn.setFont(UI_FONT_SMALL);
    btn.setBackground(BG_CANVAS);
    btn.setForeground(TEXT_PRIMARY);
    btn.setFocusPainted(false);
    btn.setBorder(
        BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true), new EmptyBorder(5, 10, 5, 10)));
    return btn;
  }

  private static void installModernDarkTheme() {
    try {
      for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
        if ("Nimbus".equals(info.getName())) {
          UIManager.setLookAndFeel(info.getClassName());
          break;
        }
      }
      UIManager.put("control", BG_SURFACE);
      UIManager.put("info", BG_SURFACE);
      UIManager.put("nimbusBase", BG_CANVAS);
      UIManager.put("nimbusAlertYellow", ACCENT_WARNING);
      UIManager.put("nimbusDisabledText", TEXT_MUTED);
      UIManager.put("nimbusFocus", ACCENT_PRIMARY);
      UIManager.put("nimbusGreen", ACCENT_SUCCESS);
      UIManager.put("nimbusInfoBlue", ACCENT_PRIMARY);
      UIManager.put("nimbusLightBackground", BG_INPUT);
      UIManager.put("nimbusOrange", ACCENT_WARNING);
      UIManager.put("nimbusRed", ACCENT_DANGER);
      UIManager.put("nimbusSelectedText", Color.WHITE);
      UIManager.put("nimbusSelectionBackground", ACCENT_PRIMARY);
      UIManager.put("text", TEXT_PRIMARY);
      UIManager.put("TabbedPane.background", BG_SURFACE);
      UIManager.put("TabbedPane.foreground", TEXT_PRIMARY);
      UIManager.put("ScrollPane.background", BG_SURFACE);
      UIManager.put("Viewport.background", BG_SURFACE);
      UIManager.put("defaultFont", UI_FONT);
    } catch (Exception ignored) {
    }
  }

  public static LaunchDefaults loadDefaults(Path envLocalPath, Map<String, String> env) {
    Map<String, String> merged = new HashMap<>();
    if (envLocalPath != null && Files.isRegularFile(envLocalPath)) {
      try {
        for (String rawLine : Files.readAllLines(envLocalPath, StandardCharsets.UTF_8)) {
          String line = rawLine.trim();
          if (line.isEmpty() || line.startsWith("#")) {
            continue;
          }
          int eq = line.indexOf('=');
          if (eq <= 0) {
            continue;
          }
          String key = line.substring(0, eq).trim();
          String val = line.substring(eq + 1).trim();
          if (val.length() >= 2
              && ((val.startsWith("\"") && val.endsWith("\""))
                  || (val.startsWith("'") && val.endsWith("'")))) {
            val = val.substring(1, val.length() - 1);
          }
          merged.put(key, val);
        }
      } catch (IOException ignored) {
      }
    }
    if (env != null) {
      for (String k :
          List.of("VNC_HOST", "VNC_PORT", "VNC_PASSWORD", "VNC_SSL", "VNC_TARGET_FPS")) {
        String v = env.get(k);
        if (v != null) {
          merged.put(k, v);
        }
      }
    }
    String host = merged.getOrDefault("VNC_HOST", "127.0.0.1");
    if (host.isBlank()) {
      host = "127.0.0.1";
    }
    int port = parseIntOrDefault(merged.get("VNC_PORT"), ProtocolConfiguration.DEFAULT_PORT);
    String password = merged.getOrDefault("VNC_PASSWORD", "");
    boolean ssl = Boolean.parseBoolean(merged.getOrDefault("VNC_SSL", "false"));
    int fps = parseIntOrDefault(merged.get("VNC_TARGET_FPS"), 0);
    return new LaunchDefaults(host, port, password, ssl, Math.max(0, fps));
  }

  private static int parseIntOrDefault(String s, int fallback) {
    if (s == null || s.isBlank()) {
      return fallback;
    }
    try {
      return Integer.parseInt(s.trim());
    } catch (NumberFormatException e) {
      return fallback;
    }
  }

  public static void main(String[] args) {
    LaunchDefaults defaults = loadDefaults(Path.of(".env.local"), System.getenv());
    SwingUtilities.invokeLater(() -> {
      installModernDarkTheme();
      new SwingVncApp(defaults);
    });
  }
}
