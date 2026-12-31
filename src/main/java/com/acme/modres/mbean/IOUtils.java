package com.acme.modres.mbean;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

import com.acme.modres.mbean.reservation.ReservationList;
import com.google.gson.Gson;

public final class IOUtils {

  public static byte[] getFileFromRelativePath(String path) {
    InputStream initialStream = null;
    try {
      initialStream = IOUtils.class.getClassLoader().getResourceAsStream(path);
      if (initialStream == null) {
        throw new FileNotFoundException("File not found: " + path);
      }
      ByteArrayOutputStream outBuffer = new ByteArrayOutputStream();
      byte[] buffer = new byte[4096];
      int bytesRead;
      while ((bytesRead = initialStream.read(buffer)) != -1) {
        outBuffer.write(buffer, 0, bytesRead);
      }
      return outBuffer.toByteArray();
    } catch (Exception e) {
      e.printStackTrace();
      return null;
    } finally {
      if (initialStream != null) {
        try {
          initialStream.close();
        } catch (IOException e) {
        }
      }
    }
  }

  public static OpMetadataList getOpListFromConfig() {
    byte[] buffer = getFileFromRelativePath("ops.json");
    try {
      if (buffer == null) {
        return null;
      }
      OpMetadataList opList = new OpMetadataList(); // empty default
      opList = (OpMetadataList) new Gson().fromJson(new String(buffer, "UTF-8"), OpMetadataList.class);
      return opList;
    } catch (Exception e) {
      e.printStackTrace();
      return null;
    }
  }

  public static ReservationList getReservationListFromConfig() {
    byte[] buffer = getFileFromRelativePath("reservations.json");
    try {
      if (buffer == null) {
        return null;
      }
      ReservationList reservationList = new ReservationList(); // empty default
      reservationList = (ReservationList) new Gson().fromJson(new String(buffer, "UTF-8"), ReservationList.class);
      return reservationList;
    } catch (Exception e) {
      e.printStackTrace();
      return null;
    }
  }

}
