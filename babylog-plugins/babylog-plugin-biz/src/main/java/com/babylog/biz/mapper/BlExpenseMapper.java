package com.babylog.biz.mapper;

import com.babylog.biz.entity.BlExpense;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * R4 费用记录 Mapper（K15 / M83，服务端专用表）。
 *
 * <p>本表不进 SyncTable、不参与 /sync/changes，故不建同步视图 Mapper，
 * 也不注册到 SyncStoreHandlerConfiguration。Java 零 SQL：全部走 MyBatis-Plus
 * LambdaWrapper（A5 禁 XML、A12 禁止字符串拼接）。
 */
@Mapper
public interface BlExpenseMapper extends BaseMapper<BlExpense> {
}
