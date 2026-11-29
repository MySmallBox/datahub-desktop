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
    void legacyLayoutColumnsAreRemovedWithoutAffectingOtherColumns() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
             Statement statement = connection.createStatement()) {
            for (int version = 1; version <= 8; version++) {
                ScriptUtils.executeSqlScript(connection,
                        new ClassPathResource("db/migration/V" + version + "__" + migrationName(version)));
            }
            statement.executeUpdate("INSERT INTO sys_data_table "
                    + "(id, table_name, table_code, physical_name, create_time, update_time) "
                    + "VALUES ('t1', '迁移测试', 'MIGRATE', 'data_migrate', 'now', 'now')");
            statement.executeUpdate("INSERT INTO sys_data_field "
                    + "(id, table_id, field_name, field_code, field_type, config, create_time, update_time) "
                    + "VALUES ('f1', 't1', '名称', 'name', 'TEXT', '{}', 'now', 'now')");
            statement.executeUpdate("INSERT INTO sys_data_relation "
                    + "(id, field_id, target_table_id, target_field_id, display_field_ids, "
                    + "list_field_ids, create_time, update_time) "
                    + "VALUES ('r1', 'f1', 't1', 'f1', '[\"name\"]', '[]', 'now', 'now')");
            statement.executeUpdate("INSERT INTO sys_list_layout "
                    + "(id, table_id, button_config, create_time, update_time) "
                    + "VALUES ('l1', 't1', '{}', 'now', 'now')");
            statement.executeUpdate("INSERT INTO sys_table_relation "
                    + "(id, source_table_id, target_table_id, owner_field_id, relation_type, "
                    + "display_config, child_config, managed_field, create_time, update_time) "
                    + "VALUES ('tr1', 't1', 't1', 'f1', 'ONE_TO_ONE', '{}', '{}', 1, 'now', 'now')");

            ScriptUtils.executeSqlScript(connection,
                    new ClassPathResource("db/migration/V9__remove_legacy_layout_fields.sql"));

            assertColumnAbsent(statement, "sys_data_relation", "list_field_ids");
            assertColumnAbsent(statement, "sys_list_layout", "button_config");
            assertColumnAbsent(statement, "sys_table_relation", "display_config");
            assertColumnAbsent(statement, "sys_table_relation", "child_config");
            assertColumnAbsent(statement, "sys_table_relation", "managed_field");
            try (ResultSet result = statement.executeQuery(
                    "SELECT display_field_ids FROM sys_data_relation WHERE id='r1'")) {
                assertTrue(result.next());
                assertEquals("[\"name\"]", result.getString(1));
            }
            try (ResultSet result = statement.executeQuery(
                    "SELECT page_size FROM sys_list_layout WHERE id='l1'")) {
                assertTrue(result.next());
                assertEquals(20, result.getInt(1));
            }
        }
    }

    private void assertColumnAbsent(Statement statement, String table, String column) throws Exception {
        try (ResultSet result = statement.executeQuery(
                "SELECT COUNT(*) FROM pragma_table_info('" + table + "') WHERE name='" + column + "'")) {
            assertTrue(result.next());
            assertEquals(0, result.getInt(1), table + "." + column + " 应已删除");
        }
    }

    private String migrationName(int version) {
        return switch (version) {
            case 1 -> "init.sql";
            case 2 -> "relation_multi_display.sql";
            case 3 -> "form_create_mode.sql";
            case 4 -> "multi_form_and_buttons.sql";
            case 5 -> "table_relation.sql";
            case 6 -> "multi_detail.sql";
            case 7 -> "multi_list.sql";
            case 8 -> "detail_structure.sql";
            case 9 -> "remove_legacy_layout_fields.sql";
            case 10 -> "default_page_size_10.sql";
            case 11 -> "excel_templates.sql";
            case 12 -> "button_detail_layout.sql";
            case 13 -> "saved_filters.sql";
            case 14 -> "button_excel_template.sql";
            case 15 -> "list_relation_search.sql";
            case 16 -> "list_relation_columns.sql";
            case 17 -> "default_search_expanded.sql";
            case 18 -> "search_columns.sql";
            default -> throw new IllegalArgumentException("未知迁移版本: " + version);
        };
    }

    @Test
    void defaultSearchExpandedMigrationKeepsExistingListsCollapsed() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
             Statement statement = connection.createStatement()) {
            for (int version = 1; version <= 16; version++) {
                ScriptUtils.executeSqlScript(connection,
                        new ClassPathResource("db/migration/V" + version + "__" + migrationName(version)));
            }
            statement.executeUpdate("INSERT INTO sys_data_table "
                    + "(id, table_name, table_code, physical_name, create_time, update_time) "
                    + "VALUES ('t1', '迁移测试', 'MIGRATE', 'data_migrate', 'now', 'now')");
            statement.executeUpdate("INSERT INTO sys_list_layout "
                    + "(id, table_id, list_code, list_name, page_size, create_time, update_time) "
                    + "VALUES ('l1', 't1', 'DEFAULT', '默认列表', 10, 'now', 'now')");

            ScriptUtils.executeSqlScript(connection,
                    new ClassPathResource("db/migration/V17__default_search_expanded.sql"));

            try (ResultSet result = statement.executeQuery(
                    "SELECT default_search_expanded FROM sys_list_layout WHERE id='l1'")) {
                assertTrue(result.next());
                assertEquals(0, result.getInt(1));
            }
            statement.executeUpdate("INSERT INTO sys_list_layout "
                    + "(id, table_id, list_code, list_name, page_size, create_time, update_time) "
                    + "VALUES ('l2', 't1', 'compact', '精简列表', 10, 'now', 'now')");
            try (ResultSet result = statement.executeQuery(
                    "SELECT default_search_expanded FROM sys_list_layout WHERE id='l2'")) {
                assertTrue(result.next());
                assertEquals(0, result.getInt(1));
            }
        }
    }

    @Test
    void searchColumnsMigrationDefaultsExistingAndNewListsToTwo() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
             Statement statement = connection.createStatement()) {
            for (int version = 1; version <= 17; version++) {
                ScriptUtils.executeSqlScript(connection,
                        new ClassPathResource("db/migration/V" + version + "__" + migrationName(version)));
            }
            statement.executeUpdate("INSERT INTO sys_data_table "
                    + "(id, table_name, table_code, physical_name, create_time, update_time) "
                    + "VALUES ('t1', '迁移测试', 'MIGRATE', 'data_migrate', 'now', 'now')");
            statement.executeUpdate("INSERT INTO sys_list_layout "
                    + "(id, table_id, list_code, list_name, page_size, create_time, update_time) "
                    + "VALUES ('l1', 't1', 'DEFAULT', '默认列表', 10, 'now', 'now')");

            ScriptUtils.executeSqlScript(connection,
                    new ClassPathResource("db/migration/V18__search_columns.sql"));

            try (ResultSet result = statement.executeQuery(
                    "SELECT search_columns FROM sys_list_layout WHERE id='l1'")) {
                assertTrue(result.next());
                assertEquals(2, result.getInt(1));
            }
            statement.executeUpdate("INSERT INTO sys_list_layout "
                    + "(id, table_id, list_code, list_name, page_size, create_time, update_time) "
                    + "VALUES ('l2', 't1', 'compact', '精简列表', 10, 'now', 'now')");
            try (ResultSet result = statement.executeQuery(
                    "SELECT search_columns FROM sys_list_layout WHERE id='l2'")) {
                assertTrue(result.next());
                assertEquals(2, result.getInt(1));
            }
        }
    }

    @Test
    void keywordSearchMigrationDefaultsExistingAndNewListsToDisabled() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
             Statement statement = connection.createStatement()) {
            for (int version = 1; version <= 18; version++) {
                ScriptUtils.executeSqlScript(connection,
                        new ClassPathResource("db/migration/V" + version + "__" + migrationName(version)));
            }
            statement.executeUpdate("INSERT INTO sys_data_table "
                    + "(id, table_name, table_code, physical_name, create_time, update_time) "
                    + "VALUES ('t1', '迁移测试', 'MIGRATE', 'data_migrate', 'now', 'now')");
            statement.executeUpdate("INSERT INTO sys_list_layout "
                    + "(id, table_id, list_code, list_name, page_size, create_time, update_time) "
                    + "VALUES ('l1', 't1', 'DEFAULT', '默认列表', 10, 'now', 'now')");

            ScriptUtils.executeSqlScript(connection,
                    new ClassPathResource("db/migration/V19__keyword_search_enabled.sql"));

            try (ResultSet result = statement.executeQuery(
                    "SELECT keyword_search_enabled FROM sys_list_layout WHERE id='l1'")) {
                assertTrue(result.next());
                assertEquals(0, result.getInt(1));
            }
            statement.executeUpdate("INSERT INTO sys_list_layout "
                    + "(id, table_id, list_code, list_name, page_size, create_time, update_time) "
                    + "VALUES ('l2', 't1', 'compact', '精简列表', 10, 'now', 'now')");
            try (ResultSet result = statement.executeQuery(
                    "SELECT keyword_search_enabled FROM sys_list_layout WHERE id='l2'")) {
                assertTrue(result.next());
                assertEquals(0, result.getInt(1));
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
