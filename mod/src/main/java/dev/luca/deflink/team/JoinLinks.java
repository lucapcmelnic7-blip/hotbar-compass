package dev.luca.deflink.team;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.net.Link;
import dev.luca.deflink.ui.DeflinkScreen;
import dev.luca.deflink.ui.FixItScreen;
import dev.luca.deflink.ui.WizardScreen;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

/**
 * Join with a link: a team code posted in Minecraft chat gets a clickable [Join team] after it,
 * and /deflink join CODE works anywhere.
 *   /deflink            open the menu
 *   /deflink join CODE  join a team (asks first)
 *   /deflink invite     copy an invite for your team
 *   /deflink fix        run Fix-it
 *   /deflink setup      run the setup again
 */
public final class JoinLinks {
	private JoinLinks() {}

	private static final Pattern CODE = Pattern.compile("DFL-[0-9A-Za-z]{4}-[0-9A-Za-z]{4}-[0-9A-Za-z]{4}");

	public static void register(CommandDispatcher<FabricClientCommandSource> d) {
		d.register(literal("deflink")
				.executes(ctx -> { DeflinkClient.openSoon(new DeflinkScreen()); return 1; })
				.then(literal("join").then(argument("code", StringArgumentType.greedyString()).executes(ctx -> {
					askJoin(StringArgumentType.getString(ctx, "code"));
					return 1;
				})))
				.then(literal("perf").executes(ctx -> {
					// where Deflink spent time in the last 10 seconds (for finding lag)
					var lines = dev.luca.deflink.util.Safe.report();
					ctx.getSource().sendFeedback(Text.literal("Deflink time use, last 10s (1000 ms/s = one full core):").formatted(Formatting.GOLD));
					for (int i = 0; i < Math.min(12, lines.size()); i++) ctx.getSource().sendFeedback(Text.literal(" " + lines.get(i)));
					for (String l : lines) DeflinkClient.LOGGER.info("Deflink perf: {}", l);
					return 1;
				}))
				.then(literal("link").executes(ctx -> {
					if (!dev.luca.deflink.net.HostServer.isRunning()) {
						ctx.getSource().sendError(Text.literal("Only the host can make an invite link."));
						return 0;
					}
					MinecraftClient.getInstance().keyboard.setClipboard("Join my Deflink team: " + dev.luca.deflink.net.TeamDirectory.myLink());
					ctx.getSource().sendFeedback(Text.literal("Invite link copied. People who open it ask to join; you decide.").formatted(Formatting.GOLD));
					return 1;
				}))
				.then(literal("invite").executes(ctx -> {
					String code = TeamActions.currentCode();
					if (!Link.isTeamCode(code)) {
						ctx.getSource().sendError(Text.literal("You're not in a team with a code yet."));
						return 0;
					}
					MinecraftClient.getInstance().keyboard.setClipboard(TeamActions.invite(code));
					ctx.getSource().sendFeedback(Text.literal("Invite copied. Paste it in chat: teammates with Deflink can click it.").formatted(Formatting.GOLD));
					return 1;
				}))
				.then(literal("waypoint").then(argument("name", StringArgumentType.greedyString()).executes(ctx -> {
					var mc = MinecraftClient.getInstance();
					if (mc.player == null) return 0;
					Events.addWaypoint(StringArgumentType.getString(ctx, "name"), mc.player.getEntityPos(), 0x55FFFF);
					ctx.getSource().sendFeedback(Text.literal("Waypoint saved for the team").formatted(Formatting.AQUA));
					return 1;
				})))
				.then(literal("emote").then(argument("name", StringArgumentType.word()).suggests((c, b) -> {
					for (var e : dev.luca.deflink.cosmetics.Catalog.EMOTES) b.suggest(e.id());
					return b.buildFuture();
				}).executes(ctx -> {
					String n = StringArgumentType.getString(ctx, "name");
					if (dev.luca.deflink.cosmetics.Catalog.emote(n) == null) { ctx.getSource().sendError(Text.literal("No emote called " + n)); return 0; }
					dev.luca.deflink.cosmetics.Cosmetics.playEmote(n);
					return 1;
				})))
				.then(literal("hidecosmetics").then(argument("player", StringArgumentType.word()).executes(ctx -> {
					var mc = MinecraftClient.getInstance();
					String n = StringArgumentType.getString(ctx, "player");
					if (mc.world == null) return 0;
					for (var p : mc.world.getPlayers()) {
						if (!p.getName().getString().equalsIgnoreCase(n)) continue;
						String id = dev.luca.deflink.cosmetics.Cosmetics.id(p.getUuid());
						var list = dev.luca.deflink.config.Config.get().hideCosmeticsOf;
						boolean hide = !list.contains(id);
						if (hide) list.add(id); else list.remove(id);
						dev.luca.deflink.config.Config.save();
						ctx.getSource().sendFeedback(Text.literal((hide ? "Hiding " : "Showing ") + p.getName().getString() + "'s cosmetics").formatted(Formatting.GOLD));
						return 1;
					}
					ctx.getSource().sendError(Text.literal("No player called " + n + " nearby"));
					return 0;
				})))
				.then(literal("bring").executes(ctx -> { TeamStore.get().inviteToServer(); return 1; }))
				.then(literal("stash").executes(ctx -> { DeflinkClient.openSoon(new dev.luca.deflink.ui.StashScreen(null)); return 1; }))
				.then(literal("fix").executes(ctx -> { DeflinkClient.openSoon(new FixItScreen(null)); return 1; }))
				.then(literal("setup").executes(ctx -> { DeflinkClient.openSoon(new WizardScreen(null)); return 1; })));
	}

	public static void askJoin(String raw) {
		String link = dev.luca.deflink.net.TeamDirectory.linkIn(raw);
		if (link != null) {
			MinecraftClient mc0 = MinecraftClient.getInstance();
			DeflinkClient.openSoon(new ConfirmScreen(yes -> {
				if (yes) dev.luca.deflink.net.TeamDirectory.openLink(link);
				mc0.setScreen(yes ? new DeflinkScreen() : null);
			}, Text.literal("Ask to join this Deflink team?"),
					Text.literal("The host gets a popup and decides. If they say yes you're in"
							+ (TeamActions.currentCode().isEmpty() ? "." : " (you'll leave your current team)."))));
			return;
		}
		String code = Link.normalize(raw);
		if (!Link.isTeamCode(code)) {
			TeamStore.get().notice("That isn't a team code");
			return;
		}
		if (code.equals(TeamActions.currentCode())) {
			TeamStore.get().notice("You're already in this team");
			return;
		}
		MinecraftClient mc = MinecraftClient.getInstance();
		String from = TeamActions.seenCode.equals(code) && !TeamActions.seenFrom.isEmpty() ? " (posted by " + TeamActions.seenFrom + ")" : "";
		DeflinkClient.openSoon(new ConfirmScreen(yes -> {
			if (!yes) { mc.setScreen(null); return; }
			String err = TeamActions.join(code);
			if (err != null) TeamStore.get().notice(err);
			mc.setScreen(new DeflinkScreen());
		}, Text.literal("Join this Deflink team?"),
				Text.literal(code + from + "\n\nThe team's host may need to accept you."
						+ (TeamActions.currentCode().isEmpty() ? "" : " You'll leave your current team."))));
	}

	/** Finds a team code in a chat line, or null. */
	static String find(String s) {
		Matcher m = CODE.matcher(s);
		return m.find() ? Link.normalize(m.group()) : null;
	}

	/** Adds a clickable [Join team] after a team code. Returns the same text if there's none. */
	public static Text decorate(Text message, String sender) {
		String link = dev.luca.deflink.net.TeamDirectory.linkIn(message.getString());
		if (link != null && !link.equals(dev.luca.deflink.config.Config.get().inviteLinkId)) {
			return message.copy().append(Text.literal(" [Ask to join]").styled(s -> s
					.withColor(Formatting.GOLD).withUnderline(true)
					.withClickEvent(new ClickEvent.SuggestCommand("/deflink join " + dev.luca.deflink.net.TeamDirectory.LINK_PREFIX + link))
					.withHoverEvent(new HoverEvent.ShowText(Text.literal("Deflink invite link\nClick, then press Enter. The host decides.")))));
		}
		String code = find(message.getString());
		if (code == null || !Link.isTeamCode(code)) return message;
		if (code.equals(TeamActions.currentCode())) return message;
		TeamActions.seenCode = code;
		TeamActions.seenFrom = sender == null ? "" : sender;
		MutableText out = message.copy();
		out.append(Text.literal(" [Join team]").styled(s -> s
				.withColor(Formatting.GOLD)
				.withUnderline(true)
				// fills in the chat box: press Enter and Deflink asks to confirm
				.withClickEvent(new ClickEvent.SuggestCommand("/deflink join " + code))
				.withHoverEvent(new HoverEvent.ShowText(Text.literal("Deflink team invite\nClick, then press Enter to join")))));
		return out;
	}

	public static boolean hasCode(Text message) {
		String link = dev.luca.deflink.net.TeamDirectory.linkIn(message.getString());
		if (link != null && !link.equals(dev.luca.deflink.config.Config.get().inviteLinkId)) return true;
		String code = find(message.getString());
		return code != null && Link.isTeamCode(code) && !code.equals(TeamActions.currentCode());
	}
}
