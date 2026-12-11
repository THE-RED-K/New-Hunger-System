package dev.newhungersystem.api;

import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.Cancelable;
import net.minecraftforge.eventbus.api.Event;

/**
 * 生理回血事件（<b>回血之前</b>）：每次由饥饿值 / 饱和度自然回血将要生效时广播。
 * <p>
 * 可以做两件事：
 * <ul>
 *   <li>{@link #setAmount(float)} —— 修改本次回血量（例如整合包想整体削弱/加强自然回血）；</li>
 *   <li>{@link #setCanceled(boolean)} —— 取消本次回血，此时既不回血也不消耗燃料
 *       （饱和度/饥饿值都不会被扣）。</li>
 * </ul>
 * 需要读取<b>实际</b>回血量（已被最大生命截短）请订阅 {@link PhysiologicalHealPostEvent}。
 * <p>
 * 为什么用独立事件而不是复用 {@code LivingHealEvent} + 一个"当前是否生理回血"的标记：
 * 标记是<b>时间窗</b>语义，只要在窗口内发生的任何 {@code heal()}（例如某个监听器在
 * {@code LivingHealEvent} 里追加一次治疗）都会被误判成生理回血，甚至形成递归放大。
 * 独立事件没有这种歧义：它只描述"本模组即将/刚刚完成了这样一次回血"，与其它来源互不干扰。
 * <p>
 * 用法：
 * <pre>{@code
 * @SubscribeEvent
 * public void onPre(PhysiologicalHealEvent event) {
 *     if (event.getPlayer().hasEffect(MobEffects.REGENERATION)) {
 *         event.setCanceled(true);      // 有再生药水时不走自然回血
 *     } else {
 *         event.setAmount(event.getAmount() * 0.5F);
 *     }
 * }
 * }</pre>
 *
 * @author THEREDK
 */
@SuppressWarnings("unused")
@Cancelable
public class PhysiologicalHealEvent extends Event {

    /** 回血来源轨道 */
    public enum Source {
        /** 快轨：由饱和度驱动（默认每 10 tick） */
        SATURATION,
        /** 慢轨：由饥饿值驱动（默认每 40 tick，且饥饿值需达到门槛） */
        HUNGER
    }

    private final Player player;
    private final Source source;
    private float amount;

    public PhysiologicalHealEvent(Player player, Source source, float amount) {
        this.player = player;
        this.source = source;
        this.amount = amount;
    }

    /** 被治疗的玩家 */
    public Player getPlayer() {
        return this.player;
    }

    /** {@link #getPlayer()} 的 Forge 习惯别名 */
    public Player getEntity() {
        return this.player;
    }

    /** 本次回血来自哪条轨道 */
    public Source getSource() {
        return this.source;
    }

    /** 本次将要回复的血量（可修改；仍需 {@code heal()} 后才知道实际值） */
    public float getAmount() {
        return this.amount;
    }

    /** 修改本次回血量。非有限值或 {@code <= 0} 会被忽略（等同于取消本次回血）。 */
    public void setAmount(float amount) {
        this.amount = amount;
    }
}
