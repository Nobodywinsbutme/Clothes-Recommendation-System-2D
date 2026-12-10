package com.group10.fashion.catalog;

import java.math.BigInteger;
import java.util.Optional;
import java.util.regex.Pattern;

// Id món đồ = id điểm trong Qdrant: số nguyên 0 … 2^64−1, luôn đi dưới dạng chuỗi chữ số.
// Chỉ nhận đúng một cách viết (không dấu, không số 0 đứng đầu), để "013" không thành bản sao của "13".
public final class ItemIds {

    private static final Pattern CANONICAL = Pattern.compile("0|[1-9][0-9]{0,19}");
    private static final BigInteger MAX = BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE);

    private ItemIds() {}

    /** chính chuỗi đó nếu là id hợp lệ, ngược lại rỗng */
    public static Optional<String> canonical(String text) {
        if (text == null || !CANONICAL.matcher(text).matches() || new BigInteger(text).compareTo(MAX) > 0) {
            return Optional.empty();
        }
        return Optional.of(text);
    }
}
