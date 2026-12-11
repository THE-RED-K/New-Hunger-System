package dev.newhungersystem.api;

import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.Event;

/**
 * 生理回血事件（<b>回血之后</b>）：每次由饥饿值 / 饱和度自然回血实际生效后广播一次，
 * 携带真实回血量。
 * <p>
 * 已经发生的治疗无法撤销，因此本事件<b>不可取消</b>，也不提供改量；需要"先看再改"请订阅
 * {@link PhysiologicalHealEvent}（回血之前）。本事件适合做加成、统计、成就判定等侧向逻辑。
 * <p>
 * 只在 {@code healedAmount > 0} 时广播（满血空转不产生噪声）。
 *
 * <pre>{@code
 * @SubscribeEvent
 * public void onPost(PhysiologicalHealPostEvent event) {
 *     float healed = event.getHealedAmount();      // 实际回血
 *     float asked = event.getRequestedAmount();    // 本次请求值
 * }
 * }</pre>
 *
 * @author THEREDK
 */
@SuppressWarnings("unused")
public class PhysiologicalHealPostEvent extends Event {

    private final Player player;
    private final PhysiologicalHealEvent.Source source;
    private final float requestedAmount;
    private final float healedAmount;

    public PhysiologicalHealPostEvent(Player player, PhysiologicalHealEvent.Source source,
                                      float requestedAmount, float healedAmount) {
        this.player = player;
        this.source = source;
        this.requestedAmount = requestedAmount;
        this.healedAmount = healedAmount;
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
    public PhysiologicalHealEvent.Source getSource() {
        return this.source;
    }

    /** 本模组请求的回血量（已包含 {@link PhysiologicalHealEvent#setAmount(float)} 的修改） */
    public float getRequestedAmount() {
        return this.requestedAmount;
    }

    /** 实际回血量（{@code heal} 之后按血量差值测得，已被最大生命截短） */
    public float getHealedAmount() {
        return this.healedAmount;
    }
}
