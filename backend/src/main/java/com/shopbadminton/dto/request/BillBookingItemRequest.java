package com.shopbadminton.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class BillBookingItemRequest {

    @NotNull(message = "Phải chọn lịch đặt sân")
    private Long maDatSan;
}