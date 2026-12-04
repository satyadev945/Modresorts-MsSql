package com.acme.modres;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import javax.naming.InitialContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.acme.modres.mbean.IOUtils;
import com.acme.modres.mbean.reservation.DateChecker;
import com.acme.modres.mbean.reservation.ReservationCheckerData;
import com.acme.modres.mbean.reservation.Reservation;

@WebServlet({ "/resorts/availability" })
public class AvailabilityCheckerServlet extends HttpServlet {
  private static final long serialVersionUID = 1L;

  private static final Logger logger = Logger.getLogger(AvailabilityCheckerServlet.class.getName());

  private static InitialContext context;

  private ReservationCheckerData reservationCheckerData;

  @Override
  public void init() {
    // load reserved dates
    this.reservationCheckerData = new ReservationCheckerData(IOUtils.getReservationListFromConfig());
  }

  @Override
  protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {

    String methodName = "doGet";
    logger.entering(AvailabilityCheckerServlet.class.getName(), methodName);
    int statusCode = 200;

    String selectedDateStr = request.getParameter("date");
    boolean parsedDate = reservationCheckerData.setSelectedDate(selectedDateStr);
    if (!parsedDate || reservationCheckerData.getReservationList() == null) {
      statusCode = 500;
      reservationCheckerData.setAvailablility(false);
    } else {
      List<Reservation> reservations = reservationCheckerData.getReservationList().getReservations();
      boolean isAvailible = true;

      for (Reservation reservation : reservations) {
        try {
          Date fromDate = new SimpleDateFormat(Constants.DATA_FORMAT).parse(reservation.getFromDate());
          Date toDate = new SimpleDateFormat(Constants.DATA_FORMAT).parse(reservation.getToDate());
          Date selectedDate = reservationCheckerData.getSelectedDate();

          if (selectedDate.after(fromDate) && selectedDate.before(toDate)) {
            isAvailible = false;
            break;
          }
        } catch (ParseException ex) {
          ex.printStackTrace();
        }
      }

      reservationCheckerData.setAvailablility(isAvailible);

      // Adjust the status code based on availability
      if (!isAvailible) {
        statusCode = 201;
      }
    }

    // Send the response
    PrintWriter out = response.getWriter();
    response.setContentType("application/json");
    response.setCharacterEncoding("UTF-8");
    out.print("{\"availability\": \"" + String.valueOf(reservationCheckerData.isAvailible()) + "\"}");
    response.setStatus(statusCode);
  }

  /**
   * Returns the weather information for a given city
   */
  protected void doPost(HttpServletRequest request, HttpServletResponse response)
      throws ServletException, IOException {

    doGet(request, response);
  }

  protected int exportRevervations(String selectedDateStr) {
    String blobName = selectedDateStr + "/reservations.zip";
    byte[] zipBytes = null;

    try {
      // Read reservations.json from classpath directly (no local file)
      InputStream resourceStream = getClass().getClassLoader().getResourceAsStream("reservations.json");
      if (resourceStream == null) {
        return -1;
      }

      ByteArrayOutputStream byteStream = new ByteArrayOutputStream();
      try (ZipOutputStream zipOut = new ZipOutputStream(byteStream);
           InputStream fis = resourceStream) {
        ZipEntry zipEntry = new ZipEntry("reservations.json");
        zipOut.putNextEntry(zipEntry);

        byte[] bytes = new byte[1024]; // byte[] maps to PostgreSQL BYTEA (setBytes/getBytes)
        int length;
        while ((length = fis.read(bytes)) >= 0) {
          zipOut.write(bytes, 0, length);
        }
        zipOut.closeEntry();
      }
      zipBytes = byteStream.toByteArray();

      // verify zip in memory (no local file)
      boolean valid = false;
      try (ZipInputStream zis = new ZipInputStream(new java.io.ByteArrayInputStream(zipBytes))) {
        valid = zis.getNextEntry() != null;
      }

      if (valid) {
        // upload to Azure Blob Storage
        uploadToBlobStorage(blobName, zipBytes);
        return 0;
      }
    } catch (com.azure.core.exception.AzureException e) {
      e.printStackTrace();
    } catch (IOException e) {
      // TODO Auto-generated catch block
      e.printStackTrace();
    } catch (Throwable e) {
      // TODO Auto-generated catch block
      e.printStackTrace();
    }
    return -1;
  }

  private void uploadToBlobStorage(String blobName, byte[] data) throws IOException {
    String storageEndpoint = System.getenv("AZURE_STORAGE_ENDPOINT");
    String containerName = System.getenv().getOrDefault("AZURE_STORAGE_CONTAINER", "resorts");
    if (storageEndpoint == null || storageEndpoint.trim().isEmpty()) {
      throw new IOException("AZURE_STORAGE_ENDPOINT is not set");
    }
    try {
      com.azure.storage.blob.BlobContainerClient containerClient = new com.azure.storage.blob.BlobServiceClientBuilder()
          .endpoint(storageEndpoint)
          .credential(new com.azure.identity.DefaultAzureCredentialBuilder().build())
          .buildClient()
          .getBlobContainerClient(containerName);
      if (!containerClient.exists()) {
        containerClient.create();
      }
      com.azure.storage.blob.BlobClient blobClient = containerClient.getBlobClient(blobName);
      blobClient.upload(new java.io.ByteArrayInputStream(data), data.length, true);
    } catch (com.azure.core.exception.AzureException e) {
      throw new IOException("Failed to upload to Azure Blob Storage", e);
    }
  }

}