package com.techstore.chat;

import com.techstore.chat.dto.ChatMessageDto;
import com.techstore.chat.dto.ChatProductSuggestion;
import com.techstore.chat.dto.ChatRequest;
import com.techstore.chat.dto.ChatResponse;
import com.techstore.coupon.entity.Coupon;
import com.techstore.coupon.entity.DiscountType;
import com.techstore.coupon.repository.CouponRepository;
import com.techstore.product.entity.ActiveStatus;
import com.techstore.product.entity.Branch;
import com.techstore.product.entity.Inventory;
import com.techstore.product.entity.Product;
import com.techstore.product.entity.ProductImage;
import com.techstore.product.repository.BranchRepository;
import com.techstore.product.repository.InventoryRepository;
import com.techstore.product.repository.ProductImageRepository;
import com.techstore.product.repository.ProductRepository;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ChatServiceImpl implements ChatService {

    private static final int MAX_PRODUCTS_IN_CONTEXT = 8;
    private static final int MAX_SUGGESTED_CARDS = 4;
    private static final int MAX_HISTORY_MESSAGES = 6;
    private static final int MAX_REQUESTS_PER_MINUTE = 20;

    private static final Pattern MILLION_PRICE_PATTERN = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(?:triệu|trieu|tr|m)\\b");
    private static final Set<String> STOPWORDS = Set.of(
            "mình", "minh", "bạn", "ban", "tôi", "toi", "em", "anh", "chị", "chi", "shop", "cửa", "hàng",
            "tech", "store", "cần", "can", "muốn", "muon", "mua", "tư", "vấn", "tu", "van", "gợi", "ý",
            "cho", "với", "voi", "của", "cua", "có", "co", "nào", "nao", "không", "khong", "dưới", "duoi",
            "trên", "tren", "tầm", "tam", "khoảng", "khoang", "giá", "gia", "bao", "nhiêu", "nhieu",
            "sản", "phẩm", "san", "pham", "mẫu", "mau", "tốt", "tot", "nhất", "nhat", "nên", "nen",
            "triệu", "trieu", "tr", "đồng", "dong", "vnd", "giúp", "giup", "về", "ve", "là", "la", "ở", "o"
    );

    private final ProductRepository productRepository;
    private final ProductImageRepository productImageRepository;
    private final InventoryRepository inventoryRepository;
    private final BranchRepository branchRepository;
    private final CouponRepository couponRepository;
    private final GeminiClient geminiClient;

    private final Map<String, Deque<Instant>> rateLimitWindows = new ConcurrentHashMap<>();

    public ChatServiceImpl(
            ProductRepository productRepository,
            ProductImageRepository productImageRepository,
            InventoryRepository inventoryRepository,
            BranchRepository branchRepository,
            CouponRepository couponRepository,
            GeminiClient geminiClient
    ) {
        this.productRepository = productRepository;
        this.productImageRepository = productImageRepository;
        this.inventoryRepository = inventoryRepository;
        this.branchRepository = branchRepository;
        this.couponRepository = couponRepository;
        this.geminiClient = geminiClient;
    }

    @Override
    @Transactional(readOnly = true)
    public ChatResponse chat(ChatRequest request, String clientIp) {
        enforceRateLimit(clientIp);

        String message = request.message().trim();
        String lower = message.toLowerCase(Locale.ROOT);

        List<Product> retrieved = retrieveRelevantProducts(lower);
        List<ChatProductSuggestion> allSuggestions = retrieved.stream()
                .map(this::toSuggestion)
                .toList();

        List<Branch> activeBranches = branchRepository.findAll().stream()
                .filter(b -> b.getStatus() == ActiveStatus.ACTIVE)
                .toList();

        LocalDateTime now = LocalDateTime.now();
        List<Coupon> activeCoupons = couponRepository.findAllByOrderByIdDesc().stream()
                .filter(c -> c.isActive()
                        && !now.isBefore(c.getStartDate())
                        && !now.isAfter(c.getEndDate())
                        && c.getUsedCount() < c.getUsageLimit())
                .limit(5)
                .toList();

        String systemPrompt = buildSystemPrompt(allSuggestions, activeBranches, activeCoupons);
        List<ChatMessageDto> recentHistory = trimHistory(request.history());

        Optional<String> aiReply = geminiClient.generateReply(systemPrompt, recentHistory, message);
        boolean usedAi = aiReply.isPresent();
        String replyText = aiReply.orElseGet(() -> buildFallbackReply(lower, allSuggestions, activeBranches, activeCoupons));

        boolean showProducts = shouldAttachProductCards(lower, replyText);
        List<ChatProductSuggestion> cards = showProducts
                ? allSuggestions.stream().limit(MAX_SUGGESTED_CARDS).toList()
                : List.of();

        return new ChatResponse(replyText, cards, usedAi);
    }

    private void enforceRateLimit(String clientIp) {
        String key = (clientIp != null && !clientIp.isBlank()) ? clientIp : "unknown";
        Instant now = Instant.now();
        Instant cutoff = now.minus(Duration.ofMinutes(1));
        Deque<Instant> timestamps = rateLimitWindows.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= MAX_REQUESTS_PER_MINUTE) {
                throw new ResponseStatusException(
                        HttpStatus.TOO_MANY_REQUESTS,
                        "Bạn đang gửi tin nhắn quá nhanh. Vui lòng thử lại sau ít phút."
                );
            }
            timestamps.addLast(now);
        }
    }

    private List<ChatMessageDto> trimHistory(List<ChatMessageDto> history) {
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        int start = Math.max(0, history.size() - MAX_HISTORY_MESSAGES);
        return history.subList(start, history.size());
    }

    private List<Product> retrieveRelevantProducts(String lowerMessage) {
        BigDecimal maxPrice = extractMaxPrice(lowerMessage);
        BigDecimal minPrice = extractMinPrice(lowerMessage);
        List<String> keywords = extractKeywords(lowerMessage);

        // 1. Thử truy vấn kết hợp từ khóa + khoảng giá
        if (!keywords.isEmpty() || maxPrice != null || minPrice != null) {
            List<Product> matched = queryProducts(keywords, minPrice, maxPrice);
            if (!matched.isEmpty()) {
                return matched;
            }
            // 2. Nếu quá chặt, thử nới lỏng từ khóa và giữ khoảng giá (hoặc giữ từ khóa bỏ giá)
            if (!keywords.isEmpty() && (maxPrice != null || minPrice != null)) {
                List<Product> byKeywordOnly = queryProducts(keywords, null, null);
                if (!byKeywordOnly.isEmpty()) {
                    return byKeywordOnly;
                }
            }
            if (maxPrice != null || minPrice != null) {
                List<Product> byPriceOnly = queryProducts(List.of(), minPrice, maxPrice);
                if (!byPriceOnly.isEmpty()) {
                    return byPriceOnly;
                }
            }
        }

        // 3. Fallback: lấy Top 8 sản phẩm ACTIVE mới nhất để AI nắm danh mục đang bán
        return productRepository.findAll(
                (root, query, cb) -> cb.equal(root.get("status"), ActiveStatus.ACTIVE),
                PageRequest.of(0, MAX_PRODUCTS_IN_CONTEXT, Sort.by(Sort.Direction.DESC, "id"))
        ).getContent();
    }

    private List<Product> queryProducts(List<String> keywords, BigDecimal minPrice, BigDecimal maxPrice) {
        Specification<Product> spec = (root, query, cb) -> {
            if (query != null && query.getResultType() != Long.class) {
                root.fetch("brand", JoinType.LEFT);
                root.fetch("category", JoinType.LEFT);
            }
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("status"), ActiveStatus.ACTIVE));

            if (minPrice != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("price"), minPrice));
            }
            if (maxPrice != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("price"), maxPrice));
            }
            if (!keywords.isEmpty()) {
                List<Predicate> keywordOrs = new ArrayList<>();
                for (String kw : keywords) {
                    String pattern = "%" + kw + "%";
                    keywordOrs.add(cb.like(cb.lower(root.get("name")), pattern));
                    keywordOrs.add(cb.like(cb.lower(root.join("brand", JoinType.LEFT).get("name")), pattern));
                    keywordOrs.add(cb.like(cb.lower(root.join("category", JoinType.LEFT).get("name")), pattern));
                }
                predicates.add(cb.or(keywordOrs.toArray(Predicate[]::new)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Sort sort = maxPrice != null
                ? Sort.by(Sort.Direction.DESC, "price")
                : Sort.by(Sort.Direction.ASC, "price");

        return productRepository.findAll(spec, PageRequest.of(0, MAX_PRODUCTS_IN_CONTEXT, sort)).getContent();
    }

    private BigDecimal extractMaxPrice(String lower) {
        if (lower.contains("trên ") || lower.contains("tren ") || lower.contains("từ ") || lower.contains("tu ")) {
            if (!lower.contains("dưới") && !lower.contains("duoi") && !lower.contains("tầm") && !lower.contains("tam") && !lower.contains("khoảng")) {
                return null;
            }
        }
        Matcher m = MILLION_PRICE_PATTERN.matcher(lower);
        if (m.find()) {
            double millions = Double.parseDouble(m.group(1).replace(',', '.'));
            if (lower.contains("tầm") || lower.contains("tam") || lower.contains("khoảng") || lower.contains("khoang")) {
                millions += 2.0;
            }
            return BigDecimal.valueOf(Math.round(millions * 1_000_000));
        }
        return null;
    }

    private BigDecimal extractMinPrice(String lower) {
        if (lower.contains("trên ") || lower.contains("tren ") || lower.contains("từ ") || lower.contains("tu ")) {
            Matcher m = MILLION_PRICE_PATTERN.matcher(lower);
            if (m.find()) {
                double millions = Double.parseDouble(m.group(1).replace(',', '.'));
                return BigDecimal.valueOf(Math.round(millions * 1_000_000));
            }
        }
        return null;
    }

    private List<String> extractKeywords(String lower) {
        String cleaned = MILLION_PRICE_PATTERN.matcher(lower).replaceAll(" ")
                .replaceAll("[^\\p{L}\\p{N}\\s]", " ");
        List<String> result = new ArrayList<>();
        for (String token : cleaned.split("\\s+")) {
            if (token.length() >= 2 && !STOPWORDS.contains(token) && !token.matches("\\d+")) {
                result.add(token);
            }
            if (result.size() >= 5) break;
        }
        return result;
    }

    private ChatProductSuggestion toSuggestion(Product product) {
        List<ProductImage> images = productImageRepository.findByProductIdOrderByDisplayOrderAsc(product.getId());
        String primaryImage = images.stream()
                .filter(ProductImage::isPrimary)
                .map(ProductImage::getImageUrl)
                .findFirst()
                .orElse(images.isEmpty() ? null : images.get(0).getImageUrl());

        List<Inventory> inventories = inventoryRepository.findByProductId(product.getId());
        boolean inStock = product.getStatus() == ActiveStatus.ACTIVE && inventories.stream()
                .anyMatch(inv -> inv.getBranch() != null
                        && inv.getBranch().getStatus() == ActiveStatus.ACTIVE
                        && inv.getQuantity() > 0);

        String brandName = product.getBrand() != null ? product.getBrand().getName() : null;
        return new ChatProductSuggestion(
                product.getId(),
                product.getName(),
                product.getSlug(),
                brandName,
                product.getPrice(),
                primaryImage,
                inStock
        );
    }

    private String buildSystemPrompt(
            List<ChatProductSuggestion> products,
            List<Branch> branches,
            List<Coupon> coupons
    ) {
        NumberFormat vnd = NumberFormat.getInstance(Locale.forLanguageTag("vi-VN"));
        StringBuilder sb = new StringBuilder();
        sb.append("""
                Bạn là Trợ lý tư vấn bán hàng chính thức của cửa hàng công nghệ Tech Store.
                QUY TẮC BẮT BUỘC:
                1. CHỈ trả lời các câu hỏi liên quan đến Tech Store: tư vấn/gợi ý sản phẩm, giá bán, tình trạng còn hàng, chi nhánh, giờ mở cửa, giao hàng, thanh toán, hủy đơn và khuyến mãi.
                2. Nếu người dùng hỏi chủ đề KHÔNG liên quan đến Tech Store (lập trình, giải toán, thời tiết, chính trị, y tế, viết văn, tin tức bên ngoài...), hãy từ chối lịch sự trong 1-2 câu và mời họ hỏi về sản phẩm hoặc dịch vụ của Tech Store.
                3. CHỈ được gợi ý các sản phẩm có trong danh sách DỮ LIỆU SẢN PHẨM THẬT bên dưới; tuyệt đối không bịa tên sản phẩm, không bịa giá bán hay mã giảm giá ngoài dữ liệu cung cấp.
                4. Trả lời bằng tiếng Việt tự nhiên, thân thiện, ngắn gọn (tối đa 3-5 câu).

                THÔNG TIN CỬA HÀNG TECH STORE:
                - Showroom chính: 1234 Đường Nguyễn Huệ, Quận 1, TP. Hồ Chí Minh.
                - Giờ mở cửa: Thứ 2 - Thứ 5: 9:00 - 17:30.
                - Hotline: (028) 1234 5678 | Email: shop@techstore.vn.
                - Giao hàng: Miễn phí vận chuyển cho mọi đơn hàng (cả giao Tiêu chuẩn 2-3 ngày và Hỏa tốc 24H).
                - Thanh toán hỗ trợ: Tiền mặt khi nhận hàng (COD), VNPay Sandbox, Ví MoMo Sandbox.
                - Chính sách hủy đơn: Khách hàng có thể hủy đơn khi đơn đang ở trạng thái Chờ xác nhận (PENDING) hoặc Đã xác nhận (CONFIRMED).
                """);

        if (!branches.isEmpty()) {
            sb.append("\nCHI NHÁNH ĐANG HOẠT ĐỘNG:\n");
            for (Branch b : branches) {
                sb.append("- ").append(b.getName()).append(" (").append(b.getAddress()).append(")\n");
            }
        }

        if (!coupons.isEmpty()) {
            sb.append("\nMÃ GIẢM GIÁ ĐANG ÁP DỤNG:\n");
            for (Coupon c : coupons) {
                String val = c.getDiscountType() == DiscountType.PERCENTAGE
                        ? c.getDiscountValue().stripTrailingZeros().toPlainString() + "%"
                        : vnd.format(c.getDiscountValue()) + "đ";
                sb.append("- Mã ").append(c.getCode()).append(": giảm ").append(val)
                        .append(" (đơn tối thiểu ").append(vnd.format(c.getMinOrderAmount())).append("đ)\n");
            }
        }

        sb.append("\nDỮ LIỆU SẢN PHẨM THẬT TỪ DATABASE (Top ").append(products.size()).append("):\n");
        if (products.isEmpty()) {
            sb.append("- Hiện chưa có sản phẩm phù hợp.\n");
        } else {
            for (ChatProductSuggestion p : products) {
                sb.append("- ").append(p.name())
                        .append(" | Hãng: ").append(p.brandName() != null ? p.brandName() : "Tech Store")
                        .append(" | Giá: ").append(vnd.format(p.priceVnd())).append("đ")
                        .append(" | Tình trạng: ").append(p.inStock() ? "Còn hàng" : "Liên hệ / Tạm hết")
                        .append("\n");
            }
        }
        return sb.toString();
    }

    private String buildFallbackReply(
            String lower,
            List<ChatProductSuggestion> products,
            List<Branch> branches,
            List<Coupon> coupons
    ) {
        NumberFormat vnd = NumberFormat.getInstance(Locale.forLanguageTag("vi-VN"));
        if (lower.contains("giờ") || lower.contains("mở cửa") || lower.contains("địa chỉ") || lower.contains("chi nhánh") || lower.contains("hotline")) {
            StringBuilder sb = new StringBuilder("Tech Store mở cửa Thứ 2 - Thứ 5 (9:00 - 17:30) tại 1234 Đường Nguyễn Huệ, Quận 1, TP. HCM, Hotline: (028) 1234 5678.");
            if (!branches.isEmpty()) {
                sb.append(" Hiện có ").append(branches.size()).append(" chi nhánh đang hoạt động.");
            }
            return sb.toString();
        }
        if (lower.contains("thanh toán") || lower.contains("cod") || lower.contains("vnpay") || lower.contains("momo")) {
            return "Tech Store hỗ trợ thanh toán tiền mặt khi nhận hàng (COD), VNPay Sandbox và Ví MoMo Sandbox. Tất cả đơn hàng đều được miễn phí vận chuyển.";
        }
        if (lower.contains("giao hàng") || lower.contains("ship") || lower.contains("vận chuyển")) {
            return "Tech Store miễn phí vận chuyển 100% cho mọi đơn hàng (gồm Giao hàng Tiêu chuẩn 2-3 ngày và Giao hàng Hỏa tốc 24H).";
        }
        if (lower.contains("hủy") || lower.contains("đổi trả")) {
            return "Bạn có thể hủy đơn trực tiếp trong mục Lịch sử đơn hàng khi đơn đang ở trạng thái Chờ xác nhận hoặc Đã xác nhận. Nếu đã thanh toán qua VNPay/MoMo, hệ thống sẽ hoàn tồn kho và ghi nhận hoàn tiền.";
        }
        if (lower.contains("mã") || lower.contains("giảm giá") || lower.contains("voucher") || lower.contains("coupon")) {
            if (coupons.isEmpty()) {
                return "Hiện tại chưa có mã giảm giá công khai nào đang hoạt động. Bạn có thể theo dõi mục Ưu đãi sốc trên trang chủ nhé!";
            }
            Coupon first = coupons.get(0);
            String val = first.getDiscountType() == DiscountType.PERCENTAGE
                    ? first.getDiscountValue().stripTrailingZeros().toPlainString() + "%"
                    : vnd.format(first.getDiscountValue()) + "đ";
            return "Tech Store hiện có mã " + first.getCode() + " giảm " + val + " (áp dụng cho đơn từ " + vnd.format(first.getMinOrderAmount()) + "đ). Bạn có thể nhập mã ở bước Giỏ hàng hoặc Thanh toán.";
        }
        if (isOffTopic(lower)) {
            return "Xin lỗi, mình là trợ lý của Tech Store nên chỉ hỗ trợ tư vấn sản phẩm công nghệ và thông tin mua sắm tại cửa hàng. Bạn cần tìm laptop, điện thoại, màn hình hay phụ kiện nào không?";
        }
        if (products.isEmpty()) {
            return "Hiện mình chưa tìm thấy sản phẩm khớp yêu cầu trong kho Tech Store. Bạn thử mô tả tên sản phẩm, hãng hoặc tầm giá mong muốn nhé!";
        }
        return "Mình gợi ý một số sản phẩm phù hợp hiện có tại Tech Store bên dưới. Bạn bấm vào từng thẻ để xem thông số chi tiết và tình trạng tồn kho nhé!";
    }

    private boolean isOffTopic(String lower) {
        return lower.contains("thời tiết") || lower.contains("bài tập") || lower.contains("viết code")
                || lower.contains("lập trình") || lower.contains("chính trị") || lower.contains("bóng đá")
                || lower.contains("nấu ăn") || lower.contains("xổ số");
    }

    private boolean shouldAttachProductCards(String lower, String replyText) {
        String rLower = replyText.toLowerCase(Locale.ROOT);
        if (rLower.contains("chỉ hỗ trợ") || rLower.contains("chỉ tư vấn") || rLower.contains("ngoài phạm vi") || rLower.contains("không thuộc phạm vi")) {
            return false;
        }
        if ((lower.contains("giờ") || lower.contains("mở cửa") || lower.contains("địa chỉ")
                || lower.contains("hotline") || lower.contains("thanh toán") || lower.contains("hủy đơn"))
                && !lower.contains("mua") && !lower.contains("tìm") && !lower.contains("gợi ý")) {
            return false;
        }
        return true;
    }
}
