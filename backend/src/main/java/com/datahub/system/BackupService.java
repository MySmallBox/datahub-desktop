package com.datahub.system;

import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.datahub.config.DataHubProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.sql.DataSource;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

@Service
public class BackupService {

    private static final Logger log = LoggerFactory.getLogger(BackupService.class);

    private final DataHubProperties properties;
    private final DataSource dataSource;
    private final JdbcTemplate jdbc;
    private final OperationLogService opLog;

    public BackupService(DataHubProperties properties, DataSource dataSource, JdbcTemplate jdbc, OperationLogService opLog) {
        this.properties = properties;
        this.dataSource = dataSource;
        this.jdbc = jdbc;
        this.opLog = opLog;
    }

    private Path backupDir() {
        return Paths.get(properties.getDataDir(), "backup");
    }

    private Path dbFile() {
        return Paths.get(properties.getDataDir(), "database", "datahub.db");
    }

    public List<Map<String, Object>> list() {
        List<Map<String, Object>> result = new ArrayList<>();
        File[] files = backupDir().toFile().listFiles((d, n) -> n.endsWith(".zip"));
        if (files == null) {
            return result;
        }
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        for (File f : files) {
            result.add(Map.of(
                    "name", f.getName(),
                    "size", f.length(),
                    "time", LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(f.lastModified()),
                            java.time.ZoneId.systemDefault()).format(Ids.DATETIME)));
        }
        return result;
    }

    public Map<String, Object> createBackup() {
        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"));
        String name = "backup-" + ts + ".zip";
        Path tempDb = null;
        try {
            Files.createDirectories(backupDir());
            tempDb = Files.createTempFile(Paths.get(properties.getDataDir(), "temp"), "backup-", ".db");
            try (Connection conn = dataSource.getConnection()) {
                org.sqlite.core.DB db = conn.unwrap(org.sqlite.SQLiteConnection.class).getDatabase();
                db.backup("main", tempDb.toString(), (remaining, pageCount) -> {
                });
            }
            Path zipPath = backupDir().resolve(name);
            try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipPath))) {
                addToZip(zos, "datahub.db", tempDb);
                Path filesRoot = Paths.get(properties.getDataDir(), "files");
                if (Files.exists(filesRoot)) {
                    try (var walk = Files.walk(filesRoot)) {
                        for (Path p : walk.filter(Files::isRegularFile).toList()) {
                            String rel = "files/" + filesRoot.relativize(p).toString().replace('\\', '/');
                            addToZip(zos, rel, p);
                        }
                    }
                }
                Map<String, Object> manifest = new LinkedHashMap<>();
                manifest.put("app", "DataHub Desktop");
                manifest.put("version", "1.0.0");
                manifest.put("createTime", Ids.now());
                manifest.put("dbSha256", sha256(tempDb));
                zos.putNextEntry(new ZipEntry("manifest.json"));
                zos.write(JsonUtil.toJson(manifest).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zos.closeEntry();
            }
            opLog.log("BACKUP", "SYSTEM", "backup", name, "创建备份 " + name);
            return Map.of("name", name, "size", Files.size(zipPath));
        } catch (Exception e) {
            opLog.fail("BACKUP", "SYSTEM", "backup", name, "备份失败", e.getMessage());
            throw new IllegalStateException("备份失败: " + e.getMessage(), e);
        } finally {
            if (tempDb != null) {
                try {
                    Files.deleteIfExists(tempDb);
                } catch (IOException ignored) {
                }
            }
        }
    }

    public Map<String, Object> restore(MultipartFile file) {
        Path tempDir = null;
        try {
            tempDir = Files.createTempDirectory(Paths.get(properties.getDataDir(), "temp"), "restore-");
            Path extractedDb = tempDir.resolve("datahub.db");
            Map<String, Object> manifest = null;
            try (ZipInputStream zis = new ZipInputStream(file.getInputStream())) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    String entryName = entry.getName();
                    if (entryName.contains("..")) {
                        throw BizException.badRequest("非法备份包路径");
                    }
                    Path target = tempDir.resolve(entryName).normalize();
                    if (!target.startsWith(tempDir)) {
                        throw BizException.badRequest("非法备份包路径");
                    }
                    if (entry.isDirectory()) {
                        Files.createDirectories(target);
                        continue;
                    }
                    Files.createDirectories(target.getParent());
                    Files.copy(zis, target, StandardCopyOption.REPLACE_EXISTING);
                    if (entryName.equals("manifest.json")) {
                        manifest = JsonUtil.toMap(Files.readString(target));
                    }
                }
            }
            if (manifest == null || !Files.exists(extractedDb)) {
                throw BizException.badRequest("备份包缺少 manifest.json 或 datahub.db");
            }
            try (Connection check = DriverManager.getConnection("jdbc:sqlite:" + extractedDb);
                 Statement stmt = check.createStatement()) {
                var rs = stmt.executeQuery("PRAGMA integrity_check");
                String integrity = rs.next() ? rs.getString(1) : "unknown";
                if (!"ok".equals(integrity)) {
                    throw BizException.badRequest("备份数据库完整性校验失败: " + integrity);
                }
            }
            Map<String, Object> autoBackup = createBackup();
            try (Connection conn = dataSource.getConnection()) {
                org.sqlite.core.DB db = conn.unwrap(org.sqlite.SQLiteConnection.class).getDatabase();
                db.restore("main", extractedDb.toString(), (remaining, pageCount) -> {
                });
            }
            String integrity = jdbc.queryForObject("PRAGMA integrity_check", String.class);
            if (!"ok".equals(integrity)) {
                throw new IllegalStateException("恢复后完整性校验失败: " + integrity);
            }
            Path extractedFiles = tempDir.resolve("files");
            if (Files.exists(extractedFiles)) {
                Path filesRoot = Paths.get(properties.getDataDir(), "files");
                try (var walk = Files.walk(extractedFiles)) {
                    for (Path p : walk.filter(Files::isRegularFile).toList()) {
                        Path dest = filesRoot.resolve(extractedFiles.relativize(p).toString());
                        Files.createDirectories(dest.getParent());
                        Files.copy(p, dest, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
            opLog.log("RESTORE", "SYSTEM", "backup", file.getOriginalFilename(),
                    "恢复备份，恢复前自动备份: " + autoBackup.get("name"));
            return Map.of("restored", true, "autoBackup", autoBackup.get("name"), "integrity", integrity);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            opLog.fail("RESTORE", "SYSTEM", "backup", file.getOriginalFilename(), "恢复失败", e.getMessage());
            throw new IllegalStateException("恢复失败: " + e.getMessage(), e);
        } finally {
            if (tempDir != null) {
                try (var walk = Files.walk(tempDir)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignored) {
                        }
                    });
                } catch (IOException ignored) {
                }
            }
        }
    }

    private void addToZip(ZipOutputStream zos, String entryName, Path file) throws IOException {
        zos.putNextEntry(new ZipEntry(entryName));
        Files.copy(file, zos);
        zos.closeEntry();
    }

    private String sha256(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                digest.update(buf, 0, n);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}