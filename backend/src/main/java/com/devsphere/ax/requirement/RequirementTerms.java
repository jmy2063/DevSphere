package com.devsphere.ax.requirement;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a Korean/English requirement sentence into concepts that can be compared with code names.
 * The dictionary is deliberately small and explicit so every match can be explained.
 */
final class RequirementTerms {
    /** label is what the user wrote; tokens are the code-name words that satisfy it. */
    record Concept(String label, Set<String> tokens, boolean action) {}

    private static final Pattern CAMEL = Pattern.compile("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])");
    private static final Pattern ASCII_WORD = Pattern.compile("[A-Za-z][A-Za-z0-9_]*");
    /** "기능 추가" describes the request itself, not a create/add operation in the code. */
    private static final Pattern REQUEST_PHRASE = Pattern.compile("기능(을|를)?\\s*(추가|구현|개발|제공|변경|수정|개선)");

    private static final Map<String, List<String>> NOUNS = new LinkedHashMap<>();
    private static final Map<String, List<String>> ACTIONS = new LinkedHashMap<>();

    static {
        noun("주문", "order"); noun("결제", "payment", "pay"); noun("재고", "inventory", "stock");
        noun("감사", "audit"); noun("상품", "product", "item"); noun("회원", "member", "user", "account");
        noun("사용자", "user", "member", "account"); noun("고객", "customer", "client"); noun("계정", "account");
        noun("로그인", "login", "auth", "signin"); noun("인증", "auth", "authentication", "token");
        noun("권한", "role", "permission", "authority"); noun("배송", "shipping", "delivery", "shipment");
        noun("알림", "notification", "notify", "alert"); noun("이메일", "email", "mail");
        noun("메일", "mail", "email"); noun("쿠폰", "coupon"); noun("포인트", "point");
        noun("장바구니", "cart", "basket"); noun("리뷰", "review"); noun("게시글", "post", "article", "board");
        noun("게시판", "board", "post"); noun("댓글", "comment", "reply"); noun("환불", "refund");
        noun("정산", "settlement"); noun("파일", "file"); noun("보고서", "report");
        noun("통계", "statistic", "stat", "report"); noun("예약", "reservation", "reserve", "booking");
        noun("가격", "price"); noun("할인", "discount"); noun("카테고리", "category");
        noun("주소", "address"); noun("로그", "log"); noun("이력", "history", "record");
        noun("반려동물", "pet"); noun("수의사", "vet"); noun("주인", "owner"); noun("방문", "visit");

        action("생성", "create", "add", "register", "save"); action("등록", "register", "create", "add", "save");
        action("추가", "add", "create"); action("조회", "get", "find", "read", "list", "show", "search");
        action("검색", "search", "find"); action("수정", "update", "modify", "edit", "change");
        action("변경", "update", "change", "modify"); action("삭제", "delete", "remove");
        action("취소", "cancel"); action("저장", "save"); action("승인", "approve");
        action("발송", "send"); action("전송", "send");
    }

    private static final Set<String> STOPWORDS = Set.of(
            "a", "an", "the", "to", "of", "for", "and", "or", "with", "in", "on", "at", "by", "from", "is", "are",
            "be", "should", "can", "will", "when", "if", "then", "new", "feature", "function", "please", "need",
            "want", "service", "controller", "repository", "entity", "api", "class", "method", "test", "spring",
            "java", "code", "this", "that", "after", "before");

    private static final Set<String> ENGLISH_ACTIONS = Set.of(
            "create", "add", "register", "save", "get", "find", "read", "list", "show", "search", "update",
            "modify", "edit", "change", "delete", "remove", "cancel", "approve", "send");

    private RequirementTerms() {}

    private static void noun(String key, String... tokens) { NOUNS.put(key, List.of(tokens)); }
    private static void action(String key, String... tokens) { ACTIONS.put(key, List.of(tokens)); }

    /** Lower-cased, singularised words of a code name or sentence. */
    static List<String> words(String text) {
        List<String> out = new ArrayList<>();
        Matcher matcher = ASCII_WORD.matcher(text == null ? "" : text);
        while (matcher.find()) {
            for (String part : matcher.group().split("_")) {
                for (String piece : CAMEL.split(part)) {
                    if (!piece.isBlank()) out.add(singular(piece.toLowerCase(Locale.ROOT)));
                }
            }
        }
        return out;
    }

    /** Whole identifiers exactly as written, used to honour explicit mentions of code names. */
    static Set<String> identifiers(String text) {
        Set<String> out = new LinkedHashSet<>();
        Matcher matcher = ASCII_WORD.matcher(text);
        while (matcher.find()) out.add(matcher.group());
        return out;
    }

    static List<Concept> concepts(String requirement) {
        Map<String, Concept> found = new LinkedHashMap<>();

        String remaining = REQUEST_PHRASE.matcher(requirement).replaceAll(" ");
        List<String> keys = new ArrayList<>(NOUNS.keySet());
        keys.addAll(ACTIONS.keySet());
        // Longest first, so "로그인" is not also counted as "로그".
        keys.sort(Comparator.comparingInt(String::length).reversed());
        for (String key : keys) {
            if (!remaining.contains(key)) continue;
            remaining = remaining.replace(key, " ");
            boolean action = ACTIONS.containsKey(key);
            Set<String> tokens = new LinkedHashSet<>();
            for (String token : action ? ACTIONS.get(key) : NOUNS.get(key)) tokens.add(singular(token));
            found.put(key, new Concept(key, tokens, action));
        }

        Matcher matcher = ASCII_WORD.matcher(requirement);
        while (matcher.find()) {
            for (String word : words(matcher.group())) {
                if (word.length() < 2 || STOPWORDS.contains(word)) continue;
                found.putIfAbsent(word, new Concept(word, Set.of(word), ENGLISH_ACTIONS.contains(word)));
            }
        }
        return List.copyOf(found.values());
    }

    private static String singular(String word) {
        if (word.length() > 4 && word.endsWith("ies")) return word.substring(0, word.length() - 3) + "y";
        if (word.length() > 3 && word.endsWith("s") && !word.endsWith("ss") && !word.endsWith("us")) {
            return word.substring(0, word.length() - 1);
        }
        return word;
    }
}
