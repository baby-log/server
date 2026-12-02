package com.babylog.biz.notice;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.babylog.biz.notice.controller.BabyLogNoticeController;
import com.babylog.biz.notice.dto.NoticeConfirmCmd;
import com.babylog.biz.notice.dto.NoticeEventCmd;
import com.babylog.starter.auth.account.StpAppUtil;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 通知端点鉴权契约（K15 / M83，服务端遗留 #3 收口）。
 *
 * <p>K4 / M71 登记「通知端点未纳入 {@code AdminControllerPermissionContractTest}」。
 * 本节点以<b>独立契约测试类</b>收口（而非把 app controller 塞进那份 sys 体系清单）：
 * {@code AdminControllerPermissionContractTest} 的 Javadoc 逐字锁「/babylog/** 的每个
 * handler 都有 @SaCheckPermission 且 type = sys 体系」，而通知端点是
 * {@code /app/babylog/**} + 类级 app-user 登录，本就不属其管辖域；强塞会让 3 个
 * handler 全部判违规、并改变既有「5 个 controller / 17 handler」的防空转口径。
 *
 * <p>纯反射、不启动 Spring、不连库。锁三件事：
 * <ul>
 *   <li>① 类级 {@code @SaCheckLogin(app-user)} + 路径 {@code /app/babylog/notice}；</li>
 *   <li>② 3 个端点路径与 M71 契约逐字一致；</li>
 *   <li>③ app 端点不得挂任何方法级权限字符（P0 A11 由类级注解继承）。</li>
 * </ul>
 */
class NoticeControllerAuthContractTest {

    @Test
    void classLevelAppUserLoginAndPath() {
        SaCheckLogin login = BabyLogNoticeController.class.getAnnotation(SaCheckLogin.class);
        assertThat(login).as("类级 app-user 登录注解（A11 信号）").isNotNull();
        assertThat(login.type()).isEqualTo(StpAppUtil.TYPE);
        assertThat(BabyLogNoticeController.class.getAnnotation(RequestMapping.class).value())
                .containsExactly("/app/babylog/notice");
    }

    @Test
    void threeEndpointPathsStayAlignedWithM71() throws Exception {
        Method events = BabyLogNoticeController.class
                .getDeclaredMethod("events", NoticeEventCmd.class);
        assertThat(events.getAnnotation(PostMapping.class).value()).containsExactly("/events");

        Method changes = BabyLogNoticeController.class
                .getDeclaredMethod("changes", Long.class, Long.class, Integer.class);
        assertThat(changes.getAnnotation(GetMapping.class).value()).containsExactly("/changes");

        Method confirm = BabyLogNoticeController.class
                .getDeclaredMethod("confirm", Long.class, NoticeConfirmCmd.class);
        assertThat(confirm.getAnnotation(PostMapping.class).value()).containsExactly("/{id}/confirm");
    }

    @Test
    void noHandlerCarriesMethodLevelPermissionChars() {
        int handlerCount = 0;
        for (Method method : BabyLogNoticeController.class.getDeclaredMethods()) {
            if (Arrays.stream(method.getAnnotations()).noneMatch(a -> a.annotationType().getSimpleName()
                    .endsWith("Mapping"))) {
                continue;
            }
            handlerCount++;
            assertThat(method.getAnnotation(SaCheckPermission.class))
                    .as("%s 不得有方法级权限字符（app 端点走类级登录继承）", method.getName())
                    .isNull();
        }
        assertThat(handlerCount).as("防规则空转：M71 的 3 个端点齐全").isEqualTo(3);
    }
}
