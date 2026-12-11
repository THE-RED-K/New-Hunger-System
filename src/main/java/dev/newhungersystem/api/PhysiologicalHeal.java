package dev.newhungersystem.api;

import dev.newhungersystem.NewHungerSystem;
import net.minecraft.resources.ResourceLocation;

/**
 * 「生理回血」的对外标识常量。
 * <p>
 * <b>如何判定一次回血是不是生理回血</b>：订阅 {@link PhysiologicalHealEvent}（每次由饥饿值/饱和度
 * 自然回血实际生效后广播，携带真实回血量与来源轨道）。其它模组 / 整合包可以在该事件里决定
 * 是否给加成、是否计入统计。
 *
 * <pre>{@code
 * @SubscribeEvent
 * public void onPhysiologicalHeal(PhysiologicalHealEvent event) {
 *     float healed = event.getHealedAmount();
 * }
 * }</pre>
 *
 * <b>为什么不再提供 {@code isHealing(entity)} 之类的标记</b>：那种实现是"时间窗"语义 ——
 * 窗口内发生的任何 {@code heal()}（例如某个监听器在 {@code LivingHealEvent} 里追加治疗）
 * 都会被误判为生理回血，还可能递归放大。独立事件没有这个歧义。
 * <p>
 * 本类只保留字符串 / {@code ResourceLocation} 形式的标识，供数据包、脚本、配置等
 * 无法订阅 Forge 事件的场合做记录或比较。
 *
 * @author THEREDK
 */
@SuppressWarnings("unused")
public final class PhysiologicalHeal {

    /** 标签标识：{@code new_hunger_system:physiological_regen} */
    public static final ResourceLocation TAG_ID =
            ResourceLocation.fromNamespaceAndPath(NewHungerSystem.MOD_ID, "physiological_regen");

    /** 字符串形式的标签标识，便于直接在配置 / 脚本里比较 */
    public static final String TAG = TAG_ID.toString();

    private PhysiologicalHeal() {
    }
}
