package dev.newhungersystem.mixin;

import dev.newhungersystem.api.HungerConfig;
import dev.newhungersystem.api.MixinPriorities;
import dev.newhungersystem.api.ModMobEffects;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 助消化 / 消化不良对「反胃（Nausea / Confusion）流速」的风味效果：
 * 每级助消化让反胃更快结束（+10% 流速），每级消化不良让反胃更持久（−10% 流速），默认开启。
 * <p>
 * <b>为什么改「流速」而不是改时长</b>：若直接改 {@code MobEffectInstance.duration}，玩家可以
 * 「先被施加完整时长的反胃 → 再喝助消化把反胃缩短 → 等药水到期」，被缩短的那部分不会回收；
 * 反过来喝消化不良也能一次把时长拉长后立刻不用再维持效果。因此本类只调整
 * {@code tickDownDuration()} 的<b>递减速率</b>：时长字段从不被直接增加，增益/惩罚必须
 * 「效果当时仍生效」才成立，效果一到期立刻恢复原流速（与 New Enchantment System 的魔法保护同款做法）。
 * <p>
 * <b>实现方式（计数，非随机）</b>：用 {@code @Unique} 的亚 tick 累加器
 * {@code newHungerSystem$tickDebt} 把小数速率累积成整 tick 步进 —— 每 tick 累加一次速率，
 * 累计达到 1 才递减一次：
 * <ul>
 *   <li>消化不良速率 &lt; 1：部分 tick 完全跳过递减（反胃被拉长）；</li>
 *   <li>助消化速率 &gt; 1：累计超过 1 时在原有 1 次之外<b>额外递减</b>（反胃被缩短）；</li>
 *   <li>两级抵消 / 无效果：速率恰好 1，逐 tick 与原版完全一致。</li>
 * </ul>
 * <p>
 * <b>只处理反胃</b>：其它效果（包括本模组自己的三个效果）完全不受影响；
 * 有 {@code hiddenEffect} 时交回原版，避免干扰内部递减。
 * <p>
 * <b>边际行为</b>：消化不良等级叠得很高时 {@code 1 − per×level} 会 ≤ 0，此时按
 * {@link #MIN_RATE} 兜底，而不是让反胃变成永不结束；助消化方向同理用
 * {@link #MAX_EXTRA_STEPS_PER_TICK} 限制单 tick 最多跳几次。
 *
 * <p>
 * <b>优先级</b>：使用 {@link MixinPriorities#COMPAT_LAST}（2000）而不是默认的 1000，
 * 让 New Enchantment System 的 {@code MobEffectRateMixin}（默认 1000，魔法保护作用于所有药水效果）
 * 先注入、本类后注入。Mixin 按优先级升序应用，同级时的先后顺序未定义；错开后至少保证
 * 两个 HEAD handler 的调用顺序确定。注意这只能消除"顺序不定"，两方都加速时的
 * pre-decrement 仍会叠加（速率近似相加），并非完全互斥。
 *
 * @author THEREDK
 */
@Mixin(value = MobEffectInstance.class, priority = MixinPriorities.COMPAT_LAST)
public abstract class NauseaRateMixin {

    /** 单 tick 最多额外执行的递减次数，防止配置极端值时单 tick 退化过度 */
    @Unique
    private static final int MAX_EXTRA_STEPS_PER_TICK = 20;

    /** 流速下限：消化不良叠到再高，反胃也不会变成"永不结束" */
    @Unique
    private static final float MIN_RATE = 0.05F;

    @Shadow
    private int duration;

    @Shadow
    private MobEffectInstance hiddenEffect;

    @Shadow
    public abstract MobEffect getEffect();

    /** 当前正在 tick 该效果的实体（由 {@code tick} 入口捕获；可能为 null） */
    @Unique
    private LivingEntity newHungerSystem$owner;

    /** 亚 tick 累加器：把非整数速率累积为整 tick 步进（纯计数，无随机） */
    @Unique
    private float newHungerSystem$tickDebt;

    /** 每次 {@code tick} 开始时记录持有者，供 {@code tickDownDuration} 读取效果等级 */
    @Inject(method = "tick", at = @At("HEAD"))
    private void newHungerSystem$captureOwner(LivingEntity entity, Runnable onExpired,
                                              CallbackInfoReturnable<Boolean> cir) {
        this.newHungerSystem$owner = entity;
    }

    @Inject(method = "tickDownDuration", at = @At("HEAD"), cancellable = true)
    private void newHungerSystem$rateBasedTickDown(CallbackInfoReturnable<Integer> cir) {
        // 无限时长 (-1) 或已结束的效果不干预
        if (this.duration <= 0) {
            return;
        }
        // 只处理反胃；带隐藏效果时交回原版，避免影响 hiddenEffect 的内部递减
        if (this.getEffect() != MobEffects.CONFUSION || this.hiddenEffect != null) {
            return;
        }
        if (!(this.newHungerSystem$owner instanceof ServerPlayer player) || !HungerConfig.nauseaRateModifier()) {
            return;
        }

        int netLevel = ModMobEffects.aidLevel(player) - ModMobEffects.indigestionLevel(player);
        if (netLevel == 0) {
            this.newHungerSystem$tickDebt = 0.0F;   // 清掉残留的小数进度, 避免下次生效时突然跳步
            return;                                  // 无效果 / 两级抵消: 与原版完全一致
        }

        float rate = 1.0F + HungerConfig.nauseaRatePerLevel() * netLevel;
        if (rate < MIN_RATE) {
            rate = MIN_RATE;
        }

        this.newHungerSystem$tickDebt += rate;
        int steps = (int) this.newHungerSystem$tickDebt;
        if (steps <= 0) {
            // 本 tick 不递减（反胃被拉长）：返回当前值即跳过原版递减
            cir.setReturnValue(this.duration);
            return;
        }
        steps = Math.min(steps, 1 + MAX_EXTRA_STEPS_PER_TICK);
        this.newHungerSystem$tickDebt -= steps;
        if (steps > 1) {
            // 额外递减 steps-1 次，剩余 1 次仍交回原版（保留 mapDuration / hiddenEffect 语义）
            this.duration = Math.max(this.duration - (steps - 1), 1);
        }
    }
}
