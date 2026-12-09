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
 * Crystal damage estimation against a collision-predicted target box.
 */
public final class CrystalAuraDamageCalculator {
	private static final int MAX_CACHE_ENTRIES = 8192;
	private static final Map<DamageKey, Double> DAMAGE_CACHE = new HashMap<>();
	private static net.minecraft.world.World cachedWorld;
	private static long cachedWorldTime = Long.MIN_VALUE;

	private CrystalAuraDamageCalculator() {
	}

	public static double damage(LivingEntity target, CrystalAuraPredictionController.Prediction prediction,
			Vec3d position, BlockPos obsidianPos) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null || target == null || !target.isAlive()
				|| target instanceof PlayerEntity player && player.isCreative()) {
			return 0.0D;
		}
		long worldTime = client.world.getTime();
		if (cachedWorld != client.world || cachedWorldTime != worldTime) {
			DAMAGE_CACHE.clear();
			cachedWorld = client.world;
			cachedWorldTime = worldTime;
		}
		DamageKey key = new DamageKey(target.getId(), prediction.box(), position, obsidianPos);
		Double cached = DAMAGE_CACHE.get(key);
		if (cached != null) {
			return cached;
		}
		double distance = Math.sqrt(prediction.feet().squaredDistanceTo(position));
		if (distance > 12.0D) {
			return cache(key, 0.0D);
		}
		double exposure = exposure(client, target, prediction.box(), position, obsidianPos);
		double impact = (1.0D - distance / 12.0D) * exposure;
		double amount = (impact * impact + impact) * 0.5D * 84.0D + 1.0D;
		amount = switch (client.world.getDifficulty()) {
			case PEACEFUL -> 0.0D;
			case EASY -> Math.min(amount * 0.5D + 1.0D, amount);
			case NORMAL -> amount;
			case HARD -> amount * 1.5D;
		};
		DamageSource source = client.world.getDamageSources().explosion(null);
		amount = net.minecraft.entity.DamageUtil.getDamageLeft(target, (float) amount, source,
				target.getArmor(), (float) target.getAttributeValue(EntityAttributes.ARMOR_TOUGHNESS));
		if (target.hasStatusEffect(StatusEffects.RESISTANCE)) {
			amount *= Math.max(0.0D,
					1.0D - (target.getStatusEffect(StatusEffects.RESISTANCE).getAmplifier() + 1) * 0.2D);
		}
		amount = net.minecraft.entity.DamageUtil.getInflictedDamage((float) amount, protection(target, source));
		return cache(key, Math.max(0.0D, amount));
	}

	private static double cache(DamageKey key, double damage) {
		if (DAMAGE_CACHE.size() >= MAX_CACHE_ENTRIES) {
			DAMAGE_CACHE.clear();
		}
		DAMAGE_CACHE.put(key, damage);
		return damage;
	}

	private static double exposure(MinecraftClient client, LivingEntity target, Box box, Vec3d source,
			BlockPos obsidianPos) {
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
					Vec3d sample = new Vec3d(
							MathHelper.lerp(fractionX, box.minX, box.maxX) + offsetX,
							MathHelper.lerp(fractionY, box.minY, box.maxY),
							MathHelper.lerp(fractionZ, box.minZ, box.maxZ) + offsetZ);
					RaycastContext context = new RaycastContext(sample, source, RaycastContext.ShapeType.COLLIDER,
							RaycastContext.FluidHandling.NONE, target);
					if (raycast(client, context, obsidianPos).getType() == HitResult.Type.MISS) {
						clear++;
					}
					samples++;
				}
			}
		}
		return samples == 0 ? 0.0D : (double) clear / samples;
	}

	private static BlockHitResult raycast(MinecraftClient client, RaycastContext context, BlockPos obsidianPos) {
		return BlockView.raycast(context.getStart(), context.getEnd(), context,
				(rayContext, pos) -> {
					BlockState state = obsidianPos != null && pos.equals(obsidianPos)
							? Blocks.OBSIDIAN.getDefaultState()
							: client.world.getBlockState(pos);
					VoxelShape shape = rayContext.getBlockShape(state, client.world, pos);
					BlockHitResult blockHit = client.world.raycastBlock(rayContext.getStart(), rayContext.getEnd(),
							pos, shape, state);
					BlockHitResult emptyHit = VoxelShapes.empty().raycast(rayContext.getStart(), rayContext.getEnd(),
							pos);
					double blockDistance = blockHit == null ? Double.MAX_VALUE
							: rayContext.getStart().squaredDistanceTo(blockHit.getPos());
					double emptyDistance = emptyHit == null ? Double.MAX_VALUE
							: rayContext.getStart().squaredDistanceTo(emptyHit.getPos());
					return blockDistance <= emptyDistance ? blockHit : emptyHit;
				}, missContext -> {
					Vec3d delta = missContext.getStart().subtract(missContext.getEnd());
					return BlockHitResult.createMissed(missContext.getEnd(),
							Direction.getFacing(delta.x, delta.y, delta.z),
							BlockPos.ofFloored(missContext.getEnd()));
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

	private record DamageKey(int entityId, Box box, Vec3d position, BlockPos obsidianPos) {
	}
}
