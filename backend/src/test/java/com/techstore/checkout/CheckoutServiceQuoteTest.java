package com.techstore.checkout;

import com.techstore.cart.repository.CartItemRepository;
import com.techstore.cart.repository.CartRepository;
import com.techstore.checkout.dto.CheckoutRequest;
import com.techstore.checkout.service.CheckoutServiceImpl;
import com.techstore.coupon.entity.Coupon;
import com.techstore.coupon.entity.DiscountType;
import com.techstore.coupon.repository.CouponRepository;
import com.techstore.coupon.repository.CouponUsageRepository;
import com.techstore.coupon.service.CouponService;
import com.techstore.order.repository.OrderItemRepository;
import com.techstore.order.repository.OrderRepository;
import com.techstore.order.repository.PaymentRepository;
import com.techstore.product.entity.ActiveStatus;
import com.techstore.product.entity.Branch;
import com.techstore.product.entity.Inventory;
import com.techstore.product.entity.Product;
import com.techstore.product.repository.BranchRepository;
import com.techstore.product.repository.InventoryRepository;
import com.techstore.product.repository.ProductImageRepository;
import com.techstore.product.repository.ProductRepository;
import com.techstore.user.entity.User;
import com.techstore.user.entity.UserStatus;
import com.techstore.user.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CheckoutServiceQuoteTest {

    @Mock private UserRepository userRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private ProductRepository productRepository;
    @Mock private ProductImageRepository productImageRepository;
    @Mock private InventoryRepository inventoryRepository;
    @Mock private CartRepository cartRepository;
    @Mock private CartItemRepository cartItemRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private CouponRepository couponRepository;
    @Mock private CouponUsageRepository couponUsageRepository;
    @Mock private CouponService couponService;

    @Test
    @DisplayName("validateAndQuoteForVnpay chỉ gọi couponService.validate (không FOR UPDATE trong READ ONLY transaction)")
    void validateAndQuoteForVnpayUsesNonLockingCouponValidation() {
        CheckoutServiceImpl service = new CheckoutServiceImpl(
                userRepository, branchRepository, productRepository, productImageRepository,
                inventoryRepository, cartRepository, cartItemRepository, orderRepository,
                orderItemRepository, paymentRepository, couponRepository, couponUsageRepository, couponService
        );

        User user = mock(User.class);
        when(user.getStatus()).thenReturn(UserStatus.ACTIVE);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        Branch branch = mock(Branch.class);
        when(branch.getId()).thenReturn(2L);
        when(branch.getStatus()).thenReturn(ActiveStatus.ACTIVE);
        when(branchRepository.findById(2L)).thenReturn(Optional.of(branch));

        Product product = mock(Product.class);
        when(product.getId()).thenReturn(10L);
        when(product.getStatus()).thenReturn(ActiveStatus.ACTIVE);
        when(product.getPrice()).thenReturn(new BigDecimal("5000000"));
        when(productRepository.findById(10L)).thenReturn(Optional.of(product));

        Inventory inv = mock(Inventory.class);
        when(inv.getQuantity()).thenReturn(5);
        when(inventoryRepository.findByProductIdAndBranchId(10L, 2L)).thenReturn(Optional.of(inv));

        Coupon coupon = new Coupon();
        coupon.setCode("TEST");
        coupon.setDiscountType(DiscountType.FIXED_AMOUNT);
        coupon.setDiscountValue(new BigDecimal("1000000"));
        coupon.setMinOrderAmount(BigDecimal.ZERO);
        coupon.setUsageLimit(100);
        coupon.setUsedCount(0);
        coupon.setStartDate(LocalDateTime.now().minusDays(1));
        coupon.setEndDate(LocalDateTime.now().plusDays(1));
        coupon.setActive(true);
        when(couponRepository.findByCode("TEST")).thenReturn(Optional.of(coupon));
        when(couponService.calculateDiscount(coupon, new BigDecimal("5000000"))).thenReturn(new BigDecimal("1000000"));

        CheckoutRequest req = new CheckoutRequest();
        req.setSource("BUY_NOW");
        req.setProductId(10L);
        req.setQuantity(1);
        req.setBranchId(2L);
        req.setCouponCode("test");

        BigDecimal quoted = service.validateAndQuoteForVnpay(1L, req);

        assertEquals(new BigDecimal("4000000"), quoted);
        verify(couponService).validate(eq(coupon), eq(1L), eq(new BigDecimal("5000000")), any(LocalDateTime.class));
        verify(couponService, never()).validateForCheckout(any(), any(), any(), any());
    }
}
