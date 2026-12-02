package com.babylog.biz.product.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.babylog.biz.api.enums.BabyLogErrorCode;
import com.babylog.biz.entity.BlProduct;
import com.babylog.biz.entity.BlProductPref;
import com.babylog.biz.mapper.BlProductMapper;
import com.babylog.biz.mapper.BlProductPrefMapper;
import com.babylog.biz.product.dto.ProductEditCmd;
import com.babylog.biz.product.vo.ProductVO;
import com.babylog.biz.sync.entity.BlProductSyncView;
import com.babylog.biz.sync.mapper.BlProductSyncViewMapper;
import com.babylog.common.core.exception.ServiceException;
import com.babylog.common.core.page.PageResult;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 管理端内置产品维护单测。
 *
 * <p>最核心的两条契约：
 * ① 编辑必须置空 serverUpdatedAt（否则 MP 把旧游标 SET 回去，base 通道增量失效）；
 * ② 非内置行（is_builtin=0）一律 8349——App 通道不被管理端绕过。
 */
@ExtendWith(MockitoExtension.class)
class AdminProductServiceImplTest {

    private static final int BUILTIN = 1;

    @BeforeAll
    static void initMybatisPlusLambdaCache() {
        // 单测 JVM 没有 MP 启动引导：countDefaults() 的 .select(SFunction) 立即解析
        // 方法引用，需要实体 TableInfo 缓存，否则抛 can not find lambda cache
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, BlProduct.class);
        TableInfoHelper.initTableInfo(assistant, BlProductPref.class);
        // K16 / Q6：allocateBuiltinId 的 lambdaQuery().select(SFunction) 需要视图实体的 TableInfo 缓存
        TableInfoHelper.initTableInfo(assistant, BlProductSyncView.class);
    }

    @Mock
    private BlProductMapper productMapper;

    @Mock
    private BlProductPrefMapper productPrefMapper;

    @Mock
    private BlProductSyncViewMapper productSyncViewMapper;

    @InjectMocks
    private AdminProductServiceImpl service;

    private static BlProduct builtinRow(long id) {
        BlProduct row = new BlProduct();
        row.setId(id);
        row.setCategory("FORMULA");
        row.setBrand("伊可新");
        row.setName("维生素 AD 滴剂");
        row.setIsBuiltin(BUILTIN);
        row.setEnabled(1);
        row.setSortOrder(5);
        row.setVersion(7L);
        row.setServerUpdatedAt(LocalDateTime.of(2026, 11, 12, 10, 0));
        return row;
    }

    private static ProductEditCmd editCmd() {
        ProductEditCmd cmd = new ProductEditCmd();
        cmd.setCategory("SUPPLEMENT");
        cmd.setBrand("新品牌");
        cmd.setName("新品名");
        cmd.setSpec("15ml");
        cmd.setDefaultDose("每日 1 粒");
        cmd.setSortOrder(88);
        cmd.setNote("备注");
        cmd.setIconPath("file-123");
        cmd.setEnabled(0);
        return cmd;
    }

    @Test
    void page_mapsRowsToVo() {
        BlProduct row = builtinRow(10L);
        Page<BlProduct> page = new Page<>(1, 10);
        page.setRecords(List.of(row));
        page.setTotal(1);
        when(productMapper.selectPage(any(), any())).thenReturn(page);
        when(productPrefMapper.selectList(any())).thenReturn(List.of());

        PageResult<ProductVO> result = service.page(new com.babylog.biz.product.dto.ProductPageQuery());

        assertThat(result.getTotal()).isEqualTo(1);
        ProductVO vo = result.getList().get(0);
        assertThat(vo.getId()).isEqualTo(10L);
        assertThat(vo.getSortOrder()).isEqualTo(5);
        assertThat(vo.getDefaultCount()).isZero();
        assertThat(vo.getVersion()).isEqualTo(7L);
        assertThat(vo.getServerUpdatedAt()).isNotNull();
    }

    @Test
    void page_aggregatesDefaultCountAcrossAccounts() {
        // M67 需求 #8：后台可查看默认值（不提供设置/取消）——聚合 is_default=1 偏好行数
        BlProduct row = builtinRow(10L);
        Page<BlProduct> page = new Page<>(1, 10);
        page.setRecords(List.of(row));
        page.setTotal(1);
        when(productMapper.selectPage(any(), any())).thenReturn(page);
        BlProductPref p1 = new BlProductPref();
        p1.setProductId(10L);
        BlProductPref p2 = new BlProductPref();
        p2.setProductId(10L);
        when(productPrefMapper.selectList(any())).thenReturn(List.of(p1, p2));

        PageResult<ProductVO> result = service.page(new com.babylog.biz.product.dto.ProductPageQuery());

        assertThat(result.getList().get(0).getDefaultCount()).isEqualTo(2L);
    }

    @Test
    void edit_appliesFieldsAndNullsServerUpdatedAt() {
        BlProduct row = builtinRow(10L);
        when(productMapper.selectById(10L)).thenReturn(row);
        when(productMapper.updateById(any(BlProduct.class))).thenReturn(1);

        service.edit(10L, editCmd());

        ArgumentCaptor<BlProduct> captor = ArgumentCaptor.forClass(BlProduct.class);
        verify(productMapper).updateById(captor.capture());
        BlProduct saved = captor.getValue();
        assertThat(saved.getCategory()).isEqualTo("SUPPLEMENT");
        assertThat(saved.getBrand()).isEqualTo("新品牌");
        assertThat(saved.getName()).isEqualTo("新品名");
        assertThat(saved.getSpec()).isEqualTo("15ml");
        assertThat(saved.getDefaultDose()).isEqualTo("每日 1 粒");
        assertThat(saved.getSortOrder()).isEqualTo(88);
        assertThat(saved.getNote()).isEqualTo("备注");
        assertThat(saved.getIconPath()).isEqualTo("file-123");
        assertThat(saved.getEnabled()).isZero();
        // 关键契约：游标列置空交给数据库 ON UPDATE；version 字段保持加载值（乐观锁拦截器负责 +1）
        assertThat(saved.getServerUpdatedAt()).isNull();
        assertThat(saved.getVersion()).isEqualTo(7L);
        assertThat(saved.getUpdatedAt()).isNotNull();
        // 通道隔离字段不可改
        assertThat(saved.getIsBuiltin()).isEqualTo(BUILTIN);
    }

    @Test
    void edit_optimisticLockMissTreatedAsNotFound() {
        BlProduct row = builtinRow(10L);
        when(productMapper.selectById(10L)).thenReturn(row);
        when(productMapper.updateById(any(BlProduct.class))).thenReturn(0);

        assertThatThrownBy(() -> service.edit(10L, editCmd()))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(BabyLogErrorCode.PRODUCT_NOT_FOUND.getCode());
    }

    @Test
    void edit_rejectsUserCreatedProduct() {
        // App 通道隔离红线：用户自建行（is_builtin=0）管理端不得触碰
        BlProduct userRow = builtinRow(900000000000000001L);
        userRow.setIsBuiltin(0);
        when(productMapper.selectById(900000000000000001L)).thenReturn(userRow);

        assertThatThrownBy(() -> service.edit(900000000000000001L, editCmd()))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(BabyLogErrorCode.PRODUCT_NOT_BUILTIN.getCode());
        verify(productMapper, never()).updateById(any(BlProduct.class));
    }

    @Test
    void edit_rejectsMissingRow() {
        when(productMapper.selectById(404L)).thenReturn(null);

        assertThatThrownBy(() -> service.edit(404L, editCmd()))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(BabyLogErrorCode.PRODUCT_NOT_FOUND.getCode());
    }

    @Test
    void remove_softDeletesBuiltinRow() {
        when(productMapper.selectById(91L)).thenReturn(builtinRow(91L));

        service.remove(91L);

        // @TableLogic 逻辑删除：墓碑经 base 通道下发，App 端隐藏该产品
        verify(productMapper).deleteById(91L);
    }

    // ---------- K16 / Q6：新增内置产品 POST /babylog/product ----------

    private static BlProductSyncView usedId(long id, int deleted) {
        BlProductSyncView row = new BlProductSyncView();
        row.setId(id);
        row.setDeleted(deleted);
        return row;
    }

    @Test
    void create_stampsBuiltinFieldsAndLeavesCursorToDb() {
        when(productSyncViewMapper.selectList(any())).thenReturn(List.of());

        long id = service.create(editCmd());

        assertThat(id).isEqualTo(31L);
        ArgumentCaptor<BlProduct> captor = ArgumentCaptor.forClass(BlProduct.class);
        verify(productMapper).insert(captor.capture());
        BlProduct saved = captor.getValue();
        assertThat(saved.getId()).isEqualTo(31L);
        // 服务端盖章：产物恒内置行（37 号 §8.2），不接受客户端传 is_builtin / user_id / device_id
        assertThat(saved.getIsBuiltin()).isEqualTo(BUILTIN);
        assertThat(saved.getUserId()).isZero();
        assertThat(saved.getDeviceId()).isEqualTo("builtin");
        assertThat(saved.getVersion()).isEqualTo(1L);
        // 字段来自 ProductEditCmd，与编辑同口径
        assertThat(saved.getCategory()).isEqualTo("SUPPLEMENT");
        assertThat(saved.getBrand()).isEqualTo("新品牌");
        assertThat(saved.getName()).isEqualTo("新品名");
        assertThat(saved.getSpec()).isEqualTo("15ml");
        assertThat(saved.getDefaultDose()).isEqualTo("每日 1 粒");
        assertThat(saved.getSortOrder()).isEqualTo(88);
        assertThat(saved.getNote()).isEqualTo("备注");
        assertThat(saved.getIconPath()).isEqualTo("file-123");
        assertThat(saved.getEnabled()).isZero();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isEqualTo(saved.getCreatedAt());
        // 游标列保持 null：交 DB DEFAULT CURRENT_TIMESTAMP(3) 盖章，base 通道按 since 才拉得到；
        // deleted 由 AuditMetaObjectHandler 填 0，业务代码不碰
        assertThat(saved.getServerUpdatedAt()).isNull();
        assertThat(saved.getDeleted()).isNull();
    }

    @Test
    void create_monotonicIdNeverReusesTombstone() {
        // 31 是已软删的墓碑（deleted=1），业务 Mapper 的 @TableLogic 看不见；
        // 同步视图 Mapper 看得见 ⇒ 下一个必为 32，不回退、不撞主键、不复活旧 id
        when(productSyncViewMapper.selectList(any()))
                .thenReturn(List.of(usedId(30L, 0), usedId(31L, 1)));

        long id = service.create(editCmd());

        assertThat(id).isEqualTo(32L);
        ArgumentCaptor<BlProduct> captor = ArgumentCaptor.forClass(BlProduct.class);
        verify(productMapper).insert(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo(32L);
    }

    @Test
    void create_rejectsExhaustedIdSegment() {
        when(productSyncViewMapper.selectList(any())).thenReturn(List.of(usedId(90L, 0)));

        assertThatThrownBy(() -> service.create(editCmd()))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("31~90");
        verify(productMapper, never()).insert(any(BlProduct.class));
    }

    @Test
    void remove_rejectsUserCreatedAndMissingRows() {
        BlProduct userRow = builtinRow(900000000000000002L);
        userRow.setIsBuiltin(0);
        when(productMapper.selectById(900000000000000002L)).thenReturn(userRow);
        when(productMapper.selectById(404L)).thenReturn(null);

        assertThatThrownBy(() -> service.remove(900000000000000002L))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(BabyLogErrorCode.PRODUCT_NOT_BUILTIN.getCode());
        assertThatThrownBy(() -> service.remove(404L))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(BabyLogErrorCode.PRODUCT_NOT_FOUND.getCode());
        verify(productMapper, never()).deleteById(anyLong());
    }
}
