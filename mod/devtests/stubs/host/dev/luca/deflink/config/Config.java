package dev.luca.deflink.config;
public class Config { public int hostPort = 25599; static Config I = new Config(); public static java.nio.file.Path DIR;
  public static Config get(){return I;} public static java.nio.file.Path dataDir(){return DIR;} }
