package com.datahub.file;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.PageResult;
import com.datahub.config.DataHubProperties;
import com.datahub.file.entity.SysFile;
import com.datahub.file.mapper.SysFileMapper;
import com.datahub.system.OperationLogService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class FileService {

    private static final Set<String> IMAGE_EXT = Set.of("jpg", "jpeg", "png", "webp");
    private static final Set<String> DANGEROUS_EXT = Set.of("exe", "bat", "cmd", "com", "msi", "scr", "ps1", "vbs", "vbe", "js", "jse", "wsf", "wsh", "sh", "dll", "sys");

    private final SysFileMapper mapper;
    private final DataHubProperties properties;
    private final JdbcTemplate jdbc;
    private final OperationLogService opLog;

    public FileService(SysFileMapper mapper, DataHubProperties properties, JdbcTemplate jdbc, OperationLogService opLog) {
        this.mapper = mapper;
        this.properties = properties;
        this.jdbc = jdbc;
        this.opLog = opLog;
    }

    public Path filesRoot() {
        return Paths.get(properties.getDataDir(), "files");
    }

    public SysFile upload(MultipartFile file, String kind) {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("上传文件为空");
        }
        boolean image = "image".equals(kind);
        String original = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename();
        String ext = ext(original);
        if (DANGEROUS_EXT.contains(ext)) {
            throw BizException.badRequest("禁止上传可执行类型文件: " + ext);
        }
        if (image && !IMAGE_EXT.contains(ext)) {
            throw BizException.badRequest("图片仅支持 jpg/jpeg/png/webp");
        }
        long maxMB = image ? 10 : 50;
        if (file.getSize() > maxMB * 1024 * 1024) {
            throw BizException.badRequest("文件大小不能超过 " + maxMB + "MB");
        }
        String id = Ids.uuid();
        String month = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM"));
        String subDir = (image ? "images" : "attachments") + "/" + month;
        String storageName = id + (ext.isEmpty() ? "" : "." + ext);
        String relative = subDir + "/" + storageName;
        Path target = filesRoot().resolve(relative).normalize();
        if (!target.startsWith(filesRoot())) {
            throw BizException.badRequest("非法文件路径");
        }
        try {
            Files.createDirectories(target.getParent());
            String sha256;
            try (InputStream in = file.getInputStream()) {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                byte[] buf = new byte[8192];
                int n;
                Path tmp = target.resolveSibling(storageName + ".tmp");
                try (var out = Files.newOutputStream(tmp)) {
                    while ((n = in.read(buf)) > 0) {
                        digest.update(buf, 0, n);
                        out.write(buf, 0, n);
                    }
                }
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                sha256 = HexFormat.of().formatHex(digest.digest());
            }
            String mime = Files.probeContentType(target);
            SysFile entity = new SysFile();
            entity.id = id;
            entity.fileName = original;
            entity.mimeType = mime == null ? "application/octet-stream" : mime;
            entity.extension = ext;
            entity.fileSize = file.getSize();
            entity.storagePath = relative;
            entity.sha256 = sha256;
            entity.uploadTime = Ids.now();
            mapper.insert(entity);
            opLog.log("DATA_CREATE", "SYSTEM", "file", id, "上传文件 " + original);
            return entity;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("文件保存失败: " + e.getMessage(), e);
        }
    }

    public SysFile require(String id) {
        SysFile f = mapper.selectById(id);
        if (f == null) {
            throw BizException.notFound("文件不存在: " + id);
        }
        return f;
    }

    public Path resolve(SysFile f) {
        Path p = filesRoot().resolve(f.storagePath).normalize();
        if (!p.startsWith(filesRoot()) || !Files.exists(p)) {
            throw BizException.notFound("文件物理存储缺失");
        }
        return p;
    }

    public void delete(String id) {
        SysFile f = require(id);
        long refs = countReferences(id);
        if (refs > 0) {
            throw BizException.conflict("文件仍被 " + refs + " 条业务数据引用，无法删除");
        }
        try {
            Files.deleteIfExists(resolve(f));
        } catch (Exception e) {
            throw new IllegalStateException("文件删除失败: " + e.getMessage(), e);
        }
        mapper.deleteById(id);
        opLog.log("DATA_DELETE", "SYSTEM", "file", id, "删除文件 " + f.fileName);
    }

    private long countReferences(String fileId) {
        List<Map<String, Object>> fields = jdbc.queryForList(
                "SELECT f.field_code, t.physical_name FROM sys_data_field f " +
                        "JOIN sys_data_table t ON f.table_id=t.id WHERE f.field_type IN ('IMAGE','FILE')");
        long total = 0;
        for (Map<String, Object> field : fields) {
            Long n = jdbc.queryForObject("SELECT COUNT(*) FROM " + com.datahub.engine.SqlNames.quote((String) field.get("physical_name"))
                    + " WHERE is_deleted=0 AND " + com.datahub.engine.SqlNames.quote((String) field.get("field_code"))
                    + " LIKE ?", Long.class, "%" + fileId + "%");
            total += n == null ? 0 : n;
        }
        return total;
    }

    public List<SysFile> listByTable(String tableCode) {
        List<Map<String, Object>> fields = jdbc.queryForList(
                "SELECT f.field_code, t.physical_name FROM sys_data_field f " +
                        "JOIN sys_data_table t ON f.table_id = t.id " +
                        "WHERE t.table_code = ? AND f.field_type IN ('IMAGE','FILE')", tableCode);
        Set<String> ids = new LinkedHashSet<>();
        for (Map<String, Object> field : fields) {
            List<String> values = jdbc.queryForList("SELECT " + com.datahub.engine.SqlNames.quote((String) field.get("field_code"))
                    + " FROM " + com.datahub.engine.SqlNames.quote((String) field.get("physical_name"))
                    + " WHERE is_deleted = 0 AND " + com.datahub.engine.SqlNames.quote((String) field.get("field_code"))
                    + " IS NOT NULL", String.class);
            for (String v : values) {
                if (v == null || v.isBlank()) {
                    continue;
                }
                if (v.startsWith("[")) {
                    ids.addAll(com.datahub.common.JsonUtil.toStringList(v));
                } else {
                    ids.add(v);
                }
            }
        }
        if (ids.isEmpty()) {
            return List.of();
        }
        return mapper.selectList(new QueryWrapper<SysFile>().in("id", ids).orderByDesc("upload_time"));
    }

    public PageResult<SysFile> list(String keyword, long page, long size) {
        QueryWrapper<SysFile> qw = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            qw.like("file_name", keyword);
        }
        qw.orderByDesc("upload_time");
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<SysFile> p =
                mapper.selectPage(new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(page, size), qw);
        return PageResult.of(p.getRecords(), p.getTotal(), page, size);
    }

    private String ext(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return "";
        }
        return name.substring(dot + 1).toLowerCase();
    }
}