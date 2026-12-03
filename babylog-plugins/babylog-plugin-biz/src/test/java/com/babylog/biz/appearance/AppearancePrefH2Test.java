package com.babylog.biz.appearance;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 外观偏好 H2 真库夹具（链 C 首节点，契约 {@code 40} 号 §4.1 / §八-1
 * 「H2 夹具建表须跟着 DDL 补列」；沿用 {@code ExpenseH2PrecisionTest} 范式）。
 *
 * <p>用 H2 内存库镜像 {@code V2.2.29__bl_appearance_pref.sql} 的建表（去 MySQL 专有
 * ENGINE / COLLATE / COMMENT），逐列对齐：{@code user_id BIGINT NOT NULL} 无 DEFAULT、
 * {@code skin VARCHAR(8) NOT NULL DEFAULT 'A'}、
 * {@code appearance_mode VARCHAR(12) NOT NULL DEFAULT 'SYSTEM'}、
 * {@code deleted TINYINT NOT NULL DEFAULT 0}、审计四列、{@code UNIQUE(user_id)}。
 *
 * <p>钉死四件事：① DDL 列齐（BadSqlGrammar 坑）；② UNIQUE 单账号一行；
 * ③ 盖章坑漏写 user_id 撞 NOT NULL；④ 默认值 A × SYSTEM 与软删复位
 * （模拟 deleted=1 行 → PUT 覆盖复位 → 读侧 deleted=0 过滤）。
 *
 * <p>不启动 Spring / MyBatis-Plus，只用真 H2 JDBC；Service 盖章与分支由
 * {@code AppearancePrefServiceTest}（Mockito）覆盖，反射契约由
 * {@code AppearancePrefContractLockTest} 覆盖，三者合起来是完整验证链。
 */
class AppearancePrefH2Test {

    private DataSource dataSource;

    @BeforeEach
    void setUp() throws Exception {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:appearance_pref_" + System.nanoTime() + ";DB_CLOSE_DELAY=-1");
        ds.setUser("sa");
        this.dataSource = ds;
        // 逐列镜像 V2.2.29（H2 兼容写法：去 MySQL ENGINE/COLLATE/COMMENT，表级 UNIQUE）
        try (Connection conn = ds.getConnection(); Statement st = conn.createStatement()) {
            st.execute("CREATE TABLE bl_appearance_pref (" +
                    "id BIGINT NOT NULL PRIMARY KEY," +
                    "user_id BIGINT NOT NULL," +
                    "skin VARCHAR(8) NOT NULL DEFAULT 'A'," +
                    "appearance_mode VARCHAR(12) NOT NULL DEFAULT 'SYSTEM'," +
                    "deleted TINYINT NOT NULL DEFAULT 0," +
                    "create_by BIGINT DEFAULT NULL," +
                    "create_time TIMESTAMP DEFAULT NULL," +
                    "update_by BIGINT DEFAULT NULL," +
                    "update_time TIMESTAMP DEFAULT NULL," +
                    "CONSTRAINT uk_appearance_user UNIQUE (user_id))");
        }
    }

    @Test
    void ddlColumnsMatchMigrationOneByOne() throws Exception {
        try (Connection conn = dataSource.getConnection();
             ResultSet rs = conn.getMetaData().getColumns(null, null, "BL_APPEARANCE_PREF", null)) {
            java.util.List<String> columns = new java.util.ArrayList<>();
            while (rs.next()) {
                columns.add(rs.getString("COLUMN_NAME"));
            }
            assertThat(columns).containsExactlyInAnyOrder(
                    "ID", "USER_ID", "SKIN", "APPEARANCE_MODE", "DELETED",
                    "CREATE_BY", "CREATE_TIME", "UPDATE_BY", "UPDATE_TIME");
            assertThat(columns).doesNotContain("VERSION", "SERVER_UPDATED_AT", "CHILD_ID", "AMOUNT");
        }
    }

    @Test
    void defaultsAreSkinAAndModeSystem() throws Exception {
        // 省略两业务列，让 DDL DEFAULT 生效（40 号 §6.1）；NOT NULL 列不可显式 setNull
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO bl_appearance_pref (id, user_id, deleted) VALUES (?, ?, 0)")) {
            ps.setLong(1, 1L);
            ps.setLong(2, 1001L);
            ps.executeUpdate();
        }
        assertThat(read(1L, "skin")).isEqualTo("A");
        assertThat(read(1L, "appearance_mode")).isEqualTo("SYSTEM");
    }

    @Test
    void userIdNotNullRejectsUnstampedRow() throws Exception {
        // 漏写 user_id（NULL）撞 NOT NULL → 整条拒收（V2.2.18 坑的 DB 兜底）
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO bl_appearance_pref (id, skin, appearance_mode, deleted) "
                             + "VALUES (?, 'A', 'SYSTEM', 0)")) {
            ps.setLong(1, 99L);
            org.junit.jupiter.api.Assertions.assertThrows(java.sql.SQLException.class, ps::executeUpdate);
        }
        assertThat(countRows()).isZero();
    }

    @Test
    void uniqueUserIdEnforcesSingleRowPerAccount() throws Exception {
        insert(1L, 1001L, "A", "SYSTEM", 0);
        // 同一账号第二行撞 UNIQUE → 拒收（40 号 §3.3 单账号一行，PUT 必须 upsert 而非 insert）
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO bl_appearance_pref (id, user_id, skin, appearance_mode, deleted) "
                             + "VALUES (?, ?, 'B', 'DARK', 0)")) {
            ps.setLong(1, 2L);
            ps.setLong(2, 1001L);
            org.junit.jupiter.api.Assertions.assertThrows(java.sql.SQLException.class, ps::executeUpdate);
        }
        assertThat(countRows()).isEqualTo(1);
        // 不同账号可各占一行（单账号隔离，不走家庭可见）
        insert(3L, 2002L, "C", "NIGHT", 0);
        assertThat(countRows()).isEqualTo(2);
        assertThat(read(3L, "skin")).isEqualTo("C");
    }

    @Test
    void softDeletedRowCanBeRestoredByOverwriteAndThenVisible() throws Exception {
        // 模拟历史软删行（本节点无 DELETE 端点，此处构造防御场景）
        insert(1L, 1001L, "A", "SYSTEM", 0);
        try (Connection conn = dataSource.getConnection(); Statement st = conn.createStatement()) {
            st.execute("UPDATE bl_appearance_pref SET deleted = 1 WHERE id = 1");
        }
        assertThat(countVisible()).isZero();   // 读侧恒 deleted=0 过滤

        // PUT 覆盖分支（等价 Mapper overwriteById 的 SQL 语义）：整条覆盖 + 复位 deleted=0
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "UPDATE bl_appearance_pref SET skin = ?, appearance_mode = ?, deleted = 0 "
                             + "WHERE id = ?")) {
            ps.setString(1, "B");
            ps.setString(2, "DARK");
            ps.setLong(3, 1L);
            assertThat(ps.executeUpdate()).isEqualTo(1);
        }
        assertThat(countVisible()).isEqualTo(1);
        assertThat(read(1L, "skin")).isEqualTo("B");
        assertThat(read(1L, "appearance_mode")).isEqualTo("DARK");
        assertThat(read(1L, "deleted")).isEqualTo("0");
    }

    // ------------------------------------------------------------------

    private void insert(long id, long userId, String skin, String mode, int deleted) throws Exception {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO bl_appearance_pref (id, user_id, skin, appearance_mode, deleted) "
                             + "VALUES (?, ?, ?, ?, ?)")) {
            ps.setLong(1, id);
            ps.setLong(2, userId);
            if (skin == null) {
                ps.setNull(3, java.sql.Types.VARCHAR);
            } else {
                ps.setString(3, skin);
            }
            if (mode == null) {
                ps.setNull(4, java.sql.Types.VARCHAR);
            } else {
                ps.setString(4, mode);
            }
            ps.setInt(5, deleted);
            ps.executeUpdate();
        }
    }

    private String read(long id, String column) throws Exception {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT " + column + " FROM bl_appearance_pref WHERE id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                return rs.getString(1);
            }
        }
    }

    private int countRows() throws Exception {
        return count("SELECT COUNT(*) FROM bl_appearance_pref");
    }

    private int countVisible() throws Exception {
        return count("SELECT COUNT(*) FROM bl_appearance_pref WHERE deleted = 0");
    }

    private int count(String sql) throws Exception {
        try (Connection conn = dataSource.getConnection();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
