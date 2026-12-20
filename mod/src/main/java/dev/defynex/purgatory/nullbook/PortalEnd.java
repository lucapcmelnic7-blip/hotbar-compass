package dev.defynex.purgatory.nullbook;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Direction.Axis;
import net.minecraft.world.World;

public record PortalEnd(String dimension, int x, int y, int z, Axis axis, Direction exit) {
   public BlockPos origin() {
      return new BlockPos(this.x, this.y, this.z);
   }

   private Direction along() {
      return this.axis == Axis.X ? Direction.EAST : Direction.SOUTH;
   }

   public List<BlockPos> innerBlocks() {
      List<BlockPos> out = new ArrayList<>();

      for (int w = 0; w < 2; w++) {
         for (int h = 0; h < 3; h++) {
            out.add(this.origin().offset(this.along(), w).up(h));
         }
      }

      return out;
   }

   public List<BlockPos> frameBlocks(boolean withCorners) {
      List<BlockPos> out = new ArrayList<>();

      for (int w = -1; w <= 2; w++) {
         for (int h = -1; h <= 3; h++) {
            boolean edgeW = w == -1 || w == 2;
            boolean edgeH = h == -1 || h == 3;
            if ((edgeW || edgeH) && (!edgeW || !edgeH || withCorners)) {
               out.add(this.origin().offset(this.along(), w).up(h));
            }
         }
      }

      return out;
   }

   public boolean contains(BlockPos pos) {
      for (BlockPos p : this.innerBlocks()) {
         if (p.equals(pos)) {
            return true;
         }
      }

      return false;
   }

   public boolean touches(BlockPos pos) {
      if (this.contains(pos)) {
         return true;
      }

      for (BlockPos p : this.frameBlocks(true)) {
         if (p.equals(pos)) {
            return true;
         }
      }

      return false;
   }

   public boolean isIntact(World level) {
      for (BlockPos p : this.innerBlocks()) {
         if (!level.getBlockState(p).isOf(Blocks.NETHER_PORTAL)) {
            return false;
         }
      }

      return true;
   }

   public void collapse(World level) {
      for (BlockPos p : this.innerBlocks()) {
         BlockState s = level.getBlockState(p);
         if (s.isOf(Blocks.NETHER_PORTAL)) {
            level.setBlockState(p, Blocks.AIR.getDefaultState(), 2);
         }
      }
   }
}
