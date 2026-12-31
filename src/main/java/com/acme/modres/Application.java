package com.acme.modres;

import java.io.File;

import org.apache.catalina.startup.Tomcat;

public class Application {

  public static void main(String[] args) throws Exception {
    Tomcat tomcat = new Tomcat();

    String portStr = System.getenv("PORT");
    int port = 8080;
    if (portStr != null && !portStr.trim().isEmpty()) {
      port = Integer.parseInt(portStr.trim());
    }
    tomcat.setPort(port);

    File webappDir = new File("WebContent").getAbsoluteFile();
    tomcat.setBaseDir(new File(".").getAbsolutePath());
    tomcat.addContext("", webappDir.getAbsolutePath());

    tomcat.getConnector();
    tomcat.start();

    System.out.println("ModResorts listening on port " + port);
    tomcat.getServer().await();
  }
}
