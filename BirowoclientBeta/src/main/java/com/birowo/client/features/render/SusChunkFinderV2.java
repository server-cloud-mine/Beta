package com.birowo.client.features.render;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;
import java.util.function.IntSupplier;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.core.gui.GuiTheme;
import com.birowo.client.platform.render.HudRenderable;
import com.birowo.client.platform.render.ShapeRenderer;
import com.birowo.client.platform.render.ThemeAccentColor;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.render.WorldRenderable;
import com.birowo.client.platform.world.ChunkScanScheduler;

public class SusChunkFinderV2 extends Feature implements WorldRenderable, HudRenderable {
   private static final Logger LOGGER = LoggerFactory.getLogger("BirowoClient/SusChunkFinderV2");
   private final MinecraftClient mc = MinecraftClient.getInstance();
   private final IntSupplier themeColor;
   private final ThemeAccentColor themeAccent = new ThemeAccentColor();
   private final FeatureToast notificationToast = new FeatureToast();
   private final FeatureSetting<Boolean> vines;
   private boolean zonesDirty;
   private static final int UNIT_STEP = 1;
   private final FeatureSetting<Boolean> bamboo;
   private final FeatureSetting<Integer> renderY;
   private List<SusChunkFinderV2.Zone> zones;
   private final Long2ObjectOpenHashMap<SusChunkFinderV2.ChunkScore> chunkScores;
   private final LongOpenHashSet announcedChunks;
   private final ChunkScanScheduler hashChunk;
   private final FeatureSetting<Boolean> dripstone;
   private final FeatureSetting<Boolean> kelp;
   private final FeatureSetting<Integer> sensitivity;
   private final FeatureSetting<Integer> opacity;
   private List<SusChunkFinderV2.Flag> flaggedChunks;
   private final FeatureSetting<Boolean> berries;
   private int tickCounter;
   private final FeatureSetting<Boolean> amethyst;
   private final FeatureSetting<SusFinderNotificationMode> notificationMode;
   private int settingsHash;

   private static boolean isTallKelp(ChunkSection[] chunkSections, int kelpPlantValue, BlockState state, int m, int susChunkTotal, int k) {
      Block airBlock = getBlockAt(chunkSections, kelpPlantValue, m, susChunkTotal + 1, k);
      if (airBlock != Blocks.KELP && airBlock != Blocks.KELP_PLANT) {
         int kelpPlantLimit = measureRunLength(chunkSections, kelpPlantValue, m, susChunkTotal, k, -1, Blocks.KELP, Blocks.KELP_PLANT);
         boolean kelpPlantFlag = state.isOf(Blocks.KELP) && state.contains(Properties.AGE_25) && state.get(Properties.AGE_25) == 25;
         return kelpPlantFlag && kelpPlantLimit >= 8 || kelpPlantLimit >= 14;
      } else {
         return false;
      }
   }

   private static boolean isAmethystGrowth(Block block) {
      return block == Blocks.BUDDING_AMETHYST
         || block == Blocks.AMETHYST_CLUSTER
         || block == Blocks.LARGE_AMETHYST_BUD
         || block == Blocks.MEDIUM_AMETHYST_BUD
         || block == Blocks.SMALL_AMETHYST_BUD;
   }

   private void updateChunkScore(WorldChunk worldChunk, long hashPutValue) {
      SusChunkFinderV2.ChunkScore chunkScore;
      try {
         chunkScore = this.scoreChunk(worldChunk, worldChunk.getPos());
      } catch (RuntimeException e) {
         LOGGER.error("Failed to score chunk {}", hashPutValue, e);
         chunkScore = null;
      }

      SusChunkFinderV2.ChunkScore chunkScore2 = chunkScore != null
         ? (SusChunkFinderV2.ChunkScore)this.chunkScores.put(hashPutValue, chunkScore)
         : (SusChunkFinderV2.ChunkScore)this.chunkScores.remove(hashPutValue);
      if (chunkScore2 == null ? chunkScore != null : !chunkScore2.hasSameScore(chunkScore)) {
         this.zonesDirty = true;
      }
   }

   private void resetState() {
      this.chunkScores.clear();
      this.hashChunk.clearScannedChunks();
      this.announcedChunks.clear();
      this.flaggedChunks = List.of();
      this.zones = List.of();
      this.tickCounter = 0;
      this.zonesDirty = false;
      this.settingsHash = -1;
   }

   public SusChunkFinderV2() {
      this(() -> GuiTheme.ACCENT);
   }

   /**
    * @param themeColor supplies the current client theme accent, without or with alpha
    */
   public SusChunkFinderV2(IntSupplier themeColor) {
      super("suschunkfinderv2", "SusChunkFinderV2", "Finds suspiciously overgrown natural blocks in nearby chunks.",
            FeatureCategory.RENDER);
      this.themeColor = Objects.requireNonNull(themeColor, "themeColor");
      this.sensitivity = FeatureSetting.integer(this, "Sensitivity", 3, 1, 10);
      this.amethyst = FeatureSetting.bool(this, "Amethyst", true);
      this.kelp = FeatureSetting.bool(this, "Kelp", true);
      this.bamboo = FeatureSetting.bool(this, "Bamboo", true);
      this.berries = FeatureSetting.bool(this, "Berries", true);
      this.vines = FeatureSetting.bool(this, "Vines", true);
      this.dripstone = FeatureSetting.bool(this, "Dripstone", true);
      this.renderY = FeatureSetting.integer(this, "Render Y", 100, -64, 320);
      this.opacity = FeatureSetting.integer(this, "Opacity", 160, 0, 255);
      this.notificationMode = FeatureSetting.choice(this, "Notifications", SusFinderNotificationMode.Toast);
      this.chunkScores = new Long2ObjectOpenHashMap();
      this.hashChunk = new ChunkScanScheduler();
      this.announcedChunks = new LongOpenHashSet();
      this.flaggedChunks = List.of();
      this.zones = List.of();
      this.settingsHash = -1;
   }

   private static int classifyBlock(Block block, boolean kelpPointedFlag, boolean enabled, boolean kelpPointedFlag3, boolean kelpPointedFlag4, boolean kelpPointedFlag5, boolean kelpPointedFlag6) {
      if (kelpPointedFlag && isAmethystGrowth(block)) {
         return 1;
      } else if (!enabled || block != Blocks.KELP && block != Blocks.KELP_PLANT) {
         if (kelpPointedFlag3 && block == Blocks.BAMBOO) {
            return 3;
         } else if (kelpPointedFlag4 && block == Blocks.SWEET_BERRY_BUSH) {
            return 4;
         } else if (kelpPointedFlag5 && block == Blocks.VINE) {
            return 5;
         } else {
            return kelpPointedFlag6 && block == Blocks.POINTED_DRIPSTONE ? 6 : 0;
         }
      } else {
         return 2;
      }
   }

   private static boolean isLongVine(ChunkSection[] chunkSections, int vineValue, int m, int susChunkTotal, int k) {
      return getBlockAt(chunkSections, vineValue, m, susChunkTotal + 1, k) == Blocks.VINE ? false : measureRunLength(chunkSections, vineValue, m, susChunkTotal, k, -1, Blocks.VINE, Blocks.VINE) >= 7;
   }

   private static boolean isLongDripstone(ChunkSection[] chunkSections, int pointedDripstoneValue, int m, int susChunkTotal, int k) {
      return getBlockAt(chunkSections, pointedDripstoneValue, m, susChunkTotal + 1, k) != Blocks.POINTED_DRIPSTONE
            && getBlockAt(chunkSections, pointedDripstoneValue, m, susChunkTotal - 1, k) == Blocks.POINTED_DRIPSTONE
         ? measureRunLength(chunkSections, pointedDripstoneValue, m, susChunkTotal, k, -1, Blocks.POINTED_DRIPSTONE, Blocks.POINTED_DRIPSTONE) >= 5
         : false;
   }

   private int computeSettingsHash() {
      return this.sensitivity.getValue()
         | (this.amethyst.isEnabled() ? 256 : 0)
         | (this.kelp.isEnabled() ? 512 : 0)
         | (this.bamboo.isEnabled() ? 1024 : 0)
         | (this.berries.isEnabled() ? 2048 : 0)
         | (this.vines.isEnabled() ? 4096 : 0)
         | (this.dripstone.isEnabled() ? 8192 : 0);
   }

   @Override
   public void onWorldRender(WorldRenderContext context) {
      if (mc.world != null && mc.player != null) {
         var copyOf = this.flaggedChunks;
         if (!copyOf.isEmpty()) {
            Vec3d camera = mc.gameRenderer.getCamera().getCameraPos();
            MatrixStack.Entry matrices = context.matrices().peek();
            VertexConsumer fill = context.consumers().getBuffer(WorldLayers.filledBoxNoDepth());
            VertexConsumer lines = context.consumers().getBuffer(WorldLayers.linesNoDepth());
            int accentColor = this.themeAccent.color(this.themeColor);
            int rgb = accentColor & 0x00FFFFFF;
            double y = this.renderY.getValue();
            int fillColor = clampToByte(this.opacity.getValue()) << 24 | rgb;
            int lineColor = 0xC8000000 | rgb;

            for (SusChunkFinderV2.Flag flag : copyOf) {
               double x = (double) ChunkPos.getPackedX(flag.packedChunkPos) * 16.0D;
               double z = (double) ChunkPos.getPackedZ(flag.packedChunkPos) * 16.0D;
               double left = x - camera.x;
               double top = y - camera.y;
               double front = z - camera.z;
               double right = left + 16.0D;
               double back = front + 16.0D;
               ShapeRenderer.drawBoxFace(fill, matrices, 2, left, top, front, right, top, back, fillColor);
               ShapeRenderer.drawSegment(lines, matrices, left, top, front, right, top, front, lineColor, 2.0F);
               ShapeRenderer.drawSegment(lines, matrices, right, top, front, right, top, back, lineColor, 2.0F);
               ShapeRenderer.drawSegment(lines, matrices, right, top, back, left, top, back, lineColor, 2.0F);
               ShapeRenderer.drawSegment(lines, matrices, left, top, back, left, top, front, lineColor, 2.0F);
            }

            int zoneColor = 0xF2000000 | rgb;
            for (SusChunkFinderV2.Zone zone : this.zones) {
               double x = zone.centerX - camera.x;
               double z = zone.centerZ - camera.z;
               double top = y - camera.y;
               ShapeRenderer.drawSegment(lines, matrices, x, top, z, x, top + 6.0D, z, zoneColor, 3.0F);
               ShapeRenderer.drawSegment(lines, matrices, x - 1.5D, top + 0.05D, z,
                     x + 1.5D, top + 0.05D, z, zoneColor, 2.0F);
               ShapeRenderer.drawSegment(lines, matrices, x, top + 0.05D, z - 1.5D,
                     x, top + 0.05D, z + 1.5D, zoneColor, 2.0F);
            }
         }

      }
   }

   @Override
   public void onHudRender(DrawContext context, RenderTickCounter tickCounter) {
      this.notificationToast.render(context, () -> this.themeAccent.color(this.themeColor));
   }

   @Override
   public void onTick() {
      if (mc.world != null && mc.player != null) {
         try {
            int value = this.computeSettingsHash() ^ System.identityHashCode(mc.world) << 14;
            if (value != this.settingsHash) {
               if (this.settingsHash != -1) {
                  this.chunkScores.clear();
                  this.hashChunk.clearScannedChunks();
                  this.zonesDirty = true;
               }

               this.settingsHash = value;
            }

            ChunkPos chunkPos = mc.player.getChunkPos();
            int iIiValue = Math.min(mc.options.getViewDistance().getValue() + 1, 16);
            this.hashChunk.scanChunks(mc.world, chunkPos.x, chunkPos.z, iIiValue, 12000L, ChunkScanScheduler.getFpsScaledBudgetNanos(400), this::updateChunkScore);
            this.tickCounter++;
            if (this.tickCounter % 40 == 0) {
               int iIiValue2 = iIiValue + 2;
               var fastIterator = this.chunkScores.long2ObjectEntrySet().fastIterator();

               while (fastIterator.hasNext()) {
                  long longKey = ((Entry)fastIterator.next()).getLongKey();
                  if (Math.abs(ChunkPos.getPackedX(longKey) - chunkPos.x) > iIiValue2 || Math.abs(ChunkPos.getPackedZ(longKey) - chunkPos.z) > iIiValue2) {
                     fastIterator.remove();
                     this.zonesDirty = true;
                  }
               }

               this.hashChunk.removeFarChunks(chunkPos.x, chunkPos.z, iIiValue2 + 2);
            }

            if (this.zonesDirty && this.tickCounter % 10 == 0) {
               this.zonesDirty = false;
               this.rebuildZones();
            }
         } catch (RuntimeException e) {
            LOGGER.error("Failed to update suspicious chunk overlays", e);
         }
      }
   }

   private SusChunkFinderV2.ChunkScore scoreChunk(WorldChunk worldChunk, ChunkPos chunkPos) {
      ChunkSection[] sectionArray = worldChunk.getSectionArray();
      int bottomY = worldChunk.getBottomY();
      boolean booleanValue = this.amethyst.isEnabled();
      boolean enabled = this.kelp.isEnabled();
      boolean enabled3 = this.bamboo.isEnabled();
      boolean enabled4 = this.berries.isEnabled();
      boolean enabled5 = this.vines.isEnabled();
      boolean enabled6 = this.dripstone.isEnabled();
      if (!booleanValue && !enabled && !enabled3 && !enabled4 && !enabled5 && !enabled6) {
         return null;
      } else {
         int ageCounter = 0;
         int ageCounter2 = 0;
         int ageCounter3 = 0;
         int ageCounter4 = 0;
         int ageCounter5 = 0;
         int ageCounter6 = 0;
         double ageTotal = 0.0;
         double ageTotal2 = 0.0;
         double ageTotal3 = 0.0;
         Block block = null;
         int ageValue = 0;

         for (int i = 0; i < sectionArray.length; i++) {
            ChunkSection chunkSection = sectionArray[i];
            if (chunkSection != null && !chunkSection.isEmpty() && chunkSection.hasAny(doVines -> classifyBlock(doVines.getBlock(), booleanValue, enabled, enabled3, enabled4, enabled5, enabled6) != 0)) {
               int ageValue2 = bottomY + (i << 4);

               for (int j = 0; j < 16; j++) {
                  for (int k = 0; k < 16; k++) {
                     for (int m = 0; m < 16; m++) {
                        BlockState blockState = chunkSection.getBlockState(m, j, k);
                        Block block2 = blockState.getBlock();
                        if (block2 != block) {
                           block = block2;
                           ageValue = classifyBlock(block2, booleanValue, enabled, enabled3, enabled4, enabled5, enabled6);
                        }

                        if (ageValue != 0) {
                           int susChunkTotal = ageValue2 + j;
                           double ageFactor = 0.0;
                           switch (ageValue) {
                              case 1:
                                 if (ageCounter < 16) {
                                    ageCounter++;
                                    ageFactor = 6.0;
                                 }
                                 break;
                              case 2:
                                 if (ageCounter2 < 6 && isTallKelp(sectionArray, bottomY, blockState, m, susChunkTotal, k)) {
                                    ageCounter2++;
                                    ageFactor = 2.0;
                                 }
                                 break;
                              case 3:
                                 if (ageCounter3 < 6 && isTallBamboo(sectionArray, bottomY, m, susChunkTotal, k)) {
                                    ageCounter3++;
                                    ageFactor = 2.0;
                                 }
                                 break;
                              case 4:
                                 if (ageCounter4 < 6 && blockState.contains(Properties.AGE_3) && blockState.get(Properties.AGE_3) == 3) {
                                    ageCounter4++;
                                    ageFactor = 2.0;
                                 }
                                 break;
                              case 5:
                                 if (ageCounter5 < 6 && isLongVine(sectionArray, bottomY, m, susChunkTotal, k)) {
                                    ageCounter5++;
                                    ageFactor = 2.0;
                                 }
                                 break;
                              case 6:
                                 if (ageCounter6 < 6 && isLongDripstone(sectionArray, bottomY, m, susChunkTotal, k)) {
                                    ageCounter6++;
                                    ageFactor = 2.0;
                                 }
                           }

                           if (ageFactor > 0.0) {
                              ageTotal += ageFactor;
                              ageTotal2 += ((chunkPos.x << 4) + m + 0.5) * ageFactor;
                              ageTotal3 += ((chunkPos.z << 4) + k + 0.5) * ageFactor;
                           }
                        }
                     }
                  }
               }
            }
         }

         double ageValue4 = ageCounter * 6.0 + (ageCounter2 + ageCounter3 + ageCounter4 + ageCounter5 + ageCounter6) * 2.0;
         return ageValue4 < this.getMinScore() ? null : new SusChunkFinderV2.ChunkScore(chunkPos.toLong(), ageValue4, ageTotal, ageTotal2, ageTotal3);
      }
   }

   private static int clampToByte(int susChunkBound) {
      return Math.max(0, Math.min(255, susChunkBound));
   }

   private List<SusChunkFinderV2.Zone> clusterIntoZones(List<SusChunkFinderV2.Flag> list, Map<Long, SusChunkFinderV2.ChunkScore> map) {
      byte packedLimit = 3;
      var hashMap = new HashMap();

      for (SusChunkFinderV2.Flag flag : list) {
         hashMap.put(flag.packedChunkPos, flag);
      }

      var arrayList = new ArrayList();
      var hashSet = new HashSet();

      for (SusChunkFinderV2.Flag flag2 : list) {
         if (hashSet.add(flag2.packedChunkPos)) {
            var arrayList2 = new ArrayList();
            var arrayDeque = new ArrayDeque();
            arrayDeque.add(flag2);

            while (!arrayDeque.isEmpty()) {
               SusChunkFinderV2.Flag susChunkFinderV2Flag = (SusChunkFinderV2.Flag)arrayDeque.poll();
               arrayList2.add(susChunkFinderV2Flag);
               int packedX = ChunkPos.getPackedX(susChunkFinderV2Flag.packedChunkPos);
               int packedZ = ChunkPos.getPackedZ(susChunkFinderV2Flag.packedChunkPos);

               for (int i = -packedLimit; i <= packedLimit; i++) {
                  for (int j = -packedLimit; j <= packedLimit; j++) {
                     if (i != 0 || j != 0) {
                        SusChunkFinderV2.Flag blockPos = (SusChunkFinderV2.Flag)hashMap.get(ChunkPos.toLong(packedX + i, packedZ + j));
                        if (blockPos != null && hashSet.add(blockPos.packedChunkPos)) {
                           arrayDeque.add(blockPos);
                        }
                     }
                  }
               }
            }

            arrayList.add(this.buildZone(arrayList2, map));
         }
      }

      arrayList.sort(Comparator.<SusChunkFinderV2.Zone>comparingDouble(zone -> zone.zoneScore).reversed());
      return arrayList;
   }

   private void rebuildZones() {
      int integer = this.getMinScore();
      var arrayList = new ArrayList();
      var hashMap = new HashMap();
      var iterator = this.chunkScores.values().iterator();

      while (iterator.hasNext()) {
         SusChunkFinderV2.ChunkScore chunkScore = (SusChunkFinderV2.ChunkScore)iterator.next();
         if (!(chunkScore.score < integer)) {
            arrayList.add(new SusChunkFinderV2.Flag(chunkScore.packedChunkPos, chunkScore.score));
            hashMap.put(chunkScore.packedChunkPos, chunkScore);
         }
      }

      this.flaggedChunks = List.copyOf(arrayList);
      this.zones = this.clusterIntoZones(arrayList, hashMap);
      this.announceNewZones();
   }

   private static boolean isTallBamboo(ChunkSection[] chunkSections, int bambooValue, int m, int susChunkTotal, int k) {
      return getBlockAt(chunkSections, bambooValue, m, susChunkTotal - 1, k) == Blocks.BAMBOO
         ? false
         : measureRunLength(chunkSections, bambooValue, m, susChunkTotal, k, 1, Blocks.BAMBOO, Blocks.BAMBOO) >= 12;
   }

   private SusChunkFinderV2.Zone buildZone(List<SusChunkFinderV2.Flag> list, Map<Long, SusChunkFinderV2.ChunkScore> map) {
      var hashSet = new HashSet();
      double packedTotal = 0.0;
      double packedTotal2 = 0.0;
      double packedTotal3 = 0.0;
      double packedTotal4 = 0.0;
      double packedTotal5 = 0.0;
      double packedTotal6 = 0.0;

      for (SusChunkFinderV2.Flag flag : list) {
         hashSet.add(flag.packedChunkPos);
         packedTotal += flag.weight;
         SusChunkFinderV2.ChunkScore bykey = (SusChunkFinderV2.ChunkScore)map.get(flag.packedChunkPos);
         if (bykey != null && bykey.totalWeight > 0.0) {
            packedTotal2 += bykey.totalWeight;
            packedTotal3 += bykey.weightedX;
            packedTotal4 += bykey.weightedZ;
         }

         packedTotal5 += (ChunkPos.getPackedX(flag.packedChunkPos) * 16 + 8) * flag.weight;
         packedTotal6 += (ChunkPos.getPackedZ(flag.packedChunkPos) * 16 + 8) * flag.weight;
      }

      double packedValue = packedTotal2 > 0.0 ? packedTotal3 / packedTotal2 : packedTotal5 / packedTotal;
      double packedValue2 = packedTotal2 > 0.0 ? packedTotal4 / packedTotal2 : packedTotal6 / packedTotal;
      return new SusChunkFinderV2.Zone(Set.copyOf(hashSet), packedValue, packedValue2, packedTotal);
   }

   private void announceNewZones() {
      if (mc.player != null) {
         for (SusChunkFinderV2.Zone zone : this.zones) {
            boolean susToastFlag = true;

            for (long susToastValue : zone.chunkKeys) {
               if (this.announcedChunks.contains(susToastValue)) {
                  susToastFlag = false;
                  break;
               }
            }

            for (long susToastValue2 : zone.chunkKeys) {
               this.announcedChunks.add(susToastValue2);
            }

            if (susToastFlag && !this.notificationMode.getCurrentOption().equals("Off")) {
               int round3 = (int)Math.round(zone.centerX);
               int round4 = (int)Math.round(zone.centerZ);
               int hypot = (int)Math.hypot(round3 - mc.player.getX(), round4 - mc.player.getZ());
               String susToastText = "Sus zone \u00b7 " + hypot + "m \u00b7 " + round3 + ", " + round4;
               if (this.notificationMode.getCurrentOption().equals("Chat")) {
                  mc.player.sendMessage(Text.literal("\u00a7d[Corz] \u00a7f" + susToastText), false);
               } else if (this.notificationMode.getCurrentOption().equals("Toast")) {
                  this.notificationToast.show("Sus Chunk", susToastText);
               }
            }
         }
      }
   }

   private int getMinScore() {
      return this.sensitivity.getValue() * 5;
   }

   @Override
   protected void onEnable() {
      this.resetState();
   }

   private static int measureRunLength(ChunkSection[] chunkSections, int susChunkValue, int m, int susChunkTotal, int k, int susChunkValue4, Block block, Block block2) {
      int susChunkCounter;
      for (susChunkCounter = 1; susChunkCounter < 40; susChunkCounter++) {
         susChunkTotal += susChunkValue4;
         Block airBlock = getBlockAt(chunkSections, susChunkValue, m, susChunkTotal, k);
         if (airBlock != block && airBlock != block2) {
            break;
         }
      }

      return susChunkCounter;
   }

   private static Block getBlockAt(ChunkSection[] chunkSections, int airBlockValue, int m, int susChunkTotal, int k) {
      int index = susChunkTotal - airBlockValue >> 4;
      if (index >= 0 && index < chunkSections.length) {
         ChunkSection chunkSection = chunkSections[index];
         return chunkSection != null && !chunkSection.isEmpty() ? chunkSection.getBlockState(m, susChunkTotal & 15, k).getBlock() : Blocks.AIR;
      } else {
         return Blocks.VOID_AIR;
      }
   }

   @Override
   protected void onDisable() {
      this.resetState();
   }

   private static final class ChunkScore {
      final double score;
      final double weightedZ;
      final double weightedX;
      final double totalWeight;
      final long packedChunkPos;

      boolean hasSameScore(SusChunkFinderV2.ChunkScore chunkScore) {
         return chunkScore != null && this.score == chunkScore.score && this.totalWeight == chunkScore.totalWeight && this.weightedX == chunkScore.weightedX && this.weightedZ == chunkScore.weightedZ;
      }

      ChunkScore(long longValue, double amount, double amount2, double amount3, double amount4) {
         this.packedChunkPos = longValue;
         this.score = amount;
         this.totalWeight = amount2;
         this.weightedX = amount3;
         this.weightedZ = amount4;
      }
   }

   private static final class Flag {
      final double weight;
      final long packedChunkPos;

      Flag(long time, double amount) {
         this.packedChunkPos = time;
         this.weight = amount;
      }
   }

   private static final class Zone {
      final double zoneScore;
      final double centerZ;
      final Set<Long> chunkKeys;
      final double centerX;

      Zone(Set<Long> copyOf, double amount, double amount2, double amount3) {
         this.chunkKeys = copyOf;
         this.centerX = amount;
         this.centerZ = amount2;
         this.zoneScore = amount3;
      }
   }
}
