package com.shopbadminton.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class BillRequest {

    @NotNull(message = "Phải chọn khách hàng")
    private Long maKhachHang;

    private List<@Valid BillProductItemRequest> danhSachSanPham;
    private List<@Valid BillBookingItemRequest> danhSachDatSan;
}