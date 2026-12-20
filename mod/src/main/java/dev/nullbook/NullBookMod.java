package dev.nullbook;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.ServerStopped;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.After;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.Disconnect;
import net.minecraft.block.Blocks;
import net.minecraft.command.CommandSource;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;

public class NullBookMod implements ModInitializer {
   public static final String MOD_ID = "nullbook";
   private static final Set<UUID> MODDED = new HashSet<>();
   /** Set by the client half of the mod: opens the full menu. */
   public static Runnable openClientMenu = null;

   public static ItemStack createBook() {
      ItemStack stack = new ItemStack(Items.BOOK);
      stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal("Null").styled(s -> s.withItalic(false).withColor(Formatting.DARK_PURPLE).withBold(true)));
      stack.set(DataComponentTypes.LORE, new LoreComponent(List.of(Text.literal("by Null").styled(s -> s.withColor(Formatting.DARK_PURPLE).withItalic(true)))));
      stack.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
      stack.set(DataComponentTypes.MAX_STACK_SIZE, 1);
      NbtCompound tag = new NbtCompound();
      tag.putBoolean("nullbook", true);
      stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(tag));
      return stack;
   }

   public static boolean isBook(ItemStack s) {
      NbtComponent d = (NbtComponent)s.get(DataComponentTypes.CUSTOM_DATA);
      return d != null && d.copyNbt().contains("nullbook");
   }

   private static int open(CommandContext<ServerCommandSource> c, WormholeManager.Request r) throws CommandSyntaxException {
      WormholeManager.handleRequest(((ServerCommandSource)c.getSource()).getPlayerOrThrow(), r);
      return 1;
   }

   public void onInitialize() {
      ServerLifecycleEvents.SERVER_STARTED.register(LinkStorage::load);
      ServerLifecycleEvents.SERVER_STOPPED.register((ServerStopped)server -> LinkStorage.clear());
      ServerTickEvents.END_SERVER_TICK.register(WormholeManager::tick);
      ServerTickEvents.END_SERVER_TICK.register(NullFx::tick);
      ServerPlayConnectionEvents.DISCONNECT.register((Disconnect)(h, s) -> MODDED.remove(h.getPlayer().getUuid()));
      PlayerBlockBreakEvents.AFTER.register((After)(level, player, pos, state, blockEntity) -> {
         if (level instanceof ServerWorld serverLevel) {
            WormholeManager.onBlockBroken(serverLevel, pos);
         }
      });
      AttackBlockCallback.EVENT
         .register(
            (AttackBlockCallback)(player, level, hand, pos, direction) -> (ActionResult)(level instanceof ServerWorld sl
                  && player instanceof ServerPlayerEntity sp
                  && level.getBlockState(pos).isOf(Blocks.NETHER_PORTAL)
                  && WormholeManager.breakPortal(sl, pos, sp)
               ? ActionResult.SUCCESS
               : ActionResult.PASS)
         );
      UseItemCallback.EVENT.register((UseItemCallback)(player, level, hand) -> {
         if (!isBook(player.getStackInHand(hand))) {
            return ActionResult.PASS;
         }

         if (player instanceof ServerPlayerEntity sp) {
            NullFx.open(sp);
            if (!MODDED.contains(sp.getUuid())) {
               NullBookMenu.open(sp);
            }
         } else if (level.isClient() && openClientMenu != null) {
            openClientMenu.run();
         }

         return ActionResult.SUCCESS;
      });
      CommandRegistrationCallback.EVENT
         .register(
            (CommandRegistrationCallback)(dispatcher, registryAccess, environment) -> dispatcher.register(
               (LiteralArgumentBuilder)((LiteralArgumentBuilder)CommandManager.literal("nullbook")
                     .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK)))
                  .executes(ctx -> {
                     ServerPlayerEntity p = ((ServerCommandSource)ctx.getSource()).getPlayerOrThrow();
                     ItemStack stack = createBook();
                     if (!p.getInventory().insertStack(stack)) {
                        p.dropItem(stack, false);
                     }

                     p.sendMessage(Text.literal("The book of Null has been given to you.").formatted(Formatting.DARK_PURPLE));
                     return 1;
                  })
            )
         );
      CommandRegistrationCallback.EVENT
         .register(
            (CommandRegistrationCallback)(dispatcher, registryAccess, environment) -> dispatcher.register(
               (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)CommandManager.literal("nullwormhole")
                        .then(CommandManager.literal("hello").executes(c -> {
                           MODDED.add(((ServerCommandSource)c.getSource()).getPlayerOrThrow().getUuid());
                           return 1;
                        })))
                     .then(
                        CommandManager.literal("player")
                           .then(
                              CommandManager.argument("name", StringArgumentType.word())
                                 .suggests((c, b) -> CommandSource.suggestMatching(((ServerCommandSource)c.getSource()).getPlayerNames(), b))
                                 .executes(c -> open(c, new WormholeManager.Request(0, StringArgumentType.getString(c, "name"), 0, 0, 0)))
                           )
                     ))
                  .then(
                     CommandManager.literal("coords")
                        .then(
                           CommandManager.argument("x", IntegerArgumentType.integer())
                              .then(
                                 CommandManager.argument("y", IntegerArgumentType.integer())
                                    .then(
                                       ((RequiredArgumentBuilder)CommandManager.argument("z", IntegerArgumentType.integer())
                                             .executes(
                                                c -> open(
                                                   c,
                                                   new WormholeManager.Request(
                                                      1,
                                                      ((ServerCommandSource)c.getSource())
                                                         .getPlayerOrThrow()
                                                         .getEntityWorld()
                                                         .getRegistryKey()
                                                         .getValue()
                                                         .toString(),
                                                      IntegerArgumentType.getInteger(c, "x"),
                                                      IntegerArgumentType.getInteger(c, "y"),
                                                      IntegerArgumentType.getInteger(c, "z")
                                                   )
                                                )
                                             ))
                                          .then(
                                             CommandManager.argument("dimension", StringArgumentType.word())
                                                .suggests((c, b) -> CommandSource.suggestMatching(List.of("overworld", "the_nether"), b))
                                                .executes(
                                                   c -> open(
                                                      c,
                                                      new WormholeManager.Request(
                                                         1,
                                                         StringArgumentType.getString(c, "dimension"),
                                                         IntegerArgumentType.getInteger(c, "x"),
                                                         IntegerArgumentType.getInteger(c, "y"),
                                                         IntegerArgumentType.getInteger(c, "z")
                                                      )
                                                   )
                                                )
                                          )
                                    )
                              )
                        )
                  )
            )
         );
   }
}
