package dev.luca.deflink.net;
import java.io.*; import java.net.*; import java.util.*; import java.util.concurrent.*;
/** A minimal MQTT broker for tests: QoS 0, retained messages, + wildcard; can be stopped, restarted, and made slow or lossy. */
public class TinyBroker {
  final int port; volatile ServerSocket ss; final Set<Cl> cls=ConcurrentHashMap.newKeySet(); final Map<String,byte[]> kept=new ConcurrentHashMap<>();
  volatile int bytesPerSec=0; volatile double loss=0; volatile long relayed=0; final Random rnd=new Random(1);
  TinyBroker(int port){ this.port=port; }
  class Cl { Socket s; DataInputStream in; OutputStream out; Set<String> subs=ConcurrentHashMap.newKeySet(); LinkedBlockingQueue<byte[]> q=new LinkedBlockingQueue<>(); }
  void start() throws Exception { ss=new ServerSocket(); ss.setReuseAddress(true); ss.bind(new InetSocketAddress("127.0.0.1",port)); ServerSocket my=ss; Thread t=new Thread(()->{ while(true) try{ Socket s=my.accept(); Cl c=new Cl(); c.s=s; c.in=new DataInputStream(new BufferedInputStream(s.getInputStream())); c.out=new BufferedOutputStream(s.getOutputStream()); cls.add(c); th(()->read(c)); th(()->write(c)); }catch(Exception e){ return; } }); t.setDaemon(true); t.start(); }
  static void th(Runnable r){ Thread t=new Thread(r); t.setDaemon(true); t.start(); }
  void stop(){ try{ ss.close(); }catch(Exception e){} for(Cl c:cls) kill(c); }
  void kill(Cl c){ cls.remove(c); try{ c.s.close(); }catch(Exception e){} c.q.add(new byte[0]); }
  static void rem(ByteArrayOutputStream o,int len){ do{ int b=len%128; len/=128; if(len>0) b|=128; o.write(b);}while(len>0); }
  static byte[] pub(String t,byte[] p){ ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] tb=t.getBytes(); o.write(0x30); rem(o,2+tb.length+p.length); o.write(tb.length>>8); o.write(tb.length); o.writeBytes(tb); o.writeBytes(p); return o.toByteArray(); }
  void write(Cl c){ try{ while(true){ byte[] b=c.q.take(); if(b.length==0) return; int r=bytesPerSec; if(r>0) Thread.sleep(b.length*1000L/r); c.out.write(b); c.out.flush(); } }catch(Exception e){ kill(c); } }
  static boolean match(String f,String t){ if(f.equals(t)) return true; if(!f.contains("+")) return false; String[] a=f.split("/"),b=t.split("/"); if(a.length!=b.length) return false; for(int i=0;i<a.length;i++) if(!a[i].equals("+")&&!a[i].equals(b[i])) return false; return true; }
  void read(Cl c){ try{ while(true){ int h=c.in.readUnsignedByte(); int len=0,m=1,b; do{ b=c.in.readUnsignedByte(); len+=(b&127)*m; m*=128; }while((b&128)!=0); byte[] d=new byte[len]; c.in.readFully(d);
      switch(h>>4){ case 1: c.q.add(new byte[]{0x20,2,0,0}); break; case 12: c.q.add(new byte[]{(byte)0xD0,0}); break; case 14: kill(c); return;
        case 8: { int i=2; while(i<len){ int l=((d[i]&255)<<8)|(d[i+1]&255); String t=new String(d,i+2,l); i+=l+3; c.subs.add(t); c.q.add(new byte[]{(byte)0x90,3,d[0],d[1],0}); for(var e:kept.entrySet()) if(match(t,e.getKey())) c.q.add(pub(e.getKey(),e.getValue())); } break; }
        case 10: { int i=2; while(i<len){ int l=((d[i]&255)<<8)|(d[i+1]&255); c.subs.remove(new String(d,i+2,l)); i+=l+2; } break; }
        case 3: { int l=((d[0]&255)<<8)|(d[1]&255); String t=new String(d,2,l); byte[] p=Arrays.copyOfRange(d,2+l,len); if((h&1)!=0){ if(p.length==0) kept.remove(t); else kept.put(t,p); } relayed+=len; synchronized(rnd){ if(loss>0&&rnd.nextDouble()<loss) break; } byte[] f=pub(t,p); for(Cl o:cls) for(String s:o.subs) if(match(s,t)){ o.q.add(f); break; } break; } } } }catch(Exception e){ kill(c); } }
}
