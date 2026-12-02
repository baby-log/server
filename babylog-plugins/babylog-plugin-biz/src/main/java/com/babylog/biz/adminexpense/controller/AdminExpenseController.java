package com.babylog.biz.adminexpense.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.babylog.biz.adminexpense.service.AdminExpenseService;
import com.babylog.biz.expense.dto.ExpensePageQuery;
import com.babylog.biz.expense.vo.ExpenseVO;
import com.babylog.common.core.enums.error.GlobalErrorCode;
import com.babylog.common.core.exception.ServiceException;
import com.babylog.common.core.page.PageResult;
import com.babylog.common.core.result.R;
import com.babylog.starter.auth.account.StpSysUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端 · 费用记录只读页端点（K16 / 37 号 §3.1、§六、§十二-2）。
 *
 * <p>K15 只落了 App 侧 {@code /app/babylog/expense/**}（app-user 体系、按
 * {@code visibleUserIds} 家庭范围过滤），管理端 ui 费用页却走
 * {@code /babylog/expense/**}——本类补齐这一组 sys 侧端点。
 *
 * <p><b>鉴权</b>：类级 {@code @SaCheckLogin(type = StpSysUtil.TYPE)}，照
 * {@code AdminKbFaqController} / {@code AdminConsoleController} 先例；
 * <b>零方法级 {@code @SaCheckPermission}</b>——{@code 37} §3.1 明写「不新增
 * {@code @SaCheckPermission} 权限字符」。菜单 SQL（V2.2.27）复用
 * {@code V2.2.15} 运营只读页已有的 {@code babylog:admin:list}，与「运营概览/
 * 全部账号/全部家庭/全部宝宝/记录明细」五页同字符，不新增孤儿权限字符；
 * perms 只做前端菜单/按钮显隐登记，接口侧靠类级登录兜底（代价是权限粒度较粗，
 * 授权费用页 = 授权整组运营只读页，如实登记为遗留）。
 * 类级注解同时满足 P0 ArchUnit A11 的鉴权信号。
 *
 * <p><b>只读边界</b>：只有 GET /page 与 GET /{id}，无新增/编辑/删除/导出，
 * 与 {@code V2.2.15}「运营数据只读」先例一致。写入一律走 App 侧端点，
 * 管理端不改用户费用数据；婴儿家庭消费金额属敏感数据，页面文案须提示「只读、操作留痕」。
 *
 * <p><b>为什么另起 adminexpense 包</b>：K15 的 {@code expense/} 整目录尚未提交，
 * 本节点不得叠改其中任何文件（{@code ExpenseService}/{@code BabyLogExpenseController}/
 * {@code ExpenseVO}/{@code ExpensePageQuery} 只读引用、不修改）。独立包让
 * {@code git status --porcelain} 里的 K16 产出与 K15 未提交目录物理隔离，分批可解释。
 */
@Tag(name = "BabyLog 费用记录（管理端只读）", description = "跨用户分页列表 / 详情")
@RestController
@RequestMapping("/babylog/expense")
@SaCheckLogin(type = StpSysUtil.TYPE)
public class AdminExpenseController {

    private final AdminExpenseService service;

    public AdminExpenseController(AdminExpenseService service) {
        this.service = service;
    }

    @Operation(summary = "费用分页列表（跨用户全量；按月/品类/宝宝筛选）")
    @GetMapping("/page")
    public R<PageResult<ExpenseVO>> page(ExpensePageQuery query) {
        return R.ok(service.page(query));
    }

    @Operation(summary = "费用详情（不存在统一 8480）")
    @GetMapping("/{id}")
    public R<ExpenseVO> detail(@PathVariable("id") Long id) {
        if (id == null) {
            throw new ServiceException(GlobalErrorCode.PARAM_INVALID);
        }
        return R.ok(service.detail(id));
    }
}
