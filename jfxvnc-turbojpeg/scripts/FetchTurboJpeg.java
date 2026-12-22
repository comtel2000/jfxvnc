import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Downloads official libjpeg-turbo 3.2.2 release binaries, verifies their SHA-256 checksums, and
 * extracts the shared libraries into JNA resource layout under {@code target/native-resources/}:
 *
 * <ul>
 *   <li>{@code win32-x86-64/turbojpeg.dll}
 *   <li>{@code win32-aarch64/turbojpeg.dll}
 *   <li>{@code linux-x86-64/libturbojpeg.so}
 *   <li>{@code linux-aarch64/libturbojpeg.so}
 *   <li>{@code darwin/libturbojpeg.dylib} (universal x86_64 + arm64)
 * </ul>
 *
 * <p>Requires Java 21+ and {@code 7z} on {@code PATH}. Downloaded archives are cached in {@code
 * ~/.cache/jfxvnc-turbojpeg/3.2.2} to keep repeated builds fast.
 */
public class FetchTurboJpeg {

  private static final String VERSION = "3.2.2";
  private static final String BASE_URL =
      "https://github.com/libjpeg-turbo/libjpeg-turbo/releases/download/" + VERSION + "/";

  record Archive(String filename, String sha256) {}

  private static final Archive WIN_X64 =
      new Archive(
          "libjpeg-turbo-" + VERSION + "-vc-x64.exe",
          "840e57bcadd672694fdd7e5c1dee92b46a388a5c07d86cdd7189353ed1f4d702");
  private static final Archive WIN_ARM64 =
      new Archive(
          "libjpeg-turbo-" + VERSION + "-vc-arm64.exe",
          "7b9d076f665a59e52d5be283f231e7364937e2cc343f9e9fa4579bed833fdd7e");
  private static final Archive LINUX_X64 =
      new Archive(
          "libjpeg-turbo-official_" + VERSION + "_amd64.deb",
          "40922c3c597c204626dda0dc853c30950e8df28611389a5211e475482d82ff5b");
  private static final Archive LINUX_ARM64 =
      new Archive(
          "libjpeg-turbo-official_" + VERSION + "_arm64.deb",
          "64679978a31bdcac82adbcec601b82fbd4ca1c02608b95b030489e90b8420b3e");
  private static final Archive MACOS_UNIVERSAL =
      new Archive(
          "libjpeg-turbo-" + VERSION + ".dmg",
          "e5b131d22a9efc6c7460086d85844376c5c923576ed512b51848ee1c1639ea6c");

  public static void main(String[] args) throws Exception {
    Path outDir =
        args.length > 0
            ? Path.of(args[0]).toAbsolutePath()
            : Path.of("jfxvnc-turbojpeg", "target", "native-resources").toAbsolutePath();
    Path cacheDir =
        Path.of(System.getProperty("user.home"), ".cache", "jfxvnc-turbojpeg", VERSION);
    Files.createDirectories(cacheDir);
    Files.createDirectories(outDir);

    HttpClient http =
        HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(30))
            .build();

    Path workDir = Files.createTempDirectory("jfxvnc-turbojpeg-extract-");
    try {
      extractWindows(http, cacheDir, workDir, WIN_X64, outDir.resolve("win32-x86-64/turbojpeg.dll"));
      extractWindows(
          http, cacheDir, workDir, WIN_ARM64, outDir.resolve("win32-aarch64/turbojpeg.dll"));
      extractLinux(
          http, cacheDir, workDir, LINUX_X64, outDir.resolve("linux-x86-64/libturbojpeg.so"));
      extractLinux(
          http, cacheDir, workDir, LINUX_ARM64, outDir.resolve("linux-aarch64/libturbojpeg.so"));
      extractMacOs(
          http, cacheDir, workDir, MACOS_UNIVERSAL, outDir.resolve("darwin/libturbojpeg.dylib"));
    } finally {
      deleteRecursive(workDir);
    }

    System.out.println("Bundled libjpeg-turbo " + VERSION + " natives into " + outDir);
  }

  private static void extractWindows(
      HttpClient http, Path cacheDir, Path workDir, Archive archive, Path dest) throws Exception {
    if (Files.exists(dest) && Files.size(dest) > 0) {
      return;
    }
    Path file = downloadAndVerify(http, cacheDir, archive);
    Path tmp = Files.createTempDirectory(workDir, "win-");
    run7z(List.of("e", "-y", file.toString(), "bin/turbojpeg.dll", "-o" + tmp));
    copyToDest(tmp.resolve("turbojpeg.dll"), dest);
  }

  private static void extractLinux(
      HttpClient http, Path cacheDir, Path workDir, Archive archive, Path dest) throws Exception {
    if (Files.exists(dest) && Files.size(dest) > 0) {
      return;
    }
    Path file = downloadAndVerify(http, cacheDir, archive);
    Path tmp = Files.createTempDirectory(workDir, "deb-");
    run7z(List.of("x", "-y", file.toString(), "-o" + tmp));
    Path dataTarXz = tmp.resolve("data.tar.xz");
    Path dataTar = tmp.resolve("data.tar");
    if (Files.exists(dataTarXz)) {
      run7z(List.of("x", "-y", dataTarXz.toString(), "-o" + tmp));
    }
    Path extracted = Files.createTempDirectory(workDir, "deb-so-");
    run7z(List.of("e", "-y", "-r", dataTar.toString(), "libturbojpeg.so.0.*", "-o" + extracted));
    Path soFile = findFirstFile(extracted, "libturbojpeg.so.0.");
    copyToDest(soFile, dest);
  }

  private static void extractMacOs(
      HttpClient http, Path cacheDir, Path workDir, Archive archive, Path dest) throws Exception {
    if (Files.exists(dest) && Files.size(dest) > 0) {
      return;
    }
    Path file = downloadAndVerify(http, cacheDir, archive);
    Path tmp = Files.createTempDirectory(workDir, "mac-");
    run7z(List.of("e", "-y", "-r", file.toString(), "libjpeg-turbo.pkg", "-o" + tmp));
    Path pkg = tmp.resolve("libjpeg-turbo.pkg");
    Path pkgDir = Files.createTempDirectory(workDir, "mac-pkg-");
    run7z(List.of("x", "-y", pkg.toString(), "-o" + pkgDir));
    Path payload = pkgDir.resolve("libjpeg-turbo.pkg").resolve("Payload");
    Path payDir = Files.createTempDirectory(workDir, "mac-pay-");
    run7z(List.of("x", "-y", payload.toString(), "-o" + payDir));
    Path payloadCpio = payDir.resolve("Payload~");
    Path dylibDir = Files.createTempDirectory(workDir, "mac-dylib-");
    run7z(
        List.of("e", "-y", "-r", payloadCpio.toString(), "libturbojpeg.0.*.dylib", "-o" + dylibDir));
    Path dylib = findFirstFile(dylibDir, "libturbojpeg.0.");
    copyToDest(dylib, dest);
  }

  private static Path downloadAndVerify(HttpClient http, Path cacheDir, Archive archive)
      throws Exception {
    Path target = cacheDir.resolve(archive.filename());
    if (Files.exists(target)) {
      if (sha256(target).equalsIgnoreCase(archive.sha256())) {
        return target;
      }
      Files.deleteIfExists(target);
    }
    URI uri = URI.create(BASE_URL + archive.filename());
    System.out.println("Downloading " + uri + " ...");
    Path part = cacheDir.resolve(archive.filename() + ".part");
    HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofMinutes(3)).GET().build();
    HttpResponse<Path> resp = http.send(req, HttpResponse.BodyHandlers.ofFile(part));
    if (resp.statusCode() != 200) {
      Files.deleteIfExists(part);
      throw new IOException("HTTP " + resp.statusCode() + " downloading " + uri);
    }
    String actual = sha256(part);
    if (!actual.equalsIgnoreCase(archive.sha256())) {
      Files.deleteIfExists(part);
      throw new IOException(
          "SHA-256 mismatch for "
              + archive.filename()
              + ": expected "
              + archive.sha256()
              + " but got "
              + actual);
    }
    Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
    return target;
  }

  private static void run7z(List<String> args) throws Exception {
    List<String> cmd = new java.util.ArrayList<>(args.size() + 1);
    cmd.add("7z");
    cmd.addAll(args);
    Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
    String output = new String(p.getInputStream().readAllBytes());
    int rc = p.waitFor();
    if (rc != 0) {
      throw new IOException("7z failed (exit " + rc + "): " + cmd + "\n" + output);
    }
  }

  private static Path findFirstFile(Path dir, String prefix) throws IOException {
    try (var stream = Files.list(dir)) {
      return stream
          .filter(Files::isRegularFile)
          .filter(p -> p.getFileName().toString().startsWith(prefix))
          .findFirst()
          .orElseThrow(
              () -> new IOException("No file starting with '" + prefix + "' found in " + dir));
    }
  }

  private static void copyToDest(Path src, Path dest) throws IOException {
    Files.createDirectories(dest.getParent());
    Files.copy(src, dest, StandardCopyOption.REPLACE_EXISTING);
    System.out.printf(
        Locale.ROOT, "  -> %s (%d KB)%n", dest.getFileName(), Files.size(dest) / 1024);
  }

  private static String sha256(Path file) throws Exception {
    MessageDigest md = MessageDigest.getInstance("SHA-256");
    byte[] buf = new byte[65536];
    try (InputStream in = Files.newInputStream(file)) {
      int n;
      while ((n = in.read(buf)) != -1) {
        md.update(buf, 0, n);
      }
    }
    return HexFormat.of().formatHex(md.digest());
  }

  private static void deleteRecursive(Path path) {
    if (!Files.exists(path)) {
      return;
    }
    try (var stream = Files.walk(path)) {
      stream
          .sorted(java.util.Comparator.reverseOrder())
          .forEach(
              p -> {
                try {
                  Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
              });
    } catch (IOException ignored) {
    }
  }
}
