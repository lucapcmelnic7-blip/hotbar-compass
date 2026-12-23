package dev.luca.deflink.net;
import com.google.gson.*;
import java.util.*; import java.util.concurrent.*; import java.util.function.*;
import dev.luca.deflink.config.Config;
/** The whole path: real TeamClients and the real host over (in-process) relays that break, slow down and come back. */
public class TeamTest {
  static int fails=0; static long T0=System.currentTimeMillis();
  static void ok(boolean c,String n){ System.out.printf("%s %5.1fs %s%n",c?"PASS":"FAIL",(System.currentTimeMillis()-T0)/1000.0,n); if(!c) fails++; }
  static String U(int i){ return String.format("%032x", i); }
  static class P implements TeamClient.Env {
    final String uuid,name; volatile String code=""; volatile int local=-1; final Map<String,String> keys=new ConcurrentHashMap<>(); volatile int mojang=0;
    final TeamClient tc=new TeamClient(this); final LinkedBlockingQueue<JsonObject> q=new LinkedBlockingQueue<>(); final List<String> log=Collections.synchronizedList(new ArrayList<>());
    P(int i,String n){ uuid=U(i); name=n; TinyBroker.th(()->{ while(true){ tc.drain(m->{ log.add(Wire.str(m,"t","")); q.add(m); }); try{ Thread.sleep(10);}catch(Exception e){} } }); }
    public String uuid(){return uuid;} public String name(){return name;} public String code(){return code;} public String address(){return "";} public List<String> backups(){return List.of();}
    public int localPort(){ HostServer h=HostServer.running(); return local>0&&h!=null?h.port():-1; } public void joinServer(String s){ mojang++; }
    public String hostKey(String c){return keys.getOrDefault(c,"");} public void rememberHostKey(String c,String k){keys.put(c,k);}
    JsonObject next(String t,long ms) throws Exception { long end=System.currentTimeMillis()+ms; while(true){ long l=end-System.currentTimeMillis(); if(l<=0) return null; JsonObject m=q.poll(l,TimeUnit.MILLISECONDS); if(m==null) return null; if(Wire.str(m,"t","").equals(t)) return m; } }
    boolean until(BooleanSupplier b,long ms) throws Exception { long end=System.currentTimeMillis()+ms; while(System.currentTimeMillis()<end){ if(b.getAsBoolean()) return true; Thread.sleep(20);} return b.getAsBoolean(); }
    boolean online(long ms) throws Exception { return until(tc::isOnline,ms); }
    void chat(String s){ JsonObject m=Wire.msg("chat"); m.addProperty("ch","team"); m.addProperty("kind","text"); m.addProperty("text",s); tc.send(m); }
  }
  static JsonObject admin(String op,String u){ JsonObject m=Wire.msg("admin"); m.addProperty("op",op); m.addProperty("uuid",u); return m; }
  static void approve(P host,P who) throws Exception { who.until(()->who.tc.status()==TeamClient.Status.WAITING_APPROVAL,8000); host.tc.send(admin("approve",who.uuid)); }
  public static void main(String[] a) throws Exception {
    System.setProperty("deflink.brokers","127.0.0.1:18831,127.0.0.1:18832,127.0.0.1:18833");
    Config.DIR=java.nio.file.Files.createTempDirectory("dl"); Config.get().hostPort=25611; HostServer.testVerifier=(n,u)->true;
    TinyBroker b1=new TinyBroker(18831),b2=new TinyBroker(18832),b3=new TinyBroker(18833); b1.start(); b2.start(); // b3 is dead
    P luca=new P(1,"Luca"),mira=new P(2,"Mira"),tom=new P(3,"Tom");
    ok(HostServer.start(false,U(1),"Luca")==null,"host starts"); String code=HostServer.running().data().code; luca.code=code; luca.local=1; luca.tc.start(); ok(luca.online(4000),"host is in its own team");
    long t=System.currentTimeMillis(); mira.code=code; mira.tc.start(); mira.until(()->mira.tc.status()==TeamClient.Status.WAITING_APPROVAL,8000); long took=System.currentTimeMillis()-t; ok(took<3000,"reaches the host in "+took+" ms (one relay dead)");
    approve(luca,mira); ok(mira.online(3000),"approved and in"); ok(mira.tc.hostVerified(),"host proved who it is"); JsonObject w=mira.next("welcome",2000);
    ok(mira.mojang==1,"Mojang asked once"); tom.code=code; tom.tc.start(); approve(luca,tom); ok(tom.online(3000),"third player in");
    mira.chat("hi"); ok(tom.next("chat",3000)!=null,"chat arrives");
    // instant reconnect without Mojang
    t=System.currentTimeMillis(); mira.tc.reconnect(); Thread.sleep(50); ok(mira.online(4000),"reconnects in "+(System.currentTimeMillis()-t)+" ms"); ok(mira.mojang==1,"without asking Mojang again");
    // relay dies and comes back: session survives
    for(TinyBroker b:new TinyBroker[]{b1,b2}){ mira.log.clear(); tom.log.clear(); b.stop(); Thread.sleep(1500); b.start(); Thread.sleep(3000); }
    ok(mira.tc.isOnline()&&tom.tc.isOnline(),"relays dropping for 1.5 s: still in"); ok(!mira.log.contains("disconnected")&&!tom.log.contains("disconnected"),"and nobody even noticed (no disconnect)");
    mira.q.clear(); tom.chat("after hiccup"); ok(mira.next("chat",12000)!=null,"chat works after the hiccup");
    // relay dies for good
    b1.stop(); ok(mira.until(()->mira.tc.isOnline(),30000)&&tom.online(30000),"one relay gone for good"); Thread.sleep(22000); ok(mira.online(12000)&&tom.online(12000),"everyone moves to the other relay"); mira.q.clear(); tom.chat("moved"); ok(mira.next("chat",5000)!=null,"chat works there"); b1.start();
    // big history on a slow relay: no kick loop
    for(int i=0;i<900;i++){ JsonObject m=Wire.msg("chat"); m.addProperty("ch","team"); m.addProperty("kind","text"); StringBuilder sb=new StringBuilder(); Random r=new Random(i); for(int k=0;k<1500;k++) sb.append((char)(33+r.nextInt(90))); m.addProperty("text",sb.toString()); luca.tc.send(m); if(i%100==0) Thread.sleep(400); }
    Thread.sleep(1500); b1.bytesPerSec=60_000; b2.bytesPerSec=60_000; mira.tc.reconnect(); Thread.sleep(100); mira.log.clear(); ok(mira.online(15000),"in again with a big history on a 60 KB/s relay");
    JsonObject sr=Wire.msg("sync_req"); sr.addProperty("since",0); mira.tc.send(sr); Thread.sleep(12000); mira.q.clear(); long t1=System.currentTimeMillis(); tom.q.clear(); mira.chat("during sync"); ok(tom.next("chat",6000)!=null,"chat gets through while the copy downloads ("+(System.currentTimeMillis()-t1)+" ms)");
    JsonObject sy=mira.next("sync",60000); ok(sy!=null&&sy.getAsJsonArray("history").size()>800,"the whole copy arrives: "+(sy==null?0:sy.getAsJsonArray("history").size())+" messages"); ok(!mira.log.contains("disconnected"),"without being kicked"); b1.bytesPerSec=b2.bytesPerSec=0;
    // roster
    ok(mira.next("roster",16000)!=null,"roster keeps the online list right");
    // host restarts: teammates come back at once
    t=System.currentTimeMillis(); HostServer.stop(); ok(mira.until(()->!mira.tc.isOnline(),3000),"teammates know at once the host left ("+(System.currentTimeMillis()-t)+" ms)");
    Thread.sleep(6000); t=System.currentTimeMillis(); HostServer.start(false,U(1),"Luca"); ok(mira.online(8000)&&tom.online(8000),"back "+(System.currentTimeMillis()-t)+" ms after the host is"); luca.online(8000); ok(HostServer.running().data().code.equals(code),"same team after a restart");
    // same account twice
    P mira2=new P(2,"Mira"); 
    // RECREATE: the bug
    String oldId=HostServer.running().data().id; mira.log.clear(); luca.tc.leave(); HostServer.disband(); ok(HostServer.start(false,U(1),"Luca")==null,"new team made"); String code2=HostServer.running().data().code;
    ok(!code2.equals(code),"new team has a NEW code"); ok(HostServer.running().data().members.size()==1,"and only me in it"); ok(!HostServer.running().data().id.equals(oldId),"and its own id"); luca.code=code2; luca.tc.start(); ok(luca.online(5000),"host in the new team"); JsonObject w2=null; while(true){ JsonObject x=luca.next("welcome",1000); if(x==null) break; w2=x; } ok(w2!=null&&w2.getAsJsonArray("history").size()==0&&code2.equals(Wire.str(w2,"code","")),"new team starts empty");
    ok(mira.until(()->mira.log.contains("team_gone"),5000)&&mira.tc.status()==TeamClient.Status.OFF,"teammates are told the old team is over");
    P late=new P(3,"Tom"); late.code=code; late.keys.putAll(tom.keys); late.tc.start(); ok(late.until(()->late.log.contains("team_gone"),8000),"someone who was away finds out too"); P faker=new P(9,"X"); faker.code=code; faker.tc.start(); Thread.sleep(1500); ok(!faker.log.contains("team_gone"),"the note counts only from the host you know"); faker.tc.stop();
    // fast switching: leave and join in the same tick, many times
    P zoe=new P(4,"Zoe"); zoe.code=code2; zoe.tc.start(); approve(luca,zoe); ok(zoe.online(4000),"Zoe in");
    for(int i=0;i<15;i++){ zoe.tc.leave(); zoe.tc.start(); Thread.sleep(i*13); } zoe.until(()->zoe.tc.status()==TeamClient.Status.WAITING_APPROVAL||zoe.tc.isOnline(),8000); ok(zoe.tc.status()!=TeamClient.Status.OFF,"leave + join 15 times in a row ends up joining ("+zoe.tc.status()+")"); if(!zoe.tc.isOnline()) approve(luca,zoe); ok(zoe.online(4000),"and in");
    // two Minecrafts with one account don't fight
    // update from host
    java.nio.file.Path jar=Config.DIR.resolve("x.jar"); byte[] jb=new byte[8_000_000]; new Random(5).nextBytes(jb); java.nio.file.Files.write(jar,jb); Version.jar=jar; Version.value="2.5.0"; String[] v=new String[1]; boolean closedUp=false; try{ zoe.tc.fetchUpdate(v); }catch(Exception e){ closedUp=true; } ok(closedUp,"the public build never hands out its file"); Version.hostUpdates=true; t=System.currentTimeMillis(); byte[] got=zoe.tc.fetchUpdate(v); ok(Arrays.equals(got,jb)&&"2.5.0".equals(v[0]),"host's version downloads and checks out ("+(System.currentTimeMillis()-t)+" ms)"); zoe.keys.put(code2,"AAAA"); boolean refused=false; try{ zoe.tc.fetchUpdate(v); }catch(Exception e){ refused=e.getMessage().contains("signed"); } ok(refused,"an update not signed by the host is refused"); ok(zoe.tc.isOnline(),"still online");
    // docs
    JsonObject d=Wire.msg("doc"); d.addProperty("kind","poll"); d.addProperty("id","00000000000000aa"); JsonObject dd=new JsonObject(); dd.addProperty("q","raid?"); dd.add("opts",JsonParser.parseString("[\"yes\",\"no\"]")); d.add("doc",dd); luca.tc.send(d); JsonObject gd=zoe.next("doc",3000); ok(gd!=null&&Wire.str(gd.getAsJsonObject("doc"),"by","").equals(U(1)),"poll reaches everyone");
    JsonObject vt=Wire.msg("doc"); vt.addProperty("kind","poll"); vt.addProperty("id","00000000000000aa"); vt.addProperty("op","vote"); vt.addProperty("opt",1); zoe.tc.send(vt); gd=null; while((gd=luca.next("doc",3000))!=null&&!gd.getAsJsonObject("doc").has("votes")); ok(gd!=null&&gd.getAsJsonObject("doc").getAsJsonObject("votes").get(U(4)).getAsInt()==1,"votes count");
    JsonObject rm=Wire.msg("doc"); rm.addProperty("kind","poll"); rm.addProperty("id","00000000000000aa"); rm.addProperty("op","remove"); zoe.tc.send(rm); Thread.sleep(500); ok(HostServer.running().data().docs.getAsJsonObject("poll").size()==1,"a member can't delete someone else's poll");
    JsonObject bp=Wire.msg("blob_put"); bp.addProperty("id","00000000000000bb"); byte[] bb=new byte[300000]; new Random(2).nextBytes(bb); bp.addProperty("data",Base64.getEncoder().encodeToString(bb)); luca.tc.sendBulk(bp); Thread.sleep(800); JsonObject bg=Wire.msg("blob_get"); bg.addProperty("id","00000000000000bb"); zoe.tc.send(bg); JsonObject gb=zoe.next("blob",8000); ok(gb!=null&&Arrays.equals(Base64.getDecoder().decode(Wire.str(gb,"data","")),bb),"files go through the host");
    JsonObject who=JsonParser.parseString("{\""+U(1)+"\":{\"deaths\":7,\"mined\":100,\"mins\":600},\""+U(4)+"\":{\"deaths\":1,\"mined\":900,\"mins\":500}}").getAsJsonObject(); JsonArray win=TeamDocs.winners(who,Map.of(U(1),"Luca",U(4),"Zoe")); ok(win.toString().contains("\"Most Deaths\",\"uuid\":\""+U(1))&&win.toString().contains("\"Miner\",\"uuid\":\""+U(4))&&win.toString().contains("\"Survivor\",\"uuid\":\""+U(4)),"awards go to the right people");
    // 2.3: ruler, group photo, notes on players, shared fights, causes of death
    JsonObject ev=Wire.msg("event"); ev.addProperty("kind","ruler"); ev.addProperty("x",5); ev.addProperty("dim","minecraft:overworld"); zoe.tc.send(ev); JsonObject ge=null; while((ge=luca.next("event",3000))!=null&&!Wire.str(ge,"kind","").equals("ruler")); ok(ge!=null&&Wire.num(ge,"x",0)==5&&Wire.str(ge,"from","").equals(U(4)),"the ruler reaches the team");
    ev=Wire.msg("event"); ev.addProperty("kind","gphoto"); ev.addProperty("dim","minecraft:overworld"); zoe.tc.send(ev); while((ge=luca.next("event",3000))!=null&&!Wire.str(ge,"kind","").equals("gphoto")); ok(ge!=null,"group photo countdown reaches the team");
    ev=Wire.msg("event"); ev.addProperty("kind","stat"); ev.addProperty("stat","deaths"); ev.addProperty("cause","lava"); zoe.tc.send(ev); while((ge=luca.next("event",3000))!=null&&!Wire.str(ge,"kind","").equals("stat")); ok(ge!=null&&Wire.num(ge.getAsJsonObject("stats"),"c_lava",0)==1&&Wire.num(ge.getAsJsonObject("stats"),"deaths",0)==1,"deaths are counted by cause");
    JsonObject en=Wire.msg("doc"); en.addProperty("kind","enemy"); en.addProperty("id","00000000000000cc"); JsonObject ed=new JsonObject(); ed.addProperty("who","Rival"); ed.addProperty("lvl",3); en.add("doc",ed); luca.tc.send(en); while((ge=zoe.next("doc",3000))!=null&&!Wire.str(ge,"kind","").equals("enemy")); ok(ge!=null&&Wire.str(ge.getAsJsonObject("doc"),"who","").equals("Rival"),"notes on a player are shared");
    en=en.deepCopy(); en.getAsJsonObject("doc").addProperty("lvl",5); zoe.tc.send(en); while((ge=luca.next("doc",3000))!=null&&!(Wire.str(ge,"kind","").equals("enemy")&&Wire.num(ge.getAsJsonObject("doc"),"lvl",0)==5)); ok(ge!=null,"and any teammate can change them");
    en=en.deepCopy(); en.addProperty("kind","fight"); en.addProperty("id","00000000000000dd"); luca.tc.send(en); Thread.sleep(400); en=en.deepCopy(); en.addProperty("op","remove"); zoe.tc.send(en); Thread.sleep(500); ok(HostServer.running().data().docs.getAsJsonObject("fight").size()==1,"a shared fight can only be taken back by who shared it");
    // video lane
    byte[] fr=new byte[60000]; CompletableFuture<Integer> vf=new CompletableFuture<>(); TeamClient.onVideo=(f,x)->vf.complete(x.length); zoe.tc.sendVideo(U(1),fr,fr.length); ok(vf.get(5,TimeUnit.SECONDS)==60000,"video frames arrive as raw data");
    HostServer.stop(); System.out.println(fails==0?"ALL PASSED":"FAILURES: "+fails); System.exit(fails==0?0:1);
  }
}
