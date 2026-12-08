package com.group10.fashion.common.error;

// user-facing defaults, shown by the frontend as is
public final class ErrorMessages {

    public static final String BAD_REQUEST = "Dữ liệu không hợp lệ";
    public static final String UNAUTHORIZED = "Bạn chưa đăng nhập hoặc phiên đăng nhập đã hết hạn";
    public static final String NOT_FOUND = "Không tìm thấy";
    public static final String SERVER_ERROR = "Đã có lỗi xảy ra, vui lòng thử lại sau";
    public static final String OTHER_CLIENT_ERROR = "Yêu cầu không hợp lệ";

    private ErrorMessages() {}

    public static String forStatus(int status) {
        return switch (status) {
            case 400 -> BAD_REQUEST;
            case 401 -> UNAUTHORIZED;
            case 404 -> NOT_FOUND;
            default -> status >= 500 ? SERVER_ERROR : OTHER_CLIENT_ERROR;
        };
    }
}
