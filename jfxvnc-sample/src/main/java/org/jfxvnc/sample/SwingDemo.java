package org.jfxvnc.sample;

import java.awt.Color;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import javax.swing.JComponent;
import javax.swing.JDesktopPane;
import javax.swing.JFrame;
import javax.swing.JInternalFrame;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.event.InternalFrameEvent;
import javax.swing.event.InternalFrameListener;
import org.jfxvnc.net.rfb.codec.PixelFormat;
import org.jfxvnc.net.rfb.codec.encoder.InputEventListener;
import org.jfxvnc.net.rfb.codec.security.SecurityType;
import org.jfxvnc.net.rfb.exception.VncException;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;
import org.jfxvnc.swing.control.VncPanel;
import org.jfxvnc.swing.service.VncRenderService;

public class SwingDemo implements InternalFrameListener {

  private static final String IP = System.getenv().getOrDefault("VNC_HOST", "127.0.0.1");
  private static final int PORT =
      Integer.parseInt(System.getenv().getOrDefault("VNC_PORT", "5900"));
  private static final String PWD = System.getenv().getOrDefault("VNC_PASSWORD", "");

  private final JFrame frame;
  private VncRenderService vncService;
  private JInternalFrame iframe;
  private VncPanel vncView;

  public SwingDemo(boolean singleFrame) {
    frame = new JFrame("JFX VNC Swing Demo");
    frame.setSize(900, 700);
    frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
    KeyboardFocusManager manager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
    manager.addKeyEventDispatcher(new KeyDispatcher());

    if (singleFrame) {
      frame.setContentPane(new JScrollPane(createVncView()));
      frame.setBackground(Color.GRAY);
      frame.setVisible(true);
      return;
    }

    JDesktopPane pane = new JDesktopPane();
    frame.setContentPane(pane);

    iframe = new JInternalFrame("VNC", true, true, true, true);
    iframe.setSize(850, 650);
    iframe.setOpaque(false);
    iframe.addInternalFrameListener(this);
    iframe.setContentPane(new JScrollPane(createVncView()));
    pane.add(iframe);
    frame.setVisible(true);
    iframe.setVisible(true);
  }

  private JComponent createVncView() {
    vncService = new VncRenderService();
    vncView = new VncPanel();
    vncService.setEventConsumer(vncView);
    vncService.addPropertyChangeListener(
        VncRenderService.PROP_INPUT_EVENT_LISTENER,
        evt -> {
          if (evt.getNewValue() instanceof InputEventListener listener) {
            vncView.registerInputEventListener(listener);
          }
        });
    vncService.addPropertyChangeListener(
        VncRenderService.PROP_EXCEPTION_CAUGHT,
        evt -> {
          if (evt.getNewValue() instanceof Throwable th) {
            VncException vnc = VncException.from(th);
            SwingUtilities.invokeLater(() ->
                JOptionPane.showMessageDialog(
                    frame,
                    vnc.getLocalizedMessage(),
                    "VNC Error (" + vnc.getErrorCode().name() + ")",
                    JOptionPane.ERROR_MESSAGE));
          }
        });
    return vncView;
  }

  @Override
  public void internalFrameIconified(InternalFrameEvent e) {
    disconnect();
  }

  @Override
  public void internalFrameDeiconified(InternalFrameEvent e) {
    connect();
  }

  @Override
  public void internalFrameOpened(InternalFrameEvent e) {
    System.err.println("opened");
  }

  @Override
  public void internalFrameClosing(InternalFrameEvent e) {}

  @Override
  public void internalFrameClosed(InternalFrameEvent e) {
    disconnect();
  }

  @Override
  public void internalFrameActivated(InternalFrameEvent e) {}

  @Override
  public void internalFrameDeactivated(InternalFrameEvent e) {}

  private void disconnect() {
    if (vncService != null) {
      System.err.println("disconnecting..");
      vncView.setEnabled(false);
      vncService.disconnect();
    }
  }

  class KeyDispatcher implements KeyEventDispatcher {
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
      if (e.getID() == KeyEvent.KEY_TYPED) {
        if (e.getKeyChar() == 'c') {
          connect();
        }
        if (e.getKeyChar() == 'd') {
          disconnect();
        }
      }
      return false;
    }
  }

  private void connect() {
    if (vncService == null) {
      throw new IllegalStateException("service not initialized");
    }
    ProtocolConfiguration prop = vncService.getConfiguration();
    prop.setHost(IP);
    prop.setPort(PORT);
    prop.setClientPixelFormat(PixelFormat.RGB_888);
    prop.setRawEnc(true);
    prop.setHextileEnc(true);
    prop.setRreEnc(true);
    prop.setZrleEnc(true);
    prop.setSecurity(PWD != null && !PWD.isEmpty() ? SecurityType.AUTO : SecurityType.NONE);
    prop.setPasswordProvider(() -> PWD != null ? PWD.toCharArray() : new char[0]);
    vncView.setEnabled(true);
    vncService.connect();
  }

  public static void main(String[] args) throws Exception {
    UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
    System.err.printf("Target: %s:%d%n", IP, PORT);
    System.err.println("connect:\tpress 'c' key");
    System.err.println("disconnect:\tpress 'd' key");
    SwingUtilities.invokeLater(() -> new SwingDemo(true));
  }
}
