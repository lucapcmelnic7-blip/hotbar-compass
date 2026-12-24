package dev.luca.deflink.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.marks.MarkStyle;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Every Deflink setting, saved to config/deflink.json. */
public class Config {
	public enum Swing { OFF, LOW, MEDIUM, HIGH }
	public enum Position { NEXT_TO_HOTBAR, TOP_LEFT, TOP_RIGHT, BOTTOM_RIGHT }
	public enum MarkAnimation { NONE, BOB, SPIN, BOB_AND_SPIN }
	public enum CardStyle { FULL, COMPACT, MINIMAL, BAR, OFF }
	public enum FrameStyle { HEARTS, BAR }
	public enum FrameSort { LOWEST_HP, NAME, DISTANCE }

	public static class Mark {
		public String name;
		public MarkStyle style;
		public boolean enemy = true;
		public int pops = 0;

		public Mark(String name, MarkStyle style) {
			this.name = name;
			this.style = style;
		}
	}

	/** Where a HUD element sits: anchor fraction of the screen plus pixel offset, and its scale. */
	public static class HudPos {
		public float ax, ay;   // 0..1 anchor on screen
		public int dx, dy;     // pixel offset from the anchor
		public float scale = 1f;

		public HudPos() {}

		public HudPos(float ax, float ay, int dx, int dy) {
			this.ax = ax; this.ay = ay; this.dx = dx; this.dy = dy;
		}
	}

	public static class Alert {
		public boolean on = true;
		public float threshold;
		public String sound;

		public Alert() {}

		public Alert(boolean on, float threshold, String sound) {
			this.on = on; this.threshold = threshold; this.sound = sound;
		}
	}

	public int configVersion = 0;

	// --- Team connection
	/** Address of the team host, e.g. "fog-boys.gl.joinmc.link:41823". */
	public String teamAddress = "";
	/** Invite code typed when joining. */
	public String inviteCode = "";
	/** Team code -> the key of its host, remembered the first time we joined (proves updates and "team closed" notes). */
	public Map<String, String> hostKeys = new LinkedHashMap<>();
	/** False until the first-time setup has been done or skipped. */
	public boolean wizardDone = false;
	/** Backup host addresses the host told us about. */
	public List<String> backupAddresses = new ArrayList<>();
	public String teamName = "";

	// --- Hosting (only used on the host's / an admin's PC)
	public boolean hostOnStart = false;
	public int hostPort = 25590;
	/** The public address (from playit.gg) teammates use to reach this PC. */
	public String publicAddress = "";
	/** Admins: keep a copy and take over when the host is offline. */
	public boolean backupHost = true;

	// --- Compass
	public boolean compassEnabled = true;
	public Position position = Position.NEXT_TO_HOTBAR;
	public float compassScale = 1.0f;
	public float compassOpacity = 1.0f;
	public boolean showDirection = true;
	public boolean showDegrees = true;
	public boolean showAxisHint = false;
	public Swing swing = Swing.MEDIUM;
	public boolean hideWithF3 = true;
	public boolean compassTeammates = true;
	public boolean compassPings = true;
	public boolean compassDeaths = true;

	// --- Counters
	public boolean countersEnabled = true;
	public boolean countTotems = true;
	public boolean countCarts = true;

	// --- Marks & pings
	public boolean marksEnabled = true;
	public MarkStyle defaultMarkStyle = MarkStyle.TARGET;
	public float markSize = 1.0f;
	public MarkAnimation markAnimation = MarkAnimation.BOB;
	public boolean showMarkDistance = true;
	public boolean markThroughWalls = true;
	public int markMaxDistance = 0;
	public boolean shareMarks = true;
	public Map<String, Mark> marks = new LinkedHashMap<>();
	public int pingSeconds = 10;
	public boolean pingSound = true;
	public boolean deathBeacon = true;
	public int deathBeaconSeconds = 300;

	// --- Above teammates' heads
	public CardStyle cardStyle = CardStyle.FULL;
	public float cardSize = 1.0f;
	public float cardBackground = 0.2f;
	public boolean cardHearts = true, cardArmor = true, cardEffects = true, cardTotems = true, cardCarts = true,
			cardPearls = true, cardGapples = false, cardCrystals = false, cardDistance = true, cardHidden = true;
	/** Above heads: the item in their hand, and their whole hotbar. */
	public boolean cardHand = true, cardHotbar = true;
	/** Health above heads as a smooth bar instead of hearts. */
	public boolean cardBar = false;
	/** Armor durability as a % under each piece (cards), and lowest armor % (frames). */
	public boolean cardDurability = true, frameDurability = false;
	/** Your own armor with durability, above the hotbar. */
	public boolean armorHud = false;
	/** Chess: detailed pieces (true) or the old pixel ones. */
	public boolean chessClassic = true;
	/** Let teammates watch my screen without asking each time. */
	public boolean shareScreenNoAsk = false;
	/** Teammates may watch and take control without anyone clicking (for an unattended host PC). */
	public boolean controlNoAsk = false;
	/** Kill effects also play when you kill mobs (and others' mob-kill effects show). */
	public boolean killFxMobs = true;
	/** Kill streak announcer: off unless turned on. */
	public boolean killStreaks = false;
	/** Share what's in chests I open with the team (team stash). */
	public boolean shareStash = true;
	/** Share my Litematica placements with the team (and show theirs). */
	public boolean shareLitematica = true;
	/** Litematica render layers move together for the whole team. */
	public boolean followLayers = true;
	/** Cosmetics I wear: slot name -> id. */
	public Map<String, String> cosmetics = new java.util.LinkedHashMap<>();
	/** My own cape picture (hash), frames and ms per frame (GIFs). */
	public String capeHash = "";
	/** Chosen cosmetic colours: slot -> [main, accent] RGB (-1 = default). */
	public Map<String, int[]> cosmeticColors = new LinkedHashMap<>();

	// ---- team list
	/** Show my team in the public team list (host only). */
	public boolean teamListed = false;
	/** Invite link id (empty = no link). Anyone with the link can ASK to join; the host still says yes or no. */
	public String inviteLinkId = "";
	/** Wait 10 seconds between asking to watch / take control of the same teammate. */
	public boolean shareAskCooldown = true;
	/** Show which server we play on in the list (otherwise only players on the same server can tell). */
	public boolean listShowServer = true;
	public String listDesc = "";

	// ---- in-game browser (needs MCEF Modern)
	public String browserUrl = "https://www.youtube.com";
	public String browserHome = "https://www.google.com";
	public List<String> browserBookmarks = new ArrayList<>(List.of("https://www.youtube.com", "https://www.twitch.tv", "https://minecraft.wiki", "https://www.google.com"));
	/** Browser window on the HUD: centre (fraction of the screen), width (fraction), rotation (degrees), opacity. */
	public boolean browserHud = false;
	public float bhX = 0.82f, bhY = 0.22f, bhW = 0.28f, bhRot = 0f, bhAlpha = 1f;
	/** Video only: the biggest video on the page fills the window (picture-in-picture). */
	public boolean browserVideoOnly = false;
	/** Screen in the world: 0 off, 1 floats in front of you, 2 pinned at a spot. */
	public int browser3d = 0;
	public double b3x, b3y, b3z;
	public float b3yaw, b3size = 3.2f;
	public String b3dim = "";
	/** Let teammates see my pinned world screen; and whether I see theirs. */
	public boolean b3share = false, showTeamScreens = true;
	/** Soundboard: how loud for others, and how loud you hear it yourself (x that). */
	public float soundboardVolume = 0.8f, soundboardSelf = 0.7f;
	/** Use the world screen with your crosshair: look at it, click to click, wheel to scroll. */
	public boolean b3crosshair = true;
	public int capeFrames = 1, capeMs = 100;
	public long cosmeticsTime = 0;
	/** See other players' cosmetics; only teammates'; players whose cosmetics I hid. */
	public boolean showCosmetics = true, cosmeticsTeamOnly = false;
	public List<String> hideCosmeticsOf = new ArrayList<>();
	/** Discord-style list of who's talking. */
	public boolean voiceList = true;
	/** Visuals: red outline on powder snow. */
	public boolean powderSnowOutline = true;
	/** Screen share I ask for when watching: frames per second, lines (0 = full size), JPEG quality. */
	public boolean openMic = false;
	public int shareFps = 60, shareRes = 1080;
	public double shareQuality = 0.82;
	/** Hide all cosmetics for a few seconds after you hit or get hit. */
	public boolean hideCosmeticsInFights = false;
	/** Switch to third person while you do an emote. */
	public boolean emoteCamera = true;
	/** Effect where players you kill die (others with Deflink see it too). */
	public String killEffect = "";
	/** Emote wheel slots. */
	public String petName = "";
	public List<String> emoteWheel = new ArrayList<>(List.of("wave", "dance", "clap", "cheer", "point", "bow", "facepalm", "shrug",
			"floss", "dab", "sit", "laugh", "airguitar", "backflip", "blowkiss", "sleep"));
	/** Saved cosmetic sets: name -> worn items (slot -> id). */
	public Map<String, Map<String, String>> outfits = new LinkedHashMap<>();
	/** Show team waypoints in the world and the kill feed. */
	public boolean showWaypoints = true, killFeed = true;
	/** Chess: minutes per side for new games. */
	public int chessMinutes = 10;
	public int cardMaxDistance = 0;

	// --- Team frames (HUD list of teammates)
	public boolean framesEnabled = true;
	public FrameStyle frameStyle = FrameStyle.HEARTS;
	public boolean framesVertical = true;
	public float framesBackground = 0.35f;
	public FrameSort frameSort = FrameSort.LOWEST_HP;
	public int framesMax = 6;
	public boolean frameHead = true, frameName = true, frameHearts = true, frameAbsorption = true, frameArmor = true,
			frameTotems = true, frameDistance = true, frameArrow = true, frameEffects = false, frameServer = false,
			frameHidden = true;
	public int deadKeepSeconds = 30;

	// --- HUD layout
	public HudPos framesPos = new HudPos(0f, 0f, 4, 4);
	public HudPos toastPos = new HudPos(1f, 0f, -4, 4);
	public HudPos pingListPos = new HudPos(0.5f, 0f, 0, 4);
	public boolean pingList = false;

	// --- Alerts (sound warnings)
	public Alert alertLowHp = new Alert(true, 6, "minecraft:block.bell.use");
	public Alert alertTotemPop = new Alert(true, 0, "minecraft:item.totem.use");
	public Alert alertNoTotems = new Alert(true, 0, "minecraft:block.note_block.bass");
	public Alert alertArmor = new Alert(true, 0.10f, "minecraft:block.anvil.land");
	public Alert alertDied = new Alert(true, 0, "minecraft:entity.wither.death");
	public Alert alertEnemyPing = new Alert(true, 0, "minecraft:block.note_block.pling");
	public Alert alertRequest = new Alert(false, 0, "minecraft:block.note_block.chime");
	public Alert alertMessage = new Alert(true, 0, "minecraft:block.note_block.hat");
	public float alertVolume = 1.0f;

	// --- Privacy: what I share
	public boolean shareHealth = true, shareArmor = true, shareEffects = true, shareCounters = true,
			shareInventory = true, shareCoords = true, shareDistance = true, shareServer = true,
			shareDimension = true, shareStats = true;
	/** Per-teammate overrides: uuid -> list of hidden keys. */
	public Map<String, List<String>> hideFrom = new LinkedHashMap<>();
	public boolean panicHidden = false;
	/** Menu look: "auto" (follows where you are) or a theme id, see Theme. */
	public String theme = "auto";
	/** The team's colour as accent instead of the theme's. */
	public boolean themeTeamColor = false;
	/** The place (with its creatures) behind the menu, and how dark the window over it is. */
	public boolean liveScene = true;
	/** Snow over the holidays, bats around Halloween. */
	public boolean seasons = true;
	/** Ping numbers on teammates and in the Tab list; my own in the corner. */
	public boolean showPings = true, myPing = true;
	/** Training room: what, how strong (0 = adapts to you), which armour, and rounds won and lost with each. */
	public int trainStyle = 0, trainLevel = 0, trainArmor = 1;
	/** trainBot: which one (0 = a new one every round), trainPlay: 0 = its own, trainTech: only this trick, trainPing in ms, trainSpeed in percent, trainGear: 0 = the kit's own armour. */
	public int trainBot = 0, trainPlay = 0, trainPing = 0, trainSpeed = 100, trainGear = 0;
	public String trainTech = "";
	public boolean trainDummy = false, trainAuto = false;
	public java.util.Map<String, int[]> trainScore = new java.util.HashMap<>();
	public boolean showBotFights = true;
	/** Combo counter next to the crosshair; sounds for hits (event -> game sound or "file:name"); music during fights. */
	public boolean comboCounter = false, fightMusic = false;
	/** 2.5 turned these extras off once for everybody; after that they stay as you set them. */
	public boolean calmExtras = false;
	public float hitVolume = 0.6f, fightMusicVolume = 0.5f;
	public java.util.Map<String, String> hitSounds = new java.util.HashMap<>(java.util.Map.of("hit", "", "crit", "", "pop", "", "kill", "", "hurt", ""));
	public java.util.List<String> fightSongs = new java.util.ArrayList<>();
	/** Record fights with players for the recap; tell me when one is ready; warn when someone I have notes on shows up. */
	public boolean fightRecaps = true, fightToast = false, enemyWarn = true;
	public float panelDark = 0.68f;
	/** Animations: 0 none, 1 some, 2 all. */
	public int animations = 2;
	/** Lite mode: everything heavy off, for weaker PCs. */
	public boolean lite = false, liteOffered = false;
	/** Quiet hours (half hours since midnight), and no chat sounds in a fight. */
	public boolean quietHours = false, quietFight = true;
	public int quietFrom = 46, quietTo = 16;
	/** Names I gave teammates (only I see them), and messages I haven't sent yet: conversation -> text. */
	public java.util.Map<String, String> nicks = new java.util.HashMap<>(), drafts = new java.util.HashMap<>();
	/** A picture from the chat pinned to my screen: file, middle (0..1) and width. */
	public String pinImg = "";
	public float pinX = 0.85f, pinY = 0.25f, pinW = 0.22f;
	/** Others see how far I've read. */
	public boolean showSeen = true;
	/** Voice messages I've listened to (the newest few hundred). */
	public java.util.List<String> heardVoice = new java.util.ArrayList<>();
	/** Voice notes in the world; awards above heads; pictures of F2 go into the album too. */
	public boolean showNotes = true, showAwards = true;
	/** The project shown on the HUD ("" = none). */
	public String pinnedProject = "";
	/** Screens go straight from PC to PC when possible (much faster; teammates' PCs then see each other's internet address). */
	public boolean directLines = true;

	// --- Chat wheel
	public List<String> wheel = new ArrayList<>(List.of(
			"Need totems", "Coming", "Enemy here", "Pearl in", "Retreat!", "Need help", "Going in", "Got loot"));

	// --- Shield (your own shield, first person)
	public boolean shieldEnabled = false;
	public int shieldColor = 0x3C96DC;
	public float shieldTransparency = 0.0f;
	public float shieldOffsetX = 0.0f;
	public float shieldOffsetY = 0.0f;
	public float shieldOffsetZ = 0.0f;
	public float shieldScale = 1.0f;

	// --- Custom sounds
	public String totemSound = null;
	public String shieldBreakSound = null;
	public String maceHitSound = null;
	public float customSoundVolume = 1.0f;

	// --- Voice
	public float micVolume = 1.0f;
	public float voiceVolume = 1.0f;

	// ---------------------------------------------------------------------

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Config instance;

	public static Config get() {
		if (instance == null) load();
		return instance;
	}

	public static Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("deflink.json");
	}

	public static Path dataDir() {
		return FabricLoader.getInstance().getConfigDir().resolve("deflink");
	}

	public static void load() {
		Path file = configFile();
		Config loaded = null;
		if (Files.exists(file)) {
			try (Reader r = Files.newBufferedReader(file)) {
				loaded = GSON.fromJson(r, Config.class);
			} catch (Exception e) {
				DeflinkClient.LOGGER.warn("Could not read {}, using defaults (a copy of the bad file is kept)", file, e);
				dev.luca.deflink.util.SafeFiles.quarantine(file);
			}
		}
		instance = loaded != null ? loaded : new Config();
		instance.sanitize();
	}

	public static void save() {
		try {
			dev.luca.deflink.util.SafeFiles.writeString(configFile(), GSON.toJson(get()));
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("Could not save config", e);
		}
	}

	private void sanitize() {
		Config d = new Config();
		if (position == null) position = d.position;
		if (swing == null) swing = d.swing;
		if (defaultMarkStyle == null) defaultMarkStyle = d.defaultMarkStyle;
		if (markAnimation == null) markAnimation = d.markAnimation;
		if (cardStyle == null) cardStyle = d.cardStyle;
		if (frameStyle == null) frameStyle = d.frameStyle;
		if (frameSort == null) frameSort = d.frameSort;
		if (marks == null) marks = new LinkedHashMap<>();
		marks.values().removeIf(m -> m == null || m.name == null);
		marks.values().forEach(m -> { if (m.style == null) m.style = defaultMarkStyle; });
		if (backupAddresses == null) backupAddresses = new ArrayList<>();
		if (hostKeys == null) hostKeys = new LinkedHashMap<>();
		hostKeys.values().removeIf(java.util.Objects::isNull);
		if (hideFrom == null) hideFrom = new LinkedHashMap<>();
		if (wheel == null || wheel.size() != 8) wheel = d.wheel;
		if (hitSounds == null) hitSounds = d.hitSounds;
		quietFrom = Math.floorMod(quietFrom, 48);
		quietTo = Math.floorMod(quietTo, 48);
		if (nicks == null) nicks = new java.util.HashMap<>();
		if (drafts == null) drafts = new java.util.HashMap<>();
		if (pinImg == null) pinImg = "";
		if (heardVoice == null) heardVoice = new java.util.ArrayList<>();
		while (heardVoice.size() > 300) heardVoice.remove(0);
		if (!calmExtras) { calmExtras = true; comboCounter = fightMusic = fightToast = false; hitSounds = d.hitSounds; }
		if (trainTech == null) trainTech = "";
		if (trainSpeed < 50 || trainSpeed > 100) trainSpeed = 100;
		if (fightSongs == null) fightSongs = new java.util.ArrayList<>();
		if (trainScore == null) trainScore = new java.util.HashMap<>();
		if (cosmetics == null) cosmetics = new LinkedHashMap<>();
		if (cosmeticColors == null) cosmeticColors = new LinkedHashMap<>();
		cosmeticColors.values().removeIf(v -> v == null || v.length != 2);
		if (capeHash == null || !capeHash.matches("[0-9a-f]{24}|")) capeHash = "";
		capeFrames = Math.max(1, Math.min(32, capeFrames));
		capeMs = Math.max(30, Math.min(1000, capeMs));
		if (hideCosmeticsOf == null) hideCosmeticsOf = new ArrayList<>();
		if (inviteLinkId == null || !inviteLinkId.matches("[0-9a-f]{16}")) inviteLinkId = "";
		if (theme == null) theme = "auto";
		if (pinnedProject == null) pinnedProject = "";
		animations = Math.max(0, Math.min(2, animations));
		if (listDesc == null) listDesc = "";
		if (listDesc.length() > 80) listDesc = listDesc.substring(0, 80);
		if (browserUrl == null || browserUrl.isBlank()) browserUrl = d.browserUrl;
		if (browserHome == null || browserHome.isBlank()) browserHome = d.browserHome;
		if (browserBookmarks == null) browserBookmarks = d.browserBookmarks;
		browserBookmarks.removeIf(b -> b == null || b.isBlank());
		bhX = clamp(bhX, 0f, 1f);
		bhY = clamp(bhY, 0f, 1f);
		bhW = clamp(bhW, 0.08f, 1f);
		bhAlpha = clamp(bhAlpha, 0.15f, 1f);
		if (bhRot < -180 || bhRot > 180 || Float.isNaN(bhRot)) bhRot = 0;
		browser3d = Math.max(0, Math.min(2, browser3d));
		b3size = clamp(b3size, 1f, 12f);
		if (b3dim == null) b3dim = "";
		if (killEffect == null) killEffect = "";
		if (petName == null) petName = "";
		if (emoteWheel == null) emoteWheel = d.emoteWheel;
		// two pages of eight (older versions had one: those eight stay the first page)
		while (emoteWheel.size() < 16) emoteWheel.add(d.emoteWheel.get(emoteWheel.size()));
		while (emoteWheel.size() > 16) emoteWheel.remove(emoteWheel.size() - 1);
		if (outfits == null) outfits = new LinkedHashMap<>();
		if (framesPos == null) framesPos = d.framesPos;
		if (toastPos == null) toastPos = d.toastPos;
		if (pingListPos == null) pingListPos = d.pingListPos;
		if (alertLowHp == null) alertLowHp = d.alertLowHp;
		if (alertTotemPop == null) alertTotemPop = d.alertTotemPop;
		if (alertNoTotems == null) alertNoTotems = d.alertNoTotems;
		if (alertArmor == null) alertArmor = d.alertArmor;
		if (alertDied == null) alertDied = d.alertDied;
		if (alertEnemyPing == null) alertEnemyPing = d.alertEnemyPing;
		if (alertRequest == null) alertRequest = d.alertRequest;
		if (alertMessage == null) alertMessage = d.alertMessage;
		if (teamAddress == null) teamAddress = "";
		if (inviteCode == null) inviteCode = "";
		if (publicAddress == null) publicAddress = "";
		if (teamName == null) teamName = "";
		if (hostPort < 1 || hostPort > 65535) hostPort = d.hostPort;
		backupAddresses.removeIf(a -> a == null || a.isBlank());
		hideFrom.values().removeIf(l -> l == null);
		wheel.replaceAll(w -> w == null ? "" : w);
		compassScale = clamp(compassScale, 0.25f, 4f);
		compassOpacity = clamp(compassOpacity, 0.05f, 1f);
		markSize = clamp(markSize, 0.25f, 4f);
		cardSize = clamp(cardSize, 0.25f, 4f);
		cardBackground = clamp(cardBackground, 0f, 1f);
		framesBackground = clamp(framesBackground, 0f, 1f);
		shieldScale = clamp(shieldScale, 0.1f, 3f);
		shieldTransparency = clamp(shieldTransparency, 0f, 1f);
		alertVolume = clamp(alertVolume, 0f, 2f);
		customSoundVolume = clamp(customSoundVolume, 0f, 2f);
		micVolume = clamp(micVolume, 0f, 4f);
		voiceVolume = clamp(voiceVolume, 0f, 4f);
		pingSeconds = Math.max(1, Math.min(600, pingSeconds));
		deathBeaconSeconds = Math.max(5, Math.min(3600, deathBeaconSeconds));
		deadKeepSeconds = Math.max(0, Math.min(3600, deadKeepSeconds));
		framesMax = Math.max(1, Math.min(20, framesMax));
		for (HudPos p : new HudPos[]{framesPos, toastPos, pingListPos}) p.scale = clamp(p.scale, 0.25f, 4f);
		if (configVersion < 2) {
			// the new screen share can do far more than the old one's defaults
			if (shareFps == 30) shareFps = 60;
			if (shareRes == 720 || shareRes == 0) shareRes = 1080;
		}
		if (configVersion < 3) theme = "axolotl"; // the new living places: start with one
		panelDark = clamp(panelDark, 0.3f, 0.95f);
		configVersion = 3;
	}

	private static float clamp(float v, float lo, float hi) {
		return Float.isNaN(v) ? lo : Math.max(lo, Math.min(hi, v));
	}

	public static String key(String playerName) {
		return playerName.toLowerCase(Locale.ROOT);
	}
}
