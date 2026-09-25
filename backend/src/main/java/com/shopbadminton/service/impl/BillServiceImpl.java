package com.shopbadminton.service.impl;

import com.shopbadminton.dto.request.BillBookingItemRequest;
import com.shopbadminton.dto.request.BillProductItemRequest;
import com.shopbadminton.dto.request.BillRequest;
import com.shopbadminton.dto.response.BillResponse;
import com.shopbadminton.entity.*;
import com.shopbadminton.exception.ResourceNotFoundException;
import com.shopbadminton.repository.*;
import com.shopbadminton.service.BillService;
import com.shopbadminton.service.InventoryService;
import com.shopbadminton.exception.BadRequestException;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class BillServiceImpl implements BillService {

    private final BillRepository billRepository;
    private final BillDetailRepository billDetailRepository;
    private final CustomerRepository customerRepository;
    private final EmployeeRepository employeeRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final InventoryService inventoryService;
    private final CourtBookingRepository courtBookingRepository; 

    public BillServiceImpl(BillRepository billRepository, BillDetailRepository billDetailRepository,
                            CustomerRepository customerRepository, EmployeeRepository employeeRepository,
                            ProductRepository productRepository, UserRepository userRepository,
                            InventoryService inventoryService, CourtBookingRepository courtBookingRepository) {
        this.billRepository = billRepository;
        this.billDetailRepository = billDetailRepository;
        this.customerRepository = customerRepository;
        this.employeeRepository = employeeRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.inventoryService = inventoryService;
        this.courtBookingRepository = courtBookingRepository;
    }

    @Override
    public Page<BillResponse> layDanhSach(Pageable pageable) {
        return billRepository.findAllByOrderByNgayTaoDesc(pageable).map(this::toResponse);
    }

    @Override
    public BillResponse layChiTiet(Long id) {
        Bill hoaDon = billRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hóa đơn"));
        return toResponse(hoaDon);
    }

    @Override
    @Transactional
    public BillResponse taoHoaDon(BillRequest request, String tenDangNhapNguoiTao) {
        boolean coSanPham = request.getDanhSachSanPham() != null && !request.getDanhSachSanPham().isEmpty();
        boolean coDatSan = request.getDanhSachDatSan() != null && !request.getDanhSachDatSan().isEmpty();

        if (!coSanPham && !coDatSan) {
            throw new BadRequestException("Hóa đơn phải có ít nhất 1 sản phẩm hoặc 1 lịch đặt sân");
        }

        Customer khachHang = customerRepository.findById(request.getMaKhachHang())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khách hàng"));

        User nguoiDung = userRepository.findByTenDangNhap(tenDangNhapNguoiTao)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản"));

        Employee nhanVien = employeeRepository.findByNguoiDung_MaNguoiDung(nguoiDung.getMaNguoiDung())
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản không phải nhân viên"));

        Bill hoaDon = Bill.builder()
                .khachHang(khachHang)
                .nhanVien(nhanVien)
                .trangThai("UNPAID")
                .build();
        billRepository.save(hoaDon);

        BigDecimal tongTien = BigDecimal.ZERO;

        // xử ký dòng sản phẩm
        if (coSanPham) {
            for (BillProductItemRequest item : request.getDanhSachSanPham()) {
                Product sanPham = productRepository.findById(item.getMaSanPham())
                        .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy sản phẩm: " + item.getMaSanPham()));

                BigDecimal thanhTien = sanPham.getGia().multiply(BigDecimal.valueOf(item.getSoLuong()));

                BillDetail chiTiet = BillDetail.builder()
                        .hoaDon(hoaDon)
                        .sanPham(sanPham)
                        .soLuong(item.getSoLuong())
                        .donGia(sanPham.getGia())
                        .thanhTien(thanhTien)
                        .build();
                billDetailRepository.save(chiTiet);

                tongTien = tongTien.add(thanhTien);
                inventoryService.truKho(sanPham.getMaSanPham(), item.getSoLuong());
            }
        }

        // Xu ly dong dat san
        if (coDatSan) {
            for (BillBookingItemRequest item : request.getDanhSachDatSan()) {
                CourtBooking datSan = courtBookingRepository.findByMaDatSanAndTrangThai(item.getMaDatSan(), "CONFIRMED")
                        .orElseThrow(() -> new ResourceNotFoundException(
                                "Không tìm thấy lịch đặt sân đã xác nhận: " + item.getMaDatSan()));

                long soPhut = java.time.Duration.between(datSan.getGioBatDau(), datSan.getGioKetThuc()).toMinutes();
                BigDecimal soGio = BigDecimal.valueOf(soPhut).divide(BigDecimal.valueOf(60));
                BigDecimal donGia = datSan.getSan().getGiaTheoGio();
                BigDecimal thanhTien = donGia.multiply(soGio);

                BillDetail chiTiet = BillDetail.builder()
                        .hoaDon(hoaDon)
                        .datSan(datSan)
                        .soLuong(1)
                        .donGia(donGia)
                        .thanhTien(thanhTien)
                        .build();
                billDetailRepository.save(chiTiet);

                tongTien = tongTien.add(thanhTien);
            }
        }

        hoaDon.setTongTien(tongTien);
        billRepository.save(hoaDon);

        return toResponse(hoaDon);
    }

    private BillResponse toResponse(Bill hoaDon) {
        List<BillDetail> danhSachChiTiet = billDetailRepository.findByHoaDon_MaHoaDon(hoaDon.getMaHoaDon());

        List<BillResponse.ChiTietItem> chiTietItems = danhSachChiTiet.stream()
                .map(ct -> {
                    if (ct.getSanPham() != null) {
                        return BillResponse.ChiTietItem.builder()
                                .loai("SAN_PHAM")
                                .tenMuc(ct.getSanPham().getTenSanPham())
                                .soLuong(ct.getSoLuong())
                                .donGia(ct.getDonGia())
                                .thanhTien(ct.getThanhTien())
                                .build();
                    } else {
                        return BillResponse.ChiTietItem.builder()
                                .loai("DAT_SAN")
                                .tenMuc(ct.getDatSan().getSan().getTenSan() + " - " + ct.getDatSan().getNgayDat())
                                .soLuong(1)
                                .donGia(ct.getDonGia())
                                .thanhTien(ct.getThanhTien())
                                .build();
                    }
                })
                .collect(Collectors.toList());

        return BillResponse.builder()
                .maHoaDon(hoaDon.getMaHoaDon())
                .tenKhachHang(hoaDon.getKhachHang().getHoTen())
                .tenNhanVien(hoaDon.getNhanVien().getHoTen())
                .tongTien(hoaDon.getTongTien())
                .trangThai(hoaDon.getTrangThai())
                .ngayTao(hoaDon.getNgayTao())
                .chiTiet(chiTietItems)
                .build();
    }
}