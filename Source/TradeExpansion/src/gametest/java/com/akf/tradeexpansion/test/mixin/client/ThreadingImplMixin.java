package com.akf.tradeexpansion.test.mixin.client;

import net.fabricmc.fabric.impl.client.gametest.threading.ThreadingImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Works around a race in Fabric API's client game tests (fabric-client-gametest-api-v1 6.0.x) that froze the client
 * right after start-up, before any case ran: {@code runTestThread} is called on the client thread, sets
 * {@code testThread} and starts the test thread, which registers with {@code PHASER} only when it runs. When the
 * machine is busy (several game windows at once) the client thread reaches its {@code postRunTasks} first, advances
 * the phaser alone, sees {@code testThread} set and waits on {@code CLIENT_SEMAPHORE}, while the test thread, now
 * registered, waits on the phaser for the client: neither goes on. Here the client thread waits (at most a while)
 * until the test thread has registered, so both always meet in the phaser.
 */
@Mixin(value = ThreadingImpl.class, remap = false)
public class ThreadingImplMixin {
	@Unique
	private static final Logger ak_trade_expansion_test$LOGGER = LoggerFactory.getLogger("AKTradeExpansion/autotest");
	@Unique
	private static final long ak_trade_expansion_test$WAIT_NANOS = 60_000_000_000L;
	@Unique
	private static int ak_trade_expansion_test$partiesBefore;

	@Inject(method = "runTestThread", at = @At("HEAD"))
	private static void ak_trade_expansion_test$countParties(Runnable testRunner, CallbackInfo ci) {
		ak_trade_expansion_test$partiesBefore = ThreadingImpl.PHASER.getRegisteredParties();
	}

	@Inject(method = "runTestThread", at = @At("TAIL"))
	private static void ak_trade_expansion_test$waitForTestThread(Runnable testRunner, CallbackInfo ci) {
		long start = System.nanoTime();
		while (ThreadingImpl.PHASER.getRegisteredParties() <= ak_trade_expansion_test$partiesBefore) {
			Thread test = ThreadingImpl.testThread;
			if (test == null || test.getState() == Thread.State.TERMINATED) return; // already over (it deregistered)
			if (System.nanoTime() - start > ak_trade_expansion_test$WAIT_NANOS) {
				ak_trade_expansion_test$LOGGER.warn("The test thread did not register with the phaser in time; going on");
				return;
			}
			Thread.onSpinWait();
		}
		long waited = (System.nanoTime() - start) / 1_000_000;
		if (waited > 0) ak_trade_expansion_test$LOGGER.info("Waited {} ms for the test thread to start", waited);
	}
}
