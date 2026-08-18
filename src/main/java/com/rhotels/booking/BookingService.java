package com.rhotels.booking;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Service
public class BookingService {

    @Tool(description = "Kiểm tra trạng thái còn phòng trống của khách sạn dựa trên ngày nhận phòng " +
            "(checkIn, định dạng yyyy-MM-dd), ngày trả phòng (checkOut, định dạng yyyy-MM-dd) và loại phòng " +
            "(roomType, ví dụ: Deluxe, Standard). Trả về trạng thái thành công, kết quả sẵn có và đơn giá mỗi đêm.")
    public RoomCheckResponse getRoomAvailability(RoomCheckRequest request) {

        List<String> errors = request.validate();
        if (!errors.isEmpty()) {
            return RoomCheckResponse.failure(String.join("; ", errors));
        }

        LocalDate start = request.getCheckInDate();
        LocalDate end = request.getCheckOutDate();

        if (start.isAfter(end)) {
            return RoomCheckResponse.failure("Ngày nhận phòng không thể sau ngày trả phòng.");
        }

        boolean isAvailable = "Deluxe".equalsIgnoreCase(request.roomType().trim());
        BigDecimal pricePerNight = BigDecimal.valueOf(isAvailable ? 1200000 : 800000);

        String message = isAvailable ? "Còn phòng trống" : "Hết phòng";
        return RoomCheckResponse.success(isAvailable, pricePerNight, message);
    }
}