package com.rhotels.booking;

import java.math.BigDecimal;

public record RoomCheckResponse(
        boolean isSuccess,
        boolean isAvailable,
        BigDecimal pricePerNight,
        String message
) {

    public static RoomCheckResponse failure(String message) {
        return new RoomCheckResponse(false, false, null, message);
    }

    public static RoomCheckResponse success(boolean isAvailable, BigDecimal pricePerNight, String message) {
        return new RoomCheckResponse(true, isAvailable, pricePerNight, message);
    }
}
