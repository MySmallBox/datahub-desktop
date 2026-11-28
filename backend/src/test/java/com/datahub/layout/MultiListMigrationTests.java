package com.datahub.layout;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MultiListMigrationTests {

    @Test
    void existingListAndButtonsMigrateToDefaultWithoutLosingItems() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
             Statement statement = connection.createStatement()) {
            for (int version = 1; version <= 6; version++) {
                ScriptUtils.executeSqlScript(connection,
                        new ClassPathResource("db/migration/V" + version + "__"
                                + switch (version) {
                            case 1 -> "init.sql";
                            case 2 -> "relation_multi_display.sql";
                            case 3 -> "form_create_mode.sql";
                            case 4 -> "multi_form_and_buttons.sql";
                            case 5 -> "table_relation.sql";
                            default -> "multi_detail.sql";
                        }));
            }
            statement.executeUpdate("INSERT INTO sys_data_table "
                    + "(id, table_name, table_code, physical_name, create_time, update_time) "
                    + "VALUES ('t1', '迁移测试', 'MIGRATE', 'data_migrate', 'now', 'now')");
            statement.executeUpdate("INSERT INTO sys_data_field "
                    + "(id, table_id, field_name, field_code, field_type, create_time, update_time) "
                    + "VALUES ('f1', 't1', '名称', 'name', 'TEXT', 'now', 'now')");
            statement.executeUpdate("INSERT INTO sys_list_layout "
                    + "(id, table_id, page_size, create_time, update_time) "
                    + "VALUES ('l1', 't1', 50, 'now', 'now')");
            statement.executeUpdate("INSERT INTO sys_list_layout_item "
                    + "(id, layout_id, field_id, sort_no) VALUES ('i1', 'l1', 'f1', 10)");
            statement.executeUpdate("INSERT INTO sys_table_button "
                    + "(id, table_id, button_key, label, zone, create_time, update_time) "
                    + "VALUES ('b1', 't1', 'create', '新增', 'TOP', 'now', 'now')");

            ScriptUtils.executeSqlScript(connection,
                    new ClassPathResource("db/migration/V7__multi_list.sql"));

            try (ResultSet result = statement.executeQuery("SELECT list_code, list_name, page_size FROM sys_list_layout")) {
                assertTrue(result.next());
                assertEquals("DEFAULT", result.getString("list_code"));
                assertEquals("默认列表", result.getString("list_name"));
                assertEquals(50, result.getInt("page_size"));
            }
            try (ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM sys_list_layout_item WHERE id='i1'")) {
                assertTrue(result.next());
                assertEquals(1, result.getInt(1));
            }
            try (ResultSet result = statement.executeQuery("SELECT list_code FROM sys_table_button WHERE id='b1'")) {
                assertTrue(result.next());
                assertEquals("DEFAULT", result.getString("list_code"));
            }
            statement.executeUpdate("INSERT INTO sys_list_layout "
                    + "(id, table_id, list_code, list_name, create_time, update_time) "
                    + "VALUES ('l2', 't1', 'compact', '精简', 'now', 'now')");
            try (ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM sys_list_layout WHERE table_id='t1'")) {
                assertTrue(result.next());
                assertEquals(2, result.getInt(1));
            }
        }
    }

    @Test
    void historicalDetailGroupsAreResetToBlankComponentTree() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
             Statement statement = connection.createStatement()) {
            for (int version = 1; version <= 7; version++) {
                ScriptUtils.executeSqlScript(connection,
                        new ClassPathResource("db/migration/V" + version + "__"
                                + switch (version) {
                            case 1 -> "init.sql";
                            case 2 -> "relation_multi_display.sql";
                            case 3 -> "form_create_mode.sql";
                            case 4 -> "multi_form_and_buttons.sql";
                            case 5 -> "table_relation.sql";
                            case 6 -> "multi_detail.sql";
                            default -> "multi_list.sql";
                        }));
            }
            statement.executeUpdate("INSERT INTO sys_data_table "
                    + "(id, table_name, table_code, physical_name, create_time, update_time) "
                    + "VALUES ('t1', '迁移测试', 'MIGRATE', 'data_migrate', 'now', 'now')");
            statement.executeUpdate("INSERT INTO sys_detail_layout "
                    + "(id, table_id, detail_code, detail_name, config, create_time, update_time) "
                    + "VALUES ('d1', 't1', 'DEFAULT', '默认详情', "
                    + "'{\"columns\":2,\"groups\":[{\"fields\":[\"name\"]}]}', 'now', 'now')");

            ScriptUtils.executeSqlScript(connection,
                    new ClassPathResource("db/migration/V8__detail_structure.sql"));

            try (ResultSet result = statement.executeQuery("SELECT config FROM sys_detail_layout WHERE id='d1'")) {
                assertTrue(result.next());
                assertEquals("{\"structure\":[],\"relations\":{},\"relationLists\":[]}", result.getString("config"));
            }
        }
    }
}
