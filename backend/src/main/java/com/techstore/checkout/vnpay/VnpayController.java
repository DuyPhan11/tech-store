package com.techstore.checkout.vnpay;

import com.techstore.checkout.dto.CheckoutRequest;
import com.techstore.checkout.dto.CheckoutResponse;
import com.techstore.common.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/payments/vnpay")
@PreAuthorize("hasRole('CUSTOMER')")
public class VnpayController {

    private final VnpayService vnpayService;

    public VnpayController(VnpayService vnpayService) {
        this.vnpayService = vnpayService;
    }

    @PostMapping("/create")
    public ResponseEntity<VnpayCreateResponse> create(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @Valid @RequestBody CheckoutRequest request,
            HttpServletRequest httpRequest) {
        String clientIp = extractClientIp(httpRequest);
        return ResponseEntity.ok(vnpayService.createPaymentUrl(currentUser.getId(), request, clientIp));
    }

    @PostMapping("/confirm")
    public ResponseEntity<CheckoutResponse> confirm(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @RequestBody Map<String, String> vnpParams) {
        return ResponseEntity.ok(vnpayService.confirmPayment(currentUser.getId(), vnpParams));
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String addr = request.getRemoteAddr();
        if ("0:0:0:0:0:0:0:1".equals(addr) || "::1".equals(addr)) {
            return "127.0.0.1";
        }
        return addr != null ? addr : "127.0.0.1";
    }
}
