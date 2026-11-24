package com.datahub.config;

import com.datahub.common.JsonUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

@Component
public class ReadySignal {

    private static final Logger log = LoggerFactory.getLogger(ReadySignal.class);

    private final DataHubProperties properties;

    public ReadySignal(DataHubProperties properties) {
        this.properties = properties;
    }

    @EventListener
    public void onReady(ApplicationReadyEvent event) {
        ApplicationContext ctx = event.getApplicationContext();
        int port = -1;
        if (ctx instanceof WebServerApplicationContext webCtx) {
            port = webCtx.getWebServer().getPort();
        }
        System.out.println("DATAHUB_READY port=" + port);
        log.info("DataHub 后端就绪 port={}", port);
        try {
            Path runtime = Paths.get(properties.getDataDir(), "runtime.json");
            Files.writeString(runtime, JsonUtil.toJson(Map.of(
                    "port", port,
                    "pid", ProcessHandle.current().pid(),
                    "dataDir", properties.getDataDir())));
        } catch (Exception e) {
            log.warn("写入 runtime.json 失败: {}", e.getMessage());
        }
    }
}