package com.acme.modres;

import java.io.File;

import org.apache.catalina.startup.Tomcat;

public class Main {

  public static void main(String[] args) throws Exception {
    String webappDir = "WebContent";
    String port = System.getenv().getOrDefault("PORT", "8080");

    Tomcat tomcat = new Tomcat();
    tomcat.setPort(Integer.parseInt(port));

    File docBase = new File(webappDir);
    if (!docBase.exists()) {
      docBase = new File(System.getProperty("user.dir"), webappDir);
    }
    tomcat.addWebapp("", docBase.getAbsolutePath());

    tomcat.start();
    tomcat.getServer().await();
  }
}
