package dev.luca.deflink.net;
import com.google.gson.*;
import java.io.*; import java.util.*; import java.util.concurrent.*;
import dev.luca.deflink.config.Config;
public class LinkTest {
  static int fails=0;
  static void ok(boolean c,String n){ System.out.println((c?"PASS ":"FAIL ")+n); if(!c) fails++; }
  static String U(int i){ return String.format("%032x", i); }
  static class C {
    Pipe p; DataInputStream in; DataOutputStream out; LinkedBlockingQueue<JsonObject> q=new LinkedBlockingQueue<>(); volatile boolean closed;
    C(String code, String broker, String name, int i) throws Exception {
      p=Link.connect(code,false,broker); in=new DataInputStream(new BufferedInputStream(p.in())); out=new DataOutputStream(new BufferedOutputStream(p.out()));
      Thread t=new Thread(()->{ try{ while(true) q.add(Wire.read(in)); }catch(Exception e){ closed=true; } }); t.setDaemon(true); t.start();
      JsonObject h=Wire.msg("hello"); h.addProperty("proto",Wire.PROTOCOL); h.addProperty("name",name); h.addProperty("uuid",U(i)); h.addProperty("code",code); send(h);
      if(next("challenge",8000)==null) throw new IOException("no challenge"); send(Wire.msg("auth"));
    }
    void send(JsonObject m) throws Exception { Wire.write(out,m); }
    JsonObject next(String t,long ms) throws Exception { long end=System.currentTimeMillis()+ms; while(true){ long left=end-System.currentTimeMillis(); if(left<=0) return null; JsonObject m=q.poll(left,TimeUnit.MILLISECONDS); if(m==null) return null; if(Wire.str(m,"t","").equals(t)) return m; } }
  }
  public static void main(String[] a) throws Exception {
    System.setProperty("deflink.brokers","127.0.0.1:1883,127.0.0.1:1884");
    Config.DIR=java.nio.file.Files.createTempDirectory("dl");
    HostServer.testVerifier=(n,u)->true;
    Config.get().hostPort=25601;
    ok(Link.isTeamCode("dfl-7k2p qx9m-4htr") && Link.normalize("dfl7k2pqx9m4htr").equals("DFL-7K2P-QX9M-4HTR"), "codes are forgiving about case and spaces");
    ok(HostServer.start(false, U(1), "Luca")==null, "host starts");
    String code=HostServer.running().data().code;
    ok(Link.isTeamCode(code), "new team gets a team code: "+code);
    Thread.sleep(1500);
    ok(HostServer.running().brokersUp()==2, "host listens on both brokers ("+HostServer.running().brokersUp()+")");
    C luca=new C(code,"127.0.0.1:1883","Luca",1); ok(luca.next("welcome",5000)!=null, "owner joins with just the code (broker 1)");
    C mira=new C(code,"127.0.0.1:1884","Mira",2); ok(mira.next("pending",5000)!=null, "new player via broker 2 waits for approval");
    JsonObject ap=Wire.msg("admin"); ap.addProperty("op","approve"); ap.addProperty("uuid",U(2)); luca.send(ap);
    JsonObject w=mira.next("welcome",5000); ok(w!=null, "approved through the broker");
    ok(w!=null && code.equals(Wire.str(w,"code","")), "members get the code (to reconnect and share)");
    JsonObject ch=Wire.msg("chat"); ch.addProperty("ch","team"); ch.addProperty("kind","text"); ch.addProperty("text","hi via broker"); mira.send(ch);
    ok(luca.next("chat",5000)!=null, "chat travels across brokers (2 -> host -> 1)");
    // big message (screenshot-sized) gets chunked
    String big="x".repeat(400_000); JsonObject img=Wire.msg("image"); img.addProperty("id","abc"); img.addProperty("png",big); luca.send(img);
    JsonObject gi=mira.next("image",15000); ok(gi!=null && Wire.str(gi,"png","").length()==400_000, "400 KB picture arrives in pieces");
    // wrong code can't even reach the host
    boolean reached;
    try { new C("DFL-AAAA-BBBB-CCCC","127.0.0.1:1883","Evil",9); reached=true; } catch(IOException e){ reached=false; }
    ok(!reached, "a wrong code finds nobody");
    // garbage on the host topic is ignored
    Mqtt evil=new Mqtt("127.0.0.1:1883",(t,p)->{},null); for(int i=0;i<50;i++) evil.publish(Link.topic(code,"h"), ("junk"+i).getBytes()); evil.close();
    ch=Wire.msg("chat"); ch.addProperty("ch","team"); ch.addProperty("kind","text"); ch.addProperty("text","after junk"); mira.send(ch);
    ok(luca.next("chat",5000)!=null, "host ignores junk and keeps working");
    // probe
    Pipe pp=Link.connect(code,false,"127.0.0.1:1884"); pp.timeout(5000); DataOutputStream po=new DataOutputStream(new BufferedOutputStream(pp.out())); Wire.write(po,Wire.msg("probe"));
    JsonObject here=Wire.read(new DataInputStream(new BufferedInputStream(pp.in()))); ok("here".equals(Wire.str(here,"t","")), "backup can check if host is there"); pp.close();
    // new code: everyone told, old code stops working
    JsonObject nc=Wire.msg("admin"); nc.addProperty("op","newcode"); luca.send(nc);
    JsonObject cc=mira.next("code_changed",5000); ok(cc!=null && Link.isTeamCode(Wire.str(cc,"code","")) && !code.equals(Wire.str(cc,"code","")), "everyone gets the new code");
    String code2=Wire.str(cc,"code","");
    Thread.sleep(4000);
    try { new C(code,"127.0.0.1:1883","Mira",2); reached=true; } catch(IOException e){ reached=false; }
    ok(!reached, "old code no longer reaches the host");
    C mira2=new C(code2,"127.0.0.1:1883","Mira",2); ok(mira2.next("welcome",5000)!=null, "member reconnects with the new code");
    // keepalive over link
    ok(mira2.next("ka",13000)!=null, "keepalives travel over the broker");
    HostServer.stop();
    System.out.println(fails==0?"ALL PASSED":"FAILURES: "+fails);
    System.exit(fails==0?0:1);
  }
}
