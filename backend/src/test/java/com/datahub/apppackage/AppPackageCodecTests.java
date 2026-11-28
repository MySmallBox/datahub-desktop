package com.datahub.apppackage;

import com.datahub.common.BizException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class AppPackageCodecTests {

    @Test
    void validPackageRoundTripsAndTamperingIsRejected() throws Exception {
        Map<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
        AppPackageCodec.TABLES.forEach(table -> tables.put(table, List.of()));
        byte[] valid = AppPackageCodec.write(new AppPackageCodec.PackageData(
                "测试应用", "说明", "2026-11-29 10:00:00", tables));
        AppPackageCodec.PackageData parsed = AppPackageCodec.read(file(valid));
        assertEquals("测试应用", parsed.name());
        assertEquals(21, parsed.tables().size());

        Map<String, byte[]> entries = entries(valid);
        String metadata = "metadata/sys_data_table.json";
        entries.put(metadata, (new String(entries.get(metadata), StandardCharsets.UTF_8) + " ").getBytes(StandardCharsets.UTF_8));
        assertThrows(BizException.class, () -> AppPackageCodec.read(file(zip(entries))));
    }

    @Test
    void pathTraversalDuplicateAndUnknownEntriesAreRejected() throws Exception {
        byte[] traversal = zip(Map.of("../outside.txt", "bad".getBytes(StandardCharsets.UTF_8)));
        assertThrows(BizException.class, () -> AppPackageCodec.read(file(traversal)));

        byte[] single = zip(Map.of("manifest.json", "{}".getBytes(StandardCharsets.UTF_8)));
        assertThrows(BizException.class, () -> AppPackageCodec.read(file(duplicateLocalEntry(single))));

        Map<String, byte[]> validEntries = entries(validPackage());
        validEntries.put("metadata/unknown.json", "{}".getBytes(StandardCharsets.UTF_8));
        assertThrows(BizException.class, () -> AppPackageCodec.read(file(zip(validEntries))));
    }

    private static byte[] validPackage() {
        Map<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
        AppPackageCodec.TABLES.forEach(table -> tables.put(table, List.of()));
        return AppPackageCodec.write(new AppPackageCodec.PackageData(
                "空应用", "", "2026-11-29 10:00:00", tables));
    }

    private static MockMultipartFile file(byte[] content) {
        return new MockMultipartFile("file", "test.dhapp", "application/octet-stream", content);
    }

    private static Map<String, byte[]> entries(byte[] content) throws IOException {
        Map<String, byte[]> result = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(content))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                result.put(entry.getName(), zip.readAllBytes());
            }
        }
        return result;
    }

    private static byte[] zip(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                add(zip, entry.getKey(), entry.getValue());
            }
        }
        return output.toByteArray();
    }

    private static void add(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    private static byte[] duplicateLocalEntry(byte[] single) {
        ByteBuffer header = ByteBuffer.wrap(single).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int nameLength = header.getShort(26);
        int extraLength = header.getShort(28);
        int compressedSize = header.getInt(18);
        int recordLength = 30 + nameLength + extraLength + compressedSize;
        int centralOffset = header.getInt(16);
        byte[] record = Arrays.copyOfRange(single, 0, recordLength);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.writeBytes(Arrays.copyOfRange(single, 0, centralOffset));
        output.writeBytes(record);
        output.writeBytes(Arrays.copyOfRange(single, centralOffset, single.length));
        return output.toByteArray();
    }
}
