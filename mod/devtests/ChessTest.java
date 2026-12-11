package dev.luca.deflink.team;
import java.util.*;
public class ChessTest {
  static long perft(Chess.Game g, int d){ if(d==0) return 1; long n=0; for(int mv: Chess.legal(g)){ Chess.Game c=g.copy(); Chess.apply(c,mv/64,mv%64); n+=perft(c,d-1);} return n; }
  static Chess.Game fen(String f){ Chess.Game g=new Chess.Game(); String[] p=f.split(" "); int sq=0; for(char ch: p[0].toCharArray()){ if(ch=='/') continue; if(Character.isDigit(ch)){sq+=ch-'0';continue;} int t="pnbrqk".indexOf(Character.toLowerCase(ch))+1; g.b[sq++]=Character.isUpperCase(ch)?t:-t; } g.whiteToMove=p[1].equals("w"); g.wK=p[2].contains("K"); g.wQ=p[2].contains("Q"); g.bK=p[2].contains("k"); g.bQ=p[2].contains("q"); if(!p[3].equals("-")){ int c=p[3].charAt(0)-'a', r=8-(p[3].charAt(1)-'0'); g.ep=r*8+c;} return g; }
  static void check(String name,long got,long want){ System.out.println((got==want?"PASS ":"FAIL ")+name+" got="+got+" want="+want); if(got!=want) fails++; }
  static int fails=0;
  public static void main(String[] a){
    Chess.Game g=new Chess.Game(); Chess.setup(g);
    check("start d1",perft(g,1),20); check("start d2",perft(g,2),400); check("start d3",perft(g,3),8902); check("start d4",perft(g,4),197281);
    Chess.Game k=fen("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq -");
    check("kiwipete d1",perft(k,1),48); check("kiwipete d2",perft(k,2),2039);
    Chess.Game p3=fen("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - -");
    check("pos3 d1",perft(p3,1),14); check("pos3 d2",perft(p3,2),191); check("pos3 d3",perft(p3,3),2812);
    // fools mate via move(): validation, result, notation
    Chess.newGame("x","X",true,5); Chess.Game G=Chess.game;
    int[][] mv={{53,45},{12,28},{54,38},{3,39}}; // f3 e5 g4 Qh4#
    for(int[] m: mv) Chess.move(m[0],m[1], true);
    System.out.println(G.moves+" -> "+G.result); if(!"Black wins by checkmate".equals(G.result)) fails++;
    // illegal move ignored
    Chess.newGame("x","X",true,5); Chess.move(52,20,false); check("illegal ignored", Chess.game.moves.size(),0);
    // insufficient material
    Chess.Game ins=fen("8/8/8/4k3/8/8/4K3/7N w - -"); check("insufficient", Chess.insufficient(ins)?1:0,1);
    // every bot level finds a free queen most of the time (weak ones blunder sometimes), strong ones always
    String pos="r1b1kbnr/pppp1ppp/2n5/4p3/3qP3/5N2/PPPP1PPP/RNBQKB1R w KQkq -";
    for (int elo : new int[]{400,800,1200,1600,2000}) {
      int found=0; long worst=0;
      int tries = elo>=1600 ? 3 : 20;
      for (int i=0;i<tries;i++) {
        Chess.Game gq=fen(pos);
        long t=System.nanoTime(); int bm=Chess.think(gq, elo); worst=Math.max(worst,(System.nanoTime()-t)/1000000);
        if (bm==45*64+35) found++;
      }
      System.out.println("bot "+elo+": took the queen "+found+"/"+tries+", slowest "+worst+"ms");
      if (elo>=1200 && found<tries*0.85) { System.out.println("FAIL bot "+elo+" too weak"); fails++; }
      if (worst>2500) { System.out.println("FAIL bot "+elo+" too slow"); fails++; }
    }
    // premove plays as soon as it's legal
    Chess.newGame("x","X",true,5); Chess.Game pg=Chess.game;
    Chess.move(52,36,true);          // e4 (pretend we sent it)
    pg.preFrom=62; pg.preTo=45;      // premove Nf3
    Chess.move(12,28,false);         // opponent e5
    check("premove played", pg.moves.size(), 3);
    check("history kept", pg.history.size(), 4);
    System.exit(fails==0?0:1);
  }
}
