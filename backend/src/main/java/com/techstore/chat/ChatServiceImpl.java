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
import com.techstore.product.entity.Category;
import com.techstore.product.entity.Inventory;
import com.techstore.product.entity.Product;
import com.techstore.product.entity.ProductImage;
import com.techstore.product.repository.BranchRepository;
import com.techstore.product.repository.InventoryRepository;
import com.techstore.product.repository.ProductImageRepository;
import com.techstore.product.repository.ProductRepository;
import jakarta.persistence.criteria.JoinType;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.text.Normalizer;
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

    private static final Pattern RANGE_PRICE_PATTERN = Pattern.compile("(?:tu|khoang|tam)\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:-|den|toi)\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:trieu|tr|m)?");
    private static final Pattern UNDER_PRICE_PATTERN = Pattern.compile("(?:duoi|<=|<|toi da)\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:trieu|tr|m)?");
    private static final Pattern OVER_PRICE_PATTERN = Pattern.compile("(?:tren|>=|>|tu)\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:trieu|tr|m)?");
    private static final Pattern MILLION_PRICE_PATTERN = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(?:trieu|tr|m)\\b");

    private static final Set<String> KNOWN_SHORT_TECH_TOKENS = Set.of("lg", "hp", "m1", "m2", "m3", "m4", "i3", "i5", "i7", "i9", "4k", "2k");

    private static final Set<String> STOPWORDS = Set.of(
            "minh", "ban", "toi", "em", "anh", "chi", "shop", "cua", "hang", "tech", "store", "techstore",
            "can", "muon", "mua", "tu", "van", "goi", "y", "cho", "voi", "co", "nao", "khong",
            "duoi", "tren", "tam", "khoang", "gia", "bao", "nhieu", "san", "pham", "mau", "tot", "nhat",
            "nen", "trieu", "dong", "vnd", "giup", "ve", "la", "o", "thi", "gi", "hop", "ly", "may",
            "duoc", "nhung", "cac", "cai", "nhu", "the", "sao", "nhe", "a", "oi", "tai", "xem", "tim",
            "dung", "lam", "viec", "hoc", "tap", "choi", "train", "phan", "mem", "he", "thong", "chip"
    );

    private static final List<String> KNOWN_BRAND_SLUGS = List.of(
            "apple", "samsung", "asus", "acer", "lenovo", "dell", "hp", "msi",
            "lg", "aoc", "logitech", "dareu", "havit", "sony", "soundmax", "xiaomi", "oppo", "nova"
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
        String norm = removeDiacritics(message);

        QueryIntent intent = analyzeIntent(norm);
        List<Product> allActive = loadAllActiveProducts();
        List<Product> retrieved = retrieveRelevantProducts(allActive, intent);
        List<ChatProductSuggestion> allSuggestions = retrieved.stream()
                .map(this::toSuggestion)
                .toList();
        List<String> activeCategoryNames = allActive.stream()
                .map(Product::getCategory)
                .filter(Objects::nonNull)
                .map(Category::getName)
                .distinct()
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

        String systemPrompt = buildSystemPrompt(allSuggestions, activeCategoryNames, activeBranches, activeCoupons);
        List<ChatMessageDto> recentHistory = trimHistory(request.history());

        Optional<String> aiReply = geminiClient.generateReply(systemPrompt, recentHistory, message);
        boolean usedAi = aiReply.isPresent();
        String replyText = aiReply.orElseGet(() -> buildSmartFallbackReply(norm, intent, allSuggestions, activeBranches, activeCoupons));

        List<ChatProductSuggestion> orderedSuggestions = usedAi
                ? rankByReplyMentions(allSuggestions, replyText)
                : allSuggestions;
        boolean showProducts = shouldAttachProductCards(norm, intent, orderedSuggestions, replyText);
        List<ChatProductSuggestion> cards = showProducts
                ? orderedSuggestions.stream().limit(MAX_SUGGESTED_CARDS).toList()
                : List.of();

        List<String> quickReplies = buildQuickReplies(norm, intent);
        return new ChatResponse(replyText, cards, usedAi, quickReplies);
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

    static String removeDiacritics(String text) {
        if (text == null) return "";
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return normalized.replace('đ', 'd').replace('Đ', 'd')
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    private QueryIntent analyzeIntent(String norm) {
        Set<String> targetCategories = detectCategorySlugs(norm);
        List<String> brandSlugs = detectBrands(norm);

        boolean highPerf = norm.contains("train ai") || norm.contains("hoc may") || norm.contains("deep learning")
                || norm.contains("machine learning") || norm.contains("do hoa") || norm.contains("render")
                || norm.contains("gaming") || norm.contains("cao cap") || norm.contains("flagship")
                || norm.contains("cau hinh cao") || norm.contains("manh nhat");

        boolean cheap = norm.contains("gia re") || norm.contains("re nhat") || norm.contains("gia tot")
                || norm.contains("tiet kiem") || norm.contains("sinh vien") || norm.contains("hoc sinh")
                || norm.contains("van phong") || norm.contains("binh dan");

        BigDecimal minPrice = null;
        BigDecimal maxPrice = null;

        Matcher rangeM = RANGE_PRICE_PATTERN.matcher(norm);
        if (rangeM.find()) {
            minPrice = toVnd(rangeM.group(1));
            maxPrice = toVnd(rangeM.group(2));
        } else {
            Matcher underM = UNDER_PRICE_PATTERN.matcher(norm);
            if (underM.find()) {
                maxPrice = toVnd(underM.group(1));
            } else {
                Matcher overM = OVER_PRICE_PATTERN.matcher(norm);
                if (overM.find()) {
                    minPrice = toVnd(overM.group(1));
                } else {
                    Matcher exactM = MILLION_PRICE_PATTERN.matcher(norm);
                    if (exactM.find()) {
                        double millions = parseMillions(exactM.group(1));
                        if (norm.contains("tam") || norm.contains("khoang") || norm.contains("gia")) {
                            minPrice = BigDecimal.valueOf(Math.max(0, Math.round((millions - 3.0) * 1_000_000)));
                            maxPrice = BigDecimal.valueOf(Math.round((millions + 3.0) * 1_000_000));
                        } else {
                            maxPrice = BigDecimal.valueOf(Math.round(millions * 1_000_000));
                        }
                    }
                }
            }
        }

        List<String> keywords = extractMeaningfulKeywords(norm);
        boolean knowledgeOnly = isTechKnowledgeQuestion(norm);
        return new QueryIntent(targetCategories, brandSlugs, keywords, minPrice, maxPrice, highPerf, cheap, knowledgeOnly);
    }

    private Set<String> detectCategorySlugs(String norm) {
        Set<String> cats = new LinkedHashSet<>();

        // Kiểm tra phụ kiện / âm thanh / màn hình / tablet trước để tránh nhầm iPad -> iPhone hay Chuột máy tính -> Laptop
        if (norm.contains("tai nghe") || norm.contains("headphone") || norm.contains("earphone")
                || norm.contains("airpods") || norm.contains("chup tai") || norm.contains("true wireless")) {
            cats.add("tai-nghe");
        }
        if (norm.contains("loa") || norm.contains("soundbar") || norm.contains("am thanh") || norm.contains("audio")) {
            cats.add("loa");
            cats.add("am-thanh");
        }
        if (norm.contains("ban phim") || norm.contains("keyboard") || norm.contains("co ")) {
            if (norm.contains("ban phim") || norm.contains("keyboard")) {
                cats.add("ban-phim");
            }
        }
        if (norm.contains("chuot") || norm.contains("mouse")) {
            cats.add("chuot-may-tinh");
        }
        if (norm.contains("phu kien")) {
            cats.add("phu-kien");
            cats.add("ban-phim");
            cats.add("chuot-may-tinh");
        }
        if (norm.contains("man hinh") || norm.contains("monitor") || norm.contains("tan so quet") || norm.contains("hz")) {
            cats.add("man-hinh");
            cats.add("man-hinh-gaming");
            cats.add("man-hinh-van-phong");
        }
        if (norm.contains("may tinh bang") || norm.contains("may tinh ban") || norm.contains("tablet")
                || norm.contains("ipad") || norm.contains("galaxy tab")) {
            cats.add("may-tinh-bang");
        }
        // Bao gồm các lỗi gõ Telex phổ biến như "dien thoat", "dienthoai", "dien thoa..."
        if (norm.contains("dien thoai") || norm.contains("dien thoa") || norm.contains("dienthoa")
                || norm.contains("smartphone") || norm.contains("smart phone") || norm.contains("iphone")
                || norm.contains("galaxy a") || norm.contains("galaxy s") || norm.contains("galaxy z")
                || norm.contains("redmi") || norm.contains("oppo") || norm.contains("vivo")) {
            cats.add("dien-thoai");
            cats.add("dien-thoai-iphone");
            cats.add("dien-thoai-android");
        }

        // Laptop & các nhu cầu máy tính (kể cả lỗi gõ lapotp/latop)
        boolean mentionsComputerHardware = norm.contains("laptop") || norm.contains("lap top")
                || norm.contains("lapotp") || norm.contains("latop") || norm.contains("macbook")
                || norm.contains("vivobook") || norm.contains("zenbook") || norm.contains("thinkpad")
                || norm.contains("legion") || norm.contains("ideapad") || norm.contains("nitro") || norm.contains("predator")
                || norm.contains("train ai") || norm.contains("hoc may") || norm.contains("deep learning")
                || norm.contains("lap trinh") || norm.contains("code") || norm.contains("do hoa")
                || ((norm.contains("may tinh") || containsWholeWord(norm, "may"))
                && !norm.contains("may tinh bang") && !norm.contains("chuot may tinh"));

        if (mentionsComputerHardware && cats.isEmpty()) {
            cats.add("laptop");
        } else if (norm.contains("laptop") || norm.contains("macbook") || norm.contains("train ai")) {
            cats.add("laptop");
        }

        return cats;
    }

    private List<String> detectBrands(String norm) {
        List<String> brands = new ArrayList<>();
        if (norm.contains("apple") || norm.contains("iphone") || norm.contains("macbook") || norm.contains("ipad")) {
            brands.add("apple");
        }
        if (norm.contains("samsung") || norm.contains("galaxy")) brands.add("samsung");
        if (norm.contains("asus") || norm.contains("rog") || norm.contains("tuf") || norm.contains("vivobook") || norm.contains("zenbook")) {
            brands.add("asus");
        }
        if (norm.contains("acer") || norm.contains("nitro") || norm.contains("aspire") || norm.contains("predator")) {
            brands.add("acer");
        }
        if (norm.contains("lenovo") || norm.contains("thinkpad") || norm.contains("legion") || norm.contains("ideapad") || norm.contains("loq")) {
            brands.add("lenovo");
        }
        for (String b : KNOWN_BRAND_SLUGS) {
            if (!brands.contains(b) && containsWholeWord(norm, b)) {
                brands.add(b);
            }
        }
        return brands;
    }

    private static boolean containsWholeWord(String text, String word) {
        return Pattern.compile("\\b" + Pattern.quote(word) + "\\b").matcher(text).find();
    }

    private static double parseMillions(String raw) {
        return Double.parseDouble(raw.replace(',', '.'));
    }

    private static BigDecimal toVnd(String rawMillions) {
        return BigDecimal.valueOf(Math.round(parseMillions(rawMillions) * 1_000_000));
    }

    private List<String> extractMeaningfulKeywords(String norm) {
        String cleaned = MILLION_PRICE_PATTERN.matcher(norm).replaceAll(" ")
                .replaceAll("[^a-z0-9\\s]", " ");
        List<String> tokens = new ArrayList<>();
        for (String tok : cleaned.split("\\s+")) {
            if (tok.isBlank() || STOPWORDS.contains(tok) || tok.matches("\\d+")) continue;
            if (tok.length() >= 3 || KNOWN_SHORT_TECH_TOKENS.contains(tok)) {
                tokens.add(tok);
            }
            if (tokens.size() >= 5) break;
        }
        return tokens;
    }

    private boolean isTechKnowledgeQuestion(String norm) {
        boolean asksDefinition = norm.contains("la gi") || norm.contains("nghia la")
                || norm.contains("khac nhau") || norm.contains("phan biet") || norm.contains("nhu the nao");
        boolean asksShopping = norm.contains("mua") || norm.contains("goi y") || norm.contains("tu van")
                || norm.contains("gia") || norm.contains("trieu") || norm.contains("nao hop ly")
                || norm.contains("mau nao") || norm.contains("ban khong") || norm.contains("con hang");
        return asksDefinition && !asksShopping;
    }

    private List<Product> loadAllActiveProducts() {
        Specification<Product> activeSpec = (root, query, cb) -> {
            if (query != null && query.getResultType() != Long.class) {
                var catFetch = root.fetch("category", JoinType.LEFT);
                catFetch.fetch("parent", JoinType.LEFT);
                root.fetch("brand", JoinType.LEFT);
            }
            return cb.equal(root.get("status"), ActiveStatus.ACTIVE);
        };
        return productRepository.findAll(activeSpec, Sort.by(Sort.Direction.DESC, "id"));
    }

    private List<Product> retrieveRelevantProducts(List<Product> allActive, QueryIntent intent) {
        if (allActive.isEmpty()) {
            return List.of();
        }

        if (intent.isBroadCatalogRequest()) {
            return selectDiverseProducts(allActive);
        }

        boolean hasStructuredFilter = !intent.categorySlugs().isEmpty()
                || !intent.brandSlugs().isEmpty()
                || intent.minPrice() != null
                || intent.maxPrice() != null
                || intent.highPerformanceIntent()
                || intent.cheapIntent();

        // Chỉ chạy lọc cấu trúc khi thực sự có danh mục/hãng/tầm giá; tránh quét toàn DB -> lấy 8 chuột/phụ kiện cuối bảng
        if (hasStructuredFilter) {
            List<Product> strict = filterAndRank(allActive, intent, true, true, true);
            if (!strict.isEmpty()) {
                return strict;
            }
            if (intent.minPrice() != null || intent.maxPrice() != null) {
                List<Product> relaxedPrice = filterAndRank(allActive, intent, true, true, false);
                if (!relaxedPrice.isEmpty()) {
                    return relaxedPrice;
                }
            }
            if (!intent.brandSlugs().isEmpty() && !intent.categorySlugs().isEmpty()) {
                List<Product> catOnly = filterAndRank(allActive, intent, true, false, false);
                if (!catOnly.isEmpty()) {
                    return catOnly;
                }
            }
        }
        if (!intent.keywords().isEmpty()) {
            List<Product> byKw = filterByKeywordsOnly(allActive, intent.keywords());
            if (!byKw.isEmpty()) {
                return byKw;
            }
        }
        return selectDiverseProducts(allActive);
    }

    private List<Product> filterAndRank(
            List<Product> allActive,
            QueryIntent intent,
            boolean useCategory,
            boolean useBrand,
            boolean usePrice
    ) {
        List<Product> filtered = allActive.stream()
                .filter(p -> !useCategory || intent.categorySlugs().isEmpty() || matchesCategory(p, intent.categorySlugs()))
                .filter(p -> !useBrand || intent.brandSlugs().isEmpty() || matchesBrand(p, intent.brandSlugs()))
                .filter(p -> !usePrice || matchesPrice(p, intent.minPrice(), intent.maxPrice()))
                .toList();

        if (filtered.isEmpty()) {
            return List.of();
        }

        Comparator<Product> cmp;
        if (intent.cheapIntent()) {
            cmp = Comparator.comparing(Product::getPrice);
        } else if (intent.highPerformanceIntent() || (intent.maxPrice() != null && !intent.cheapIntent())) {
            cmp = Comparator.comparing(Product::getPrice).reversed();
        } else {
            cmp = Comparator.comparing(Product::getId).reversed();
        }

        return filtered.stream()
                .sorted(cmp)
                .limit(MAX_PRODUCTS_IN_CONTEXT)
                .toList();
    }

    private List<Product> filterByKeywordsOnly(List<Product> allActive, List<String> keywords) {
        record ScoredProduct(Product product, int hits) {}
        return allActive.stream()
                .map(p -> {
                    String blob = removeDiacritics(
                            p.getName() + " "
                                    + (p.getBrand() != null ? p.getBrand().getName() : "") + " "
                                    + (p.getCategory() != null ? p.getCategory().getName() : "")
                    );
                    int hits = 0;
                    for (String kw : keywords) {
                        if (containsWholeWord(blob, kw) || (kw.length() >= 4 && blob.contains(kw))) {
                            hits++;
                        }
                    }
                    return new ScoredProduct(p, hits);
                })
                .filter(sp -> sp.hits() > 0)
                .sorted(Comparator.comparingInt(ScoredProduct::hits).reversed()
                        .thenComparing(sp -> sp.product().getId(), Comparator.reverseOrder()))
                .map(ScoredProduct::product)
                .limit(MAX_PRODUCTS_IN_CONTEXT)
                .toList();
    }

    private static boolean matchesCategory(Product p, Set<String> targetSlugs) {
        Category cat = p.getCategory();
        if (cat == null) return false;
        if (targetSlugs.contains(cat.getSlug())) return true;
        // may-tinh-bang đặt parent là dien-thoai trong seed; không gộp tablet khi khách chỉ tìm điện thoại
        if ("may-tinh-bang".equals(cat.getSlug())) {
            return false;
        }
        return cat.getParent() != null && targetSlugs.contains(cat.getParent().getSlug());
    }

    private List<ChatProductSuggestion> rankByReplyMentions(List<ChatProductSuggestion> suggestions, String replyText) {
        if (suggestions.size() <= 1 || replyText == null || replyText.isBlank()) {
            return suggestions;
        }
        String normReply = removeDiacritics(replyText);
        return suggestions.stream()
                .sorted(Comparator.comparingInt((ChatProductSuggestion s) -> mentionScore(s.name(), normReply)).reversed())
                .toList();
    }

    private int mentionScore(String productName, String normReply) {
        String normName = removeDiacritics(productName);
        if (normName.isBlank()) return 0;
        if (normReply.contains(normName)) {
            return 1000;
        }
        int score = 0;
        for (String tok : normName.replaceAll("[^a-z0-9\\s]", " ").split("\\s+")) {
            if (tok.length() >= 3 && !STOPWORDS.contains(tok) && containsWholeWord(normReply, tok)) {
                score += tok.length();
            }
        }
        return score;
    }

    private static boolean matchesBrand(Product p, List<String> brandSlugs) {
        String brandSlug = p.getBrand() != null && p.getBrand().getSlug() != null
                ? p.getBrand().getSlug().toLowerCase(Locale.ROOT)
                : "";
        String brandName = p.getBrand() != null ? removeDiacritics(p.getBrand().getName()) : "";
        String prodName = removeDiacritics(p.getName());
        for (String target : brandSlugs) {
            if (brandSlug.contains(target) || brandName.contains(target) || containsWholeWord(prodName, target)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesPrice(Product p, BigDecimal minPrice, BigDecimal maxPrice) {
        if (p.getPrice() == null) return false;
        if (minPrice != null && p.getPrice().compareTo(minPrice) < 0) return false;
        return maxPrice == null || p.getPrice().compareTo(maxPrice) <= 0;
    }

    private List<Product> selectDiverseProducts(List<Product> allActive) {
        Map<String, List<Product>> byGroup = new LinkedHashMap<>();
        for (Product p : allActive) {
            String key = "other";
            if (p.getCategory() != null) {
                key = p.getCategory().getParent() != null
                        ? p.getCategory().getParent().getSlug()
                        : p.getCategory().getSlug();
            }
            byGroup.computeIfAbsent(key, k -> new ArrayList<>()).add(p);
        }

        List<Product> result = new ArrayList<>();
        int round = 0;
        while (result.size() < MAX_PRODUCTS_IN_CONTEXT && round < 4) {
            boolean added = false;
            for (List<Product> bucket : byGroup.values()) {
                if (round < bucket.size() && result.size() < MAX_PRODUCTS_IN_CONTEXT) {
                    result.add(bucket.get(round));
                    added = true;
                }
            }
            if (!added) break;
            round++;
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
            List<String> activeCategoryNames,
            List<Branch> branches,
            List<Coupon> coupons
    ) {
        NumberFormat vnd = NumberFormat.getInstance(Locale.forLanguageTag("vi-VN"));
        StringBuilder sb = new StringBuilder();
        String categoriesLine = activeCategoryNames.isEmpty()
                ? "Điện thoại, Máy tính bảng, Laptop, Màn hình, Tai nghe, Loa, Bàn phím, Chuột"
                : String.join(", ", activeCategoryNames);
        sb.append("""
                Bạn là Trợ lý tư vấn bán hàng chính thức của cửa hàng công nghệ Tech Store.
                QUY TẮC BẮT BUỘC:
                1. CHỈ trả lời các câu hỏi liên quan đến Tech Store và thiết bị công nghệ: tư vấn/gợi ý sản phẩm, cấu hình phần cứng liên quan đến việc chọn máy (CPU, RAM, GPU, màn hình...), giá bán, tình trạng còn hàng, chi nhánh, giờ mở cửa, giao hàng, thanh toán, hủy đơn và khuyến mãi.
                2. Nếu người dùng hỏi chủ đề HOÀN TOÀN KHÔNG liên quan đến công nghệ/Tech Store (lập trình viết code, giải toán, thời tiết, chính trị, y tế, viết văn, xổ số...), hãy từ chối lịch sự trong 1-2 câu và mời họ hỏi về sản phẩm hoặc dịch vụ của Tech Store.
                3. TUYỆT ĐỐI KHÔNG tự nhận cửa hàng "chưa kinh doanh" hay "chỉ bán phụ kiện" đối với bất kỳ danh mục nào thuộc danh sách DANH MỤC ĐANG BÁN bên dưới. Nếu khách gõ sai chính tả (vd: "điện thoạt", "lapotp"), hãy tự hiểu đúng ý khách và tư vấn bình thường.
                4. Chatbox công khai KHÔNG truy cập được dữ liệu đơn hàng cá nhân của từng khách. Khi khách hỏi theo dõi đơn hoặc đưa mã đơn (ORD-...), hãy hướng dẫn khách đăng nhập vào mục Tài khoản -> Đơn hàng của tôi (/account) để xem trạng thái hoặc hủy đơn. TUYỆT ĐỐI KHÔNG bảo khách gửi mã đơn hay SĐT để chatbox tra cứu hộ.
                5. CHỈ được gợi ý tên sản phẩm và giá có trong danh sách DỮ LIỆU SẢN PHẨM THẬT bên dưới; tuyệt đối không bịa tên máy, giá bán hay mã giảm giá ngoài dữ liệu cung cấp. Nếu khách chỉ hỏi thông tin tài khoản/chính sách, KHÔNG cần liệt kê hay gợi ý sản phẩm thừa.
                6. Trả lời bằng tiếng Việt tự nhiên, thân thiện, ngắn gọn (tối đa 4-5 câu).

                DANH MỤC ĐANG BÁN TẠI TECH STORE: %s.

                THÔNG TIN CỬA HÀNG TECH STORE:
                - Showroom chính: 1234 Đường Nguyễn Huệ, Quận 1, TP. Hồ Chí Minh.
                - Giờ mở cửa: Thứ 2 - Thứ 5: 9:00 - 17:30.
                - Hotline: (028) 1234 5678 | Email: shop@techstore.vn.
                - Tài khoản & Đăng nhập: Hỗ trợ đăng nhập bằng Email hoặc Số điện thoại + Mật khẩu; đăng ký tài khoản mới và khôi phục mật khẩu bằng mã OTP 6 chữ số gửi qua Email (không dùng đăng nhập Google/Facebook).
                - Theo dõi đơn hàng: Khách đã đăng nhập xem chi tiết và trạng thái đơn (Chờ xác nhận -> Đã xác nhận -> Đang giao -> Hoàn thành / Đã hủy) tại mục Tài khoản -> Đơn hàng của tôi (/account).
                - Giao hàng: Miễn phí vận chuyển cho mọi đơn hàng (cả giao Tiêu chuẩn 2-3 ngày và Hỏa tốc 24H).
                - Thanh toán hỗ trợ: Tiền mặt khi nhận hàng (COD), VNPay Sandbox, Ví MoMo Sandbox.
                - Chính sách hủy đơn: Khách hàng có thể hủy đơn khi đơn đang ở trạng thái Chờ xác nhận (PENDING) hoặc Đã xác nhận (CONFIRMED).
                """.formatted(categoriesLine));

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

    private String buildSmartFallbackReply(
            String norm,
            QueryIntent intent,
            List<ChatProductSuggestion> products,
            List<Branch> branches,
            List<Coupon> coupons
    ) {
        NumberFormat vnd = NumberFormat.getInstance(Locale.forLanguageTag("vi-VN"));

        if (isOffTopic(norm)) {
            return "Xin lỗi, mình là trợ lý của Tech Store nên chỉ hỗ trợ tư vấn sản phẩm công nghệ và thông tin mua sắm tại cửa hàng. Bạn cần tìm laptop, điện thoại, màn hình hay phụ kiện nào không?";
        }
        if (norm.contains("gio") || norm.contains("mo cua") || norm.contains("dia chi")
                || norm.contains("chi nhanh") || norm.contains("hotline")) {
            StringBuilder sb = new StringBuilder(
                    "Tech Store mở cửa Thứ 2 - Thứ 5 (9:00 - 17:30) tại 1234 Đường Nguyễn Huệ, Quận 1, TP. HCM, Hotline: (028) 1234 5678."
            );
            if (!branches.isEmpty()) {
                sb.append(" Hiện có ").append(branches.size()).append(" chi nhánh đang hoạt động.");
            }
            return sb.toString();
        }
        if (norm.contains("dang nhap") || norm.contains("dang ky") || norm.contains("mat khau") || norm.contains("otp")) {
            return "Tech Store hỗ trợ đăng nhập bằng Email hoặc Số điện thoại kèm Mật khẩu. Khi đăng ký tài khoản mới hoặc khôi phục mật khẩu, hệ thống sẽ gửi mã OTP 6 chữ số qua Email để xác thực.";
        }
        if (norm.contains("ord-") || norm.contains("theo doi") || norm.contains("tra cuu")
                || norm.contains("kiem tra don") || norm.contains("tinh trang don")) {
            return "Để bảo mật thông tin cá nhân, trợ lý chat công khai không trực tiếp tra cứu đơn hàng riêng lẻ. Bạn vui lòng đăng nhập và vào mục Tài khoản -> Đơn hàng của tôi (/account) để xem trạng thái chi tiết hoặc hủy đơn nhé!";
        }
        if (norm.contains("thanh toan") || norm.contains("cod") || norm.contains("vnpay") || norm.contains("momo")) {
            return "Tech Store hỗ trợ thanh toán tiền mặt khi nhận hàng (COD), VNPay Sandbox và Ví MoMo Sandbox. Tất cả đơn hàng đều được miễn phí vận chuyển.";
        }
        if (norm.contains("giao hang") || norm.contains("ship") || norm.contains("van chuyen")) {
            return "Tech Store miễn phí vận chuyển 100% cho mọi đơn hàng (gồm Giao hàng Tiêu chuẩn 2-3 ngày và Giao hàng Hỏa tốc 24H).";
        }
        if (norm.contains("huy") || norm.contains("doi tra")) {
            return "Bạn có thể hủy đơn trực tiếp trong mục Lịch sử đơn hàng khi đơn đang ở trạng thái Chờ xác nhận hoặc Đã xác nhận. Nếu đã thanh toán qua VNPay/MoMo, hệ thống sẽ hoàn tồn kho và ghi nhận hoàn tiền.";
        }
        if (norm.contains("ma giam") || norm.contains("voucher") || norm.contains("coupon") || norm.contains("khuyen mai")) {
            if (coupons.isEmpty()) {
                return "Hiện tại chưa có mã giảm giá công khai nào đang hoạt động. Bạn có thể theo dõi mục Ưu đãi trên trang chủ nhé!";
            }
            Coupon first = coupons.get(0);
            String val = first.getDiscountType() == DiscountType.PERCENTAGE
                    ? first.getDiscountValue().stripTrailingZeros().toPlainString() + "%"
                    : vnd.format(first.getDiscountValue()) + "đ";
            return "Tech Store hiện có mã " + first.getCode() + " giảm " + val
                    + " (áp dụng cho đơn từ " + vnd.format(first.getMinOrderAmount())
                    + "đ). Bạn có thể nhập mã ở bước Giỏ hàng hoặc Thanh toán.";
        }

        if (intent.knowledgeOnly()) {
            return buildTechConceptFallback(norm);
        }

        if (norm.equals("xin chao") || norm.equals("chao") || norm.equals("hello") || norm.equals("hi") || norm.equals("chao shop")) {
            return "Xin chào! Mình có thể hỗ trợ bạn tìm Laptop, Điện thoại, Màn hình, Tai nghe/Loa hoặc giải đáp về giao hàng, thanh toán và khuyến mãi tại Tech Store. Bạn đang cần tư vấn dòng máy nào ạ?";
        }

        if (products.isEmpty()) {
            return "Hiện mình chưa tìm thấy sản phẩm khớp yêu cầu trong kho Tech Store. Bạn thử nêu rõ loại sản phẩm (Laptop, Điện thoại, Màn hình, Phụ kiện) hoặc tầm giá mong muốn nhé!";
        }

        StringBuilder sb = new StringBuilder();
        if (norm.contains("train ai") || norm.contains("hoc may") || norm.contains("deep learning")) {
            sb.append("Với nhu cầu train AI / học máy, bạn nên ưu tiên máy có CPU mạnh, RAM từ 16GB trở lên (hoặc GPU rời nếu chạy mô hình nặng). Dưới đây là các mẫu laptop nổi bật hiện có tại Tech Store:\n");
        } else if (intent.categorySlugs().contains("laptop")) {
            sb.append("Dưới đây là các mẫu Laptop phù hợp hiện có tại Tech Store:\n");
        } else if (intent.categorySlugs().contains("dien-thoai") || intent.categorySlugs().contains("dien-thoai-iphone") || intent.categorySlugs().contains("dien-thoai-android")) {
            sb.append("Dưới đây là các mẫu Điện thoại phù hợp hiện có tại Tech Store:\n");
        } else if (intent.categorySlugs().contains("man-hinh") || intent.categorySlugs().contains("man-hinh-gaming") || intent.categorySlugs().contains("man-hinh-van-phong")) {
            sb.append("Dưới đây là các mẫu Màn hình phù hợp hiện có tại Tech Store:\n");
        } else {
            sb.append("Mình gợi ý một số sản phẩm phù hợp hiện có tại Tech Store:\n");
        }

        for (ChatProductSuggestion p : products.stream().limit(3).toList()) {
            sb.append("• ").append(p.name())
                    .append(" — ").append(vnd.format(p.priceVnd())).append("đ")
                    .append(p.inStock() ? " (Còn hàng)\n" : " (Liên hệ)\n");
        }
        sb.append("Bạn bấm vào thẻ sản phẩm bên dưới để xem cấu hình chi tiết nhé!");
        return sb.toString().trim();
    }

    private String buildTechConceptFallback(String norm) {
        if (norm.contains("chip") || norm.contains("cpu")) {
            return "Chip máy tính (CPU - bộ vi xử lý) là bộ não xử lý các phép tính và tác vụ của laptop, PC hay điện thoại (như Intel Core i5/i7/Ultra, AMD Ryzen hoặc Apple Silicon). Nếu bạn muốn, mình có thể gợi ý các mẫu laptop dùng chip phù hợp theo tầm giá tại Tech Store!";
        }
        if (norm.contains("ram")) {
            return "RAM là bộ nhớ tạm giúp máy chạy đa nhiệm mượt mà: tối thiểu 8GB cho văn phòng cơ bản, 16GB trở lên cho lập trình, đồ họa hoặc chạy tác vụ nặng. Bạn muốn xem laptop RAM 16GB trở lên không?";
        }
        if (norm.contains("gpu") || norm.contains("card")) {
            return "GPU (card đồ họa) chuyên xử lý hình ảnh 3D, chơi game, dựng video và tính toán song song cho AI. Nếu cần chọn laptop theo nhu cầu đồ họa hoặc gaming tại Tech Store, bạn cho mình biết tầm giá nhé!";
        }
        return "Câu hỏi của bạn mang tính giải thích thuật ngữ chung (hiện hệ thống đang chạy ở chế độ tự động nên tập trung tư vấn sản phẩm của Tech Store). Bạn cho mình biết bạn đang tìm thiết bị gì (Laptop, Điện thoại, Màn hình, Phụ kiện) để mình gợi ý đúng mẫu máy nhé!";
    }

    private boolean isOffTopic(String norm) {
        return norm.contains("thoi tiet") || norm.contains("bai tap") || norm.contains("viet code")
                || norm.contains("giai toan") || norm.contains("chinh tri") || norm.contains("bong da")
                || norm.contains("nau an") || norm.contains("xo so") || norm.contains("lam tho");
    }

    private boolean shouldAttachProductCards(
            String norm,
            QueryIntent intent,
            List<ChatProductSuggestion> suggestions,
            String replyText
    ) {
        String rLower = removeDiacritics(replyText);
        if (rLower.contains("chi ho tro") || rLower.contains("chi tu van")
                || rLower.contains("ngoai pham vi") || rLower.contains("khong thuoc pham vi")) {
            return false;
        }
        if (intent.knowledgeOnly()) {
            return false;
        }
        if (isStoreInfoOrAccountQuery(norm) && !hasExplicitProductShoppingIntent(norm, intent)) {
            return false;
        }
        if (norm.equals("xin chao") || norm.equals("chao") || norm.equals("hello")
                || norm.equals("hi") || norm.equals("chao shop") || norm.startsWith("cam on")) {
            return false;
        }
        if (hasExplicitProductShoppingIntent(norm, intent)) {
            return true;
        }
        // Nếu câu hỏi chung chung nhưng Gemini có nhắc tới sản phẩm cụ thể trong danh sách thì vẫn gắn thẻ
        return suggestions.stream().anyMatch(s -> mentionScore(s.name(), rLower) >= 3);
    }

    private boolean isStoreInfoOrAccountQuery(String norm) {
        return norm.contains("gio") || norm.contains("mo cua") || norm.contains("dia chi")
                || norm.contains("chi nhanh") || norm.contains("hotline") || norm.contains("thanh toan")
                || norm.contains("huy don") || norm.contains("giao hang") || norm.contains("phi ship")
                || norm.contains("van chuyen") || norm.contains("dang nhap") || norm.contains("dang ky")
                || norm.contains("mat khau") || norm.contains("otp") || norm.contains("tai khoan")
                || norm.contains("theo doi") || norm.contains("tra cuu") || norm.contains("kiem tra don")
                || norm.contains("tinh trang don") || norm.contains("ord-") || norm.contains("doi tra")
                || norm.contains("bao hanh") || norm.contains("voucher") || norm.contains("coupon")
                || norm.contains("ma giam");
    }

    private boolean hasExplicitProductShoppingIntent(String norm, QueryIntent intent) {
        return !intent.categorySlugs().isEmpty()
                || !intent.brandSlugs().isEmpty()
                || intent.minPrice() != null
                || intent.maxPrice() != null
                || intent.highPerformanceIntent()
                || intent.cheapIntent()
                || norm.contains("mua") || norm.contains("tim") || norm.contains("goi y")
                || norm.contains("tu van") || norm.contains("san pham") || norm.contains("noi bat")
                || norm.contains("ban chay") || norm.contains("gia ");
    }

    private List<String> buildQuickReplies(String norm, QueryIntent intent) {
        if (intent.categorySlugs().contains("laptop") || norm.contains("train ai") || norm.contains("chip")) {
            return List.of("Laptop cấu hình cao", "Laptop dưới 25 triệu", "Chính sách giao hàng");
        }
        if (intent.categorySlugs().contains("dien-thoai") || intent.categorySlugs().contains("dien-thoai-iphone") || intent.categorySlugs().contains("dien-thoai-android")) {
            return List.of("iPhone chính hãng", "Điện thoại Samsung", "Hỗ trợ thanh toán gì?");
        }
        if (intent.categorySlugs().contains("tai-nghe") || intent.categorySlugs().contains("loa")
                || intent.categorySlugs().contains("ban-phim") || intent.categorySlugs().contains("chuot-may-tinh")) {
            return List.of("Tai nghe Bluetooth", "Chuột Gaming", "Chính sách giao hàng");
        }
        return List.of("Laptop dưới 25 triệu", "Điện thoại nổi bật", "Chính sách giao hàng", "Hỗ trợ thanh toán gì?");
    }

    private record QueryIntent(
            Set<String> categorySlugs,
            List<String> brandSlugs,
            List<String> keywords,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            boolean highPerformanceIntent,
            boolean cheapIntent,
            boolean knowledgeOnly
    ) {
        boolean isBroadCatalogRequest() {
            return categorySlugs.isEmpty()
                    && brandSlugs.isEmpty()
                    && keywords.isEmpty()
                    && minPrice == null
                    && maxPrice == null
                    && !highPerformanceIntent
                    && !cheapIntent;
        }
    }
}
