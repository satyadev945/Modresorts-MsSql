package com.acme.modres;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.List;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.naming.InitialContext;
import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.acme.modres.mbean.IOUtils;
import com.acme.modres.mbean.reservation.DateChecker;
import com.acme.modres.mbean.reservation.ReservationCheckerData;
import com.acme.modres.mbean.reservation.Reservation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@WebServlet({ "/resorts/availability" })
public class AvailabilityCheckerServlet extends HttpServlet {
  private static final long serialVersionUID = 1L;

  private static final Logger logger = Logger.getLogger(AvailabilityCheckerServlet.class.getName());

  private static final DateTimeFormatter DATE_FORMATTER =
      DateTimeFormatter.ofPattern(Constants.DATA_FORMAT);

  private static InitialContext context;

  private ReservationCheckerData reservationCheckerData;

  private S3Client s3Client;

  private S3Client getS3Client() {
    if (s3Client == null) {
      s3Client = S3Client.create();
    }
    return s3Client;
  }

  @Override
  public void init() {
    // load reserved dates
    this.reservationCheckerData = new ReservationCheckerData(IOUtils.getReservationListFromConfig());
  }

  @Override
  public void destroy() {
    if (s3Client != null) {
      s3Client.close();
      s3Client = null;
    }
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
          Date fromDate = toUtcDate(reservation.getFromDate());
          Date toDate = toUtcDate(reservation.getToDate());
          Date selectedDate = reservationCheckerData.getSelectedDate();

          if (selectedDate.after(fromDate) && selectedDate.before(toDate)) {
            isAvailible = false;
            break;
          }
        } catch (DateTimeParseException ex) {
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

  private static Date toUtcDate(String dateStr) {
    LocalDate localDate = LocalDate.parse(dateStr, DATE_FORMATTER);
    return Date.from(localDate.atStartOfDay(ZoneOffset.UTC).toInstant());
  }

  private boolean isValidZip(byte[] zipBytes) throws IOException {
    int entryCount = 0;
    try (ZipInputStream zipInput = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
      byte[] buf = new byte[4096];
      ZipEntry entry;
      while ((entry = zipInput.getNextEntry()) != null) {
        while (zipInput.read(buf) != -1) {
          ;
        }
        entryCount++;
        zipInput.closeEntry();
      }
    }
    return entryCount == 0;
  }

  protected int exportRevervations(String selectedDateStr) {
    try {
      byte[] fileBytesToZip = IOUtils.getFileFromRelativePath("reservations.json");
      if (fileBytesToZip == null) {
        throw new FileNotFoundException("reservations.json");
      }

      String bucketName = System.getenv("S3_BUCKET_NAME");
      if (bucketName == null || bucketName.trim().isEmpty()) {
        throw new IllegalArgumentException("S3_BUCKET_NAME is not set");
      }

      ByteArrayOutputStream zipBytes = new ByteArrayOutputStream();
      try (ZipOutputStream zipOut = new ZipOutputStream(zipBytes)) {
        ZipEntry zipEntry = new ZipEntry("reservations.json");
        zipOut.putNextEntry(zipEntry);
        zipOut.write(fileBytesToZip);
        zipOut.closeEntry();
      }

      // verify zip
      if (isValidZip(zipBytes.toByteArray())) {
        PutObjectRequest putRequest = PutObjectRequest.builder()
            .bucket(bucketName)
            .key("reservations.zip")
            .contentType("application/zip")
            .build();
        getS3Client().putObject(putRequest, RequestBody.fromBytes(zipBytes.toByteArray()));
        return 0;
      }
    } catch (SdkException e) {
      // TODO Auto-generated catch block
      e.printStackTrace();
    } catch (FileNotFoundException e) {
      // TODO Auto-generated catch block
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

}
