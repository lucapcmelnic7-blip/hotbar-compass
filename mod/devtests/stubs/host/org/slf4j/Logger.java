package org.slf4j;
public class Logger {
  public void info(String f, Object... a){ System.out.println("INFO "+f+" "+java.util.Arrays.toString(a)); }
  public void warn(String f, Object... a){ System.out.println("WARN "+f+" "+java.util.Arrays.toString(a)); }
  public void debug(String f, Object... a){}
  public void error(String f, Object... a){ System.out.println("ERROR "+f+" "+java.util.Arrays.toString(a)); }
}
