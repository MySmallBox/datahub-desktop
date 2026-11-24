package com.datahub;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@SpringBootApplication
@ConfigurationPropertiesScan
@MapperScan("com.datahub.**.mapper")
public class DataHubApplication {

    public static void main(String[] args) {
        String dataDir = resolveDataDir(args);
        initDataDirs(dataDir);
        System.setProperty("datahub.data-dir", dataDir);
        SpringApplication.run(DataHubApplication.class, args);
    }

    private static String resolveDataDir(String[] args) {
        for (String arg : args) {
            if (arg.startsWith("--datahub.data-dir=")) {
                return arg.substring("--datahub.data-dir=".length());
            }
        }
        String env = System.getenv("DATAHUB_DATA_DIR");
        if (env != null && !env.isBlank()) {
            return env;
        }
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData != null && !localAppData.isBlank()) {
            return Paths.get(localAppData, "DataHub").toString();
        }
        return Paths.get(System.getProperty("user.home"), "AppData", "Local", "DataHub").toString();
    }

    private static void initDataDirs(String dataDir) {
        try {
            Path root = Paths.get(dataDir);
            for (String sub : new String[]{"database", "files/images", "files/attachments", "backup", "logs", "temp"}) {
                Files.createDirectories(root.resolve(sub));
            }
        } catch (Exception e) {
            throw new IllegalStateException("无法初始化数据目录: " + dataDir, e);
        }
    }
}