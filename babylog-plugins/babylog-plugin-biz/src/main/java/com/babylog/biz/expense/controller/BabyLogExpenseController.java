package com.babylog.biz.expense.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.babylog.biz.expense.dto.ExpensePageQuery;
import com.babylog.biz.expense.dto.ExpenseSaveCmd;
import com.babylog.biz.expense.service.ExpenseService;
import com.babylog.biz.expense.vo.ExpenseVO;
import com.babylog.common.core.enums.error.GlobalErrorCode;
import com.babylog.common.core.exception.ServiceException;
import com.babylog.common.core.page.PageResult;
import com.babylog.common.core.result.R;
import com.babylog.starter.auth.account.StpAppUtil;
import com.babylog.starter.core.context.LoginContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * App 端 R4 费用记账本 REST 端点（K15 / M83，契约 {@code 37} 号 §六端点骨架）。
 *
 * <p><b>鉴权</b>：类级 {@code @SaCheckLogin(type = StpAppUtil.TYPE)}、裸 token
 * {@code Authorization: <裸值>}（无 Bearer），userId 恒从 {@link LoginContext} 取，
 * 客户端绝不传 user_id。类级鉴权同时满足 P0 ArchUnit A11 的鉴权信号，
 * 且不新增 {@code @SaCheckPermission} 权限字符（{@code 37} §3.1：权限字符须与菜单 SQL
 * 逐字对应，管理端菜单行补登记列遗留，见 {@code 37} §十二-2）。
 *
 * <p><b>E2 专用表端点</b>：路径 {@code /app/babylog/expense/**}，不占 {@code /sync/}
 * 开头的同步端点；{@code bl_expenses} 不进 {@code SyncTable}、不参与
 * {@code /sync/changes}、不进 outbox。带尾斜杠 1004 坑是 family 端点特有，本组不适用。
 *
 * <p><b>端点</b>（{@code 37} §六骨架，路径以本节点实现为准）：
 * <ul>
 *   <li>{@code POST /app/babylog/expense} 新增（服务端盖章 user_id）</li>
 *   <li>{@code GET /app/babylog/expense/page} 分页列表（visibleUserIds + deleted=0 + 按月/品类/宝宝）</li>
 *   <li>{@code GET /app/babylog/expense/{id}} 详情（归属校验，不存在/无权不区分）</li>
 *   <li>{@code PUT /app/babylog/expense/{id}} 编辑（归属校验，不改归属）</li>
 *   <li>{@code DELETE /app/babylog/expense/{id}} 软删（逻辑删）</li>
 * </ul>
 * 返回信封统一 {@link R}；分页复用 {@code PageQuery}/{@code PageResult} 既有格式。
 */
@Tag(name = "App 费用记账本（BabyLog R4）", description = "录入 / 分页列表 / 详情 / 编辑 / 软删")
@RestController
@RequestMapping("/app/babylog/expense")
@SaCheckLogin(type = StpAppUtil.TYPE)
public class BabyLogExpenseController {

    private final ExpenseService expenseService;

    public BabyLogExpenseController(ExpenseService expenseService) {
        this.expenseService = expenseService;
    }

    @Operation(summary = "新增一笔费用（user_id 服务端盖章；金额 JSON 字符串）")
    @PostMapping
    public R<ExpenseVO> create(@RequestBody ExpenseSaveCmd cmd) {
        if (cmd == null) {
            throw new ServiceException(GlobalErrorCode.PARAM_INVALID);
        }
        return R.ok(expenseService.create(currentUserId(), cmd));
    }

    @Operation(summary = "分页列表（家庭可见范围 + 按月/品类/宝宝筛选）")
    @GetMapping("/page")
    public R<PageResult<ExpenseVO>> page(ExpensePageQuery query) {
        return R.ok(expenseService.page(currentUserId(), query));
    }

    @Operation(summary = "详情（归属校验；不存在或无权统一 8480）")
    @GetMapping("/{id}")
    public R<ExpenseVO> detail(@PathVariable("id") Long id) {
        if (id == null) {
            throw new ServiceException(GlobalErrorCode.PARAM_INVALID);
        }
        return R.ok(expenseService.detail(currentUserId(), id));
    }

    @Operation(summary = "编辑（归属校验在前；不改 id / user_id）")
    @PutMapping("/{id}")
    public R<ExpenseVO> update(@PathVariable("id") Long id, @RequestBody ExpenseSaveCmd cmd) {
        if (id == null || cmd == null) {
            throw new ServiceException(GlobalErrorCode.PARAM_INVALID);
        }
        return R.ok(expenseService.update(currentUserId(), id, cmd));
    }

    @Operation(summary = "软删（逻辑删，不经同步链路）")
    @DeleteMapping("/{id}")
    public R<Void> remove(@PathVariable("id") Long id) {
        if (id == null) {
            throw new ServiceException(GlobalErrorCode.PARAM_INVALID);
        }
        expenseService.remove(currentUserId(), id);
        return R.ok(null);
    }

    private static long currentUserId() {
        Long userId = LoginContext.getUserId();
        if (userId == null) {
            throw new ServiceException(GlobalErrorCode.UNAUTHORIZED);
        }
        return userId;
    }
}
