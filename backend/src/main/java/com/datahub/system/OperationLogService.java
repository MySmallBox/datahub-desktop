package com.datahub.system;

import com.datahub.common.Ids;
import com.datahub.system.entity.SysOperationLog;
import com.datahub.system.mapper.OperationLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class OperationLogService {

    private static final Logger log = LoggerFactory.getLogger(OperationLogService.class);

    private final OperationLogMapper mapper;

    public OperationLogService(OperationLogMapper mapper) {
        this.mapper = mapper;
    }

    public void log(String operType, String targetType, String targetCode, String targetId, String detail) {
        record(operType, targetType, targetCode, targetId, detail, "SUCCESS", null);
    }

    public void fail(String operType, String targetType, String targetCode, String targetId, String detail, String message) {
        record(operType, targetType, targetCode, targetId, detail, "FAIL", message);
    }

    private void record(String operType, String targetType, String targetCode, String targetId,
                        String detail, String result, String message) {
        try {
            SysOperationLog entity = new SysOperationLog();
            entity.id = Ids.uuid();
            entity.operTime = Ids.now();
            entity.operType = operType;
            entity.targetType = targetType;
            entity.targetCode = targetCode;
            entity.targetId = targetId;
            entity.detail = detail;
            entity.result = result;
            entity.message = message;
            entity.operator = "local";
            mapper.insert(entity);
        } catch (Exception e) {
            log.warn("写入操作日志失败: {}", e.getMessage());
        }
    }
}