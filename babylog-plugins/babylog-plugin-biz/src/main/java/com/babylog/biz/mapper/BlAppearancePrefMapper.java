package com.babylog.biz.mapper;

import com.babylog.biz.entity.BlAppearancePref;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

/**
 * 外观偏好 Mapper（链 C 首节点，服务端专用表第 7 个；契约 {@code 40} 号 §四 / §5.2）。
 *
 * <p>本表不进 SyncTable、不参与 /sync/changes 与 /sync/push，故不建同步视图 Mapper、
 * 不注册到 SyncStoreHandlerConfiguration。全部参数用 #{} 绑定（A12 合规）。
 *
 * <p><b>为何有三个自定义方法而不全用通用方法</b>：{@code BaseDO.deleted} 带
 * 逻辑删除注解，通用 selectOne / updateById 会自动附加 {@code deleted = 0}。
 * 契约 §4.1 / §5.2 要求「PUT upsert 命中软删行时复位 deleted = 0」，且
 * {@code UNIQUE(user_id)} 下「查不到就 insert」会撞唯一键，因此：
 * <ul>
 *   <li>{@link #selectVisibleByUserId} 供 GET：显式 {@code deleted = 0} 过滤；</li>
 *   <li>{@link #selectAnyByUserId} 供 PUT：不带 deleted 条件，能命中软删行；</li>
 *   <li>{@link #overwriteById} 按 id 整条覆盖两字段并复位 {@code deleted = 0}，
 *       不带 deleted 条件，软删行也能改回。</li>
 * </ul>
 * 存在性靠 SELECT 判定，不靠 UPDATE 的影响行数（MySQL 幂等重复 PUT 值未变时
 * 影响行数可能为 0，用它判存在会误走 insert 撞唯一键）。
 */
@Mapper
public interface BlAppearancePrefMapper extends BaseMapper<BlAppearancePref> {

    /** GET 读：只按当前 user_id 单账号 + deleted = 0（{@code 40} 号 §5.1 / ② 不走家庭可见） */
    @Select("SELECT * FROM bl_appearance_pref WHERE user_id = #{userId} AND deleted = 0 LIMIT 1")
    BlAppearancePref selectVisibleByUserId(@Param("userId") long userId);

    /** PUT upsert 查存在：不带 deleted 条件，含软删行（{@code 40} 号 §4.1 复位要求） */
    @Select("SELECT * FROM bl_appearance_pref WHERE user_id = #{userId} LIMIT 1")
    BlAppearancePref selectAnyByUserId(@Param("userId") long userId);

    /**
     * PUT upsert 有行分支：整条覆盖两字段 + 复位 deleted = 0（{@code 40} 号 §5.2）。
     * 不带 deleted 条件，按 id 定位（id 来自上一步 SELECT，服务端生成，客户端不可控）。
     */
    @Update("UPDATE bl_appearance_pref SET skin = #{skin}, appearance_mode = #{mode}, "
            + "deleted = 0, update_by = #{userId}, update_time = #{updateTime} WHERE id = #{id}")
    int overwriteById(@Param("id") long id,
                      @Param("skin") String skin,
                      @Param("mode") String mode,
                      @Param("userId") long userId,
                      @Param("updateTime") LocalDateTime updateTime);
}
