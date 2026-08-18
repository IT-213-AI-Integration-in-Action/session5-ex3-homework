package com.rhotels.booking;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public record RoomCheckRequest(
        String checkIn,
        String checkOut,
        String roomType
) {

    private static final Pattern DATE_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE;

    public List<String> validate() {
        List<String> errors = new ArrayList<>();

        if (isNullOrBlank(checkIn)) {
            errors.add("Thiếu ngày nhận phòng (checkIn)");
        } else if (!isValidDate(checkIn)) {
            errors.add("checkIn không đúng định dạng yyyy-MM-dd hoặc ngày không hợp lệ");
        }

        if (isNullOrBlank(checkOut)) {
            errors.add("Thiếu ngày trả phòng (checkOut)");
        } else if (!isValidDate(checkOut)) {
            errors.add("checkOut không đúng định dạng yyyy-MM-dd hoặc ngày không hợp lệ");
        }

        if (isNullOrBlank(roomType)) {
            errors.add("Thiếu loại phòng (roomType)");
        }

        return errors;
    }

    public LocalDate getCheckInDate() {
        return LocalDate.parse(checkIn, DATE_FORMATTER);
    }

    public LocalDate getCheckOutDate() {
        return LocalDate.parse(checkOut, DATE_FORMATTER);
    }

    private static boolean isNullOrBlank(String value) {
        return value == null || value.isBlank();
    }

    private static boolean isValidDate(String date) {
        if (date == null || !DATE_PATTERN.matcher(date).matches()) {
            return false;
        }
        try {
            LocalDate.parse(date, DATE_FORMATTER);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
