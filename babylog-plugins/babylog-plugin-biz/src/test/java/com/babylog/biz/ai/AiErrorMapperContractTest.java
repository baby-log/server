package com.babylog.biz.ai;

import com.babylog.ai.api.enums.AiErrorCode;
import com.babylog.biz.ai.support.AiErrorMapper;
import com.babylog.common.core.exception.ServiceException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 降级映射口径锁（K15 / M83，服务端遗留 #4 结案）。
 *
 * <p><b>考据结论（本节点对「5022 vs 5020 口径差」的正式裁定：现状即终态，不合并）</b>：
 * <ul>
 *   <li>M73:46 登记的「{@code 09} R 字面写 base-url 不可达 → 5020」经查证<b>不成立</b>：
 *       {@code 09-迭代开发流程与提示词.md:271} 唯一涉及错误码的字面是
 *       「AI 未配 Key 时优雅降级（5020）」，全文无 base-url / 无 5022 / 无「打不通」表述；</li>
 *   <li>现状 {@link AiErrorMapper} 已把 {@code 5020}（AI_NOT_CONFIGURED）与
 *       {@code 5022}（NO_AVAILABLE_KEY）<b>都</b>收敛为 {@code 5020}，完全满足 09 R 字面；</li>
 *   <li>M73:41 是龙哥已拍板的降级口径：「配了但调用不通（Key 失效 / 余额 / 限流 /
 *       base-url 不可达）→ 5022」。M73:46 只是把该决定登记为待拍板项，<b>并非与上游契约的冲突</b>；</li>
 *   <li>若强行「合并成 5020」：等于推翻 M73:41 已拍板结论、丢弃「可重试 vs 不可重试」的
 *       客户端分支语义，并让 Android / iOS 已逐字对齐的 5022 双码文案与 6 份端点文档成为死码
 *       （四端清理属 K16，K15 不得触碰）。</li>
 * </ul>
 *
 * <p>故本节点<b>不改一行生产代码</b>，改以本契约测试把三类映射钉死：
 * 今后任何「合并口径」的改动都会先让这里变红，必须先经龙哥拍板并同步四端与文档，
 * 不能由某个节点顺手改掉。至此 #4 从「待拍板挂账」转为「已裁定 + 回归锁」。
 */
class AiErrorMapperContractTest {

    @Test
    void notConfiguredAndNoAvailableKeyBothCollapseTo5020() {
        // 09 R 字面「未配 Key / 没配好 → 5020」，两个 ai 域码都收敛，客户端提示「暂不可用」
        assertThat(AiErrorMapper.translate(new ServiceException(AiErrorCode.AI_NOT_CONFIGURED)).getCode())
                .isEqualTo(5020);
        assertThat(AiErrorMapper.translate(new ServiceException(AiErrorCode.NO_AVAILABLE_KEY)).getCode())
                .isEqualTo(5020);
    }

    @Test
    void configuredButUnreachableStays5022AsM73Decided() {
        // M73:41 已拍板：配置在但打不通（含 base-url 不可达）→ 5022「稍后再试」
        // 若有人把它合并成 5020，这条会红 —— 必须先经拍板并同步四端文案
        assertThat(AiErrorMapper.translate(new ServiceException(AiErrorCode.CHAT_FAILED)).getCode())
                .isEqualTo(5022);
    }

    @Test
    void businessCodesPassThroughUnwrapped() {
        ServiceException quotaExceeded = new ServiceException(8460, "AI 额度超限");
        assertThat(AiErrorMapper.translate(quotaExceeded)).isSameAs(quotaExceeded);
        assertThat(AiErrorMapper.translate(quotaExceeded).getCode()).isEqualTo(8460);
    }

    @Test
    void enumSemanticsStayFixed() {
        assertThat(AiErrorCode.AI_NOT_CONFIGURED.getCode()).isEqualTo(5020);
        assertThat(AiErrorCode.NO_AVAILABLE_KEY.getCode()).isEqualTo(5022);
        assertThat(AiErrorCode.CHAT_FAILED.getCode()).isEqualTo(5003);
    }
}
