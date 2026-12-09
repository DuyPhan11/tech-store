package com.techstore.checkout.momo;

import com.techstore.checkout.dto.CheckoutRequest;
import com.techstore.checkout.dto.CheckoutResponse;
import com.techstore.common.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/payments/momo")
@PreAuthorize("hasRole('CUSTOMER')")
public class MomoController {

    private final MomoService momoService;

    public MomoController(MomoService momoService) {
        this.momoService = momoService;
    }

    @PostMapping("/create")
    public ResponseEntity<MomoCreateResponse> create(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @Valid @RequestBody CheckoutRequest request) {
        return ResponseEntity.ok(momoService.createPayment(currentUser.getId(), request));
    }

    @PostMapping("/confirm")
    public ResponseEntity<CheckoutResponse> confirm(
            @AuthenticationPrincipal UserPrincipal currentUser,
            @RequestBody Map<String, String> momoParams) {
        return ResponseEntity.ok(momoService.confirmPayment(currentUser.getId(), momoParams));
    }
}
