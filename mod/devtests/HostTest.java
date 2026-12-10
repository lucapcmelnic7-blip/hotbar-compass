package dev.luca.deflink.net;
import com.google.gson.*;
import java.io.*; import java.net.*; import java.util.*; import java.util.concurrent.*;
import dev.luca.deflink.config.Config;
public class HostTest {
  static int fails=0;
  static void ok(boolean c,String n){ System.out.println((c?"PASS ":"FAIL ")+n); if(!c) fails++; }
  static String U(int i){ return String.format("%032x", i); }
  static class C {
    Socket s; DataInputStream in; DataOutputStream out; LinkedBlockingQueue<JsonObject> q=new LinkedBlockingQueue<>(); String uuid,name; volatile boolean closed;
    C(String name,int i,String code) throws Exception { this.name=name; uuid=U(i); s=new Socket("127.0.0.1",25599); in=new DataInputStream(new BufferedInputStream(s.getInputStream())); out=new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
      Thread t=new Thread(()->{ try{ while(true){ q.add(Wire.read(in)); } }catch(Exception e){ closed=true; } }); t.setDaemon(true); t.start();
      JsonObject h=Wire.msg("hello"); h.addProperty("proto",Wire.PROTOCOL); h.addProperty("name",name); h.addProperty("uuid",uuid); h.addProperty("code",code); send(h);
      next("challenge"); send(Wire.msg("auth")); }
    void send(JsonObject m) throws Exception { Wire.write(out,m); }
    JsonObject next(String t) throws Exception { return next(t,4000); }
    JsonObject next(String t,long ms) throws Exception { long end=System.currentTimeMillis()+ms; while(true){ long left=end-System.currentTimeMillis(); if(left<=0) return null; JsonObject m=q.poll(left,TimeUnit.MILLISECONDS); if(m==null) return null; if(Wire.str(m,"t","").equals(t)) return m; } }
    void close() throws Exception { s.close(); }
  }
  static JsonObject chat(String ch,String text){ JsonObject m=Wire.msg("chat"); m.addProperty("ch",ch); m.addProperty("kind","text"); m.addProperty("text",text); return m; }
  public static void main(String[] a) throws Exception {
    Config.DIR=java.nio.file.Files.createTempDirectory("dl");
    HostServer.testVerifier=(n,u)->true;
    String owner=U(1);
    ok(HostServer.start(false, owner, "Luca")==null, "host starts");
    String code=HostServer.running().data().code;
    C luca=new C("Luca",1,""); JsonObject w=luca.next("welcome"); ok(w!=null && "HOST".equals(Wire.str(w,"role","")), "owner gets in as HOST");
    C bad=new C("Mira",2,"TEAM-ZZZZ"); JsonObject d=bad.next("denied"); ok(d!=null && Wire.str(d,"why","").contains("Wrong"), "wrong code denied with reason: "+(d==null?null:Wire.str(d,"why","")));
    C mira=new C("Mira",2,code); ok(mira.next("pending")!=null, "right code -> waiting for approval");
    JsonObject pl=luca.next("pending_list"); if(pl!=null && pl.getAsJsonArray("list").size()==0) pl=luca.next("pending_list"); ok(pl!=null && pl.getAsJsonArray("list").size()==1, "host sees join request");
    JsonObject ap=Wire.msg("admin"); ap.addProperty("op","approve"); ap.addProperty("uuid",U(2)); luca.send(ap);
    ok(mira.next("welcome")!=null, "approved player gets in");
    C tom=new C("Tom",3,code); tom.next("pending"); ap=Wire.msg("admin"); ap.addProperty("op","approve"); ap.addProperty("uuid",U(3)); luca.send(ap); ok(tom.next("welcome")!=null,"third member in");
    luca.send(chat("team","hello team")); JsonObject c1=mira.next("chat"), c2=tom.next("chat"); ok(c1!=null&&c2!=null&&"hello team".equals(Wire.str(c1,"text","")), "team chat reaches everyone");
    ok(c1!=null && !Wire.str(c1,"id","").isEmpty() && Wire.lng(c1,"time",0)>0, "host stamps id and time");
    Thread.sleep(300); luca.q.clear(); mira.q.clear(); tom.q.clear(); mira.send(chat(U(3),"secret for tom")); ok(tom.next("chat")!=null, "DM reaches Tom"); ok(luca.next("chat",800)==null, "DM does not reach Luca");
    JsonObject hr=Wire.msg("history"); hr.addProperty("ch",U(2)); luca.send(hr); JsonObject h1=luca.next("history"); ok(h1!=null && h1.getAsJsonArray("messages").size()==0, "Luca can't read Mira-Tom DM history");
    hr=Wire.msg("history"); hr.addProperty("ch",U(2)); tom.send(hr); JsonObject h2=tom.next("history"); ok(h2!=null && h2.getAsJsonArray("messages").size()==1, "Tom sees his DM with Mira in history");
    // flood: many voice frames, host stays alive
    for(int i=0;i<600;i++){ JsonObject v=Wire.msg("voice"); v.addProperty("pcm","AAAA"); tom.send(v); }
    Thread.sleep(300); mira.q.clear(); luca.send(chat("team","still alive")); ok(mira.next("chat",3000)!=null, "host survives a flood");
    // empty / oversized / bad kind chat ignored
    Thread.sleep(300); mira.q.clear(); luca.send(chat("team","   ")); JsonObject bk=chat("team","x"); bk.addProperty("kind","evil"); luca.send(bk); ok(mira.next("chat",800)==null, "empty and unknown-kind chat dropped");
    // keepalive arrives when idle
    ok(mira.next("ka",12000)!=null, "keepalive sent when idle");
    // remove member
    JsonObject rm=Wire.msg("admin"); rm.addProperty("op","remove"); rm.addProperty("uuid",U(3)); luca.send(rm);
    JsonObject td=tom.next("denied"); ok(td!=null, "removed member told why");
    JsonObject pr=mira.next("presence"); ok(pr!=null && !Wire.bool(pr,"online") && U(3).equals(Wire.str(pr,"uuid","")), "others see removed member go offline");
    // big frame before login is refused
    Socket raw=new Socket("127.0.0.1",25599); DataOutputStream ro=new DataOutputStream(raw.getOutputStream()); ro.writeInt(200_000); ro.write(new byte[200_000]); ro.flush();
    raw.setSoTimeout(3000); int r; try { r=raw.getInputStream().read(); } catch(Exception e){ r=-1; } ok(r==-1, "huge frame before login -> hung up");
    // second login kicks the first
    C mira2=new C("Mira",2,""); ok(mira2.next("welcome")!=null,"re-login works"); Thread.sleep(500); ok(mira.closed,"old session closed");
    // persistence
    HostServer.stop(); Thread.sleep(300);
    ok(HostServer.start(false, owner, "Luca")==null, "host restarts");
    ok(HostServer.running().data().members.containsKey(U(2)) && !HostServer.running().data().members.containsKey(U(3)), "members saved (Mira kept, Tom removed)");
    C l2=new C("Luca",1,""); JsonObject w2=l2.next("welcome"); ok(w2!=null && w2.getAsJsonArray("history").size()>=2, "team history saved across restart");
    // damaged save file doesn't stop the host
    HostServer.stop(); java.nio.file.Files.writeString(Config.DIR.resolve("team").resolve("history.json"), "{not json");
    ok(HostServer.start(false, owner, "Luca")==null, "starts even with a damaged history file");
    HostServer.stop();
    System.out.println(fails==0?"ALL PASSED":"FAILURES: "+fails);
    System.exit(fails==0?0:1);
  }
}
