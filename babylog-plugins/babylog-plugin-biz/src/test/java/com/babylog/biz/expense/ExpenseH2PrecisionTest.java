package com.babylog.biz.expense;

import com.babylog.biz.expense.support.ExpenseMoney;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * R4 金额真库精度测试（K15 / M83，契约 {@code 37} 号 §五 / §七「H2 夹具跟着 DDL 补列」）。
 *
 * <p>用 H2 内存库镜像 {@code V2.2.24__bl_expenses.sql} 的建表（含三列
 * {@code DECIMAL(10,2)}、{@code user_id BIGINT NOT NULL}、{@code deleted} 软删），
 * 走真 JDBC 落库/读回，钉死两件事：
 * <ul>
 *   <li>金额以 {@link BigDecimal} 存取，DB 侧 2 位定点小数、<b>无浮点尾差</b>
 *       （{@code 0.10}、{@code 99999999.99}、{@code 0.1+0.2=0.30} 均精确）；</li>
 *   <li>{@code user_id NOT NULL} 兜底：漏盖章（NULL）被 DB 拒绝，
 *       呼应 {@code V2.2.18:9-10} 教训；{@code deleted=0} 读侧过滤口径。</li>
 * </ul>
 *
 * <p>本测试不启动 Spring / MyBatis-Plus，只用真 H2 JDBC；Service 层盖章与
 * visibleUserIds 由 {@code ExpenseServiceTest}（Mockito）覆盖，JSON 往返由
 * {@code ExpenseJsonContractTest} 覆盖，三者合起来是完整验证链。
 */
class ExpenseH2PrecisionTest {

    private DataSource dataSource;

    @BeforeEach
    void setUp() throws Exception {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:expense_precision_" + System.nanoTime() + ";DB_CLOSE_DELAY=-1");
        ds.setUser("sa");
        this.dataSource = ds;
        // 逐列镜像 V2.2.24__bl_expenses.sql（H2 兼容写法：去 MySQL 专有 ENGINE/COLLATE/COMMENT）
        try (Connection conn = ds.getConnection(); Statement st = conn.createStatement()) {
            st.execute("CREATE TABLE bl_expenses (" +
                    "id BIGINT NOT NULL PRIMARY KEY," +
                    "user_id BIGINT NOT NULL," +
                    "child_id BIGINT DEFAULT NULL," +
                    "category VARCHAR(32) NOT NULL," +
                    "product_id BIGINT DEFAULT NULL," +
                    "product_name_snapshot VARCHAR(100) DEFAULT NULL," +
                    "brand_snapshot VARCHAR(100) DEFAULT NULL," +
                    "spec_snapshot VARCHAR(100) DEFAULT NULL," +
                    "amount DECIMAL(10,2) NOT NULL," +
                    "quantity DECIMAL(10,2) DEFAULT NULL," +
                    "unit_price DECIMAL(10,2) DEFAULT NULL," +
                    "purchased_at BIGINT NOT NULL," +
                    "channel VARCHAR(32) DEFAULT NULL," +
                    "merchant VARCHAR(100) DEFAULT NULL," +
                    "note VARCHAR(500) DEFAULT NULL," +
                    "deleted TINYINT NOT NULL DEFAULT 0," +
                    "create_by BIGINT DEFAULT NULL," +
                    "create_time TIMESTAMP DEFAULT NULL," +
                    "update_by BIGINT DEFAULT NULL," +
                    "update_time TIMESTAMP DEFAULT NULL)");
        }
    }

    @Test
    void bigDecimalRoundTripKeepsTwoDecimalPlacesWithoutFloatTail() throws Exception {
        // 落库：全程 BigDecimal（String→BigDecimal，绝不经过 double）
        insert(1L, 1001L, ExpenseMoney.parse("12.50"), ExpenseMoney.parse("2"), ExpenseMoney.parse("6.25"));
        insert(2L, 1001L, ExpenseMoney.parse("0.10"), null, null);
        insert(3L, 1001L, ExpenseMoney.parse("99999999.99"), null, null);
        // 0.1 + 0.2 用 BigDecimal 相加 = 0.30，验证无 0.30000000000000004 尾差
        insert(4L, 1001L, ExpenseMoney.parse("0.1").add(ExpenseMoney.parse("0.2")), null, null);

        assertThat(readAmount(1L)).isEqualByComparingTo(new BigDecimal("12.50"));
        assertThat(readAmount(1L).scale()).isEqualTo(2);
        assertThat(readAmount(2L)).isEqualByComparingTo(new BigDecimal("0.10"));
        assertThat(readAmount(3L)).isEqualByComparingTo(new BigDecimal("99999999.99"));
        assertThat(readAmount(4L)).isEqualByComparingTo(new BigDecimal("0.30"));
        assertThat(ExpenseMoney.format(readAmount(4L))).isEqualTo("0.30");

        // 可选金额列 NULL 读回仍是 null（null 键缺省）
        assertThat(readNullable(1L, "unit_price")).isEqualByComparingTo(new BigDecimal("6.25"));
        assertThat(readNullable(2L, "quantity")).isNull();
    }

    @Test
    void userIdNotNullRejectsUnstampedRow() throws Exception {
        // 漏写 user_id（NULL）撞 NOT NULL → 整条拒收（V2.2.18 坑的 DB 兜底）
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO bl_expenses (id, category, amount, purchased_at, deleted) "
                             + "VALUES (?, ?, ?, ?, 0)")) {
            ps.setLong(1, 99L);
            ps.setString(2, "OTHER");
            ps.setBigDecimal(3, ExpenseMoney.parse("1.00"));
            ps.setLong(4, 1737001800000L);
            org.junit.jupiter.api.Assertions.assertThrows(java.sql.SQLException.class, ps::executeUpdate);
        }
        assertThat(countRows()).isZero();
    }

    @Test
    void deletedZeroReadSideFilter() throws Exception {
        insert(1L, 1001L, ExpenseMoney.parse("10.00"), null, null);
        insert(2L, 1001L, ExpenseMoney.parse("20.00"), null, null);
        // 模拟软删：deleted=1
        try (Connection conn = dataSource.getConnection(); Statement st = conn.createStatement()) {
            st.execute("UPDATE bl_expenses SET deleted = 1 WHERE id = 2");
        }
        assertThat(countVisible()).isEqualTo(1);   // 读侧恒 deleted=0 过滤
    }

    // ------------------------------------------------------------------

    private void insert(long id, long userId, BigDecimal amount,
                        BigDecimal quantity, BigDecimal unitPrice) throws Exception {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO bl_expenses (id, user_id, category, amount, quantity, unit_price, "
                             + "purchased_at, deleted) VALUES (?, ?, ?, ?, ?, ?, ?, 0)")) {
            ps.setLong(1, id);
            ps.setLong(2, userId);
            ps.setString(3, "FORMULA");
            ps.setBigDecimal(4, amount);
            ps.setBigDecimal(5, quantity);
            ps.setBigDecimal(6, unitPrice);
            ps.setLong(7, 1737001800000L);
            ps.executeUpdate();
        }
    }

    private BigDecimal readAmount(long id) throws Exception {
        return readNullable(id, "amount");
    }

    private BigDecimal readNullable(long id, String column) throws Exception {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT " + column + " FROM bl_expenses WHERE id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                return rs.getBigDecimal(1);
            }
        }
    }

    private int countRows() throws Exception {
        return count("SELECT COUNT(*) FROM bl_expenses");
    }

    private int countVisible() throws Exception {
        return count("SELECT COUNT(*) FROM bl_expenses WHERE deleted = 0");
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
