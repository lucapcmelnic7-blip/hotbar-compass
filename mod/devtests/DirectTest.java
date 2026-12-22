package dev.luca.deflink.net;
import com.google.gson.*; import java.util.*; import java.util.concurrent.*; import dev.luca.deflink.config.Config;
public class DirectTest {
  public static void main(String[] a) throws Exception { System.setProperty("deflink.nostun","1"); Config.DIR=java.nio.file.Files.createTempDirectory("dl"); int fails=0;
    for(double loss:new double[]{0,0.02,0.10}){ String A="0a".repeat(16),B="0b".repeat(16); Direct[] d=new Direct[2]; LinkedBlockingQueue<byte[]> got=new LinkedBlockingQueue<>(); ExecutorService ex=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r);t.setDaemon(true);return t;});
      d[0]=new Direct(A,(u,m)->ex.execute(()->d[1].signalled(A,m,true)),(u,k,m)->{}); d[1]=new Direct(B,(u,m)->ex.execute(()->d[0].signalled(B,m,true)),(u,k,m)->got.add(m)); Random r=new Random(3); java.util.function.Predicate<byte[]> dr=b->{ synchronized(r){ return r.nextDouble()<loss; } }; d[0].dropTest=dr; d[1].dropTest=dr;
      long t0=System.currentTimeMillis(); d[0].open(B); while(!d[0].up(B)||!d[1].up(A)){ Thread.sleep(5); if(System.currentTimeMillis()-t0>9000){ System.out.println("FAIL no line"); System.exit(1);} } long tu=System.currentTimeMillis()-t0;
      List<byte[]> sent=new ArrayList<>(); long bytes=0; t0=System.currentTimeMillis(); for(int i=0;i<300;i++){ byte[] m=new byte[i%50==0?300_000:20_000+r.nextInt(30_000)]; r.nextBytes(m); sent.add(m); bytes+=m.length; d[0].send(B,5,m,m.length); } boolean ok=true; for(byte[] m:sent){ byte[] g=got.poll(20,TimeUnit.SECONDS); if(!Arrays.equals(m,g)){ ok=false; break; } } double s=(System.currentTimeMillis()-t0)/1000.0;
      System.out.printf("%s loss %.0f%%: line in %d ms, 300 messages (%.1f MB) whole and in order in %.1f s = %.1f MB/s, ping %d%n",ok?"PASS":"FAIL",loss*100,tu,bytes/1e6,s,bytes/1e6/s,d[0].ping(B)); if(!ok) fails++; d[0].close(); Thread.sleep(200); boolean bye=!d[1].up(A); System.out.println((bye?"PASS":"FAIL")+" other side knows it closed"); d[1].close(); }
    System.exit(fails); }
}
