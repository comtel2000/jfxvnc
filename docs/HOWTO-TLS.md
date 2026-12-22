# TLS & Certificate Verification Guide

JFX VNC supports TLS encryption through `TlsContextSupport` for:

- **Direct SSL/TLS** (`config.setSsl(true)`)
- **VeNCrypt (`19`)** TLS and X.509 sub-types (`TLS_NONE`, `TLS_VNC`, `TLS_PLAIN`, `X509_NONE`, `X509_VNC`, `X509_PLAIN`)
- **Standalone RFB `TLS` (`18`)** (used by Vino / GNOME and similar servers)

By default, certificate verification is **disabled** (`verifyTlsCertificate = false`) so connections to VNC servers with self-signed certificates continue to work out of the box.

## 1. Verify Using the System / JDK CA Trust Store

```java
ProtocolConfiguration config = connection.getConfiguration();
config.setHost("vnc.example.com");
config.setPort(5900);
config.setSecurity(SecurityType.AUTO); // or VeNCrypt / TLS
config.setVerifyTlsCertificate(true);
```

When enabled, Netty builds the client `SslContext` using the JVM's default trust store (`cacerts`). Connections to servers with untrusted or self-signed certificates fail with `SSLHandshakeException`.

## 2. Verify Using a Custom CA or Pinned Server Certificate

If your VNC server uses an internal CA or a self-signed certificate, supply a custom `TrustManagerFactory`. When set, it takes precedence over `verifyTlsCertificate`.

### From a `.jks` / `.p12` Truststore

```java
KeyStore trustStore = KeyStore.getInstance(KeyStore.getDefaultType());
try (InputStream in = Files.newInputStream(Path.of("server-ca.p12"))) {
  trustStore.load(in, "changeit".toCharArray());
}

TrustManagerFactory tmf =
    TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
tmf.init(trustStore);

config.setVerifyTlsCertificate(true);
config.setTrustManagerFactory(tmf);
```

### From a PEM Certificate File

```java
CertificateFactory cf = CertificateFactory.getInstance("X.509");
X509Certificate cert;
try (InputStream in = Files.newInputStream(Path.of("server.pem"))) {
  cert = (X509Certificate) cf.generateCertificate(in);
}

KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
ks.load(null, null);
ks.setCertificateEntry("vnc-server", cert);

TrustManagerFactory tmf =
    TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
tmf.init(ks);

config.setVerifyTlsCertificate(true);
config.setTrustManagerFactory(tmf);
```

## 3. How to Test TLS Verification

### Automated Loopback Test

Run `RfbProtoAdditionsTest#tlsLoopbackHandshakeEnforcesCertificateVerification`, which starts a local Netty TLS server with a self-signed certificate on `127.0.0.1:0` and asserts:

1. `verifyTlsCertificate = true` (default CA store) rejects the self-signed certificate with `SSLHandshakeException`.
2. A custom `TrustManagerFactory` trusting that certificate succeeds.
3. `verifyTlsCertificate = false` (default) accepts the self-signed certificate.

```shell
mvn -pl jfxvnc-net test -Dtest=RfbProtoAdditionsTest#tlsLoopbackHandshakeEnforcesCertificateVerification
```

### Inspecting a Live Server Certificate

For direct TLS connections (stunnel / TLS wrapper), inspect the certificate with OpenSSL:

```shell
openssl s_client -connect <host>:<port> -servername <host>
```

> **Note:** For `VeNCrypt` (`19`) and standalone RFB `TLS` (`18`), TLS starts *after* the plaintext RFB version and security-type negotiation, so `openssl s_client` will not complete the handshake on those ports. Test them directly with `jfxvnc` or a VNC client.

## Current Limitations

- `TlsContextSupport` validates the **certificate trust chain** against the configured trust store. Strict **hostname verification** (`SSLParameters.setEndpointIdentificationAlgorithm("HTTPS")`) is not enabled by default.
