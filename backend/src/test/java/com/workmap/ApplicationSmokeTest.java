package com.workmap;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 启动冒烟测试：在独立的临时数据目录中验证 Spring 上下文、SQLite 初始化与迁移器。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "workmap.data-dir=target/test-data-${random.uuid}",
                "workmap.log-dir=target/test-logs-${random.uuid}"
        }
)
class ApplicationSmokeTest {

    @Autowired
    private JdbcClient jdbcClient;

    @Test
    void schemaIsMigratedAndCoreTablesExist() {
        Long applied = jdbcClient.sql("SELECT COUNT(*) FROM schema_history").query(Long.class).single();
        assertTrue(applied >= 1, "至少应应用 V1 迁移脚本");
        Long tables = jdbcClient.sql("""
                SELECT COUNT(*) FROM sqlite_master
                WHERE type = 'table' AND name IN
                ('users','sessions','action_tokens','audit_logs','system_settings',
                 'teams','team_members','team_task_statuses','versions','tasks','task_assignees',
                 'task_notes','notifications','task_deadline_history')
                """).query(Long.class).single();
        assertTrue(tables == 14, "14 张核心业务表应全部创建");
    }
}