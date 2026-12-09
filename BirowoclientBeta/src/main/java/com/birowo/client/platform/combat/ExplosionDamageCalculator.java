package com.birowo.client.platform.combat;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.component.type.AttributeModifierSlot;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.Difficulty;
import net.minecraft.world.RaycastContext;

import net.minecraft.client.MinecraftClient;

/**
 * Estimates vanilla explosion damage, including exposure, armor, resistance, and protection.
 */
public final class ExplosionDamageCalculator {
	private static final int MAX_CACHE_ENTRIES = 8192;
	private static final Map<DamageKey, Double> DAMAGE_CACHE = new HashMap<>();
	private static net.minecraft.world.World cachedWorld;
	private static long cachedWorldTime = Long.MIN_VALUE;

	private ExplosionDamageCalculator() {
	}

	public static double crystalDamage(LivingEntity target, Vec3d position, BlockPos basePos) {
		return damage(target, position, 12.0D, basePos, null, null, null);
	}

	public static double anchorDamage(LivingEntity target, Vec3d position) {
		return anchorDamage(target, position, null, null);
	}

	public static double anchorDamage(LivingEntity target, Vec3d position, BlockPos placedPos,
			BlockState placedState) {
		return damage(target, position, 10.0D, null, BlockPos.ofFloored(position), placedPos, placedState);
	}

	private static double damage(LivingEntity target, Vec3d position, double radius, BlockPos obsidianPos,
			BlockPos airPos, BlockPos placedPos, BlockState placedState) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null || client.player == null || target == null || !target.isAlive()) {
			return 0.0D;
		}
		long worldTime = client.world.getTime();
		if (cachedWorld != client.world || cachedWorldTime != worldTime) {
			DAMAGE_CACHE.clear();
			cachedWorld = client.world;
			cachedWorldTime = worldTime;
		}
		DamageKey key = new DamageKey(target.getId(), position, radius, obsidianPos, airPos, placedPos,
				placedState);
		Double cached = DAMAGE_CACHE.get(key);
		if (cached != null) {
			return cached;
		}
		if (target instanceof PlayerEntity player && player.isCreative()) {
			return 0.0D;
		}

		double distance = Math.sqrt(target.squaredDistanceTo(position));
		if (distance > radius) {
			return cache(key, 0.0D);
		}

		double exposure = exposure(client, target, position, obsidianPos, airPos, placedPos, placedState);
		double impact = (1.0D - distance / radius) * exposure;
		double amount = (impact * impact + impact) * 0.5D * 7.0D * radius + 1.0D;
		amount = switch (client.world.getDifficulty()) {
			case PEACEFUL -> 0.0D;
			case EASY -> Math.min(amount * 0.5D + 1.0D, amount);
			case NORMAL -> amount;
			case HARD -> amount * 1.5D;
		};

		DamageSource source = client.world.getDamageSources().explosion(null);
		double toughness = target.getAttributeInstance(EntityAttributes.ARMOR_TOUGHNESS).getValue();
		amount = net.minecraft.entity.DamageUtil.getDamageLeft(target, (float) amount, source,
				target.getArmor(), (float) toughness);
		if (target.hasStatusEffect(StatusEffects.RESISTANCE)) {
			amount *= Math.max(0.0D, 1.0D
					- (target.getStatusEffect(StatusEffects.RESISTANCE).getAmplifier() + 1) * 0.2D);
		}
		amount = net.minecraft.entity.DamageUtil.getInflictedDamage((float) amount, protection(target, source));
		return cache(key, Math.max(0.0D, amount));
	}

	private static double cache(DamageKey key, double value) {
		if (DAMAGE_CACHE.size() >= MAX_CACHE_ENTRIES) {
			DAMAGE_CACHE.clear();
		}
		DAMAGE_CACHE.put(key, value);
		return value;
	}

	private static double exposure(MinecraftClient client, LivingEntity target, Vec3d source, BlockPos obsidianPos,
			BlockPos airPos, BlockPos placedPos, BlockState placedState) {
		Box box = target.getBoundingBox();
		double stepX = 1.0D / ((box.maxX - box.minX) * 2.0D + 1.0D);
		double stepY = 1.0D / ((box.maxY - box.minY) * 2.0D + 1.0D);
		double stepZ = 1.0D / ((box.maxZ - box.minZ) * 2.0D + 1.0D);
		if (stepX <= 0.0D || stepY <= 0.0D || stepZ <= 0.0D) {
			return 0.0D;
		}

		double offsetX = (1.0D - Math.floor(1.0D / stepX) * stepX) * 0.5D;
		double offsetZ = (1.0D - Math.floor(1.0D / stepZ) * stepZ) * 0.5D;
		int clear = 0;
		int samples = 0;
		for (double fractionX = 0.0D; fractionX <= 1.0D; fractionX += stepX) {
			for (double fractionY = 0.0D; fractionY <= 1.0D; fractionY += stepY) {
				for (double fractionZ = 0.0D; fractionZ <= 1.0D; fractionZ += stepZ) {
					Vec3d sample = new Vec3d(MathHelper.lerp(fractionX, box.minX, box.maxX) + offsetX,
							MathHelper.lerp(fractionY, box.minY, box.maxY),
							MathHelper.lerp(fractionZ, box.minZ, box.maxZ) + offsetZ);
					RaycastContext context = new RaycastContext(sample, source, RaycastContext.ShapeType.COLLIDER,
							RaycastContext.FluidHandling.NONE, target);
					if (raycast(client, context, obsidianPos, airPos, placedPos, placedState).getType()
							== HitResult.Type.MISS) {
						clear++;
					}
					samples++;
				}
			}
		}
		return samples == 0 ? 0.0D : (double) clear / samples;
	}

	private static BlockHitResult raycast(MinecraftClient client, RaycastContext context, BlockPos obsidianPos,
			BlockPos airPos, BlockPos placedPos, BlockState placedState) {
		return BlockView.raycast(context.getStart(), context.getEnd(), context, (rayContext, pos) -> {
			BlockState state;
			if (airPos != null && pos.equals(airPos)) {
				state = Blocks.AIR.getDefaultState();
			} else if (placedPos != null && pos.equals(placedPos)) {
				state = placedState;
			} else if (obsidianPos != null && pos.equals(obsidianPos)) {
				state = Blocks.OBSIDIAN.getDefaultState();
			} else {
				state = client.world.getBlockState(pos);
			}

			VoxelShape shape = rayContext.getBlockShape(state, client.world, pos);
			BlockHitResult blockHit = client.world.raycastBlock(rayContext.getStart(), rayContext.getEnd(), pos,
					shape, state);
			BlockHitResult emptyHit = VoxelShapes.empty().raycast(rayContext.getStart(), rayContext.getEnd(), pos);
			double blockDistance = blockHit == null ? Double.MAX_VALUE
					: rayContext.getStart().squaredDistanceTo(blockHit.getPos());
			double emptyDistance = emptyHit == null ? Double.MAX_VALUE
					: rayContext.getStart().squaredDistanceTo(emptyHit.getPos());
			return blockDistance <= emptyDistance ? blockHit : emptyHit;
		}, missContext -> {
			Vec3d delta = missContext.getStart().subtract(missContext.getEnd());
			return BlockHitResult.createMissed(missContext.getEnd(),
					Direction.getFacing(delta.x, delta.y, delta.z), BlockPos.ofFloored(missContext.getEnd()));
		});
	}

	private static int protection(LivingEntity target, DamageSource source) {
		int factor = 0;
		for (EquipmentSlot slot : AttributeModifierSlot.ARMOR) {
			ItemStack stack = target.getEquippedStack(slot);
			for (var enchantment : stack.getEnchantments().getEnchantmentEntries()) {
				RegistryEntry<Enchantment> entry = enchantment.getKey();
				int level = enchantment.getIntValue();
				if (entry.matchesKey(Enchantments.PROTECTION)) {
					factor += level;
				} else if (entry.matchesKey(Enchantments.BLAST_PROTECTION)
						&& source.isIn(DamageTypeTags.IS_EXPLOSION)) {
					factor += 2 * level;
				} else if (entry.matchesKey(Enchantments.FIRE_PROTECTION)
						&& source.isIn(DamageTypeTags.IS_FIRE)) {
					factor += 2 * level;
				} else if (entry.matchesKey(Enchantments.PROJECTILE_PROTECTION)
						&& source.isIn(DamageTypeTags.IS_PROJECTILE)) {
					factor += 2 * level;
				} else if (entry.matchesKey(Enchantments.FEATHER_FALLING)
						&& source.isIn(DamageTypeTags.IS_FALL)) {
					factor += 3 * level;
				}
			}
		}
		return factor;
	}

	private record DamageKey(int entityId, Vec3d position, double radius, BlockPos obsidianPos, BlockPos airPos,
			BlockPos placedPos, BlockState placedState) {
	}
}
