package dev.newhungersystem.mixin;

import dev.newhungersystem.api.DigestionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 进食兜底：接管所有绕过 {@code LivingEntityUseItemEvent} 的进食路径。
 * <p>
 * 原实现只在 {@code UseItem.Start} 记快照、{@code UseItem.Finish} 还原并结算。问题是：
 * <b>其它模组的自动进食、以及任何直接调用 {@code Player#eat} 的代码都不会触发这两个事件</b>，
 * 于是原版加的饥饿值留在身上、消化层一点没加 —— 就是历史上那种"吃了等于没吃，还白涨饥饿值"的静默失败。
 * <p>
 * {@code Player#eat(Level, ItemStack)} 是所有食物消耗的唯一收口点（{@code Item.finishUsingItem}
 * 与任何模组最终都走到这里，且 {@code Player} 自己覆写了 {@code LivingEntity#eat}），
 * 所以在这里按"进入前快照 / 返回后还原"配对，比按事件配对更可靠：
 * <ul>
 *   <li><b>HEAD</b>：记录进食前的饥饿值/饱和度（嵌套调用只由最外层记录，用深度计数保护）；</li>
 *   <li><b>RETURN</b>：先把原版直接加的值还原掉；客户端到此为止（只抹掉本地预测），
 *       服务端再判断要不要结算消化值：
 *       <ul>
 *         <li>已有 {@code UseItem.Start} 快照 → 说明是正常进食，交给 {@code onUseItemFinish} 结算，
 *             这里不重复处理（否则会加两次消化值）；</li>
 *         <li>没有快照 → 自动进食/直接调用路径，就在此处调用
 *             {@link DigestionEvents#settleEat} 完成结算。</li>
 *       </ul>
 *   </li>
 * </ul>
 * 客户端也做还原，是为了让饥饿条完全不出现"先加 +nutrition 再被校正"的闪动；
 * 服务端仍会在结算后补发 {@code ClientboundSetHealthPacket} 做权威对齐。
 *
 * 设计目标: 让进食结算不依赖 UseItemEvent，覆盖其它模组的自动进食路径。
 *
 * @author THEREDK
 */
@Mixin(Player.class)
public abstract class PlayerEatMixin {

    @Unique
    private float newHungerSystem$preEatFood;
    @Unique
    private float newHungerSystem$preEatSat;
    /** 嵌套 eat 调用深度: 只有最外层负责快照与还原 */
    @Unique
    private int newHungerSystem$eatDepth;

    @Inject(method = "eat", at = @At("HEAD"))
    private void newHungerSystem$capturePreEat(Level level, ItemStack stack, CallbackInfoReturnable<ItemStack> cir) {
        if (this.newHungerSystem$eatDepth++ == 0) {
            FoodData data = ((Player) (Object) this).getFoodData();
            this.newHungerSystem$preEatFood = data.getFoodLevel();
            this.newHungerSystem$preEatSat = data.getSaturationLevel();
        }
    }

    @Inject(method = "eat", at = @At("RETURN"))
    private void newHungerSystem$restoreAndSettle(Level level, ItemStack stack, CallbackInfoReturnable<ItemStack> cir) {
        if (--this.newHungerSystem$eatDepth > 0) {
            return;   // 内层调用不处理, 等最外层统一还原
        }
        Player self = (Player) (Object) this;
        FoodData data = self.getFoodData();
        data.setFoodLevel((int) this.newHungerSystem$preEatFood);
        data.setSaturation(this.newHungerSystem$preEatSat);

        if (level.isClientSide() || !(self instanceof ServerPlayer player)) {
            return;   // 客户端只抹掉本地预测值, 消化结算由服务端负责
        }
        if (DigestionEvents.hasEatSnapshot(player)) {
            return;   // 正常进食: 由 onUseItemFinish 结算, 此处跳过避免重复
        }
        DigestionEvents.settleEat(player, stack, stack.getItem().getFoodProperties(stack, player));
    }
}
