package dev.luca.deflink.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.Config;
import dev.luca.deflink.util.SafeFiles;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Small security toolbox:
 * - my signing key (Ed25519), so nobody can publish cosmetics or emotes pretending to be me;
 * - remembered keys of other players (the first key seen for a player is trusted, later different keys are refused);
 * - one-off key exchange (X25519) + AES-GCM to hand a team code to exactly one person over the public brokers;
 * - the Minecraft account check (the same one servers use) to prove a request really comes from that account.
 */
public final class Ident {
	private Ident() {}

	private static final SecureRandom RND = new SecureRandom();
	private static final Base64.Encoder B64 = Base64.getEncoder();
	private static final Base64.Decoder D64 = Base64.getDecoder();
	private static KeyPair mine;
	private static final Map<String, String> PINS = new LinkedHashMap<>();
	private static boolean pinsLoaded, pinsDirty;
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

	private static Path dir() { return Config.dataDir(); }

	// ------------------------------------------------------------------ my signing key

	public static synchronized KeyPair me() {
		if (mine != null) return mine;
		Path f = dir().resolve("identity.key");
		try {
			if (Files.exists(f)) {
				JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
				KeyFactory kf = KeyFactory.getInstance("Ed25519");
				PublicKey pub = kf.generatePublic(new X509EncodedKeySpec(D64.decode(o.get("pub").getAsString())));
				PrivateKey priv = kf.generatePrivate(new PKCS8EncodedKeySpec(D64.decode(o.get("priv").getAsString())));
				mine = new KeyPair(pub, priv);
				return mine;
			}
		} catch (Exception e) {
			DeflinkClient.LOGGER.warn("identity.key is damaged, making a new one", e);
			SafeFiles.quarantine(f);
		}
		try {
			mine = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
			JsonObject o = new JsonObject();
			o.addProperty("pub", B64.encodeToString(mine.getPublic().getEncoded()));
			o.addProperty("priv", B64.encodeToString(mine.getPrivate().getEncoded()));
			SafeFiles.writeString(f, o.toString());
		} catch (Exception e) {
			throw new IllegalStateException("No Ed25519", e);
		}
		return mine;
	}

	public static String myPub() { return B64.encodeToString(me().getPublic().getEncoded()); }

	/** Wraps data in a signed envelope: {"d": data, "pk": my key, "s": signature}. */
	public static byte[] seal(String data) {
		try {
			Signature s = Signature.getInstance("Ed25519");
			s.initSign(me().getPrivate());
			s.update(data.getBytes(StandardCharsets.UTF_8));
			JsonObject env = new JsonObject();
			env.addProperty("d", data);
			env.addProperty("pk", myPub());
			env.addProperty("s", B64.encodeToString(s.sign()));
			return env.toString().getBytes(StandardCharsets.UTF_8);
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	/**
	 * Opens a signed envelope from player id (32 hex). Returns the data, or null if the signature is bad or the
	 * key isn't the one we know for that player.
	 */
	public static String open(String id, byte[] payload) {
		try {
			JsonObject env = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
			String d = env.get("d").getAsString(), pk = env.get("pk").getAsString();
			if (pk.length() > 120) return null;
			PublicKey key = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(D64.decode(pk)));
			Signature s = Signature.getInstance("Ed25519");
			s.initVerify(key);
			s.update(d.getBytes(StandardCharsets.UTF_8));
			if (!s.verify(D64.decode(env.get("s").getAsString()))) return null;
			return pinned(id, pk) ? d : null;
		} catch (Exception e) {
			return null;
		}
	}

	/** My signature under some text: {"pk": my key, "s": signature}. */
	public static JsonObject sign(String text) {
		JsonObject o = new JsonObject();
		try {
			Signature s = Signature.getInstance("Ed25519");
			s.initSign(me().getPrivate());
			s.update(text.getBytes(StandardCharsets.UTF_8));
			o.addProperty("pk", myPub());
			o.addProperty("s", B64.encodeToString(s.sign()));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
		return o;
	}

	/** Did the holder of this key sign this text? */
	public static boolean check(String pk, String text, String sig) {
		try {
			Signature s = Signature.getInstance("Ed25519");
			s.initVerify(KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(D64.decode(pk))));
			s.update(text.getBytes(StandardCharsets.UTF_8));
			return s.verify(D64.decode(sig));
		} catch (Exception e) {
			return false;
		}
	}

	/** Opens a signed envelope if it was signed by exactly this key; else null. */
	public static String openFrom(String pk, byte[] payload) {
		try {
			JsonObject env = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
			String d = env.get("d").getAsString();
			return pk.equals(env.get("pk").getAsString()) && check(pk, d, env.get("s").getAsString()) ? d : null;
		} catch (Exception e) {
			return null;
		}
	}

	/** First key seen for a player is remembered; a different one later is refused. */
	private static synchronized boolean pinned(String id, String pk) {
		loadPins();
		String known = PINS.get(id);
		if (known == null) {
			PINS.put(id, pk);
			while (PINS.size() > 20_000) PINS.remove(PINS.keySet().iterator().next());
			pinsDirty = true;
			return true;
		}
		return known.equals(pk);
	}

	private static void loadPins() {
		if (pinsLoaded) return;
		pinsLoaded = true;
		Path f = dir().resolve("known-keys.json");
		try {
			if (Files.exists(f)) {
				JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
				for (String k : o.keySet()) PINS.put(k, o.get(k).getAsString());
			}
		} catch (Exception e) {
			SafeFiles.quarantine(f);
		}
	}

	/** Saves remembered keys if anything changed (called now and then). */
	public static synchronized void savePins() {
		if (!pinsDirty) return;
		pinsDirty = false;
		JsonObject o = new JsonObject();
		for (Map.Entry<String, String> e : PINS.entrySet()) o.addProperty(e.getKey(), e.getValue());
		try { SafeFiles.writeString(dir().resolve("known-keys.json"), o.toString()); } catch (Exception ignored) {}
	}

	// ------------------------------------------------------------------ one-off secrets

	public static KeyPair newExchangeKey() {
		try { return KeyPairGenerator.getInstance("X25519").generateKeyPair(); } catch (Exception e) { throw new IllegalStateException(e); }
	}

	public static String pub(KeyPair k) { return B64.encodeToString(k.getPublic().getEncoded()); }

	static SecretKeySpec shared(PrivateKey mine, String theirPub) throws Exception {
		PublicKey their = KeyFactory.getInstance("X25519").generatePublic(new X509EncodedKeySpec(D64.decode(theirPub)));
		KeyAgreement ka = KeyAgreement.getInstance("X25519");
		ka.init(mine);
		ka.doPhase(their, true);
		byte[] k = MessageDigest.getInstance("SHA-256").digest(ka.generateSecret());
		return new SecretKeySpec(k, "AES");
	}

	/** Encrypt text for the holder of theirPub. Returns base64(nonce + ciphertext). */
	public static String encryptFor(KeyPair mineX, String theirPub, String text) throws Exception {
		byte[] nonce = new byte[12];
		RND.nextBytes(nonce);
		Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
		c.init(Cipher.ENCRYPT_MODE, shared(mineX.getPrivate(), theirPub), new GCMParameterSpec(128, nonce));
		byte[] ct = c.doFinal(text.getBytes(StandardCharsets.UTF_8));
		byte[] all = new byte[12 + ct.length];
		System.arraycopy(nonce, 0, all, 0, 12);
		System.arraycopy(ct, 0, all, 12, ct.length);
		return B64.encodeToString(all);
	}

	public static String decryptFrom(KeyPair mineX, String theirPub, String b64) throws Exception {
		byte[] all = D64.decode(b64);
		Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
		c.init(Cipher.DECRYPT_MODE, shared(mineX.getPrivate(), theirPub), new GCMParameterSpec(128, all, 0, 12));
		return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
	}

	// ------------------------------------------------------------------ Minecraft account proof

	/** The "server id" both sides use to prove a request: tied to exactly this team and this one-off key. */
	public static String proofId(String teamId, String exchangePub) {
		try {
			byte[] h = MessageDigest.getInstance("SHA-256").digest(("deflink-join|" + teamId + "|" + exchangePub).getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(h, 0, 20);
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	/** Checks with Mojang that this account really made the request (as servers do when you join). */
	public static boolean hasJoined(String name, String uuid32, String serverId) {
		try {
			String url = "https://sessionserver.mojang.com/session/minecraft/hasJoined?username="
					+ URLEncoder.encode(name, StandardCharsets.UTF_8) + "&serverId=" + URLEncoder.encode(serverId, StandardCharsets.UTF_8);
			HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).GET().build(),
					HttpResponse.BodyHandlers.ofString());
			if (r.statusCode() != 200 || r.body().isBlank()) return false;
			JsonObject p = JsonParser.parseString(r.body()).getAsJsonObject();
			return uuid32.equalsIgnoreCase(p.get("id").getAsString());
		} catch (Exception e) {
			return false;
		}
	}
}
