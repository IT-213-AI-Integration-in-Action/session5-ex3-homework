# BÀI 3: Đọc hiểu & Dò lỗi – Lập trình phòng thủ chống ảo tưởng tham số

## Khung làm bài

> Mã nguồn đầy đủ sau refactor được lưu tại thư mục `src/`:
> - `src/main/java/com/rhotels/booking/RoomCheckRequest.java`
> - `src/main/java/com/rhotels/booking/RoomCheckResponse.java`
> - `src/main/java/com/rhotels/booking/BookingService.java`

---

### 1. Phân tích các lỗi logic và điểm yếu của mã nguồn gốc

Mã nguồn gốc phạm phải cả 3 lớp lỗi được nêu trong đề bài:

**a) Lỗi NullPointerException (NPE)**
- Các tham số `checkIn`, `checkOut`, `roomType` là `String` thô và được sử dụng trực tiếp mà
  **không có bất kỳ kiểm tra null/blank nào**.
- Nếu LLM không trích xuất được `checkOut` (khách chưa nói), Spring AI có thể bind `null` vào
  tham số, và ngay lập tức:
  - `LocalDate.parse(checkIn)` / `LocalDate.parse(checkOut)` ném NPE khi `checkIn`/`checkOut == null`.
  - `"Deluxe".equalsIgnoreCase(roomType)` — mặc dù `equalsIgnoreCase` được gọi trên literal
    `"Deluxe"` nên bản thân nó **không** ném NPE, nhưng `roomType` null vẫn khiến logic sai
    (mọi loại phòng đều bị coi là "không phải Deluxe" → trả "Hết phòng" sai nghiệp vụ).
- NPE lan lên tầng Spring AI engine → crash luồng → HTTP 500.

**b) Lỗi DateTimeParseException**
- `LocalDate.parse()` mặc định yêu cầu chuẩn ISO `yyyy-MM-dd`. Khi LLM bị ảo tưởng tham số
  truyền `"15-07-2026"` (ngày-tháng-năm) hoặc `"15/07/2026"`, `parse()` ném
  `DateTimeParseException` — là `RuntimeException` → không được xử lý → sập API.

**c) Lỗi nghiệp vụ ngắt quãng hội thoại**
- `throw new IllegalArgumentException("Ngày nhận phòng không thể sau ngày trả phòng.")` ném
  Exception **ra khỏi tầng thực thi Tool**. Trong Spring AI, một Tool callback ném exception
  sẽ làm gián đoạn vòng lặp tool-calling của LLM: AI không nhận được phản hồi dạng dữ liệu
  để tiếp tục hỏi lại khách, mà toàn bộ request fail → HTTP 500.
- Đúng triết lý Function Calling: **tool phải "nói chuyện" với LLM bằng dữ liệu (data), không
  bằng ngoại lệ (exception)**. Exception chỉ nên dành cho lỗi hệ thống bất khả kháng, còn lỗi
  dữ liệu/nghiệp vụ phải là một giá trị trả về bình thường.

**d) Điểm yếu về JSON Schema**
- 3 tham số `String` riêng lẻ sinh ra JSON Schema rời rạc, thiếu ràng buộc ngữ nghĩa (mô tả,
  định dạng, ví dụ cho từng trường). JSON Schema càng mơ hồ thì LLM càng dễ "ảo tưởng tham số".

---

### 2. Giải trình giải pháp validate dữ liệu phòng thủ

Giải pháp refactor dựa trên nguyên tắc **Defensive Programming** và **Fail Gracefully**
(thất bại an toàn), cụ thể gồm 4 lớp bảo vệ:

**Lớp 1 – Đóng gói bằng Java Record để siết chặt JSON Schema**
- Đổi 3 tham số `String` thô thành 1 record `RoomCheckRequest(String checkIn, String checkOut,
  String roomType)`. Spring AI sẽ dựa trên record sinh ra JSON Schema có cấu trúc object với
  mô tả/kiểu rõ ràng cho từng trường, giảm tối đa khả năng LLM truyền thiếu hoặc sai tham số.

**Lớp 2 – Đóng gói đầu ra chuẩn hóa**
- `RoomCheckResponse(boolean isSuccess, boolean isAvailable, BigDecimal pricePerNight,
  String message)`:
  - `isSuccess = false` → báo tool thất bại do dữ liệu không hợp lệ, kèm `message` mô tả lỗi.
  - `isSuccess = true` → trả `isAvailable`, `pricePerNight`, `message`.
  - Dùng `BigDecimal` cho tiền tệ thay vì `double` để tránh sai số dấu phẩy động.

**Lớp 3 – Validate nhiều tầng trước khi parse**
- **Null/Blank:** kiểm tra từng trường trước khi sử dụng (`isNullOrBlank`).
- **Regex định dạng:** `^\\d{4}-\\d{2}-\\d{2}$` chặn các chuỗi như `"15-07-2026"` ngay từ
  đầu, chỉ cho phép dạng `yyyy-MM-dd`.
- **Tính hợp lệ lịch:** sau khi khớp Regex vẫn phải thử `LocalDate.parse` trong `try/catch` để
  chặn các ngày không tồn tại như `2026-13-40` (Regex không thể bắt được lỗi này).
- **Logic nghiệp vụ:** so sánh `start.isAfter(end)` → nhận phòng phải trước trả phòng.

**Lớp 4 – Không ném Exception, trả Response lỗi**
- Mọi lỗi dữ liệu được gom thành danh sách lỗi rồi trả `RoomCheckResponse.failure(...)`.
- AI nhận được message lỗi dạng văn bản tự nhiên → **tự hỏi lại khách** để đính chính
  thông tin, hội thoại không bị ngắt, backend không bao giờ crash vì dữ liệu đầu vào.

---

### 3. Mã nguồn Java sau khi refactor thành công

**`RoomCheckRequest.java`**

```java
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
```

**`RoomCheckResponse.java`**

```java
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
```

**`BookingService.java`**

```java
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
```

**So sánh hành vi trước – sau refactor:**

| Tình huống | Mã gốc | Mã refactor |
|---|---|---|
| Khách thiếu `checkOut` (LLM truyền null) | NPE → HTTP 500 | `isSuccess=false` + "Thiếu ngày trả phòng" → AI hỏi lại |
| `"15-07-2026"` (sai định dạng) | DateTimeParseException → HTTP 500 | Regex chặn → `isSuccess=false` → AI hỏi lại |
| `"2026-13-40"` (ngày không tồn tại) | DateTimeParseException → HTTP 500 | Regex khớp nhưng `LocalDate.parse` trong try/catch chặn |
| checkIn > checkOut | IllegalArgumentException → ngắt hội thoại | `isSuccess=false` + message → AI xin đính chính |
| `roomType` null | Sai logic "Hết phòng" âm thầm | `isSuccess=false` + "Thiếu loại phòng" |

**Kết luận:** Refactor đã chuyển toàn bộ lỗi dữ liệu từ "exception crash" sang "giá trị trả về
mang cờ lỗi", giúp Spring AI Engine không bao giờ bị đứt luồng, AI tự đọc `message` để phản hồi
và hỏi lại khách hàng — đúng chuẩn Defensive Programming cho Agentic System.