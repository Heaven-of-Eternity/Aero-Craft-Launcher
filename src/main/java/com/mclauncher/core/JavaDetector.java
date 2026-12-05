package com.mclauncher.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Java 自动检测与校验（借鉴 PCL 的 Java 实跑校验策略）。
 * <p>
 * 扫描常见 JDK 安装目录，并对每个候选<b>真实运行 {@code java -version}</b>
 * （带超时）解析版本号，识别 64 位 / JRE vs JDK；结果按路径缓存。
 * 推荐策略：优先 21（Minecraft 现代版本要求），否则取最高版本。
 */
public final class JavaDetector {

    /** 实跑校验结果（path 已解析） */
    public record JavaInfo(String path, int majorVersion,
                           boolean is64Bit, boolean isJdk) {
        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder("Java ");
            sb.append(majorVersion > 0 ? majorVersion : "?");
            if (is64Bit) {
                sb.append(" 64-bit");
            }
            if (majorVersion > 0) {
                sb.append(isJdk ? " JDK" : " JRE");
            }
            sb.append("  (").append(path).append(")");
            return sb.toString();
        }
    }

    private static final List<String> COMMON_ROOTS = List.of(
            "C:\\Program Files\\Java",
            "C:\\Program Files\\Zulu",
            "C:\\Program Files\\Eclipse Adoptium",
            "C:\\Program Files\\Microsoft",
            "C:\\Program Files\\Amazon Corretto",
            "C:\\Program Files\\BellSoft",
            "C:\\Program Files\\AdoptOpenJDK"
    );

    /** 版本行：openjdk version "21.0.4" 2024-… / java version "1.8.0_392" / openjdk 17.0.9 … */
    private static final Pattern VERSION_PATTERN =
            Pattern.compile("(?:\"|^)(\\d+)(?:\\.(\\d+))?(?:\\.\\d+)*");
    private static final Pattern BIT_PATTERN = Pattern.compile("64-Bit", Pattern.CASE_INSENSITIVE);

    /** 实跑超时（秒） */
    private static final int PROBE_TIMEOUT_SECONDS = 4;
    /** 校验结果缓存（按 java.exe 绝对路径） */
    private static final ConcurrentMap<String, JavaInfo> CACHE = new ConcurrentHashMap<>();

    private JavaDetector() {
    }

    /** 扫描全部可用 JDK（按版本从高到低；实跑校验失败时回退 release 文件解析） */
    public static List<JavaInfo> detectAll() {
        List<JavaInfo> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        String javaHome = System.getenv("JAVA_HOME");
        if (javaHome != null && !javaHome.isBlank()) {
            addCandidate(result, seen, Path.of(javaHome));
        }
        for (String root : COMMON_ROOTS) {
            Path dir = Path.of(root);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (var stream = Files.list(dir)) {
                stream.filter(Files::isDirectory)
                        .forEach(d -> addCandidate(result, seen, d));
            } catch (IOException ignored) {
            }
        }
        addProgramFiles(result, seen);
        addMinecraftRuntimes(result, seen);
        addFromPath(result, seen);
        addFromRegistry(result, seen);
        scanKnownLauncherRuntimes(result, seen);
        scanOtherDrives(result, seen);
        result.sort(Comparator.comparingInt(JavaInfo::majorVersion).reversed());
        try {
            com.mclauncher.AuditLog.write("java", "detected=" + result.size()
                    + " " + result.stream().map(JavaInfo::path).toList());
        } catch (Exception ignored) {
        }
        return result;
    }

    /** PCL / HMCL 的 Java 下载目录、各启动器自带运行时 */
    private static void scanKnownLauncherRuntimes(List<JavaInfo> result, Set<String> seen) {
        String appData = System.getenv("APPDATA");
        String localAppData = System.getenv("LOCALAPPDATA");
        String userHome = System.getProperty("user.home");
        String pf86 = System.getenv("ProgramFiles(x86)");
        java.util.List<java.nio.file.Path> roots = new java.util.ArrayList<>();
        if (appData != null) {
            roots.add(java.nio.file.Path.of(appData, ".minecraft", "runtime"));
            roots.add(java.nio.file.Path.of(appData, ".hmcl", "java"));
            roots.add(java.nio.file.Path.of(appData, ".hmcl"));
            roots.add(java.nio.file.Path.of(appData, "ATLauncher", "runtimes", "minecraft"));
            roots.add(java.nio.file.Path.of(appData, "ModrinthApp", "meta", "java_versions"));
            roots.add(java.nio.file.Path.of(appData, "PrismLauncher", "java"));
        }
        roots.add(java.nio.file.Path.of(userHome, "curseforge", "minecraft", "Install", "runtime"));
        roots.add(java.nio.file.Path.of(userHome, ".jdks"));
        roots.add(java.nio.file.Path.of(userHome, ".sdkman", "candidates", "java"));
        roots.add(java.nio.file.Path.of(userHome, "Documents", "Curse", "Minecraft", "Install", "runtime"));
        if (localAppData != null) {
            roots.add(java.nio.file.Path.of(localAppData, ".ftba", "bin", "runtime"));
            roots.add(java.nio.file.Path.of(localAppData, "Packages",
                    "Microsoft.4297127D64EC6_8wekyb3d8bbwe", "LocalCache", "Local", "runtime"));
        }
        if (pf86 != null) {
            roots.add(java.nio.file.Path.of(pf86, "Minecraft Launcher", "runtime"));
            roots.add(java.nio.file.Path.of(pf86, "Minecraft", "runtime"));
        }
        for (java.nio.file.Path root : roots) {
            searchJavaExeTree(result, seen, root, 4);
        }
    }

    /** 限定深度的 java.exe 递归搜索 */
    private static void searchJavaExeTree(List<JavaInfo> result, Set<String> seen, Path root, int depth) {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (var walk = Files.walk(root, depth)) {
            walk.filter(p -> p.getFileName() != null
                            && "java.exe".equalsIgnoreCase(p.getFileName().toString()))
                    .filter(Files::isRegularFile)
                    .limit(50)
                    .forEach(exe -> {
                        Path home = exe.getParent() != null ? exe.getParent().getParent() : null;
                        if (home != null) {
                            addCandidate(result, seen, home);
                        }
                    });
        } catch (Exception ignored) {
        }
    }

    /** Program Files / Program Files(x86)（环境变量指向哪个盘就用哪个） */
    private static void addProgramFiles(List<JavaInfo> result, Set<String> seen) {
        String[] envs = {"ProgramFiles", "ProgramFiles(x86)"};
        String[] vendors = {"Java", "BellSoft", "AdoptOpenJDK", "Zulu", "Microsoft",
                "Eclipse Foundation", "Semeru", "Eclipse Adoptium", "Amazon Corretto",
                "JetBrains"};
        for (String env : envs) {
            String base = System.getenv(env);
            if (base == null || base.isBlank()) {
                continue;
            }
            for (String vendor : vendors) {
                Path dir = Path.of(base, vendor);
                if (!Files.isDirectory(dir)) {
                    continue;
                }
                try (var stream = Files.list(dir)) {
                    stream.filter(Files::isDirectory)
                            .forEach(d -> addCandidate(result, seen, d));
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** 官方启动器自带的运行时（MS Store / Minecraft Launcher / 用户 .jdks） */
    private static void addMinecraftRuntimes(List<JavaInfo> result, Set<String> seen) {
        String localAppData = System.getenv("localappdata");
        if (localAppData != null) {
            addRuntimeTree(result, seen, Path.of(localAppData,
                    "Packages", "Microsoft.4297127D64EC6_8wekyb3d8bbwe",
                    "LocalCache", "Local", "runtime"));
        }
        String pf86 = System.getenv("ProgramFiles(x86)");
        if (pf86 != null) {
            addRuntimeTree(result, seen, Path.of(pf86, "Minecraft Launcher", "runtime"));
        }
        addRuntimeTree(result, seen,
                Path.of(System.getProperty("user.home"), ".jdks"));
    }

    private static void addRuntimeTree(List<JavaInfo> result, Set<String> seen, Path root) {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (var stream = Files.list(root)) {
            stream.filter(Files::isDirectory).forEach(dir -> {
                addCandidate(result, seen, dir);
                try (var nested = Files.list(dir)) {
                    nested.filter(Files::isDirectory).forEach(d -> addCandidate(result, seen, d));
                } catch (Exception ignored) {
                }
            });
        } catch (Exception ignored) {
        }
    }

    /** 从 PATH 中的 java.exe 反推 JAVA_HOME */
    private static void addFromPath(List<JavaInfo> result, Set<String> seen) {
        String path = System.getenv("PATH");
        if (path == null || path.isBlank()) {
            return;
        }
        for (String part : path.split(java.io.File.pathSeparator)) {
            if (part.isBlank()) {
                continue;
            }
            try {
                Path exe = Path.of(part.trim()).resolve("java.exe");
                if (Files.isRegularFile(exe)) {
                    Path home = exe.getParent() != null ? exe.getParent().getParent() : null;
                    if (home != null) {
                        addCandidate(result, seen, home);
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }

    /** 从注册表读取 JavaSoft 安装路径（非 C 盘安装通常只在这里登记） */
    private static void addFromRegistry(List<JavaInfo> result, Set<String> seen) {
        String[][] queries = {
                {"reg", "query", "HKLM\\SOFTWARE\\JavaSoft\\JDK", "/s", "/v", "JavaHome"},
                {"reg", "query", "HKLM\\SOFTWARE\\JavaSoft\\Java Runtime Environment",
                        "/s", "/v", "JavaHome"},
                {"reg", "query", "HKLM\\SOFTWARE\\Eclipse Adoptium\\JDK", "/s", "/v", "Path"}
        };
        for (String[] cmd : queries) {
            try {
                Process process = new ProcessBuilder(cmd).redirectErrorStream(true).start();
                try (var reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(process.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        int idx = line.toLowerCase(java.util.Locale.ROOT).indexOf("javaHome");
                        if (idx < 0) {
                            idx = line.toLowerCase(java.util.Locale.ROOT).indexOf("path");
                        }
                        if (idx < 0) {
                            continue;
                        }
                        String value = line.substring(line.indexOf("REG_SZ") + 6).trim();
                        if (!value.isBlank()) {
                            addCandidate(result, seen, Path.of(value));
                        }
                    }
                }
                process.waitFor(3, TimeUnit.SECONDS);
            } catch (Exception ignored) {
            }
        }
    }

    /** 扫其它磁盘：D:\Java\jdk-21、D:\Zulu\zulu-21 这类安装 */
    private static void scanOtherDrives(List<JavaInfo> result, Set<String> seen) {
        Set<String> homeNames = Set.of("java", "jdk", "jre", "zulu", "jbr", "graalvm",
                "temurin", "adoptium", "corretto", "liberica", "semeru");
        String[] vendors = {"Java", "BellSoft", "AdoptOpenJDK", "Zulu", "Microsoft",
                "Eclipse Foundation", "Semeru", "Eclipse Adoptium", "Amazon Corretto",
                "JetBrains"};
        for (java.io.File rootFile : java.io.File.listRoots()) {
            Path root = rootFile.toPath();
            try {
                addCandidate(result, seen, root);
                try (var stream = Files.list(root)) {
                    stream.filter(Files::isDirectory).forEach(dir -> {
                        String name = dir.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                        boolean looksJava = homeNames.stream().anyMatch(name::contains);
                        boolean programFiles = name.equals("program files")
                                || name.equals("program files (x86)")
                                || name.equals("programs");
                        addCandidate(result, seen, dir);
                        if (programFiles) {
                            // 非 C 盘的 Program Files 也要按厂商目录找
                            for (String vendor : vendors) {
                                Path vd = dir.resolve(vendor);
                                if (!Files.isDirectory(vd)) {
                                    continue;
                                }
                                try (var nested = Files.list(vd)) {
                                    nested.filter(Files::isDirectory)
                                            .forEach(d -> addCandidate(result, seen, d));
                                } catch (Exception ignored) {
                                }
                            }
                        }
                        if (!looksJava) {
                            return;
                        }
                        try (var nested = Files.list(dir)) {
                            nested.filter(Files::isDirectory)
                                    .limit(30)
                                    .forEach(d -> addCandidate(result, seen, d));
                        } catch (Exception ignored) {
                        }
                    });
                }
            } catch (Exception ignored) {
            }
        }
    }

    /** 推荐 Java：优先 21，其次最高版本 */
    public static JavaInfo recommend() {
        List<JavaInfo> all = detectAll();
        for (JavaInfo info : all) {
            if (info.majorVersion() == 21) {
                return info;
            }
        }
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * 校验指定 java 可执行文件（实跑 java -version），带缓存。
     * 空路径时回退到自动推荐；校验失败返回 null。
     */
    public static JavaInfo verify(String javaExecutable) {
        if (javaExecutable == null || javaExecutable.isBlank()) {
            return recommend();
        }
        String key = Path.of(javaExecutable).toAbsolutePath().normalize().toString();
        JavaInfo cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        JavaInfo info = probe(Path.of(key));
        if (info != null) {
            CACHE.put(key, info);
        }
        return info;
    }

    private static void addCandidate(List<JavaInfo> list, Set<String> seen, Path home) {
        try {
            Path exe = home.resolve("bin").resolve("java.exe");
            if (!Files.isRegularFile(exe)) {
                return;
            }
            String abs = exe.toAbsolutePath().normalize().toString();
            if (!seen.add(abs)) {
                return;
            }
            JavaInfo info = verify(abs);
            if (info == null) {
                // 实跑失败：回退 release 文件解析（版本号可信，位宽/JDK 未知）
                int version = readMajorVersion(home);
                if (version > 0) {
                    info = new JavaInfo(abs, version, false, false);
                }
            }
            if (info != null) {
                list.add(info);
            }
        } catch (Exception ignored) {
        }
    }

    /** 实跑 java -version，解析版本号 / 64 位 / JDK */
    private static JavaInfo probe(Path javaExe) {
        try {
            ProcessBuilder pb = new ProcessBuilder(javaExe.toString(), "-version");
            pb.redirectErrorStream(true);
            Process proc = pb.start();
            String out;
            try (var in = proc.getInputStream();
                 var reader = new java.io.BufferedReader(
                         new java.io.InputStreamReader(in, StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append('\n');
                }
                out = sb.toString();
            }
            if (!proc.waitFor(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                proc.destroyForcibly();
                return null;
            }
            int version = parseMajorVersion(out);
            if (version <= 0) {
                return null;
            }
            boolean is64Bit = BIT_PATTERN.matcher(out).find();
            boolean isJdk = Files.isRegularFile(
                    javaExe.getParent().resolve("javac.exe"))
                    || Files.isRegularFile(javaExe.getParent().resolve("javac"));
            return new JavaInfo(javaExe.toAbsolutePath().normalize().toString(),
                    version, is64Bit, isJdk);
        } catch (Exception e) {
            return null;
        }
    }

    /** 从 java -version 输出解析主版本号（21.0.4 -> 21；1.8.0_xxx -> 8） */
    static int parseMajorVersion(String output) {
        Matcher m = VERSION_PATTERN.matcher(output);
        if (!m.find()) {
            return 0;
        }
        try {
            int first = Integer.parseInt(m.group(1));
            if (first == 1 && m.group(2) != null) {
                return Integer.parseInt(m.group(2)); // 1.8 -> 8
            }
            return first;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 从 JDK 的 release 文件读取主版本号（实跑失败时的兜底） */
    private static int readMajorVersion(Path home) {
        Path release = home.resolve("release");
        if (!Files.isRegularFile(release)) {
            return 0;
        }
        try {
            for (String line : Files.readAllLines(release)) {
                if (!line.startsWith("JAVA_VERSION=")) {
                    continue;
                }
                String v = line.replace("JAVA_VERSION=", "")
                        .replace("\"", "")
                        .trim();
                String[] parts = v.split("\\.");
                if (parts[0].equals("1")) {
                    return parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
                }
                return Integer.parseInt(parts[0]);
            }
        } catch (Exception ignored) {
        }
        return 0;
    }
}
