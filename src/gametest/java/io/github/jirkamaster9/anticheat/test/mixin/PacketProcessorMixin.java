package io.github.jirkamaster9.anticheat.test.mixin;

import io.github.jirkamaster9.anticheat.test.Lag;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.network.PacketProcessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Holds packets back for some ticks without changing their order. */
@Mixin(PacketProcessor.class)
abstract class PacketProcessorMixin {
    @Unique
    private final Queue<Integer> test$arrived = new ConcurrentLinkedQueue<>();
    @Unique
    private int test$lastTick = -1;
    @Unique
    private int test$delay;

    @Inject(method = "scheduleIfPossible", at = @At(value = "INVOKE", target = "Ljava/util/Queue;add(Ljava/lang/Object;)Z"))
    private void test$arrive(CallbackInfo ci) {
        this.test$arrived.add(Lag.tick);
    }

    @Redirect(method = "processQueuedPackets", at = @At(value = "INVOKE", target = "Ljava/util/Queue;isEmpty()Z"))
    private boolean test$nothingDue(Queue<?> queue) {
        int now = Lag.tick;
        if (now != this.test$lastTick) {
            this.test$lastTick = now;
            this.test$delay = Lag.now();
        }
        return queue.isEmpty() || this.test$arrived.peek() + this.test$delay > now;
    }

    @Redirect(method = "processQueuedPackets", at = @At(value = "INVOKE", target = "Ljava/util/Queue;poll()Ljava/lang/Object;"))
    private Object test$take(Queue<?> queue) {
        this.test$arrived.poll();
        return queue.poll();
    }
}
