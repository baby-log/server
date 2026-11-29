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

    private final BlProductMapper productMapper;
    private final BlProductPrefMapper productPrefMapper;

    public AdminProductServiceImpl(BlProductMapper productMapper, BlProductPrefMapper productPrefMapper) {
        this.productMapper = productMapper;
        this.productPrefMapper = productPrefMapper;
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
