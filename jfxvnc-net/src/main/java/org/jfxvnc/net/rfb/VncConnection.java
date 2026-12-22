package org.jfxvnc.net.rfb;

import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.WriteBufferWaterMark;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.jfxvnc.net.rfb.codec.ProtocolInitializer;
import org.jfxvnc.net.rfb.exception.ConnectionException;
import org.jfxvnc.net.rfb.exception.VncErrorCode;
import org.jfxvnc.net.rfb.exception.VncException;
import org.jfxvnc.net.rfb.render.DefaultProtocolConfiguration;
import org.jfxvnc.net.rfb.render.ProtocolConfiguration;
import org.jfxvnc.net.rfb.render.RenderProtocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VncConnection implements AutoCloseable {

  private static final Logger logger = LoggerFactory.getLogger(VncConnection.class);

  private static final int DEF_CONNECT_PORT = ProtocolConfiguration.DEFAULT_PORT;
  private static final int DEF_LISTENING_PORT = ProtocolConfiguration.DEFAULT_LISTENING_PORT;

  private final ProtocolConfiguration config;

  private final AtomicBoolean connected = new AtomicBoolean(false);
  private final AtomicBoolean connecting = new AtomicBoolean(false);

  private final List<Consumer<Boolean>> connectedListeners = new CopyOnWriteArrayList<>();
  private final List<Consumer<Boolean>> connectingListeners = new CopyOnWriteArrayList<>();
  private final List<Consumer<Throwable>> faultListeners = new CopyOnWriteArrayList<>();

  private final ThreadFactory executor;

  private EventLoopGroup workerGroup;
  private EventLoopGroup bossGroup;

  private RenderProtocol render;

  public VncConnection() {
    this(r -> {
      Thread t = new Thread(r);
      t.setName("vnc-connection-" + t.threadId());
      t.setDaemon(true);
      return t;
    });
  }

  public VncConnection(ThreadFactory executor) {
    this(executor, new DefaultProtocolConfiguration());
  }

  public VncConnection(ThreadFactory executor, ProtocolConfiguration config) {
    this.executor = Objects.requireNonNull(executor, "executor must not be null");
    this.config = Objects.requireNonNull(config, "config must not be null");
  }

  public ProtocolConfiguration getConfiguration() {
    return this.config;
  }

  public void setRenderProtocol(RenderProtocol render) {
    this.render = Objects.requireNonNull(render, "render must not be null");
  }

  protected RenderProtocol getRenderProtocol() {
    return this.render;
  }

  /**
   * Creates the Netty {@link ChannelHandler} (typically a {@link ProtocolInitializer}) attached to
   * client and listening channels. Subclasses may override this hook to inject custom pipeline
   * handlers (for example, SOCKS/HTTP proxy handlers) ahead of the RFB protocol initializer.
   */
  protected ChannelHandler initHandler() {
    return new ProtocolInitializer(render, config);
  }

  public void addConnectedListener(Consumer<Boolean> listener) {
    connectedListeners.add(Objects.requireNonNull(listener));
  }

  public void removeConnectedListener(Consumer<Boolean> listener) {
    connectedListeners.remove(listener);
  }

  public void addConnectingListener(Consumer<Boolean> listener) {
    connectingListeners.add(Objects.requireNonNull(listener));
  }

  public void removeConnectingListener(Consumer<Boolean> listener) {
    connectingListeners.remove(listener);
  }

  public void addFaultListener(Consumer<Throwable> listener) {
    faultListeners.add(Objects.requireNonNull(listener));
  }

  public void removeFaultListener(Consumer<Throwable> listener) {
    faultListeners.remove(listener);
  }

  private void setConnected(boolean value) {
    if (connected.getAndSet(value) != value) {
      for (Consumer<Boolean> listener : connectedListeners) {
        listener.accept(value);
      }
    }
  }

  private void setConnecting(boolean value) {
    if (connecting.getAndSet(value) != value) {
      for (Consumer<Boolean> listener : connectingListeners) {
        listener.accept(value);
      }
    }
  }

  private void fireFault(Throwable cause) {
    if (cause == null) {
      return;
    }
    for (Consumer<Throwable> listener : faultListeners) {
      listener.accept(cause);
    }
  }

  public CompletableFuture<VncConnection> connect() {
    shutdown();
    CompletableFuture<VncConnection> future = new CompletableFuture<>();

    workerGroup = new NioEventLoopGroup(1, executor);

    setConnecting(true);

    String host = config.getHost();
    int port = config.getPort() > 0 ? config.getPort() : DEF_CONNECT_PORT;

    Bootstrap b = new Bootstrap();
    b.group(workerGroup);
    b.channel(NioSocketChannel.class);
    b.option(ChannelOption.SO_KEEPALIVE, true);
    b.option(ChannelOption.TCP_NODELAY, true);
    b.option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 5000);
    b.option(ChannelOption.WRITE_BUFFER_WATER_MARK, new WriteBufferWaterMark(32 * 1024, 64 * 1024));

    b.handler(initHandler());

    logger.debug("try to connect to {}:{}", host, port);
    b.connect(host, port)
        .addListener((ChannelFuture in) -> {
          setConnecting(false);
          setConnected(in.isSuccess());
          if (!in.isSuccess()) {
            VncException ex = VncException.from(in.cause(), host, port);
            fireFault(ex);
            future.completeExceptionally(ex);
            return;
          }
          future.complete(this);
        });

    return future;
  }

  public CompletableFuture<VncConnection> startListeningMode() {
    shutdown();
    CompletableFuture<VncConnection> future = new CompletableFuture<>();
    setConnected(true);

    bossGroup = new NioEventLoopGroup(1, executor);
    workerGroup = new NioEventLoopGroup(1, executor);

    ServerBootstrap b = new ServerBootstrap();
    b.group(bossGroup, workerGroup)
        .channel(NioServerSocketChannel.class)
        .option(ChannelOption.SO_BACKLOG, 100);

    b.childHandler(initHandler());
    int port = config.getListeningPort() > 0 ? config.getListeningPort() : DEF_LISTENING_PORT;

    b.bind(port)
        .addListener((ChannelFuture in) -> {
          logger.debug("wait for incoming connection request on port: {}..", port);
          setConnected(in.isSuccess());
          if (!in.isSuccess()) {
            setConnecting(false);
            setConnected(false);
            VncException ex =
                new ConnectionException(VncErrorCode.LISTENING_FAILED, in.cause(), port);
            fireFault(ex);
            future.completeExceptionally(ex);
            return;
          }
          future.complete(this);
        });

    return future;
  }

  private void shutdown() {
    if (workerGroup != null && !workerGroup.isShuttingDown()) {
      workerGroup.shutdownGracefully(100, 1000, TimeUnit.MILLISECONDS);
    }
    if (bossGroup != null && !bossGroup.isShuttingDown()) {
      bossGroup.shutdownGracefully(100, 1000, TimeUnit.MILLISECONDS);
    }
  }

  public CompletableFuture<VncConnection> disconnect() {
    if (!isConnected() && !isConnecting()) {
      return CompletableFuture.completedFuture(this);
    }
    setConnecting(false);
    setConnected(false);
    return CompletableFuture.supplyAsync(() -> {
      shutdown();
      return this;
    });
  }

  @Override
  public void close() {
    setConnecting(false);
    setConnected(false);
    shutdown();
  }

  public boolean isConnected() {
    return connected.get();
  }

  public boolean isConnecting() {
    return connecting.get();
  }
}
