package com.babylog.biz.product.service.impl;

import com.babylog.biz.api.enums.BabyLogErrorCode;
import com.babylog.biz.entity.BlProduct;
import com.babylog.biz.entity.BlProductPref;
import com.babylog.biz.mapper.BlProductMapper;
import com.babylog.biz.mapper.BlProductPrefMapper;
import com.babylog.biz.product.dto.ProductEditCmd;
import com.babylog.biz.product.dto.ProductPageQuery;
import com.babylog.biz.product.service.AdminProductService;
import com.babylog.biz.product.vo.ProductVO;
import com.babylog.biz.support.PageUtils;
import com.babylog.biz.sync.entity.BlProductSyncView;
import com.babylog.biz.sync.mapper.BlProductSyncViewMapper;
import com.babylog.common.core.exception.ServiceException;
import com.babylog.common.core.page.PageResult;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 管理端内置产品维护实现。
 *
 * <p>写路径细节（见接口 Javadoc）：编辑走「selectById 载入 → 改字段 →
 * 置空 serverUpdatedAt → updateById」。置空是关键——不置空的话 MP 会把
 * SELECT 出来的旧游标值显式 SET 回去，数据库的 ON UPDATE CURRENT_TIMESTAMP(3)
 * 不触发，App 端 base 通道（按 server_updated_at 增量）永远看不到这次改动。
 */
@Service
public class AdminProductServiceImpl implements AdminProductService {

    private static final int BUILTIN = 1;
    /** 内置行是全局基础数据，不属于任何账号（V2.2.8 seed 口径） */
    private static final long BUILTIN_USER_ID = 0L;
    private static final String BUILTIN_DEVICE_ID = "builtin";
    /**
     * 新增内置行的 id 分配段：V2.2.8 seed 占 1~30（在售）与 91/92（deleted=1 墓碑），
     * 31~90 空闲。刻意避开 91/92 墓碑——它们的主键还在，撞上去会直接主键冲突。
     */
    private static final long NEW_ID_MIN = 31L;
    private static final long NEW_ID_MAX = 90L;

    private final BlProductMapper productMapper;
    private final BlProductPrefMapper productPrefMapper;
    /** 同步视图 Mapper（无 @TableLogic）：分配 id 时必须能看到 deleted=1 的墓碑，见 allocateBuiltinId */
    private final BlProductSyncViewMapper productSyncViewMapper;

    public AdminProductServiceImpl(BlProductMapper productMapper, BlProductPrefMapper productPrefMapper,
                                   BlProductSyncViewMapper productSyncViewMapper) {
        this.productMapper = productMapper;
        this.productPrefMapper = productPrefMapper;
        this.productSyncViewMapper = productSyncViewMapper;
    }

    @Override
    public PageResult<ProductVO> page(ProductPageQuery query) {
        Page<BlProduct> page = productMapper.selectPage(PageUtils.toMpPage(query),
                Wrappers.<BlProduct>lambdaQuery()
                        .eq(BlProduct::getIsBuiltin, BUILTIN)
                        .eq(StringUtils.hasText(query.getCategory()), BlProduct::getCategory, query.getCategory())
                        .like(StringUtils.hasText(query.getBrand()), BlProduct::getBrand, query.getBrand())
                        .like(StringUtils.hasText(query.getName()), BlProduct::getName, query.getName())
                        .like(StringUtils.hasText(query.getModel()), BlProduct::getModel, query.getModel())
                        .eq(StringUtils.hasText(query.getSize()), BlProduct::getSize, query.getSize())
                        .eq(query.getEnabled() != null, BlProduct::getEnabled, query.getEnabled())
                        .orderByDesc(BlProduct::getSortOrder)
                        .orderByAsc(BlProduct::getId));
        List<Long> ids = page.getRecords().stream().map(BlProduct::getId).toList();
        Map<Long, Long> defaultCounts = countDefaults(ids);
        List<ProductVO> rows = page.getRecords().stream().map(row -> {
            ProductVO vo = toVo(row);
            vo.setDefaultCount(defaultCounts.getOrDefault(row.getId(), 0L));
            return vo;
        }).toList();
        return PageUtils.toPageResult(page, rows);
    }

    @Override
    public ProductVO get(long id) {
        BlProduct row = requireBuiltin(id);
        ProductVO vo = toVo(row);
        vo.setDefaultCount(countDefaults(List.of(id)).getOrDefault(id, 0L));
        return vo;
    }

    /**
     * M67 默认值只读（需求 #8：后台可查看、不提供设置/取消）：统计本页产品被
     * is_default=1 偏好行命中的条数（跨账号/家庭聚合；业务实体 @TableLogic 已滤墓碑行）。
     */
    private Map<Long, Long> countDefaults(List<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Map.of();
        }
        List<BlProductPref> defaults = productPrefMapper.selectList(
                Wrappers.<BlProductPref>lambdaQuery()
                        .select(BlProductPref::getProductId)
                        .in(BlProductPref::getProductId, productIds)
                        .eq(BlProductPref::getIsDefault, 1));
        return defaults.stream().collect(Collectors.groupingBy(
                BlProductPref::getProductId, Collectors.counting()));
    }

    @Override
    public long create(ProductEditCmd cmd) {
        long id = allocateBuiltinId();
        BlProduct row = new BlProduct();
        row.setId(id);
        row.setCategory(cmd.getCategory());
        row.setBrand(cmd.getBrand());
        row.setName(cmd.getName());
        row.setSpec(cmd.getSpec());
        row.setModel(cmd.getModel());
        row.setSize(cmd.getSize());
        row.setDefaultDose(cmd.getDefaultDose());
        row.setSortOrder(cmd.getSortOrder());
        row.setNote(cmd.getNote());
        row.setIconPath(cmd.getIconPath());
        row.setEnabled(cmd.getEnabled());
        // 服务端盖章：产物恒为内置行（37 号 §8.2），不接受客户端传 is_builtin / user_id / device_id
        row.setIsBuiltin(BUILTIN);
        row.setUserId(BUILTIN_USER_ID);
        row.setDeviceId(BUILTIN_DEVICE_ID);
        row.setVersion(1L);
        long now = System.currentTimeMillis();
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        // ① serverUpdatedAt 刻意留 null：交给 DB DEFAULT CURRENT_TIMESTAMP(3) 盖章，
        //    App 端 base 通道按 since 游标才拉得到这条新增行（业务代码禁手工赋值，见 BlSyncDO）。
        // ② deleted 由 AuditMetaObjectHandler.insertFill 填 0；审计四件套同理。
        // ③ version 显式置 1：与 V2.2.8 seed 口径一致，也是 App 端 push 门禁的下限。
        productMapper.insert(row);
        return id;
    }

    /**
     * 在 31~90 空闲段内单调分配下一个内置 id。
     *
     * <p>必须用 {@link BlProductSyncViewMapper}（同步视图实体无 @TableLogic）查占用：
     * 业务实体 {@link BlProduct} 的 @TableLogic 是 MP 建 MappedStatement 时静态烘焙进 SQL 的，
     * 没有运行时绕过开关（见 BlProductSyncView 类注释）。若用业务 Mapper 查，deleted=1 的
     * 墓碑行（含 V2.2.8 的 91/92，以及本端点新增后又软删的行）不可见，max(id) 会回退 ——
     * 轻则 INSERT 主键冲突，重则「复活」一个已被 App 端隐藏的旧 id。
     *
     * <p>单调递增、永不复用：段内已有 31 时下一个必为 32，即使 31 后来被软删也不会重用。
     */
    private long allocateBuiltinId() {
        List<BlProductSyncView> used = productSyncViewMapper.selectList(
                Wrappers.<BlProductSyncView>lambdaQuery()
                        .select(BlProductSyncView::getId)
                        .between(BlProductSyncView::getId, NEW_ID_MIN, NEW_ID_MAX));
        long max = used.stream().mapToLong(BlProductSyncView::getId).max().orElse(NEW_ID_MIN - 1);
        long next = Math.max(NEW_ID_MIN, max + 1);
        if (next > NEW_ID_MAX) {
            // 不新增错误码（Q6 裁定：不叠改 K15 未提交的 BabyLogErrorCode），用通用 SYSTEM_ERROR 文案如实登记
            throw new ServiceException("内置产品 id 预留段 31~90 已用尽，请先扩充 seed 段");
        }
        return next;
    }

    @Override
    public void edit(long id, ProductEditCmd cmd) {
        BlProduct row = requireBuiltin(id);
        row.setCategory(cmd.getCategory());
        row.setBrand(cmd.getBrand());
        row.setName(cmd.getName());
        row.setSpec(cmd.getSpec());
        row.setModel(cmd.getModel());
        row.setSize(cmd.getSize());
        row.setDefaultDose(cmd.getDefaultDose());
        row.setSortOrder(cmd.getSortOrder());
        row.setNote(cmd.getNote());
        row.setIconPath(cmd.getIconPath());
        row.setEnabled(cmd.getEnabled());
        // App 端业务时间戳口径：管理端维护也算一次「产品信息更新」
        row.setUpdatedAt(System.currentTimeMillis());
        // 游标列交给数据库 ON UPDATE 维护，实体必须置空（见类注释）
        row.setServerUpdatedAt(null);
        if (productMapper.updateById(row) == 0) {
            // 乐观锁冲突（并发维护）或行恰好被删——统一按不存在处理，重读重试即可
            throw new ServiceException(BabyLogErrorCode.PRODUCT_NOT_FOUND);
        }
    }

    @Override
    public void remove(long id) {
        requireBuiltin(id);
        // @TableLogic 逻辑删除：置 deleted=1，墓碑经 base 通道下发后 App 端 UI 隐藏该产品
        productMapper.deleteById(id);
    }

    private BlProduct requireBuiltin(long id) {
        BlProduct row = productMapper.selectById(id);
        if (row == null) {
            // 含墓碑行（deleted=1 被 @TableLogic 滤掉）——「软删行不复活」由这里守住
            throw new ServiceException(BabyLogErrorCode.PRODUCT_NOT_FOUND);
        }
        if (row.getIsBuiltin() == null || row.getIsBuiltin() != BUILTIN) {
            // 用户自建产品属 sync 通道，管理端不得触碰（两通道隔离红线）
            throw new ServiceException(BabyLogErrorCode.PRODUCT_NOT_BUILTIN);
        }
        return row;
    }

    private static ProductVO toVo(BlProduct row) {
        ProductVO vo = new ProductVO();
        vo.setId(row.getId());
        vo.setCategory(row.getCategory());
        vo.setBrand(row.getBrand());
        vo.setName(row.getName());
        vo.setSpec(row.getSpec());
        vo.setModel(row.getModel());
        vo.setSize(row.getSize());
        vo.setDefaultDose(row.getDefaultDose());
        vo.setSortOrder(row.getSortOrder());
        vo.setNote(row.getNote());
        vo.setIconPath(row.getIconPath());
        vo.setEnabled(row.getEnabled());
        vo.setIsBuiltin(row.getIsBuiltin());
        vo.setLastUsedAt(row.getLastUsedAt());
        vo.setVersion(row.getVersion());
        vo.setServerUpdatedAt(row.getServerUpdatedAt() == null
                ? null : java.sql.Timestamp.valueOf(row.getServerUpdatedAt()).getTime());
        return vo;
    }
}
