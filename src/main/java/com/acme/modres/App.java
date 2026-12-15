package com.acme.modres;

import java.io.File;

import org.apache.catalina.Context;
import org.apache.catalina.Wrapper;
import org.apache.catalina.startup.Tomcat;

/**
 * Entry point for the executable jar. Starts an embedded Tomcat that serves the
 * project's WebContent web application (same servlets, filters, JSPs and static
 * pages as the former WAR) at the same context path and port.
 */
public class App {

  private static final String DEFAULT_CONTEXT_PATH = "/resorts";
  private static final int DEFAULT_PORT = 9080;

  public static void main(String[] args) throws Exception {
    int port = Integer.parseInt(System.getenv("PORT") != null ? System.getenv("PORT") : String.valueOf(DEFAULT_PORT));

    Tomcat tomcat = new Tomcat();
    tomcat.setPort(port);
    tomcat.setBaseDir(new File(".").getAbsolutePath());

    // Serve the existing WebContent directory with the usual default wiring
    // (welcome files, session config, default servlet and JSP processing) plus
    // the WEB-INF/web.xml that ships with this web app.
    Context context = tomcat.addWebapp(DEFAULT_CONTEXT_PATH, new File("WebContent").getAbsolutePath());

    // The annotation-only servlet stays registered (same URL as its @WebServlet mapping).
    Wrapper logout = Tomcat.addServlet(context, "LogoutServlet", new LogoutServlet());
    context.addServletMappingDecoded("/logout", "LogoutServlet");

    tomcat.start();
    tomcat.getServer().await();
  }
}
