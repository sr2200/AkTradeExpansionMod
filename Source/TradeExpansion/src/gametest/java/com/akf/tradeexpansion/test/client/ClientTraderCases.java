package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.TraderRenderer;
import com.akf.tradeexpansion.core.TraderPalette;
import com.akf.tradeexpansion.entity.HiredHandEntity;
import com.akf.tradeexpansion.entity.TraderEntity;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.registry.ModEntities;
import com.akf.tradeexpansion.staff.HiredHands;
import com.akf.tradeexpansion.test.CaseResult;
import com.akf.tradeexpansion.test.client.ClientChecklistTests.Session;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/** Client cases of the stall block and the trader NPC (checklist 2-6, 2-7, 6-10b). */
final class ClientTraderCases {
	private ClientTraderCases() {
	}

	private static final int TRADERS = 24;
	private static final String TAG = "ak_robe_test";

	/**
	 * 6-10b: 24 traders summoned away from every market get robe colours at random (at least 6 of the 8 among them),
	 * the client sees each one's colour, the colour stays when their chunks are unloaded (saved) and loaded again, and
	 * after a resource reload (F3+T) the recoloured textures are still the trader's own and the colours stay.
	 */
	static void robeColours(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		context.setScreen(() -> null);
		BlockPos stall = s.stall;
		double[] home = s.world.getServer().computeOnServer(server -> {
			var p = player(server);
			return new double[] {p.getX(), p.getY(), p.getZ()};
		});
		// Away from the markets (farther than mergeRadius, so they join none) and from the other cases' places.
		BlockPos at = s.world.getServer().computeOnServer(server -> ground(server, stall.getX() - 140, stall.getZ() + 40));
		try {
			teleport(s, at.getX() + 0.5, at.getY(), at.getZ() - 6.5);
			for (int i = 0; i < TRADERS; i++) {
				s.world.getServer().runCommand(String.format("summon ak_trade_expansion:trader %d %d %d {Tags:[\"%s\"],NoAI:1b}",
						at.getX() + i % 6 * 2, at.getY(), at.getZ() + i / 6 * 2, TAG));
			}
			context.waitTicks(10);
			Map<UUID, Integer> server = serverVariants(s, at);
			check(server.size() == TRADERS, "%d of the %d summoned traders are there", server.size(), TRADERS);
			long colours = server.values().stream().distinct().count();
			check(colours >= 6, "the %d traders have only %d robe colours: %s", TRADERS, colours, server.values());
			check(server.values().stream().allMatch(v -> v >= 0 && v < TraderPalette.VARIANT_COUNT), "a robe colour out of 0..%d: %s",
					TraderPalette.VARIANT_COUNT - 1, server.values());
			check(waitClient(context, c -> clientVariants(c, at).size() == TRADERS, 60), "the client does not see the %d traders", TRADERS);
			check(clientVariantsNow(context, at).equals(server), "the client's robe colours differ from the server's: %s / %s",
					clientVariantsNow(context, at), server);
			context.getInput().lookAt(at.offset(5, 0, 6));
			context.waitTicks(5);
			screenshot(context, result, "6-10b_robe_colours");
			employeeClothes(s, result, at, "68-6_employee_clothes");

			// Saved and loaded again: go far away until the traders are unloaded, then come back.
			BlockPos far = s.world.getServer().computeOnServer(sv -> ground(sv, at.getX() + 2000, at.getZ()));
			teleport(s, far.getX() + 0.5, far.getY(), far.getZ() + 0.5);
			boolean unloaded = false;
			for (int i = 0; i < 60 && !unloaded; i++) {
				context.waitTicks(10);
				unloaded = s.world.getServer().computeOnServer(sv -> server.keySet().stream().noneMatch(id -> sv.overworld().getEntity(id) != null));
			}
			check(unloaded, "the traders were not unloaded 2000 blocks away");
			teleport(s, at.getX() + 0.5, at.getY(), at.getZ() - 6.5);
			boolean back = false;
			for (int i = 0; i < 60 && !back; i++) {
				context.waitTicks(5);
				back = serverVariants(s, at).size() == TRADERS;
			}
			check(back, "the traders did not come back (%d of %d)", serverVariants(s, at).size(), TRADERS);
			check(serverVariants(s, at).equals(server), "the robe colours changed after unloading and loading: %s / %s", serverVariants(s, at), server);
			check(waitClient(context, c -> clientVariants(c, at).equals(server), 60), "the client's robe colours after loading again differ: %s / %s",
					clientVariantsNow(context, at), server);

			// F3+T.
			CompletableFuture<Void> reload = context.computeOnClient(c -> c.reloadResourcePacks());
			for (int i = 0; i < 600 && !reload.isDone(); i++) context.waitTick();
			check(reload.isDone() && !reload.isCompletedExceptionally(), "the resource reload did not finish");
			context.waitFor(c -> c.gui.overlay() == null, 2400); // the loading screen fades out after the reload
			context.waitTicks(10);
			Identifier[] textures = (Identifier[]) get(null, TraderRenderer.class, "TEXTURES");
			List<String> lost = context.computeOnClient(c -> {
				List<String> list = new java.util.ArrayList<>();
				// 26.4: the texture manager keeps an entry per id with the provider that makes the texture (ours recolours
				// the wandering trader's) and reloads every entry through it; getTexture returns only the GPU handle.
				java.util.Map<?, ?> byPath = (java.util.Map<?, ?>) get(c.getTextureManager(), net.minecraft.client.renderer.texture.TextureManager.class, "byPath");
				for (int i = 1; i < textures.length; i++) {
					Object entry = byPath.get(textures[i]);
					Object provider = entry == null ? null : get(entry, "provider");
					if (provider == null || !provider.getClass().getName().endsWith("VariantTexture")) {
						list.add(textures[i] + " " + (provider == null ? "not registered" : provider.getClass().getSimpleName()));
					} else if (get(entry, "current") == null) {
						list.add(textures[i] + " has no texture");
					}
				}
				return list;
			});
			check(lost.isEmpty(), "after the resource reload the robe textures are not the recoloured ones: %s", lost);
			check(clientVariantsNow(context, at).equals(server), "the client's robe colours changed after the resource reload");
			context.getInput().lookAt(at.offset(5, 0, 6));
			context.waitTicks(5);
			screenshot(context, result, "6-10b_robe_colours_after_reload");
			employeeClothes(s, result, at, "68-6_employee_clothes_after_reload");
		} finally {
			s.world.getServer().runCommand("kill @e[tag=" + TAG + "]");
			teleport(s, home[0], home[1], home[2]);
		}
	}

	/**
	 * 68-6: a carrier, a clerk and an explorer side by side in front of the traders (from the left), for the picture of
	 * their clothes. They stand for no real employee, so they are put among the shown ones by hand, or they would go away.
	 */
	@SuppressWarnings("unchecked")
	private static void employeeClothes(Session s, CaseResult.Builder result, BlockPos at, String name) {
		ClientGameTestContext context = s.context;
		Map<Integer, HiredHandEntity> shown = (Map<Integer, HiredHandEntity>) get(null, HiredHands.class, "SHOWN");
		int first = -9000;
		int roles = 3;
		try {
			s.world.getServer().runOnServer(server -> {
				for (int role = 0; role < roles; role++) {
					HiredHandEntity hand = ModEntities.HIRED_HAND.create(server.overworld(), EntitySpawnReason.TRIGGERED);
					hand.bind(first - role, -1, player(server).getUUID(), role);
					hand.setNoAi(true);
					// The player stands at z - 6.5 and looks south: its left is the east.
					hand.snapTo(at.getX() + 2.0 - role * 1.5, at.getY(), at.getZ() - 3.0, 180.0f, 0.0f);
					hand.setYHeadRot(180.0f);
					hand.setYBodyRot(180.0f);
					shown.put(first - role, hand);
					server.overworld().addFreshEntity(hand);
				}
			});
			context.getInput().lookAt(at.offset(0, 1, -3));
			AABB box = new AABB(at).inflate(8);
			check(waitClient(context, c -> c.level.getEntitiesOfClass(HiredHandEntity.class, box).stream().map(HiredHandEntity::role).distinct().count() == roles, 15),
					"the client does not see the %d employees with their roles", roles);
			context.waitTicks(3);
			screenshot(context, result, name);
		} finally {
			s.world.getServer().runOnServer(server -> {
				for (int role = 0; role < roles; role++) {
					HiredHandEntity hand = shown.remove(first - role);
					if (hand != null) hand.discard();
				}
				server.overworld().getEntitiesOfClass(HiredHandEntity.class, new AABB(at).inflate(8), h -> h.employeeId() <= first).forEach(HiredHandEntity::discard);
			});
		}
	}

	/**
	 * 2-6 / 2-7: stalls placed with the use key to the north, east, south and west of the player face the player; the
	 * stall does not hide the faces of the blocks next to it (it does not occlude: no see-through or black neighbours)
	 * and its shape is not a full block. A screenshot of each from the front.
	 */
	static void stallFacing(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ClientChecklistTests.ensureStall(s);
		context.setScreen(() -> null);
		steady(s);
		BlockPos feet = s.world.getServer().computeOnServer(server -> player(server).blockPosition());
		net.minecraft.core.Direction[] sides = {net.minecraft.core.Direction.NORTH, net.minecraft.core.Direction.EAST,
				net.minecraft.core.Direction.SOUTH, net.minecraft.core.Direction.WEST};
		List<BlockPos> placed = new java.util.ArrayList<>();
		float[] rot = s.world.getServer().computeOnServer(server -> new float[] {player(server).getYRot(), player(server).getXRot()});
		try {
			for (net.minecraft.core.Direction side : sides) {
				// The shared stall is 2 north of the player: the north one goes a little to the east of it.
				BlockPos column = side == net.minecraft.core.Direction.NORTH ? feet.north(3).east(2) : feet.relative(side, 3);
				steady(s);
				BlockPos pos = s.world.getServer().computeOnServer(server -> {
					holdStall(player(server));
					BlockPos at = ground(server, column.getX(), column.getZ());
					// a villager or a hired hand standing there would be in the way
					for (var mob : server.overworld().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new AABB(at).inflate(1))) {
						if (!(mob instanceof com.akf.tradeexpansion.entity.TraderEntity)) mob.teleportTo(mob.getX() + 12, mob.getY(), mob.getZ() + 6);
					}
					return at;
				});
				// The middle of the ground block's top face (its centre may be behind a side face seen from the player).
				float[] aim = context.computeOnClient(c -> {
					var eye = c.player.getEyePosition();
					double dx = pos.getX() + 0.5 - eye.x, dy = pos.getY() - eye.y, dz = pos.getZ() + 0.5 - eye.z;
					return new float[] {(float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))};
				});
				context.getInput().lookAt(aim[0], aim[1]);
				context.waitTicks(3);
				context.getInput().pressKey(options -> options.keyUse);
				context.waitTicks(5);
				var state = s.world.getServer().computeOnServer(server -> server.overworld().getBlockState(pos));
				// Why not: somebody standing there (a block cannot be placed into a mob), another item in the hand, a screen in the way.
				String why = state.is(ModBlocks.MARKET_STALL) ? "" : s.world.getServer().computeOnServer(server -> "in the way: "
						+ server.overworld().getEntities(player(server), new AABB(pos).inflate(1.5)) + ", in hand: " + player(server).getMainHandItem()
						+ ", at " + player(server).position()) + ", screen: " + context.computeOnClient(c -> String.valueOf(c.gui.screen()) + ", hit: "
						+ (c.hitResult == null ? null : c.hitResult.getType() + " " + c.hitResult.getLocation()) + ", client hand: " + c.player.getMainHandItem());
				check(state.is(ModBlocks.MARKET_STALL), "no stall was placed to the %s at %s (%s; %s)", side, pos.toShortString(), state, why);
				placed.add(pos);
				var facing = state.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
				check(facing == side.getOpposite(), "the stall placed to the %s faces %s, not the player (%s)", side, facing, side.getOpposite());
				boolean[] look = context.computeOnClient(c -> {
					var shape = state.getShape(c.level, pos);
					return new boolean[] {state.canOcclude(), net.minecraft.world.level.block.Block.isShapeFullBlock(shape), shape.isEmpty()};
				});
				check(!look[0], "the stall occludes the blocks next to it (their faces are not drawn)");
				check(!look[1] && !look[2], "the stall's shape is %s", look[1] ? "a full block" : "empty");
				context.waitTicks(5);
				screenshot(context, result, "2-6_stall_facing_" + side.getSerializedName());
			}
		} finally {
			s.world.getServer().runOnServer(server -> placed.forEach(p -> server.overworld().destroyBlock(p, false)));
			context.getInput().lookAt(rot[0], rot[1]);
			context.waitTicks(3);
		}
	}

	/**
	 * 6-10: a name tag used on a trader names it (the client sees the name). 6-10b: traders from the spawn egg (used on
	 * the ground, as the use key does) get different robe colours, and after the world is closed and opened again they
	 * keep their colours and the name.
	 */
	static void nameTagAndEggs(Session s, CaseResult.Builder result, CaseResult.Builder also) {
		ClientGameTestContext context = s.context;
		context.setScreen(() -> null);
		BlockPos stall = s.stall;
		double[] home = s.world.getServer().computeOnServer(server -> {
			var p = player(server);
			return new double[] {p.getX(), p.getY(), p.getZ()};
		});
		BlockPos at = s.world.getServer().computeOnServer(server -> ground(server, stall.getX() - 140, stall.getZ() - 40));
		String name = "テスト商人";
		try {
			teleport(s, at.getX() + 0.5, at.getY(), at.getZ() - 6.5);
			context.waitTicks(10);
			int eggs = 12;
			s.world.getServer().runOnServer(server -> {
				var player = player(server);
				for (int i = 0; i < eggs; i++) {
					BlockPos ground = at.offset(i % 4 * 2, -1, i / 4 * 2);
					player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(
							ModEntities.TRADER_SPAWN_EGG));
					var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(ground).add(0, 0.5, 0),
							net.minecraft.core.Direction.UP, ground, false);
					player.gameMode.useItemOn(player, server.overworld(), player.getMainHandItem(), net.minecraft.world.InteractionHand.MAIN_HAND, hit);
				}
				player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
			});
			context.waitTicks(10);
			Map<UUID, Integer> variants = eggVariants(s, at);
			check(variants.size() == eggs, "%d traders came from %d spawn eggs", variants.size(), eggs);
			long colours = variants.values().stream().distinct().count();
			check(colours >= 4, "the %d traders from spawn eggs have only %d robe colours: %s", eggs, colours, variants.values());
			check(waitClient(context, c -> clientVariants(c, at).entrySet().containsAll(variants.entrySet()), 60),
					"the client's robe colours of the spawn egg traders differ: %s / %s", clientVariantsNow(context, at), variants);

			// 6-10: a name tag.
			UUID named = variants.keySet().iterator().next();
			boolean tagged = s.world.getServer().computeOnServer(server -> {
				var player = player(server);
				var tag = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NAME_TAG);
				tag.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(name));
				player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, tag);
				var trader = server.overworld().getEntity(named);
				player.interactOn(trader, net.minecraft.world.InteractionHand.MAIN_HAND, trader.position());
				player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
				return trader.hasCustomName() && trader.getCustomName().getString().equals(name);
			});
			check(tagged, "the name tag did not name the trader");
			check(waitClient(context, c -> {
				return c.level.getEntitiesOfClass(TraderEntity.class, area(at), e -> e.getUUID().equals(named)).stream()
						.anyMatch(e -> e.hasCustomName() && e.getCustomName().getString().equals(name));
			}, 40), "the client does not see the trader's name \"%s\"", name);
			context.getInput().lookAt(at.offset(3, 0, 2));
			context.waitTicks(5);
			screenshot(context, result, "6-10_spawn_eggs_and_name");

			// 6-10b: the world closed and opened again.
			try {
				var save = s.world.getWorldSave();
				s.world.close();
				s.world = save.open();
				s.world.getConnection().waitForChunksRender();
				applyTestConfig(s.world.getServer());
				context.waitTicks(10);
				boolean back = false;
				for (int i = 0; i < 60 && !back; i++) {
					context.waitTicks(5);
					back = eggVariants(s, at).size() == eggs;
				}
				check(back, "%d of the %d spawn egg traders are there after opening the world again", eggVariants(s, at).size(), eggs);
				check(eggVariants(s, at).equals(variants), "the robe colours changed after opening the world again: %s / %s", eggVariants(s, at), variants);
				check(waitClient(context, c -> clientVariants(c, at).entrySet().containsAll(variants.entrySet()), 60),
						"the client's robe colours after opening the world again differ: %s / %s", clientVariantsNow(context, at), variants);
				boolean keeps = s.world.getServer().computeOnServer(server -> {
					var trader = server.overworld().getEntity(named);
					return trader != null && trader.hasCustomName() && trader.getCustomName().getString().equals(name);
				});
				check(keeps, "the trader lost its name after opening the world again");
			} catch (Throwable t) {
				throw new ClientChecklistTests.AlsoFailed(t);
			}
		} finally {
			s.world.getServer().runOnServer(server -> server.overworld().getEntitiesOfClass(TraderEntity.class, area(at), e -> !e.entityTags().contains(TAG))
					.forEach(net.minecraft.world.entity.Entity::discard));
			teleport(s, home[0], home[1], home[2]);
		}
	}

	/** The robe colours of the traders around {@code at} not summoned by {@link #robeColours}. */
	private static Map<UUID, Integer> eggVariants(Session s, BlockPos at) {
		return s.world.getServer().computeOnServer(server -> {
			Map<UUID, Integer> map = new HashMap<>();
			for (TraderEntity t : server.overworld().getEntitiesOfClass(TraderEntity.class, area(at), e -> !e.entityTags().contains(TAG))) {
				map.put(t.getUUID(), t.variant());
			}
			return map;
		});
	}

	private static AABB area(BlockPos at) {
		return new AABB(at).inflate(16);
	}

	private static Map<UUID, Integer> serverVariants(Session s, BlockPos at) {
		return s.world.getServer().computeOnServer(server -> {
			Map<UUID, Integer> map = new HashMap<>();
			for (TraderEntity t : server.overworld().getEntitiesOfClass(TraderEntity.class, area(at), e -> e.entityTags().contains(TAG))) {
				map.put(t.getUUID(), t.variant());
			}
			return map;
		});
	}

	private static Map<UUID, Integer> clientVariants(net.minecraft.client.Minecraft client, BlockPos at) {
		Map<UUID, Integer> map = new HashMap<>();
		if (client.level == null) return map;
		for (TraderEntity t : client.level.getEntitiesOfClass(TraderEntity.class, area(at))) map.put(t.getUUID(), t.variant());
		return map;
	}

	private static Map<UUID, Integer> clientVariantsNow(ClientGameTestContext context, BlockPos at) {
		return context.computeOnClient(c -> clientVariants(c, at));
	}
}
