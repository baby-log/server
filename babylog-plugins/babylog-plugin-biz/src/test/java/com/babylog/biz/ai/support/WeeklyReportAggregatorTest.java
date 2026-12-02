package com.babylog.biz.ai.support;

import com.babylog.biz.entity.BlAttachment;
import com.babylog.biz.entity.BlDiaper;
import com.babylog.biz.entity.BlFeeding;
import com.babylog.biz.entity.BlFollowUp;
import com.babylog.biz.entity.BlMeasurement;
import com.babylog.biz.entity.BlMedication;
import com.babylog.biz.entity.BlPumpSession;
import com.babylog.biz.entity.BlSleep;
import com.babylog.biz.entity.BlVaccination;
import com.babylog.biz.entity.BlVisit;
import com.babylog.biz.mapper.BlDiaperMapper;
import com.babylog.biz.mapper.BlFeedingMapper;
import com.babylog.biz.mapper.BlFollowUpMapper;
import com.babylog.biz.mapper.BlMeasurementMapper;
import com.babylog.biz.mapper.BlMedicationMapper;
import com.babylog.biz.mapper.BlPumpSessionMapper;
import com.babylog.biz.mapper.BlSleepMapper;
import com.babylog.biz.mapper.BlVaccinationMapper;
import com.babylog.biz.mapper.BlVisitMapper;
import com.babylog.biz.sync.support.SyncAccessScope;
import com.babylog.biz.sync.support.SyncAccessScopeResolver;
import com.babylog.biz.sync.support.SyncCategory;
import com.babylog.biz.sync.support.SyncTable;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 育儿周报聚合器单测（K16 / 「周报 stats 补医疗类」）。
 *
 * <p>纯 Mockito（不连库）。锁四件事：
 * <ul>
 *   <li>① MEDICAL 可读 → 4 张表计数 + 合计可人工核对，readableCategories 含 MEDICAL；</li>
 *   <li>② MEDICAL 不可读 → 5 个医疗数字恒 0、4 个医疗 Mapper 零调用（权限不绕过）；</li>
 *   <li>③ 查询按业务发生时刻列（started_at / actual_date / visited_at），不按 created_at；</li>
 *   <li>④ attachments 有意不计入：实体无 child_id、构造器不注入 BlAttachmentMapper，
 *       且 SyncTable 的 MEDICAL 分类仍保持 5 张表（19 张同步表锁零改动）。</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class WeeklyReportAggregatorTest {

    private static final long USER = 1001L;
    private static final long CHILD = 7L;
    private static final long FROM = 1736000000000L;
    private static final long TO = FROM + 7L * 86_400_000L;

    @Mock
    private SyncAccessScopeResolver scopeResolver;
    @Mock
    private BlFeedingMapper feedingMapper;
    @Mock
    private BlDiaperMapper diaperMapper;
    @Mock
    private BlSleepMapper sleepMapper;
    @Mock
    private BlPumpSessionMapper pumpMapper;
    @Mock
    private BlMeasurementMapper measurementMapper;
    @Mock
    private BlMedicationMapper medicationMapper;
    @Mock
    private BlVaccinationMapper vaccinationMapper;
    @Mock
    private BlFollowUpMapper followUpMapper;
    @Mock
    private BlVisitMapper visitMapper;

    private WeeklyReportAggregator aggregator;

    @BeforeAll
    static void initMybatisPlusLambdaCache() {
        // LambdaQueryWrapper 会立即解析方法引用；单测 JVM 无 MP 启动引导，需先注册 TableInfo
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        for (Class<?> type : List.of(BlFeeding.class, BlDiaper.class, BlSleep.class,
                BlPumpSession.class, BlMeasurement.class, BlMedication.class,
                BlVaccination.class, BlFollowUp.class, BlVisit.class)) {
            TableInfoHelper.initTableInfo(assistant, type);
        }
    }

    @BeforeEach
    void setUp() {
        aggregator = new WeeklyReportAggregator(scopeResolver, feedingMapper, diaperMapper,
                sleepMapper, pumpMapper, measurementMapper, medicationMapper,
                vaccinationMapper, followUpMapper, visitMapper);
    }

    // ==================================================================
    // 1. MEDICAL 可读：4 表计数与合计
    // ==================================================================

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void medicalReadableAggregatesFourTablesAndTotal() {
        when(scopeResolver.resolveAccess(USER)).thenReturn(scope(EnumSet.of(SyncCategory.MEDICAL)));
        when(medicationMapper.selectList(any(Wrapper.class))).thenReturn(rows(BlMedication.class, 3));
        when(vaccinationMapper.selectList(any(Wrapper.class))).thenReturn(rows(BlVaccination.class, 1));
        when(followUpMapper.selectList(any(Wrapper.class))).thenReturn(rows(BlFollowUp.class, 2));
        when(visitMapper.selectList(any(Wrapper.class))).thenReturn(rows(BlVisit.class, 4));

        var result = aggregator.aggregate(USER, CHILD, FROM, TO);

        assertThat(result.stats().getMedicationCount()).isEqualTo(3);
        assertThat(result.stats().getVaccinationCount()).isEqualTo(1);
        assertThat(result.stats().getFollowUpCount()).isEqualTo(2);
        assertThat(result.stats().getVisitCount()).isEqualTo(4);
        assertThat(result.stats().getMedicalCount()).isEqualTo(10);   // 3 + 1 + 2 + 4，恒可人工核对
        assertThat(result.readableCategories()).containsExactly("MEDICAL");
        // 只让 MEDICAL 可读：其它 5 张表根本不查（权限减窄不产生越权读）
        verifyNoInteractions(feedingMapper, diaperMapper, sleepMapper, pumpMapper, measurementMapper);
    }

    // ==================================================================
    // 2. MEDICAL 不可读：恒 0 且零查询
    // ==================================================================

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void medicalNotReadableLeavesAllZerosAndSkipsMedicalQueries() {
        Set<SyncCategory> readable = EnumSet.complementOf(EnumSet.of(SyncCategory.MEDICAL));
        when(scopeResolver.resolveAccess(USER)).thenReturn(scope(readable));
        when(feedingMapper.selectList(any(Wrapper.class))).thenReturn(List.of());
        when(pumpMapper.selectList(any(Wrapper.class))).thenReturn(List.of());
        when(diaperMapper.selectList(any(Wrapper.class))).thenReturn(List.of());
        when(sleepMapper.selectList(any(Wrapper.class))).thenReturn(List.of());
        when(measurementMapper.selectList(any(Wrapper.class))).thenReturn(List.of());

        var result = aggregator.aggregate(USER, CHILD, FROM, TO);

        assertThat(result.stats().getMedicalCount()).isZero();
        assertThat(result.stats().getMedicationCount()).isZero();
        assertThat(result.stats().getVaccinationCount()).isZero();
        assertThat(result.stats().getFollowUpCount()).isZero();
        assertThat(result.stats().getVisitCount()).isZero();
        assertThat(result.readableCategories()).containsExactly("FEEDING", "CARE", "HEALTH");
        verifyNoInteractions(medicationMapper, vaccinationMapper, followUpMapper, visitMapper);
    }

    // ==================================================================
    // 3. 业务发生时刻口径
    // ==================================================================

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void medicalQueriesUseBusinessTimeColumnsNotCreatedAt() {
        when(scopeResolver.resolveAccess(USER)).thenReturn(scope(EnumSet.of(SyncCategory.MEDICAL)));
        when(medicationMapper.selectList(any(Wrapper.class))).thenReturn(List.of());
        when(vaccinationMapper.selectList(any(Wrapper.class))).thenReturn(List.of());
        when(followUpMapper.selectList(any(Wrapper.class))).thenReturn(List.of());
        when(visitMapper.selectList(any(Wrapper.class))).thenReturn(List.of());

        aggregator.aggregate(USER, CHILD, FROM, TO);

        ArgumentCaptor<LambdaQueryWrapper> med = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(medicationMapper).selectList(med.capture());
        assertThat(med.getValue().getSqlSegment())
                .contains("user_id", "child_id", "started_at").doesNotContain("created_at");

        ArgumentCaptor<LambdaQueryWrapper> vac = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(vaccinationMapper).selectList(vac.capture());
        assertThat(vac.getValue().getSqlSegment())
                .contains("user_id", "child_id", "actual_date").doesNotContain("created_at");

        ArgumentCaptor<LambdaQueryWrapper> fol = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(followUpMapper).selectList(fol.capture());
        assertThat(fol.getValue().getSqlSegment())
                .contains("user_id", "child_id", "actual_date").doesNotContain("created_at");

        ArgumentCaptor<LambdaQueryWrapper> vis = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(visitMapper).selectList(vis.capture());
        assertThat(vis.getValue().getSqlSegment())
                .contains("user_id", "child_id", "visited_at").doesNotContain("created_at");
    }

    // ==================================================================
    // 4. attachments 有意不计入 + 19 张表锁
    // ==================================================================

    @Test
    void attachmentsExcludedBecauseNoChildIdAndSyncLockUntouched() {
        // 附件只有 owner_type + owner_id，没有 child_id：按单宝宝口径无法精确过滤
        assertThat(Arrays.stream(BlAttachment.class.getDeclaredFields())
                .noneMatch(f -> "childId".equals(f.getName()))).isTrue();
        // 聚合器构造器不注入 BlAttachmentMapper（不引入跨表 JOIN，A5 / C4）
        assertThat(Arrays.stream(WeeklyReportAggregator.class.getDeclaredConstructors()[0]
                .getParameterTypes())
                .noneMatch(c -> c.getSimpleName().contains("Attachment"))).isTrue();
        // MEDICAL 分类仍是 5 张表，19 张同步表总锁零改动（本节点只改聚合，不改注册表）
        assertThat(Arrays.stream(SyncTable.values())
                .filter(t -> t.category() == SyncCategory.MEDICAL)
                .map(SyncTable::apiName)
                .toList())
                .containsExactlyInAnyOrder("medications", "vaccinations", "follow_ups",
                        "visits", "attachments");
        assertThat(SyncTable.values()).hasSize(19);
    }

    // ------------------------------------------------------------------

    private static SyncAccessScope scope(Set<SyncCategory> readable) {
        return new SyncAccessScope(9L, "OWNER", List.of(USER), readable, readable);
    }

    private static <T> List<T> rows(Class<T> type, int count) {
        List<T> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            try {
                out.add(type.getDeclaredConstructor().newInstance());
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }
        return out;
    }
}
