package com.group10.fashion.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

// ai-service giả cho POST /outfits: ghi lại mọi body nhận được và trả lời theo từng test
public final class AiOutfitStub {

    // món đồ theo kiểu ai-service trả về: id là chuỗi, attributes là tag (có cả tên loại),
    // khác attributes trong catalog, nên test biết backend lấy chi tiết từ đâu
    public static final String TOP_13 = """
        {"id":"13","slot":"top","category":"Blouse","color":"pink",\
        "image":"img/Sheer_Pleated-Front_Blouse/img_00000014.jpg","attributes":["blouse","summer"]}""";
    public static final String TOP_18 = """
        {"id":"18","slot":"top","category":"Blouse","color":"white",\
        "image":"img/Sheer_Pleated-Front_Blouse/img_00000019.jpg","attributes":["blouse"]}""";
    public static final String BOTTOM_139798 = """
        {"id":"139798","slot":"bottom","category":"Jeans","color":"blue",\
        "image":"img/Mineral_Wash_Skinny_Jeans/img_00000014.jpg","attributes":["jeans","wash"]}""";
    public static final String DRESS_198817 = """
        {"id":"198817","slot":"dress","category":"Dress","color":"white",\
        "image":"img/Open-Shoulder_Eyelash_Lace_Dress/img_00000021.jpg","attributes":["dress","lace"]}""";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final HttpServer server;
    private final List<JsonNode> requests = new CopyOnWriteArrayList<>();
    private volatile int status;
    private volatile String body;
    private volatile long delayMs;

    private AiOutfitStub(HttpServer server) {
        this.server = server;
        reset();
    }

    public static AiOutfitStub start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            AiOutfitStub stub = new AiOutfitStub(server);
            server.createContext("/outfits", stub::handle);
            // luồng daemon để stub không giữ JVM lại sau khi test xong
            server.setExecutor(Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "ai-outfit-stub");
                t.setDaemon(true);
                return t;
            }));
            server.start();
            return stub;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    /** mặc định: trả về áo 13 + quần 139798, xóa các request đã ghi */
    public void reset() {
        requests.clear();
        reply(200, "[" + TOP_13 + "," + BOTTOM_139798 + "]");
    }

    public void reply(int status, String body) {
        this.status = status;
        this.body = body;
        this.delayMs = 0;
    }

    public void replySlow(long delayMs, String body) {
        reply(200, body);
        this.delayMs = delayMs;
    }

    public int count() {
        return requests.size();
    }

    public JsonNode last() {
        return requests.get(requests.size() - 1);
    }

    private void handle(HttpExchange exchange) throws IOException {
        byte[] raw = exchange.getRequestBody().readAllBytes();
        try {
            requests.add(JSON.readTree(raw));
        } catch (IOException e) {
            requests.add(TextNode.valueOf(new String(raw, StandardCharsets.UTF_8)));
        }
        try {
            if (delayMs > 0) {
                Thread.sleep(delayMs);
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException ignored) {
            // backend đã thôi chờ và đóng kết nối, đúng là điều test "chậm" muốn thấy
        }
    }
}
