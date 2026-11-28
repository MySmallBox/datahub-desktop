package com.datahub.apppackage;

import com.datahub.common.BizException;
import com.datahub.common.Ids;
import com.datahub.common.JsonUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public final class AppPackageCodec {

    public static final int SCHEMA_VERSION = 1;
    public static final List<String> TABLES = List.of(
            "sys_data_dictionary", "sys_data_dictionary_item",
            "sys_data_table", "sys_data_field", "sys_data_relation", "sys_data_index",
            "sys_table_relation", "sys_serial_rule",
            "sys_form_layout", "sys_form_layout_item",
            "sys_list_layout", "sys_list_layout_item", "sys_detail_layout", "sys_table_button",
            "sys_view", "sys_view_field", "sys_view_write_mapping", "sys_report",
            "sys_import_export_template", "sys_saved_filter", "sys_menu");

    private static final long MAX_FILE_SIZE = 30L * 1024 * 1024;
    private static final long MAX_UNCOMPRESSED_SIZE = 60L * 1024 * 1024;
    private static final int MAX_ENTRY_SIZE = 10 * 1024 * 1024;
    private static final int MAX_ENTRIES = 100;
    private static final int MAX_ROWS = 100_000;
    private static final Pattern COLUMN_NAME = Pattern.compile("^[a-z][a-z0-9_]*$");

    private AppPackageCodec() {
    }

    public record PackageData(String name, String description, String exportedAt,
                              Map<String, List<Map<String, Object>>> tables) {
    }

    public static byte[] write(PackageData data) {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        Map<String, String> hashes = new LinkedHashMap<>();
        long total = 0;
        for (String table : TABLES) {
            List<Map<String, Object>> rows = data.tables().getOrDefault(table, List.of());
            Map<String, Object> document = Map.of("table", table, "rows", rows);
            byte[] bytes = JsonUtil.toJson(document).getBytes(StandardCharsets.UTF_8);
            total += bytes.length;
            if (bytes.length > MAX_ENTRY_SIZE || total > MAX_UNCOMPRESSED_SIZE) {
                throw BizException.badRequest("应用包元数据超过导出大小限制");
            }
            String entry = metadataName(table);
            entries.put(entry, bytes);
            hashes.put(entry, sha256(bytes));
        }
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("app", "DataHub Desktop");
        manifest.put("schemaVersion", SCHEMA_VERSION);
        manifest.put("name", data.name());
        manifest.put("description", data.description());
        manifest.put("exportedAt", data.exportedAt());
        manifest.put("files", hashes);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            addEntry(zip, "manifest.json", JsonUtil.toJson(manifest).getBytes(StandardCharsets.UTF_8));
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                addEntry(zip, entry.getKey(), entry.getValue());
            }
        } catch (IOException e) {
            throw new IllegalStateException("应用包生成失败", e);
        }
        if (output.size() > MAX_FILE_SIZE) {
            throw BizException.badRequest("应用包不能超过 30 MB");
        }
        return output.toByteArray();
    }

    public static PackageData read(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("请选择应用包文件");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw BizException.badRequest("应用包不能超过 30 MB");
        }
        Map<String, byte[]> entries = new LinkedHashMap<>();
        long totalSize = 0;
        try (ZipInputStream zip = new ZipInputStream(file.getInputStream())) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entries.size() >= MAX_ENTRIES) {
                    throw BizException.badRequest("应用包文件数量过多");
                }
                String name = entry.getName();
                if (name == null || name.contains("\\") || name.contains("..")
                        || name.startsWith("/") || !isAllowedEntry(name)) {
                    throw BizException.badRequest("应用包包含非法路径: " + name);
                }
                if (entries.containsKey(name)) {
                    throw BizException.badRequest("应用包包含重复文件: " + name);
                }
                byte[] bytes = readEntry(zip);
                totalSize += bytes.length;
                if (totalSize > MAX_UNCOMPRESSED_SIZE) {
                    throw BizException.badRequest("应用包解压后超过 60 MB 限制");
                }
                entries.put(name, bytes);
            }
        } catch (BizException e) {
            throw e;
        } catch (IOException e) {
            throw BizException.badRequest("应用包读取失败: " + e.getMessage());
        }
        return parse(entries);
    }

    public static PackageData parse(Map<String, byte[]> entries) {
        byte[] manifestBytes = entries.get("manifest.json");
        if (manifestBytes == null) {
            throw BizException.badRequest("应用包缺少 manifest.json");
        }
        Map<String, Object> manifest = parseObject(manifestBytes, "manifest.json");
        if (!"DataHub Desktop".equals(manifest.get("app"))
                || !(manifest.get("schemaVersion") instanceof Number version)
                || version.intValue() != SCHEMA_VERSION) {
            throw BizException.badRequest("应用包格式或版本不受支持");
        }
        String name = text(manifest.get("name"), "应用包名称", 100);
        String description = manifest.get("description") == null ? "" : text(manifest.get("description"), "应用包说明", 500);
        String exportedAt = text(manifest.get("exportedAt"), "导出时间", 40);
        Object rawHashes = manifest.get("files");
        if (!(rawHashes instanceof Map<?, ?> hashes)) {
            throw BizException.badRequest("应用包缺少文件校验清单");
        }
        Set<String> expected = new HashSet<>();
        expected.add("manifest.json");
        for (String table : TABLES) expected.add(metadataName(table));
        Set<String> expectedHashes = new HashSet<>(expected);
        expectedHashes.remove("manifest.json");
        if (!entries.keySet().equals(expected)
                || !hashes.keySet().stream().map(String::valueOf).collect(java.util.stream.Collectors.toSet())
                .equals(expectedHashes)) {
            throw BizException.badRequest("应用包文件清单不完整或包含未知文件");
        }
        long total = 0;
        for (Map.Entry<?, ?> item : hashes.entrySet()) {
            String entry = String.valueOf(item.getKey());
            byte[] bytes = entries.get(entry);
            if (bytes == null || !sha256(bytes).equals(String.valueOf(item.getValue()))) {
                throw BizException.badRequest("应用包文件校验失败: " + entry);
            }
            total += bytes.length;
            if (total > MAX_UNCOMPRESSED_SIZE) {
                throw BizException.badRequest("应用包解压后超过 60 MB 限制");
            }
        }
        Map<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
        int rowCount = 0;
        for (String table : TABLES) {
            String entry = metadataName(table);
            Map<String, Object> document = parseObject(entries.get(entry), entry);
            if (!table.equals(document.get("table")) || !(document.get("rows") instanceof List<?> rows)) {
                throw BizException.badRequest("应用包元数据格式不正确: " + entry);
            }
            List<Map<String, Object>> parsedRows = new ArrayList<>();
            for (Object value : rows) {
                if (!(value instanceof Map<?, ?> row)) {
                    throw BizException.badRequest("应用包记录格式不正确: " + entry);
                }
                Map<String, Object> parsed = new LinkedHashMap<>();
                for (Map.Entry<?, ?> cell : row.entrySet()) {
                    String column = String.valueOf(cell.getKey());
                    if (!COLUMN_NAME.matcher(column).matches()) {
                        throw BizException.badRequest("应用包包含非法字段名: " + column);
                    }
                    parsed.put(column, cell.getValue());
                }
                parsedRows.add(parsed);
            }
            rowCount += parsedRows.size();
            if (rowCount > MAX_ROWS) {
                throw BizException.badRequest("应用包元数据记录数超过限制");
            }
            tables.put(table, parsedRows);
        }
        return new PackageData(name, description, exportedAt, tables);
    }

    private static byte[] readEntry(ZipInputStream zip) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = zip.read(buffer)) != -1) {
            if (output.size() + count > MAX_ENTRY_SIZE) {
                throw BizException.badRequest("应用包单个文件超过 10 MB 限制");
            }
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }

    private static Map<String, Object> parseObject(byte[] bytes, String entry) {
        try {
            Map<String, Object> value = JsonUtil.mapper().readValue(bytes, new TypeReference<Map<String, Object>>() {
            });
            if (value == null) throw new IllegalArgumentException("JSON 不能为空");
            return value;
        } catch (Exception e) {
            throw BizException.badRequest("应用包 JSON 解析失败: " + entry);
        }
    }

    private static boolean isAllowedEntry(String name) {
        return name.equals("manifest.json") || TABLES.stream().anyMatch(table -> name.equals(metadataName(table)));
    }

    private static String metadataName(String table) {
        return "metadata/" + table + ".json";
    }

    private static void addEntry(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 计算失败", e);
        }
    }

    private static String text(Object value, String label, int maxLength) {
        if (!(value instanceof String text) || text.isBlank() || text.length() > maxLength) {
            throw BizException.badRequest(label + "不正确");
        }
        return text;
    }
}
