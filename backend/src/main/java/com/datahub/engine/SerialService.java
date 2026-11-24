package com.datahub.engine;

import com.datahub.common.Ids;
import com.datahub.metadata.entity.SysSerialRule;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

@Service
public class SerialService {

    private final JdbcTemplate jdbc;

    public SerialService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public String generate(SysSerialRule rule) {
        String periodKey = periodKey(rule.resetRule);
        String now = Ids.now();
        int updated = jdbc.update("UPDATE sys_serial_counter SET current_value = current_value + 1, update_time=? " +
                "WHERE rule_id=? AND period_key=?", now, rule.id, periodKey);
        int value;
        if (updated == 0) {
            jdbc.update("INSERT INTO sys_serial_counter (id, rule_id, period_key, current_value, update_time) " +
                    "VALUES (?,?,?,1,?)", Ids.uuid(), rule.id, periodKey, now);
            value = 1;
        } else {
            Integer v = jdbc.queryForObject("SELECT current_value FROM sys_serial_counter WHERE rule_id=? AND period_key=?",
                    Integer.class, rule.id, periodKey);
            value = v == null ? 1 : v;
        }
        String datePart = "";
        if (rule.dateFormat != null && !rule.dateFormat.isBlank()) {
            datePart = LocalDate.now().format(DateTimeFormatter.ofPattern(rule.dateFormat));
        }
        return rule.prefix + datePart + String.format("%0" + rule.seqDigits + "d", value);
    }

    private String periodKey(String resetRule) {
        LocalDate today = LocalDate.now();
        return switch (resetRule) {
            case "DAILY" -> today.format(DateTimeFormatter.ofPattern("yyyyMMdd"));
            case "MONTHLY" -> today.format(DateTimeFormatter.ofPattern("yyyyMM"));
            case "YEARLY" -> today.format(DateTimeFormatter.ofPattern("yyyy"));
            default -> "ALL";
        };
    }
}