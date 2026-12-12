package dev.luca.deflink.net;

import com.google.gson.JsonObject;
import java.util.*;
import java.util.concurrent.*;

/** Cosmetics through brokers: retained profile and picture reach a late subscriber; emotes arrive live. */
public class CosmeticTest {
  static int fails = 0;
  static void check(String what, boolean ok) { System.out.println((ok ? "ok   " : "FAIL ") + what); if (!ok) fails++; }

  public static void main(String[] a) throws Exception {
    BlockingQueue<String> got = new LinkedBlockingQueue<>();
    CosmeticNet.start(new CosmeticNet.Listener() {
      public void profile(String u, JsonObject p) { got.add("p:" + u + ":" + p.get("w").getAsString()); }
      public void image(String h, byte[] png) { got.add("i:" + h + ":" + png.length); }
      public void emote(String u, JsonObject e) { got.add("e:" + u + ":" + e.get("e").getAsString()); }
    });
    long t0 = System.currentTimeMillis();
    while (CosmeticNet.connected() < 2 && System.currentTimeMillis() - t0 < 8000) Thread.sleep(100);
    check("connected to both brokers", CosmeticNet.connected() == 2);
    String me = "11111111-2222-3333-4444-555555555555";
    JsonObject p = new JsonObject(); p.addProperty("w", "angel");
    CosmeticNet.setMine(me, p);
    byte[] img = new byte[5000];
    CosmeticNet.putImage("0123456789abcdef01234567", img);
    Thread.sleep(500);
    // subscribe later: retained messages must still arrive
    CosmeticNet.watch(Set.of(me));
    CosmeticNet.wantImage("0123456789abcdef01234567");
    Set<String> seen = new HashSet<>();
    long end = System.currentTimeMillis() + 4000;
    while (System.currentTimeMillis() < end) { String s = got.poll(200, TimeUnit.MILLISECONDS); if (s != null) seen.add(s); }
    String id = CosmeticNet.id(me);
    check("late subscriber gets my cosmetics", seen.contains("p:" + id + ":angel"));
    check("late subscriber gets the cape picture", seen.contains("i:0123456789abcdef01234567:5000"));
    JsonObject e = new JsonObject(); e.addProperty("e", "wave");
    CosmeticNet.emote(me, e);
    String s; boolean emote = false; end = System.currentTimeMillis() + 3000;
    while (System.currentTimeMillis() < end && !emote) { s = got.poll(200, TimeUnit.MILLISECONDS); if (s != null && s.equals("e:" + id + ":wave")) emote = true; }
    check("emote arrives", emote);
    // stop watching: no more updates
    CosmeticNet.watch(Set.of());
    Thread.sleep(300); got.clear();
    p.addProperty("w", "demon"); CosmeticNet.setMine(me, p);
    Thread.sleep(1000);
    boolean leaked = false; for (String x : got) if (x.startsWith("p:")) leaked = true;
    check("unwatched player sends nothing", !leaked);
    System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
}
