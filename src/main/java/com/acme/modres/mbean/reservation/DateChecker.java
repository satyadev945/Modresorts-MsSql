package com.acme.modres.mbean.reservation;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.List;

import com.acme.modres.Constants;

public class DateChecker implements Runnable {
  private static final DateTimeFormatter DATE_FORMATTER =
      DateTimeFormatter.ofPattern(Constants.DATA_FORMAT);

  ReservationCheckerData data;
  List<Reservation> reservations;

  public DateChecker(ReservationCheckerData data) {
    this.data = data;
    this.reservations = data.getReservationList().getReservations();
  }

  public void run() {
    for (int i = 0; i < reservations.size(); i++) {
      Reservation reservation = reservations.get(i);
      Date selectedDate = data.getSelectedDate();

      try {
        Date fromDate = toUtcDate(reservation.getFromDate());
        Date toDate = toUtcDate(reservation.getToDate());
        if (selectedDate.after(fromDate) && selectedDate.before(toDate)) {
          data.setAvailablility(false);
          break;
        }
      } catch (DateTimeParseException ex) {
        ex.printStackTrace();
      }
    }
    data.setAvailablility(true);
  }

  private static Date toUtcDate(String dateStr) {
    LocalDate localDate = LocalDate.parse(dateStr, DATE_FORMATTER);
    return Date.from(localDate.atStartOfDay(ZoneOffset.UTC).toInstant());
  }
}
