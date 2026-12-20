package dev.nullbook;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

public class NullBookMenu extends GenericContainerScreenHandler {
   private final ServerPlayerEntity viewer;
   private final Inventory box;
   private final List<UUID> shown = new ArrayList<>();

   private NullBookMenu(int id, PlayerInventory inv, Inventory box, ServerPlayerEntity viewer) {
      super(ScreenHandlerType.GENERIC_9X6, id, inv, box, 6);
      this.box = box;
      this.viewer = viewer;
      this.redraw();
   }

   public static void open(ServerPlayerEntity p) {
      p.openHandledScreen(
         new SimpleNamedScreenHandlerFactory(
            (id, inv, pl) -> new NullBookMenu(id, inv, new SimpleInventory(54), p),
            Text.literal("Null").formatted(new Formatting[]{Formatting.DARK_PURPLE, Formatting.BOLD})
         )
      );
   }

   private static MutableText t(String s, Formatting... f) {
      return Text.literal(s).styled(st -> st.withItalic(false)).formatted(f);
   }

   private static ItemStack item(Item item, Text name, List<Text> lore) {
      ItemStack s = new ItemStack(item);
      s.set(DataComponentTypes.CUSTOM_NAME, name);
      s.set(DataComponentTypes.LORE, new LoreComponent(lore));
      return s;
   }

   private void redraw() {
      List<ServerPlayerEntity> others = new ArrayList<>();

      for (ServerPlayerEntity o : this.viewer.getEntityWorld().getServer().getPlayerManager().getPlayerList()) {
         if (o != this.viewer) {
            others.add(o);
         }
      }

      this.shown.clear();

      for (int i = 0; i < 45; i++) {
         if (i >= others.size()) {
            this.box.setStack(i, ItemStack.EMPTY);
         } else {
            ServerPlayerEntity o = others.get(i);
            this.shown.add(o.getUuid());
            ItemStack head = item(
               Items.PLAYER_HEAD,
               t(o.getGameProfile().name(), Formatting.LIGHT_PURPLE),
               List.of(t("Click: open a wormhole to this player", Formatting.YELLOW), t("Costs 30 XP levels", Formatting.GREEN))
            );
            head.set(DataComponentTypes.PROFILE, ProfileComponent.ofStatic(o.getGameProfile()));
            this.box.setStack(i, head);
         }
      }

      // the bottom of the page: violet and black, glowing in the middle
      for (int i = 45; i < 54; i++) {
         int d = Math.abs(i - 49);
         Item glass = d == 0 ? Items.BLACK_STAINED_GLASS_PANE : d % 2 == 1 ? Items.PURPLE_STAINED_GLASS_PANE : Items.MAGENTA_STAINED_GLASS_PANE;
         ItemStack pane = item(glass, t(" "), List.of());
         if (d == 1) pane.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
         this.box.setStack(i, pane);
      }
      this.box.setStack(45, item(Items.EXPERIENCE_BOTTLE, t("Your levels: " + this.viewer.experienceLevel, Formatting.GREEN), List.of(
         t("A wormhole to a player costs 30", Formatting.GRAY), t("A wormhole to coordinates costs 20", Formatting.GRAY))));
      this.box.setStack(53, item(Items.ENDER_EYE, t("Null", Formatting.DARK_PURPLE, Formatting.BOLD), List.of(
         t("Put the Null Book on your client too", Formatting.GRAY), t("for the full Null menu.", Formatting.GRAY))));

      this.box
         .setStack(
            49,
            item(
               Items.COMPASS,
               t("To coordinates", Formatting.GOLD, Formatting.BOLD),
               List.of(
                  t("Hold the book and type:", Formatting.GRAY),
                  t("/nullwormhole coords <x> <y> <z> [dimension]", Formatting.WHITE),
                  t("Costs 20 XP levels", Formatting.GREEN),
                  t(""),
                  t("Or put the Null Book on your client for the full menu.", Formatting.DARK_GRAY)
               )
            )
         );
      this.sendContentUpdates();
   }

   public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity player) {
      if ((actionType == SlotActionType.PICKUP || actionType == SlotActionType.QUICK_MOVE) && slotIndex >= 0 && slotIndex < this.shown.size()) {
         ServerPlayerEntity o = this.viewer.getEntityWorld().getServer().getPlayerManager().getPlayer(this.shown.get(slotIndex));
         this.setCursorStack(ItemStack.EMPTY);
         this.viewer.closeHandledScreen();
         if (o != null) {
            WormholeManager.handleRequest(this.viewer, new WormholeManager.Request(0, o.getGameProfile().name(), 0, 0, 0));
         }
      } else {
         this.setCursorStack(ItemStack.EMPTY);
         this.syncState();
      }
   }

   public ItemStack quickMove(PlayerEntity player, int slot) {
      return ItemStack.EMPTY;
   }

   public boolean canUse(PlayerEntity player) {
      return true;
   }
}
