package dev.defynex.purgatory.nullbook;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.NetherPortalBlock;
import net.minecraft.entity.Entity;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Direction.Axis;
import net.minecraft.world.TeleportTarget;
import net.minecraft.world.World;

public final class WormholeManager {
   private static final String END = "minecraft:the_end";
   private static final int PLAYER_COST = 30;
   private static final int COORDS_COST = 20;
   private static final int WARNING_TICKS = 600;
   private static final long ONE_WAY_LIFETIME_MS = 60000L;
   private static final List<WormholeManager.Pending> PENDING = new ArrayList<>();
   private static int now = 0;
   private static final List<Link> CLOSE_NEXT_TICK = new ArrayList<>();

   private WormholeManager() {
   }

   private static Text msg(String text, Formatting color) {
      return Text.literal("[Null] ").formatted(Formatting.DARK_PURPLE).append(Text.literal(text).formatted(color));
   }

   private static boolean holdsBook(ServerPlayerEntity p) {
      return NullBookMod.isBook(p.getMainHandStack()) || NullBookMod.isBook(p.getOffHandStack());
   }

   public static String dimId(World level) {
      return level.getRegistryKey().getValue().toString();
   }

   public static ServerWorld levelOf(MinecraftServer server, String dim) {
      Identifier id = Identifier.tryParse(dim);
      return id == null ? null : server.getWorld(RegistryKey.of(RegistryKeys.WORLD, id));
   }

   /** The End, and every room of Purgatory: no wormhole opens in them or into them. */
   private static boolean inEnd(World level) {
      String id = dimId(level);
      return "minecraft:the_end".equals(id) || id.startsWith("purgatory:");
   }

   public static void handleRequest(ServerPlayerEntity player, WormholeManager.Request req) {
      if (holdsBook(player)) {
         MinecraftServer server = player.getEntityWorld().getServer();
         if (inEnd(player.getEntityWorld())) {
            player.sendMessage(msg("The Null Book doesn't work here.", Formatting.RED), true);
         } else if (req.mode() == 0) {
            ServerPlayerEntity target = server.getPlayerManager().getPlayer(req.target());
            if (target == null) {
               player.sendMessage(msg("Player \"" + req.target() + "\" is not online.", Formatting.RED), true);
            } else if (target == player) {
               player.sendMessage(msg("You cannot open a wormhole to yourself.", Formatting.RED), true);
            } else if (inEnd(target.getEntityWorld())) {
               player.sendMessage(msg(target.getName().getString() + " is somewhere the Null Book can't reach.", Formatting.RED), true);
            } else {
               for (WormholeManager.Pending p : PENDING) {
                  if (p.requester().equals(player.getUuid())) {
                     player.sendMessage(msg("Your wormhole is already on its way.", Formatting.RED), true);
                     return;
                  }
               }

               if (pay(player, 30)) {
                  PENDING.add(new WormholeManager.Pending(player.getUuid(), target.getUuid(), now + 600, player.isCreative() ? 0 : 30));
                  player.sendMessage(msg("The wormhole to " + target.getName().getString() + " opens in 30 seconds.", Formatting.LIGHT_PURPLE));
                  warn(target, player);
               }
            }
         } else {
            ServerWorld dstLevel = levelOf(server, req.target());
            if (dstLevel == null) {
               player.sendMessage(msg("Unknown dimension " + req.target() + ".", Formatting.RED), true);
            } else if (inEnd(dstLevel)) {
               player.sendMessage(msg("The Null Book only reaches the Overworld and the Nether.", Formatting.RED), true);
            } else {
               int y = Math.max(dstLevel.getBottomY() + 1, Math.min(req.y(), dstLevel.getTopYInclusive() - 5));
               int x = Math.max(-29999000, Math.min(req.x(), 29999000));
               int z = Math.max(-29999000, Math.min(req.z(), 29999000));
               Direction facing = player.getHorizontalFacing();
               if (canOpen(player, dstLevel, new BlockPos(x, y, z), facing)) {
                  if (pay(player, 20)) {
                     PortalEnd b = open(player, dstLevel, new BlockPos(x, y, z), facing, null);
                     player.sendMessage(
                        msg("A wormhole to " + b.x() + " " + b.y() + " " + b.z() + " (" + prettyDim(b.dimension()) + ") has opened.", Formatting.LIGHT_PURPLE)
                     );
                  }
               }
            }
         }
      }
   }

   private static boolean pay(ServerPlayerEntity p, int cost) {
      if (p.isCreative()) {
         return true;
      } else if (p.experienceLevel < cost) {
         p.sendMessage(msg("You need " + cost + " XP levels to open this wormhole.", Formatting.RED), true);
         return false;
      } else {
         p.addExperienceLevels(-cost);
         return true;
      }
   }

   private static void warn(ServerPlayerEntity target, ServerPlayerEntity requester) {
      target.sendMessage(msg("WARNING: " + requester.getName().getString() + " is opening a wormhole to you. It opens in 30 seconds!", Formatting.RED));
      target.networkHandler.sendPacket(new TitleFadeS2CPacket(5, 50, 15));
      target.networkHandler.sendPacket(new TitleS2CPacket(Text.literal("Wormhole incoming").formatted(Formatting.DARK_PURPLE)));
      target.networkHandler
         .sendPacket(new SubtitleS2CPacket(Text.literal(requester.getName().getString() + " arrives in 30s").formatted(Formatting.LIGHT_PURPLE)));
      target.getEntityWorld().playSound(null, target.getBlockPos(), SoundEvents.BLOCK_PORTAL_TRIGGER, SoundCategory.PLAYERS, 0.6F, 0.6F);
   }

   private static boolean canOpen(ServerPlayerEntity player, ServerWorld dstLevel, BlockPos dstPos, Direction dstFacing) {
      Direction facing = player.getHorizontalFacing();
      PortalEnd a = plan(player.getEntityWorld(), player.getBlockPos().offset(facing, 3), facing, facing.getOpposite());
      PortalEnd b = plan(dstLevel, dstPos, dstFacing, dstFacing.getOpposite());
      if (a.dimension().equals(b.dimension()) && a.origin().getManhattanDistance(b.origin()) < 8) {
         player.sendMessage(msg("The destination is too close to you.", Formatting.RED), true);
         return false;
      }

      if (!overlapsExisting(a) && !overlapsExisting(b)) {
         return true;
      }

      player.sendMessage(msg("Another wormhole is already there.", Formatting.RED), true);
      return false;
   }

   private static PortalEnd open(ServerPlayerEntity player, ServerWorld dstLevel, BlockPos dstPos, Direction dstFacing, UUID owner) {
      ServerWorld srcLevel = player.getEntityWorld();
      Direction facing = player.getHorizontalFacing();
      PortalEnd a = plan(srcLevel, player.getBlockPos().offset(facing, 3), facing, facing.getOpposite());
      PortalEnd b = plan(dstLevel, dstPos, dstFacing, dstFacing.getOpposite());
      build(srcLevel, a, facing);
      build(dstLevel, b, dstFacing);
      LinkStorage.links().add(owner == null ? new Link(a, b) : new Link(a, b, owner.toString(), System.currentTimeMillis() + 60000L));
      LinkStorage.save();
      return b;
   }

   public static void tick(MinecraftServer server) {
      now++;
      if (!CLOSE_NEXT_TICK.isEmpty()) {
         for (Link l : CLOSE_NEXT_TICK) {
            if (LinkStorage.links().contains(l)) {
               destroy(l, server);
            }
         }

         CLOSE_NEXT_TICK.clear();
      }

      Iterator<WormholeManager.Pending> it = PENDING.iterator();

      while (it.hasNext()) {
         WormholeManager.Pending p = it.next();
         ServerPlayerEntity req = server.getPlayerManager().getPlayer(p.requester());
         ServerPlayerEntity tgt = server.getPlayerManager().getPlayer(p.target());
         if (req != null && tgt != null) {
            int left = (p.opensAt() - now + 19) / 20;
            if (now % 20 == 0 && left > 0) {
               Text bar = msg("Wormhole opens in " + left + "s", Formatting.LIGHT_PURPLE);
               req.sendMessage(bar, true);
               tgt.sendMessage(msg(req.getName().getString() + " arrives in " + left + "s", Formatting.RED), true);
            }

            if (now >= p.opensAt()) {
               it.remove();
               if (!inEnd(req.getEntityWorld()) && !inEnd(tgt.getEntityWorld())) {
                  Direction tf = tgt.getHorizontalFacing();
                  BlockPos dstPos = tgt.getBlockPos().offset(tf, 3);
                  if (!canOpen(req, tgt.getEntityWorld(), dstPos, tf)) {
                     refund(req, p);
                  } else {
                     open(req, tgt.getEntityWorld(), dstPos, tf, null);
                     req.sendMessage(msg("The wormhole to " + tgt.getName().getString() + " is open.", Formatting.LIGHT_PURPLE));
                     tgt.sendMessage(msg(req.getName().getString() + "'s wormhole opened in front of you.", Formatting.RED));
                  }
               } else {
                  refund(req, p);
                  req.sendMessage(msg("The wormhole fizzled - the Null Book can't reach the End.", Formatting.GRAY));
               }
            }
         } else {
            if (req != null) {
               refund(req, p);
               req.sendMessage(msg("The wormhole fizzled - " + (tgt == null ? "they left." : "you left."), Formatting.GRAY));
            }

            it.remove();
         }
      }

      if (now % 20 == 0) {
         long ms = System.currentTimeMillis();

         for (Link link : LinkStorage.links().toArray(new Link[0])) {
            if (link.oneWay() && link.expires() < ms) {
               destroy(link, server);
            }
         }
      }
   }

   private static void refund(ServerPlayerEntity p, WormholeManager.Pending pending) {
      if (pending.cost() > 0) {
         p.addExperienceLevels(pending.cost());
      }
   }

   private static String prettyDim(String d) {
      return switch (d) {
         case "minecraft:overworld" -> "Overworld";
         case "minecraft:the_nether" -> "Nether";
         case "minecraft:the_end" -> "The End";
         default -> d;
      };
   }

   private static PortalEnd plan(ServerWorld level, BlockPos front, Direction facing, Direction exit) {
      Axis axis = facing.getAxis() == Axis.Z ? Axis.X : Axis.Z;
      BlockPos origin = front;
      return new PortalEnd(dimId(level), origin.getX(), origin.getY(), origin.getZ(), axis, exit);
   }

   private static boolean overlapsExisting(PortalEnd end) {
      for (Link l : LinkStorage.links()) {
         for (PortalEnd e : new PortalEnd[]{l.a(), l.b()}) {
            if (e.dimension().equals(end.dimension())) {
               for (BlockPos p : end.frameBlocks(true)) {
                  if (e.touches(p)) {
                     return true;
                  }
               }

               for (BlockPos p : end.innerBlocks()) {
                  if (e.touches(p)) {
                     return true;
                  }
               }
            }
         }
      }

      return false;
   }

   private static boolean replaceable(ServerWorld level, BlockPos p) {
      return level.getBlockState(p).getHardness(level, p) >= 0.0F;
   }

   private static void build(ServerWorld level, PortalEnd end, Direction facing) {
      for (BlockPos inner : end.innerBlocks()) {
         for (Direction side : new Direction[]{facing, facing.getOpposite()}) {
            BlockPos p = inner.offset(side);
            if (!level.getBlockState(p).isAir() && replaceable(level, p)) {
               level.setBlockState(p, Blocks.AIR.getDefaultState(), 3);
            }
         }
      }

      for (BlockPos inner : end.innerBlocks()) {
         if (inner.getY() == end.y()) {
            for (Direction side : new Direction[]{facing, facing.getOpposite()}) {
               BlockPos floor = inner.offset(side).down();
               if (!level.getBlockState(floor).isSideSolidFullSquare(level, floor, Direction.UP) && replaceable(level, floor)) {
                  level.setBlockState(floor, Blocks.OBSIDIAN.getDefaultState(), 3);
               }
            }
         }
      }

      for (BlockPos p : end.frameBlocks(true)) {
         if (replaceable(level, p)) {
            level.setBlockState(p, Blocks.OBSIDIAN.getDefaultState(), 3);
         }
      }

      BlockState portal = (BlockState)Blocks.NETHER_PORTAL.getDefaultState().with(NetherPortalBlock.AXIS, end.axis());

      for (BlockPos p : end.innerBlocks()) {
         level.setBlockState(p, portal, 18);
      }

      Vec3d c = centre(end);
      level.playSound(null, BlockPos.ofFloored(c), SoundEvents.BLOCK_END_PORTAL_SPAWN, SoundCategory.BLOCKS, 0.7F, 1.4F);
      level.spawnParticles(ParticleTypes.REVERSE_PORTAL, c.x, c.y + 1.5, c.z, 120, 0.8, 1.2, 0.8, 0.05);
   }

   private static Vec3d centre(PortalEnd end) {
      boolean x = end.axis() == Axis.X;
      return new Vec3d(end.x() + (x ? 1.0 : 0.5), end.y(), end.z() + (x ? 0.5 : 1.0));
   }

   public static WormholeManager.Travel travel(ServerWorld level, Entity entity, BlockPos pos) {
      String dim = dimId(level);

      for (Link link : LinkStorage.links()) {
         PortalEnd here = link.a().dimension().equals(dim) && link.a().contains(pos)
            ? link.a()
            : (link.b().dimension().equals(dim) && link.b().contains(pos) ? link.b() : null);
         if (here != null) {
            if (link.oneWay()) {
               boolean owner = entity instanceof ServerPlayerEntity p && p.getUuid().toString().equals(link.owner());
               if (!owner || here != link.a()) {
                  return new WormholeManager.Travel(true, null);
               }
            }

            PortalEnd there = link.other(here);
            if (!"minecraft:the_end".equals(there.dimension()) && !"minecraft:the_end".equals(here.dimension())) {
               ServerWorld dst = levelOf(level.getServer(), there.dimension());
               if (dst != null && here.isIntact(level) && there.isIntact(dst)) {
                  Vec3d arrive = centre(there).add(there.exit().getOffsetX() * 1.2, 0.0, there.exit().getOffsetZ() * 1.2);
                  if (link.oneWay()) {
                     CLOSE_NEXT_TICK.add(link);
                  }

                  dst.spawnParticles(ParticleTypes.REVERSE_PORTAL, arrive.x, arrive.y + 1.0, arrive.z, 40, 0.4, 0.8, 0.4, 0.05);
                  return new WormholeManager.Travel(
                     true,
                     new TeleportTarget(
                        dst,
                        arrive,
                        Vec3d.ZERO,
                        there.exit().getPositiveHorizontalDegrees(),
                        entity.getPitch(),
                        TeleportTarget.SEND_TRAVEL_THROUGH_PORTAL_PACKET.then(TeleportTarget.ADD_PORTAL_CHUNK_TICKET)
                     )
                  );
               }

               destroy(link, level.getServer());
               if (entity instanceof ServerPlayerEntity p) {
                  p.sendMessage(msg("The wormhole has collapsed - its portal was broken.", Formatting.RED));
               }

               return new WormholeManager.Travel(true, null);
            }

            return new WormholeManager.Travel(true, null);
         }
      }

      return new WormholeManager.Travel(false, null);
   }

   public static Link linkAt(World level, BlockPos pos) {
      String dim = dimId(level);

      for (Link link : LinkStorage.links()) {
         if (link.a().dimension().equals(dim) && link.a().contains(pos) || link.b().dimension().equals(dim) && link.b().contains(pos)) {
            return link;
         }
      }

      return null;
   }

   public static boolean breakPortal(ServerWorld level, BlockPos pos, ServerPlayerEntity by) {
      Link link = linkAt(level, pos);
      if (link == null) {
         return false;
      }

      destroy(link, level.getServer());
      level.playSound(null, pos, SoundEvents.BLOCK_GLASS_BREAK, SoundCategory.BLOCKS, 1.0F, 0.6F);
      level.spawnParticles(ParticleTypes.REVERSE_PORTAL, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 60, 0.6, 1.0, 0.6, 0.1);
      if (by != null) {
         by.sendMessage(msg("You closed the wormhole.", Formatting.GRAY), true);
      }

      return true;
   }

   public static void onBlockBroken(ServerWorld level, BlockPos pos) {
      String dim = dimId(level);

      for (Link link : LinkStorage.links().toArray(new Link[0])) {
         if (link.a().dimension().equals(dim) && link.a().contains(pos) || link.b().dimension().equals(dim) && link.b().contains(pos)) {
            destroy(link, level.getServer());
         }
      }
   }

   private static void destroy(Link link, MinecraftServer server) {
      for (PortalEnd e : new PortalEnd[]{link.a(), link.b()}) {
         ServerWorld l = levelOf(server, e.dimension());
         if (l != null) {
            e.collapse(l);
         }
      }

      Iterator<Link> it = LinkStorage.links().iterator();

      while (it.hasNext()) {
         if (it.next() == link) {
            it.remove();
         }
      }

      LinkStorage.save();
   }

   private record Pending(UUID requester, UUID target, int opensAt, int cost) {
   }

   public record Request(int mode, String target, int x, int y, int z) {
   }

   public record Travel(boolean linked, TeleportTarget transition) {
   }
}
