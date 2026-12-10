package dev.luca.deflink.marks;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.luca.deflink.config.Config;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.command.CommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.Arrays;
import java.util.List;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

/**
 * /mark &lt;player&gt; [style]   - mark a player (saved, survives restarts)
 * /unmark &lt;player|all&gt;     - remove a mark
 * /marks                    - list marked players
 */
public final class MarkCommands {
	private MarkCommands() {}

	private static final List<String> STYLE_IDS = Arrays.stream(MarkStyle.values()).map(MarkStyle::id).toList();

	public static void register(CommandDispatcher<FabricClientCommandSource> d) {
		d.register(literal("mark")
				.then(argument("player", StringArgumentType.word())
						.suggests((ctx, b) -> CommandSource.suggestMatching(ctx.getSource().getPlayerNames(), b))
						.executes(ctx -> mark(ctx, null))
						.then(argument("style", StringArgumentType.word())
								.suggests((ctx, b) -> CommandSource.suggestMatching(STYLE_IDS, b))
								.executes(ctx -> mark(ctx, StringArgumentType.getString(ctx, "style"))))));

		d.register(literal("unmark")
				.then(argument("player", StringArgumentType.word())
						.suggests((ctx, b) -> {
							List<String> names = new java.util.ArrayList<>();
							Config.get().marks.values().forEach(m -> names.add(m.name));
							names.add("all");
							return CommandSource.suggestMatching(names, b);
						})
						.executes(MarkCommands::unmark)));

		d.register(literal("marks").executes(ctx -> {
			var marks = Config.get().marks;
			if (marks.isEmpty()) {
				ctx.getSource().sendFeedback(Text.literal("No players are marked. Use /mark <player>").formatted(Formatting.GRAY));
			} else {
				ctx.getSource().sendFeedback(Text.literal("Marked players:").formatted(Formatting.GOLD));
				marks.values().forEach(m -> ctx.getSource().sendFeedback(
						Text.literal(" - " + m.name + " (" + m.style.displayName() + ")").formatted(Formatting.YELLOW)));
			}
			return marks.size();
		}));
	}

	private static int mark(CommandContext<FabricClientCommandSource> ctx, String styleId) {
		String name = StringArgumentType.getString(ctx, "player");
		Config cfg = Config.get();
		MarkStyle style = cfg.defaultMarkStyle;
		if (styleId != null) {
			style = MarkStyle.byId(styleId);
			if (style == null) {
				ctx.getSource().sendError(Text.literal("Unknown style. Use: " + String.join(", ", STYLE_IDS)));
				return 0;
			}
		}
		// keep the real capitalisation if the player is online
		for (String online : ctx.getSource().getPlayerNames()) {
			if (online.equalsIgnoreCase(name)) { name = online; break; }
		}
		cfg.marks.put(Config.key(name), new Config.Mark(name, style));
		Config.save();
		dev.luca.deflink.team.Events.shareMark(name, style.id(), false);
		ctx.getSource().sendFeedback(Text.literal("Marked " + name + " with " + style.displayName()).formatted(Formatting.GREEN));
		return 1;
	}

	private static int unmark(CommandContext<FabricClientCommandSource> ctx) {
		String name = StringArgumentType.getString(ctx, "player");
		Config cfg = Config.get();
		if (name.equalsIgnoreCase("all")) {
			int n = cfg.marks.size();
			cfg.marks.clear();
			Config.save();
			ctx.getSource().sendFeedback(Text.literal("Removed all " + n + " marks").formatted(Formatting.YELLOW));
			return n;
		}
		Config.Mark removed = cfg.marks.remove(Config.key(name));
		if (removed == null) {
			ctx.getSource().sendError(Text.literal(name + " is not marked"));
			return 0;
		}
		Config.save();
		dev.luca.deflink.team.Events.shareMark(removed.name, removed.style.id(), true);
		ctx.getSource().sendFeedback(Text.literal("Removed mark from " + removed.name).formatted(Formatting.YELLOW));
		return 1;
	}
}
